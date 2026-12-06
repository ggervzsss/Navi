package dev.navi.overlay

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.content.*
import android.content.res.Configuration
import android.os.Build
import android.os.PowerManager
import android.os.UserManager
import android.view.ContextThemeWrapper
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.Toast
import dev.navi.NaviApp
import dev.navi.R
import dev.navi.actions.NavigationDispatcher
import dev.navi.preferences.UserSettings
import kotlinx.coroutines.*

class NavigationAccessibilityService : AccessibilityService() {
    private val app get() = application as NaviApp
    private var scope: CoroutineScope? = null
    private var controller: OverlayController? = null
    private var settings: UserSettings? = null
    private var receiverRegistered = false
    private val dispatcher by lazy { NavigationDispatcher(this) }
    private val screen = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_SCREEN_OFF) controller?.remove() else reconcile()
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        if (scope != null) return
        val active = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        scope = active
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(Intent.ACTION_USER_UNLOCKED)
        }
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(screen, filter, RECEIVER_NOT_EXPORTED)
        else registerReceiver(screen, filter)
        receiverRegistered = true
        app.serviceConnected.value = true
        active.launch { app.settings.settings.collect { settings = it; reconcile() } }
    }

    private fun unlocked() = getSystemService(PowerManager::class.java).isInteractive &&
        !getSystemService(KeyguardManager::class.java).isKeyguardLocked &&
        getSystemService(UserManager::class.java).isUserUnlocked

    private fun reconcile() {
        val saved = settings
        if (saved == null || !saved.consent || !saved.showButton || !unlocked()) {
            controller?.remove()
            return
        }
        val ui = controller ?: OverlayController(
            ContextThemeWrapper(this, R.style.NaviTheme), getSystemService(WindowManager::class.java), app.shortcuts,
            { command ->
                if (unlocked() && !dispatcher.run(command)) {
                    val label = if (command == Command.Back) "Back" else "Recent apps"
                    Toast.makeText(this, "$label is unavailable on this screen.", Toast.LENGTH_SHORT).show()
                }
            },
            { position -> scope?.launch { app.settings.move(position) } },
            { scope?.launch { app.settings.show(false) } },
            {
                if (unlocked() && !performGlobalAction(GLOBAL_ACTION_TAKE_SCREENSHOT))
                    Toast.makeText(this, "Screenshot is unavailable on this screen.", Toast.LENGTH_SHORT).show()
            }
        ).also { controller = it }
        try { ui.show(saved.position, saved.favorites, saved.reduceMotion) } catch (_: WindowManager.BadTokenException) { controller = null }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        controller?.remove()
        controller = null
        reconcile()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit
    override fun onInterrupt() { controller?.remove(); reconcile() }
    override fun onUnbind(intent: Intent?): Boolean { disconnect(); return super.onUnbind(intent) }
    override fun onDestroy() { disconnect(); super.onDestroy() }

    private fun disconnect() {
        if (receiverRegistered) unregisterReceiver(screen)
        receiverRegistered = false
        scope?.cancel()
        scope = null
        settings = null
        controller?.remove()
        controller = null
        app.serviceConnected.value = false
    }
}
