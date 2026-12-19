package dev.navi

import android.app.Application
import dev.navi.preferences.SettingsRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.MutableSharedFlow

class NaviApp : Application() {
    val settings by lazy { SettingsRepository(this) }
    internal val recentsLog by lazy { dev.navi.actions.RecentsLog(this) }
    private val lazyLauncher = lazy { dev.navi.actions.AppLauncher(this) }
    val launcher by lazyLauncher
    internal val retryOverlay = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= TRIM_MEMORY_UI_HIDDEN && lazyLauncher.isInitialized()) launcher.clearIcons()
    }

    // A stale binding on XOS can still display a window but expose no navigation actions.
    internal var disableService: (() -> Unit)? = null
    internal var restoringService = false
    internal var backAvailable: (() -> Boolean)? = null
    internal fun usableButton() = buttonVisible.value && backAvailable?.invoke() == true

    val buttonVisible = MutableStateFlow(false)
    val serviceConnected = MutableStateFlow(false)
}
