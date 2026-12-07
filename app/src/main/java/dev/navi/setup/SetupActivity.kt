package dev.navi.setup

import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.activity.viewModels
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import dev.navi.NaviApp
import kotlinx.coroutines.launch

class SetupActivity : ComponentActivity() {
    private val model by viewModels<SetupViewModel> {
        viewModelFactory { initializer { SetupViewModel(application as NaviApp) } }
    }

    companion object { const val EDIT_FAVORITES = "dev.navi.EDIT_FAVORITES" }
    private var pickerRequest by mutableIntStateOf(0)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.action == EDIT_FAVORITES) pickerRequest++
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(statusBarStyle = androidx.activity.SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = androidx.activity.SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
        setContent {
            val state = model.state.collectAsStateWithLifecycle().value
            var picker by rememberSaveable { mutableStateOf(intent.action == EDIT_FAVORITES) }
            LaunchedEffect(pickerRequest) { if (pickerRequest > 0) picker = true }
            LifecycleResumeEffect(picker) {
                if (picker) model.refreshApps()
                onPauseOrDispose { }
            }
            BackHandler(picker) { picker = false }
            // The intro belongs to a fresh launch of setup. It is skipped when the menu opens the favorites editor.
            var intro by rememberSaveable { mutableStateOf(savedInstanceState == null && intent.action != EDIT_FAVORITES) }
            var logo by remember { mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }
            NaviTheme {
                if (picker) FavoritePicker(state.settings?.favorites.orEmpty(), model.launchable.collectAsStateWithLifecycle().value,
                    onDone = { picker = false }, toggle = model::toggle, reorder = model::reorder)
                else SetupScreen(state, model::show, model::reduceMotion, model::assign, model::setMenuActions, model::setMenuLayout, onAgree = {
                    lifecycleScope.launch {
                        model.consent()
                        if (!state.enabled) openSettings()
                    }
                }, onSettings = ::openSettings, onFavorites = { picker = true }, onClose = ::finishAndRemoveTask, onLogoPlaced = { logo = it },
                    // The intro lens lands here and becomes the logo.
                    showLogo = !intro || state.settings?.reduceMotion == true)
                if (intro) SplashIntro(state.settings?.reduceMotion, logo) { intro = false }
            }
        }
    }

    private fun openSettings() {
        try { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        catch (_: ActivityNotFoundException) {
            Toast.makeText(this, "Open Accessibility in Android Settings and choose Navi.", Toast.LENGTH_LONG).show()
        }
    }
    override fun onResume() { super.onResume(); model.refresh() }
}
