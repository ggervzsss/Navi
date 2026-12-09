package dev.navi

import android.app.Application
import dev.navi.preferences.SettingsRepository
import kotlinx.coroutines.flow.MutableStateFlow

class NaviApp : Application() {
    val settings by lazy { SettingsRepository(this) }
    val launcher by lazy { dev.navi.actions.AppLauncher(this) }
    val buttonVisible = MutableStateFlow(false)
    val serviceConnected = MutableStateFlow(false)
}
