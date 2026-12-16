package dev.navi.setup

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import java.text.DateFormat
import java.util.Date

/** The last exit is a clue, not necessarily the reason for the current disconnection. */
internal fun lastExit(context: Context): String? {
    if (Build.VERSION.SDK_INT < 30) return null
    val exit = try {
        context.getSystemService(ActivityManager::class.java)
            .getHistoricalProcessExitReasons(null, 0, 1).firstOrNull()
    } catch (_: SecurityException) { null } ?: return null
    val reason = when (exit.reason) {
        ApplicationExitInfo.REASON_LOW_MEMORY -> "low memory"
        ApplicationExitInfo.REASON_OTHER -> if (isMemoryReclaim(exit.description)) "memory reclaimed" else "other system stop"
        ApplicationExitInfo.REASON_CRASH, ApplicationExitInfo.REASON_CRASH_NATIVE -> "app crash"
        ApplicationExitInfo.REASON_SIGNALED -> "process ended by signal ${exit.status}"
        ApplicationExitInfo.REASON_ANR -> "app stopped responding"
        ApplicationExitInfo.REASON_USER_REQUESTED -> "user request"
        ApplicationExitInfo.REASON_PACKAGE_UPDATED -> "app update"
        else -> "reason unknown"
    }
    val time = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(exit.timestamp))
    return "Last app exit · $reason · $time"
}

// XOS reports these as OTHER. Never display the vendor's raw process description.
internal fun isMemoryReclaim(description: String?) =
    description?.contains("reclaim_process_avail", ignoreCase = true) == true ||
        description?.contains("scene memory threshold", ignoreCase = true) == true
