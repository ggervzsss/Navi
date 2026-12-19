package dev.navi.actions

import android.app.usage.UsageEvents.Event
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

// Only this launcher/device combination has shown silent drops after Android accepted the toggle.
internal val supportsRecentsRecovery: Boolean
    get() = Build.VERSION.SDK_INT == 36 && Build.MODEL == "Infinix X6895"

@Suppress("DEPRECATION")
internal fun Context.homePackage(): String? = packageManager.resolveActivity(
    Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), PackageManager.MATCH_DEFAULT_ONLY
)?.activityInfo?.packageName

// Require positive evidence of a recent foreground app. No events, a launcher already
// in front, or even a brief transition away from that app must veto another toggle.
internal class ForegroundCheck(private val start: Long, private val home: String) {
    var candidate: String? = null
        private set
    private var changed = false

    fun observe(time: Long, type: Int, name: String?) {
        if (changed) return
        when (type) {
            Event.ACTIVITY_RESUMED -> {
                if (time >= start) changed = true
                candidate = name?.takeUnless { it.isBlank() || it == home || it == "com.android.systemui" }
            }
            Event.ACTIVITY_PAUSED -> {
                if (time >= start) changed = true
                if (name == candidate) candidate = null
            }
            Event.SCREEN_NON_INTERACTIVE, Event.KEYGUARD_SHOWN, Event.DEVICE_SHUTDOWN -> {
                candidate = null
                if (time >= start) changed = true
            }
            Event.USER_INTERACTION -> if (time >= start) changed = true
        }
        if (changed) candidate = null
    }
}

internal suspend fun Context.unchangedForeground(start: Long): String? = withContext(Dispatchers.IO) {
    try {
        if (!hasUsageAccess()) return@withContext null
        val home = homePackage()
        if (home != "com.transsion.launcher3") return@withContext null
        val events = getSystemService(UsageStatsManager::class.java)
            .queryEvents(start - 120_000L, System.currentTimeMillis()) ?: return@withContext null
        val check = ForegroundCheck(start, home)
        val event = Event()
        while (events.getNextEvent(event)) check.observe(event.timeStamp, event.eventType, event.packageName)
        check.candidate
    } catch (_: RuntimeException) {
        null
    }
}

/** Called only for an accepted request. The overlay cancels this job on a new touch or removal. */
internal suspend fun recoverRecents(
    allowed: () -> Boolean, elapsed: () -> Long, foreground: suspend () -> String?,
    wait: suspend (Long) -> Unit = { delay(it) }, retry: () -> Unit
) {
    if (!allowed()) return
    wait(500)
    if (!allowed()) return
    val before = foreground() ?: return
    wait(350)
    if (!allowed() || foreground() != before) return
    // A slow usage query or a stalled UI must never cause a late, surprising toggle.
    if (elapsed() in 850L..1100L && allowed()) retry()
}

internal enum class RecoveryMode { Off, Retry, Swipe, AutoSwipe }

// The HOT 70 can take 1.8 s to settle on Recents. Allow a margin, then
// abandon the attempt if a slow read or stalled main thread made it stale.
internal suspend fun automaticSwipeReady(
    allowed: () -> Boolean, elapsed: () -> Long, foreground: suspend () -> String?,
    wait: suspend (Long) -> Unit = { delay(it) }
): Boolean {
    var original: String? = null
    for (target in listOf(500L, 1500L, 2100L)) {
        wait(target - elapsed())
        if (!allowed() || elapsed() !in target..target + 250) return false
        val current = foreground() ?: return false
        if (original != null && current != original) return false
        if (elapsed() !in target..target + 250 || !allowed()) return false
        original = current
    }
    return true
}

// An accepted toggle can arm exactly one deliberate repeat. This window belongs only to manual mode.
internal class SwipeWindow {
    private data class Attempt(val start: Long, val accepted: Long, val app: String)
    private var pending: Attempt? = null

    fun clear() { pending = null }

    fun remember(start: Long, accepted: Long, app: String?) {
        pending = app?.let { Attempt(start, accepted, it) }
    }

    suspend fun consume(
        now: () -> Long, elapsed: () -> Long, foreground: suspend (Long) -> String?
    ): Boolean {
        val attempt = pending ?: return false
        clear()
        val age = elapsed() - attempt.accepted
        if (age !in 1800L..6000L || now() - attempt.start !in 1800L..6200L) return false
        if (foreground(attempt.start) != attempt.app) return false
        // Don't inject a late gesture if reading Usage access stalled.
        return elapsed() - attempt.accepted in age..minOf(age + 250, 6000L)
    }
}
