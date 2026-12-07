package dev.navi.setup

import android.provider.Settings
import android.content.ComponentName
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.navi.NaviApp
import dev.navi.actions.Gesture
import dev.navi.actions.NaviAction
import dev.navi.overlay.NavigationAccessibilityService
import dev.navi.preferences.UserSettings
import dev.navi.preferences.Favorite
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

data class SetupState(val settings: UserSettings? = null, val enabled: Boolean = false, val connected: Boolean = false,
    val buttonVisible: Boolean = false) {
    val status get() = when {
        settings == null -> "Checking status"
        !enabled || !settings.consent -> "Not enabled"
        !settings.showButton -> "Paused"
        !connected -> "Enabled but connecting"
        !buttonVisible -> "Button unavailable"
        else -> "On"
    }
}

class SetupViewModel(private val app: NaviApp) : ViewModel() {
    private val enabled = MutableStateFlow(false)
    val state = combine(app.settings.settings, enabled, app.serviceConnected, app.buttonVisible) { settings, enabled, connected, visible ->
        SetupState(settings, enabled, connected, visible)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), SetupState())

    private val listed = MutableStateFlow<List<Favorite>?>(null)
    val launchable = listed.asStateFlow()

    fun refreshApps() {
        viewModelScope.launch(Dispatchers.IO) { listed.value = app.shortcuts.list() }
    }

    fun toggle(favorite: Favorite, add: Boolean) {
        viewModelScope.launch {
            app.settings.editFavorites { list -> if (add) list + favorite else list.filterNot { it.id == favorite.id } }
        }
    }

    fun reorder(id: String, delta: Int) {
        viewModelScope.launch {
            app.settings.editFavorites { list ->
                val index = list.indexOfFirst { it.id == id }
                val target = index + delta
                if (index < 0 || target !in list.indices) list else list.toMutableList().apply { add(target, removeAt(index)) }
            }
        }
    }

    fun refresh() {
        val service = ComponentName(app, NavigationAccessibilityService::class.java)
        enabled.value = Settings.Secure.getString(app.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
            .orEmpty().split(':').any { ComponentName.unflattenFromString(it) == service }
    }
    suspend fun consent() = app.settings.acceptDisclosure()
    fun setMenuLayout(layout: Map<NaviAction, Int>) {
        viewModelScope.launch { app.settings.setMenuLayout(layout) }
    }
    fun setMenuActions(actions: List<NaviAction>) {
        viewModelScope.launch { app.settings.setMenuActions(actions) }
    }
    fun assign(gesture: Gesture, action: NaviAction) { viewModelScope.launch { app.settings.assign(gesture, action) } }
    fun reduceMotion(value: Boolean) { viewModelScope.launch { app.settings.reduceMotion(value) } }
    fun show(value: Boolean) { viewModelScope.launch { app.settings.show(value) } }
}
