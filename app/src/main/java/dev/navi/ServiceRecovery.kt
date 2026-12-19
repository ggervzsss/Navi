package dev.navi

import android.Manifest
import android.app.KeyguardManager
import android.content.ComponentName
import dev.navi.overlay.NavigationAccessibilityService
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

private fun NaviApp.writeEntries(entries: List<String>) =
    Settings.Secure.putString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
        entries.joinToString(":"))

/** Prefer Android's own disable operation. A disconnected service has no live instance. */
internal suspend fun NaviApp.turnOffFromTile(): Boolean = withContext(NonCancellable) {
    try {
        val disable = disableService
        if (disable != null) disable()
        else if (!canRecover() || !writeEntries(serviceEntries().filterNot(::isOwnService))) {
            return@withContext false
        }
        val off = withTimeoutOrNull(1500) { accessChanges().first { !it } } == false
        if (off) settings.markTileOff(true)
        off
    } catch (_: SecurityException) {
        false
    }
}

/** Only the private activity launched by a second, unlocked tile tap may restore access. */
internal suspend fun NaviApp.restoreFromTile(): Boolean {
    if (restoringService) return false
    restoringService = true
    try {
        val saved = settings.settings.first()
        if (tileAction(saved, accessEnabled(), canRecover()) != TileAction.Restore) return false
        if (!saved.showButton) settings.show(true)
        val entries = serviceEntries()
        if (entries.any(::isOwnService) || getSystemService(KeyguardManager::class.java).isKeyguardLocked) return false
        val component = ComponentName(this, NavigationAccessibilityService::class.java).flattenToString()
        if (!writeEntries(entries + component) || !accessEnabled()) return false
        settings.markTileOff(false)
        // Give a normal bind time to finish before trying the XOS stale-binding workaround.
        return awaitButton(2000) || recovery().run()
    } catch (_: SecurityException) {
        return false
    } finally {
        restoringService = false
    }
}

private suspend fun NaviApp.awaitButton(timeout: Long) =
    if (timeout == 0L) usableButton() else withTimeoutOrNull(timeout) {
        // A window can flash briefly during a stale binding. Require stable navigation.
        do {
            buttonVisible.first { it }
            delay(650)
        } while (!usableButton())
        true
    } == true

private fun NaviApp.recovery() = ServiceRecovery(
    read = ::serviceEntries,
    write = ::writeEntries,
    own = ::isOwnService,
    requested = {
        val saved = settings.settings.first()
        saved.consent && saved.showButton && canRecover() &&
            !getSystemService(KeyguardManager::class.java).isKeyguardLocked
    },
    ready = ::awaitButton,
    waitForDisconnect = {
        withTimeoutOrNull(600) { serviceConnected.first { !it } }
        // Allow Android to process the settings change even if our old process was killed.
        delay(650)
    }
)
