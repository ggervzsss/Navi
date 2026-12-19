package dev.navi.actions

import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Build
import androidx.core.content.edit
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

internal const val LOG_LIMIT = 100
private const val OBSERVE_MS = 1500L
private val timestamp = DateTimeFormatter.ofPattern("MMM d HH:mm:ss.SSS", Locale.ENGLISH)

internal fun appendEntry(lines: List<String>, entry: String) = (listOf(entry) + lines).take(LOG_LIMIT)

/** Only a hint. Some launchers show Overview without resuming a new activity. */
internal fun transitionHint(home: String?, resumes: Sequence<String>, short: Boolean = false): String {
    if (home == null) return "Launcher unknown"
    var changed = false
    for (name in resumes) {
        if (name == home) return "Launcher resumed"
        changed = true
    }
    return when {
        changed -> "Other transition"
        short -> "Short check · no resume"
        else -> "Possible miss · no resume"
    }
}

@Suppress("DEPRECATION")
private fun Context.transitionAfter(start: Long, end: Long): String {
    if (end <= start) return "Overlapping requests"
    return try {
        if (!hasUsageAccess()) return "No usage access"
        val home = homePackage()
        val events = getSystemService(UsageStatsManager::class.java)
            .queryEvents(start, end) ?: return "Usage data unavailable"
        transitionHint(home, sequence {
            val event = UsageEvents.Event()
            while (events.getNextEvent(event)) {
                if (event.eventType == UsageEvents.Event.ACTIVITY_RESUMED) yield(event.packageName)
            }
        }, short = end - start < OBSERVE_MS)
    } catch (_: RuntimeException) {
        "Usage data unavailable"
    }
}

/** Main-thread, app-private diagnostic history separate from the live overlay settings. */
internal class RecentsLog(private val app: Context) {
    private val prefs = app.getSharedPreferences("recents_diagnostics", Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private class Observation(val start: Long, val line: String, var end: Long = start + OBSERVE_MS)
    private var latest: Observation? = null
    val swipeWindow = SwipeWindow()
    val recovery = MutableStateFlow(when {
        prefs.getBoolean("auto_swipe_recents", false) -> RecoveryMode.AutoSwipe
        prefs.getBoolean("swipe_recents", false) -> RecoveryMode.Swipe
        prefs.getBoolean("retry_recents", false) -> RecoveryMode.Retry
        else -> RecoveryMode.Off
    })

    fun setRecovery(mode: RecoveryMode) {
        swipeWindow.clear()
        prefs.edit {
            putBoolean("auto_swipe_recents", mode == RecoveryMode.AutoSwipe)
            putBoolean("retry_recents", mode == RecoveryMode.Retry)
            putBoolean("swipe_recents", mode == RecoveryMode.Swipe)
        }
        recovery.value = mode
    }

    private fun stopChecks() {
        scope.coroutineContext.cancelChildren()
        latest = null
    }

    val enabled = MutableStateFlow(prefs.getBoolean("enabled", false))
    val entries = MutableStateFlow(prefs.getString("lines", null)?.lines().orEmpty())

    fun enable(value: Boolean) {
        stopChecks()
        prefs.edit { putBoolean("enabled", value) }
        enabled.value = value
    }

    fun clear() {
        stopChecks()
        prefs.edit { remove("lines") }
        entries.value = emptyList()
    }

    fun record(message: String) {
        if (!enabled.value) return
        val time = timestamp.format(Instant.now().atZone(ZoneId.systemDefault()))
        val updated = appendEntry(entries.value, "$time  $message")
        save(updated)
    }

    private fun save(updated: List<String>) {
        entries.value = updated
        prefs.edit { putString("lines", updated.joinToString("\n")) }
    }

    fun result(source: String, start: Long, outcome: ActionResult) {
        if (!enabled.value) return
        // End the previous observation at this request, so its launcher resume
        // cannot be credited to both. Keep both results on their original rows.
        latest?.let { it.end = minOf(it.end, start) }
        record("$source · ${outcome.label}")
        if (outcome != ActionResult.Accepted) return
        val check = Observation(start, entries.value.first())
        latest = check
        scope.launch {
            delay(OBSERVE_MS)
            val end = check.end
            val result = withContext(Dispatchers.IO) { app.transitionAfter(check.start, end) }
            val current = entries.value
            val index = current.indexOfFirst { it === check.line }
            if (index >= 0) save(current.toMutableList().apply { set(index, "${check.line} · $result") })
            if (latest === check) latest = null
        }
    }

    @Suppress("DEPRECATION")
    fun report(): String {
        val version = app.packageManager.getPackageInfo(app.packageName, 0).versionName
        return "Navi $version · ${Build.MODEL} · Android ${Build.VERSION.RELEASE} · newest first\n" +
            entries.value.joinToString("\n")
    }
}
