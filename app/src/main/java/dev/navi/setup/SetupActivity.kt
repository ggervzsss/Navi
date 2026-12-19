package dev.navi.setup

import android.app.StatusBarManager
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.graphics.drawable.Icon
import android.os.Build
import android.content.Intent
import android.os.Bundle
import android.content.Context
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import dev.navi.actions.hasUsageAccess
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.activity.viewModels
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import dev.navi.NaviApp
import dev.navi.chooseTheme
import dev.navi.withAppTheme
import dev.navi.NaviTileService
import dev.navi.R
import kotlinx.coroutines.launch

class SetupActivity : ComponentActivity() {
    private val model by viewModels<SetupViewModel> {
        viewModelFactory { initializer { SetupViewModel(application as NaviApp) } }
    }

    companion object {
        const val CHOOSE_APPS = "dev.navi.CHOOSE_APPS"
        const val FROM_TILE = "dev.navi.FROM_TILE"
    }
    private var tileRequest by mutableIntStateOf(0)
    private var pickerRequest by mutableIntStateOf(0)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.action == CHOOSE_APPS) pickerRequest++
        if (intent.action == FROM_TILE) tileRequest++
    }

    override fun attachBaseContext(newBase: Context) = super.attachBaseContext(newBase.withAppTheme())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val state = model.state.collectAsStateWithLifecycle().value
            var picker by rememberSaveable { mutableStateOf(intent.action == CHOOSE_APPS) }
            LaunchedEffect(pickerRequest) { if (pickerRequest > 0) picker = true }
            BackHandler(picker) { picker = false }
            // The intro belongs to a fresh launch of setup. It is skipped when the menu opens Choose apps.
            var intro by rememberSaveable { mutableStateOf(savedInstanceState == null && intent.action != CHOOSE_APPS && intent.action != FROM_TILE) }
            var logo by remember { mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }
            LaunchedEffect(tileRequest) {
                if (tileRequest > 0) { picker = false; intro = false }
            }
            NaviTheme {
                if (picker) AppPicker(state.settings?.apps.orEmpty(), model.launcher, onDone = { picker = false }, toggle = model::toggle, reorder = model::reorder)
                else key(tileRequest) {
                    SetupScreen(state, (application as NaviApp).recentsLog, model::show, model::reduceMotion, model::assign, model::setMenu, model.launcher, onAgree = {
                        lifecycleScope.launch {
                            model.consent()
                            if (!state.enabled) openSettings()
                        }
                    }, onSettings = ::openSettings, onAddTile = ::addTile, onRetry = model::retry,
                        onChooseApps = { picker = true }, onClose = ::finishAndRemoveTask, onTheme = ::chooseTheme,
                        usageAllowed = usageAllowed, onUsageAccess = ::requestUsageAccess,
                        onRecents = model::showRecents, onLogoPlaced = { logo = it },
                        // The intro lens lands here and becomes the logo.
                        showLogo = !intro || state.settings?.reduceMotion == true)
                }
                if (intro) SplashIntro(state.settings?.reduceMotion, logo) { intro = false }
            }
        }
    }

    private var usageAllowed by mutableStateOf(false)
    private val usageRequest = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        usageAllowed = hasUsageAccess()
        if (usageAllowed) model.showRecents(true)
        else Toast.makeText(this, "Recent apps are off. Usage access is required.", Toast.LENGTH_SHORT).show()
    }

    private fun requestUsageAccess() {
        try {
            usageRequest.launch(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, "Open Usage access in Android Settings and choose ${getString(R.string.app_name)}.",
                Toast.LENGTH_LONG).show()
        }
    }

    private fun addTile() {
        val name = getString(R.string.app_name)
        val manual = "Open Quick Settings, tap Edit and add $name."
        fun message(text: String) = Toast.makeText(this, text, Toast.LENGTH_LONG).show()
        if (Build.VERSION.SDK_INT < 33) return message(manual)
        getSystemService(StatusBarManager::class.java).requestAddTileService(
            ComponentName(this, NaviTileService::class.java), name,
            Icon.createWithResource(this, R.drawable.navi_tile), mainExecutor
        ) { result ->
            when (result) {
                StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED -> message("$name added to Quick Settings.")
                StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED -> message("$name is already in Quick Settings.")
                else -> message(manual)
            }
        }
    }

    private fun openSettings() {
        try { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        catch (_: ActivityNotFoundException) {
            Toast.makeText(this, "Open Accessibility in Android Settings and choose Navi.", Toast.LENGTH_LONG).show()
        }
    }
    override fun onResume() {
        super.onResume()
        usageAllowed = hasUsageAccess()
        model.refresh()
    }
}
