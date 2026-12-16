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
                buttonState(settings, app.accessEnabled(), connected, visible)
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
                ButtonState.On -> app.settings.show(false)
                ButtonState.Paused -> {
                    app.settings.show(true)
                    if (!app.serviceConnected.value) openSetup()
                }
                ButtonState.Missing, ButtonState.Disconnected -> {
                    // Waking the process can give Android time to bind. Never flip a missing button off.
                    app.retryOverlay.tryEmit(Unit)
                    if (withTimeoutOrNull(1000) { app.buttonVisible.first { it } } == null) openSetup()
                }
                ButtonState.Disabled, ButtonState.Checking -> openSetup()
            }
        }
    }

    private fun openSetup() {
        val intent = Intent(this, SetupActivity::class.java).setAction(SetupActivity.FROM_TILE)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        TileServiceCompat.startActivityAndCollapse(this, PendingIntentActivityWrapper(this, 0, intent, 0, false))
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
