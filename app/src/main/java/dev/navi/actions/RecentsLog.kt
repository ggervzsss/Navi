package dev.navi.actions

import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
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
internal fun transitionHint(home: String?, resumes: Sequence<String>): String {
    if (home == null) return "Launcher unknown"
    var changed = false
    for (name in resumes) {
        if (name == home) return "Launcher resumed"
        changed = true
    }
    return if (changed) "Other transition" else "Possible miss · no resume"
}

@Suppress("DEPRECATION")
private fun Context.transitionAfter(start: Long): String {
    if (!hasUsageAccess()) return "No usage access"
    return try {
        val home = packageManager.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),
            PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
        val events = getSystemService(UsageStatsManager::class.java)
            .queryEvents(start, start + OBSERVE_MS) ?: return "Usage data unavailable"
        transitionHint(home, sequence {
            val event = UsageEvents.Event()
            while (events.getNextEvent(event)) {
                if (event.eventType == UsageEvents.Event.ACTIVITY_RESUMED) yield(event.packageName)
            }
        })
    } catch (_: RuntimeException) {
        "Usage data unavailable"
    }
}

/** Main-thread, app-private diagnostic history separate from the live overlay settings. */
internal class RecentsLog(private val app: Context) {
    private val prefs = app.getSharedPreferences("recents_diagnostics", Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var probe: Job? = null
    val enabled = MutableStateFlow(prefs.getBoolean("enabled", false))
    val entries = MutableStateFlow(prefs.getString("lines", null)?.lines().orEmpty())

    fun enable(value: Boolean) {
        probe?.cancel()
        prefs.edit { putBoolean("enabled", value) }
        enabled.value = value
    }

    fun clear() {
        probe?.cancel()
        prefs.edit { remove("lines") }
        entries.value = emptyList()
    }

    fun record(message: String) {
        if (!enabled.value) return
        val time = timestamp.format(Instant.now().atZone(ZoneId.systemDefault()))
        val updated = appendEntry(entries.value, "$time  $message")
        entries.value = updated
        prefs.edit { putString("lines", updated.joinToString("\n")) }
    }

    fun result(source: String, start: Long, outcome: ActionResult) {
        if (!enabled.value) return
        // A second toggle would make the first observation ambiguous.
        if (probe?.isActive == true) {
            probe?.cancel()
            record("Previous check interrupted by another request")
        }
        record("$source · ${outcome.label}")
        if (outcome != ActionResult.Accepted) return
        probe = scope.launch {
            delay(OBSERVE_MS)
            val hint = withContext(Dispatchers.IO) { app.transitionAfter(start) }
            record("$source · $hint")
        }
    }

    @Suppress("DEPRECATION")
    fun report(): String {
        val version = app.packageManager.getPackageInfo(app.packageName, 0).versionName
        return "Navi $version · ${Build.MODEL} · Android ${Build.VERSION.RELEASE} · newest first\n" +
            entries.value.joinToString("\n")
    }
}
