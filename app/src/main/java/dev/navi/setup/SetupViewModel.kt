package dev.navi.setup

import dev.navi.buttonState
import dev.navi.canRecover
import dev.navi.accessEnabled
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.navi.NaviApp
import dev.navi.actions.Gesture
import dev.navi.actions.NaviAction
import dev.navi.preferences.UserSettings
import dev.navi.preferences.AppShortcut
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

data class SetupState(val settings: UserSettings? = null, val enabled: Boolean = false, val connected: Boolean = false,
    val buttonVisible: Boolean = false, val lastExit: String? = null, val recoveryGranted: Boolean = false) {
    internal val mode get() = buttonState(settings, enabled, connected, buttonVisible)
    val status get() = mode.status
}

class SetupViewModel(private val app: NaviApp) : ViewModel() {
    private val access = MutableStateFlow(false to false)
    private val exit = MutableStateFlow<String?>(null)
    val state = combine(app.settings.settings, access, app.serviceConnected, app.buttonVisible, exit) { settings, access, connected, visible, diagnostic ->
        SetupState(settings, access.first, connected, visible && app.usableButton(), diagnostic, access.second)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), SetupState())

    private val listed = MutableStateFlow<List<AppShortcut>?>(null)
    val launchable = listed.asStateFlow()
    val launcher get() = app.launcher

    private var listing: Job? = null
    fun refreshApps() {
        listing?.cancel()
        listing = viewModelScope.launch { listed.value = withContext(Dispatchers.IO) { launcher.list() } }
    }

    fun releaseApps() {
        listing?.cancel()
        listed.value = null
        launcher.clearIcons()
    }

    fun toggle(shortcut: AppShortcut, add: Boolean) {
        viewModelScope.launch {
            app.settings.editApps { list -> if (add) list + shortcut else list.filterNot { it.id == shortcut.id } }
        }
    }

    fun reorder(id: String, delta: Int) {
        viewModelScope.launch {
            app.settings.editApps { list ->
                val index = list.indexOfFirst { it.id == id }
                val target = index + delta
                if (index < 0 || target !in list.indices) list else list.toMutableList().apply { add(target, removeAt(index)) }
            }
        }
    }

    fun refresh() {
        access.value = app.accessEnabled() to app.canRecover()
        if (access.value.first && !app.serviceConnected.value) {
            viewModelScope.launch { exit.value = withContext(Dispatchers.IO) { lastExit(app) } }
        }
    }
    fun retry() { app.retryOverlay.tryEmit(Unit) }
    suspend fun consent() = app.settings.acceptDisclosure()
    fun setMenu(actions: List<NaviAction>, layout: Map<NaviAction, Int>) {
        viewModelScope.launch { app.settings.setMenu(actions, layout) }
    }
    fun assign(gesture: Gesture, action: NaviAction) { viewModelScope.launch { app.settings.assign(gesture, action) } }
    fun reduceMotion(value: Boolean) { viewModelScope.launch { app.settings.reduceMotion(value) } }
    fun show(value: Boolean) { viewModelScope.launch { app.settings.show(value) } }
}
