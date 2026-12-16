package dev.navi

import android.Manifest
import android.app.KeyguardManager
import android.content.pm.PackageManager
import android.provider.Settings
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

internal fun NaviApp.canRecover() =
    checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED

/** Only cycle an existing entry. Read the list again before restoring so other services can change. */
internal class ServiceRecovery(
    private val read: () -> List<String>,
    private val write: (List<String>) -> Boolean,
    private val own: (String) -> Boolean,
    private val requested: suspend () -> Boolean,
    private val ready: suspend (Long) -> Boolean,
    private val waitForDisconnect: suspend () -> Unit
) {
    suspend fun run(): Boolean {
        try {
            // XOS can deliver a stale binding, then a connection without a usable overlay token.
            for (timeout in listOf(1800L, 2600L, 4000L)) {
                if (!requested()) return false
                if (ready(0)) return true
                if (!cycle()) return false
                if (ready(timeout)) return true
            }
        } catch (_: SecurityException) {
            // The grant may be revoked or the settings provider may refuse the write.
        }
        return false
    }

    private suspend fun cycle(): Boolean {
        val before = read()
        val index = before.indexOfFirst(own)
        if (index == -1 || !write(before.filterNot(own))) return false
        try {
            waitForDisconnect()
        } finally {
            // Closing the progress window must never cancel the matching restore.
            withContext(NonCancellable) {
                val current = read()
                if (current.none(own)) {
                    val restored = current.toMutableList()
                    restored.add(index.coerceAtMost(current.size), before[index])
                    if (!write(restored)) {
                        // Retry a refused restore with a fresh list, never overwrite concurrent edits.
                        val latest = read()
                        if (latest.none(own)) write(latest + before[index])
                    }
                }
            }
        }
        return read().any(own)
    }
}

internal fun NaviApp.recovery() = ServiceRecovery(
    read = ::serviceEntries,
    write = { entries ->
        Settings.Secure.putString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
            entries.joinToString(":"))
    },
    own = ::isOwnService,
    requested = {
        val saved = settings.settings.first()
        saved.consent && saved.showButton && canRecover() &&
            !getSystemService(KeyguardManager::class.java).isKeyguardLocked
    },
    ready = { timeout ->
        if (timeout == 0L) usableButton() else withTimeoutOrNull(timeout) {
            // A window can flash briefly during a stale binding. Require stable navigation.
            do {
                buttonVisible.first { it }
                delay(650)
            } while (!usableButton())
            true
        } == true
    },
    waitForDisconnect = {
        withTimeoutOrNull(600) { serviceConnected.first { !it } }
        // Allow Android to process the settings change even if our old process was killed.
        delay(650)
    }
)
