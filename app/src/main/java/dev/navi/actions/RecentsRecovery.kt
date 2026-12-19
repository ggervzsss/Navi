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
