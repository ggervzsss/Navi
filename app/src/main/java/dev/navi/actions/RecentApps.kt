package dev.navi.actions

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.os.Process

@Suppress("DEPRECATION")
internal fun Context.hasUsageAccess(): Boolean = try {
    getSystemService(AppOpsManager::class.java).unsafeCheckOpNoThrow(
        AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), packageName
    ) == AppOpsManager.MODE_ALLOWED
} catch (_: SecurityException) { false }

/** Android emits a resume for each activity, including repeated visits within the same app. */
internal fun recentShortcuts(resumes: Sequence<String>, excluded: Set<String>,
    resolve: (String) -> AppShortcut?): List<AppShortcut> {
    val latest = linkedSetOf<String>()
    for (name in resumes) {
        latest.remove(name)
        latest.add(name)
    }
    // Drop the foreground package before filtering. On Home the previous app is still useful.
    return latest.toList().asReversed().asSequence().drop(1)
        .filterNot { it in excluded }.mapNotNull(resolve).take(5).toList()
}

/** Query only while the menu is opening. Never store the event stream or a recent-app list. */
@Suppress("DEPRECATION")
internal fun Context.recentApps(launcher: AppLauncher): List<AppShortcut> {
    if (!hasUsageAccess()) return emptyList()
    return try {
        val now = System.currentTimeMillis()
        val events = getSystemService(UsageStatsManager::class.java)
            .queryEvents(now - 24 * 60 * 60 * 1000L, now) ?: return emptyList()
        val resumes = sequence {
            val event = UsageEvents.Event()
            while (events.getNextEvent(event)) {
                if (event.eventType == UsageEvents.Event.ACTIVITY_RESUMED) yield(event.packageName)
            }
        }
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        // Settings also declares a fallback home activity on some devices.
        val excluded = mutableSetOf(packageName, "app.navi.android", "app.navi.android.debug", "com.android.systemui")
        packageManager.resolveActivity(home, android.content.pm.PackageManager.MATCH_DEFAULT_ONLY)
            ?.activityInfo?.packageName?.let { excluded.add(it) }
        recentShortcuts(resumes, excluded, launcher::resolve)
    } catch (_: RuntimeException) {
        // Usage access may disappear mid-query, or the vendor service may be unavailable.
        emptyList()
    }
}
