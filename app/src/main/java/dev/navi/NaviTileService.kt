package dev.navi

import android.content.Intent
import android.graphics.drawable.Icon
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.core.service.quicksettings.PendingIntentActivityWrapper
import androidx.core.service.quicksettings.TileServiceCompat
import dev.navi.setup.SetupActivity
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

/** Let System UI bind each time the shade opens, including after an unexpected process exit. */
class NaviTileService : TileService() {
    private val app get() = application as NaviApp
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var listening: Job? = null
    private var click: Job? = null

    override fun onStartListening() {
        super.onStartListening()
        listening?.cancel()
        listening = scope.launch {
            combine(app.settings.settings, app.serviceConnected, app.buttonVisible) { settings, connected, visible ->
                buttonState(settings, app.accessEnabled(), connected, visible && app.usableButton())
            }.distinctUntilChanged().collect { mode ->
                qsTile?.apply {
                    label = getString(R.string.app_name)
                    state = if (mode == ButtonState.On) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
                    // XOS can show the icon alone, with no label or subtitle.
                    val recovery = mode == ButtonState.Disconnected || mode == ButtonState.Missing
                    icon = Icon.createWithResource(this@NaviTileService,
                        if (recovery) R.drawable.navi_tile_recovery else R.drawable.navi_tile)
                    subtitle = mode.status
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
        if (click?.isActive == true) return
        click = scope.launch {
            val saved = app.settings.settings.first()
            when (buttonState(saved, app.accessEnabled(), app.serviceConnected.value, app.buttonVisible.value)) {
                ButtonState.On -> if (app.usableButton()) app.settings.show(false) else recover()
                ButtonState.Paused -> {
                    app.settings.show(true)
                    recover()
                }
                ButtonState.Missing, ButtonState.Disconnected -> recover()
                ButtonState.Disabled, ButtonState.Checking -> openSetup()
            }
        }
    }

    private suspend fun recover() {
        app.retryOverlay.tryEmit(Unit)
        withTimeoutOrNull(700) { app.buttonVisible.first { it } }
        if (app.usableButton()) return
        if (!app.canRecover() || !app.accessEnabled()) return openSetup()
        // Keep the process in the foreground through both writes, even when System UI unbinds the tile.
        launchFromTile(Intent(this, RecoveryActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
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
