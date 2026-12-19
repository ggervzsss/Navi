package dev.navi

import android.content.Intent
import android.graphics.drawable.Icon
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.core.service.quicksettings.PendingIntentActivityWrapper
import androidx.core.service.quicksettings.TileServiceCompat
import dev.navi.preferences.UserSettings
import dev.navi.setup.SetupActivity
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

internal enum class TileAction { Disable, Restore, Setup }

internal fun tileAction(saved: UserSettings, enabled: Boolean, granted: Boolean) = when {
    enabled -> TileAction.Disable
    saved.consent && saved.offFromTile && granted -> TileAction.Restore
    else -> TileAction.Setup
}

/** The tile represents Android access, even when setup has hidden just the button. */
class NaviTileService : TileService() {
    private val app get() = application as NaviApp
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var listening: Job? = null
    private var click: Job? = null

    override fun onStartListening() {
        super.onStartListening()
        listening?.cancel()
        listening = scope.launch {
            combine(app.settings.settings, app.accessChanges(), app.serviceConnected, app.buttonVisible) {
                saved, enabled, connected, visible ->
                val status = when {
                    !enabled && saved.offFromTile -> "Off"
                    !enabled -> "Not enabled"
                    !saved.consent -> "Review access"
                    !saved.showButton -> "On · Button hidden"
                    !connected || !visible || !app.usableButton() -> "On · Button unavailable"
                    else -> "On"
                }
                enabled to status
            }.distinctUntilChanged().collect { (enabled, status) ->
                qsTile?.apply {
                    label = getString(R.string.app_name)
                    state = if (enabled) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
                    icon = Icon.createWithResource(this@NaviTileService, R.drawable.navi_tile)
                    subtitle = status
                    contentDescription = "$label, $subtitle"
                    updateTile()
                }
            }
        }
    }

    override fun onStopListening() {
        listening?.cancel()
        super.onStopListening()
    }

    override fun onClick() {
        super.onClick()
        if (isLocked) unlockAndRun { toggle() } else toggle()
    }

    private fun toggle() {
        if (click?.isActive == true || app.restoringService) return
        click = scope.launch {
            val saved = app.settings.settings.first()
            if (isLocked) return@launch
            when (tileAction(saved, app.accessEnabled(), app.canRecover())) {
                TileAction.Disable -> if (!app.turnOffFromTile()) openSetup()
                TileAction.Restore -> launchFromTile(Intent(this@NaviTileService, RecoveryActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                TileAction.Setup -> openSetup()
            }
        }
    }

    private fun openSetup() {
        val intent = Intent(this, SetupActivity::class.java).setAction(SetupActivity.FROM_TILE)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        launchFromTile(intent)
    }

    private fun launchFromTile(intent: Intent) {
        TileServiceCompat.startActivityAndCollapse(this, PendingIntentActivityWrapper(this, 0, intent, 0, false))
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
