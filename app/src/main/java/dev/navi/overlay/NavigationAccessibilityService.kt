package dev.navi.overlay

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.content.*
import android.content.res.Configuration
import android.hardware.display.DisplayManager
import android.view.Display
import android.media.AudioManager
import android.os.Build
import android.os.PowerManager
import android.os.UserManager
import android.view.ContextThemeWrapper
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.Toast
import dev.navi.NaviApp
import dev.navi.accessEnabled
import dev.navi.R
import dev.navi.actions.NavigationDispatcher
import dev.navi.actions.ActionResult
import dev.navi.actions.RecoveryMode
import dev.navi.actions.supportsRecentsRecovery
import dev.navi.actions.unchangedForeground
import dev.navi.actions.recoverRecents
import dev.navi.actions.automaticSwipeReady
import android.os.SystemClock
import dev.navi.preferences.UserSettings
import kotlinx.coroutines.*

class NavigationAccessibilityService : AccessibilityService() {
    private val app get() = application as NaviApp
    private var scope: CoroutineScope? = null
    private var controller: OverlayController? = null
    private var retry: Job? = null
    private var settings: UserSettings? = null
    private var receiverRegistered = false
    private val dispatcher by lazy { NavigationDispatcher(this) }
    private val systemChanges = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == AudioManager.ACTION_MICROPHONE_MUTE_CHANGED) controller?.refreshMicrophone()
            else reconcile()
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        app.recentsLog.record("Service connected")
        if (scope != null) {
            clearOverlay()
            reconcile()
            return
        }
        val active = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        scope = active
        val filter = IntentFilter().apply {
            addAction(AudioManager.ACTION_MICROPHONE_MUTE_CHANGED)
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(Intent.ACTION_USER_UNLOCKED)
        }
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(systemChanges, filter, RECEIVER_NOT_EXPORTED)
        else registerReceiver(systemChanges, filter)
        receiverRegistered = true
        app.disableService = ::disableSelf
        app.backAvailable = dispatcher::backAvailable
        app.serviceConnected.value = true
        active.launch {
            app.retryOverlay.collect {
                if (!app.buttonVisible.value) {
                    clearOverlay()
                    reconcile()
                }
            }
        }
        active.launch {
            app.settings.settings.collect { saved ->
                settings = saved
                reconcile()
                // A manual enable also consumes a previous tile-off request.
                if (saved.offFromTile && app.accessEnabled()) app.settings.markTileOff(false)
            }
        }
    }

    private fun unlocked() = getSystemService(PowerManager::class.java).isInteractive &&
        !getSystemService(KeyguardManager::class.java).isKeyguardLocked &&
        getSystemService(UserManager::class.java).isUserUnlocked

    private fun clearOverlay() {
        retry?.cancel()
        retry = null
        if (controller != null) app.launcher.clearIcons()
        controller?.remove()
        controller = null
        app.buttonVisible.value = false
    }

    private fun reconcile(attempt: Int = 0) {
        val saved = settings
        if (saved == null || !saved.consent || !saved.showButton) {
            clearOverlay()
            return
        }
        if (!unlocked()) {
            clearOverlay()
            // On some phones USER_PRESENT arrives before the keyguard finishes dismissing.
            // Screen-off and visibility changes cancel this check through clearOverlay().
            val power = getSystemService(PowerManager::class.java)
            if (power.isInteractive) retry = scope?.launch {
                var interval = 200L
                while (power.isInteractive && !unlocked()) {
                    delay(interval)
                    interval = (interval * 2).coerceAtMost(2000L)
                }
                retry = null
                reconcile()
            }
            return
        }
        try {
            val ui = controller ?: createController().also { controller = it }
            ui.show(saved)
            retry?.cancel()
            retry = null
        } catch (_: WindowManager.BadTokenException) {
            clearOverlay()
            // A rebind can precede registration of the new display token.
            if (attempt < 4) retry = scope?.launch {
                delay(250L shl attempt)
                retry = null
                reconcile(attempt + 1)
            }
        }
    }

    private fun requestRecents(source: String) = scope?.launch {
        val log = app.recentsLog
        val mode = if (supportsRecentsRecovery) log.recovery.value else RecoveryMode.Off
        fun canSwipe() = mode == RecoveryMode.Swipe && log.recovery.value == mode &&
            unlocked() && controller?.canSwipeRecents() == true
        if (canSwipe() && log.swipeWindow.consume(System::currentTimeMillis, SystemClock::elapsedRealtime,
                ::unchangedForeground) && canSwipe()) {
            val time = System.currentTimeMillis()
            val swipe = swipeRecents(log::record)
            log.result("$source swipe", time, swipe)
            if (swipe == ActionResult.Accepted) return@launch
            // Android rejected the initial stroke, so no gesture started.
        }
        log.swipeWindow.clear()
        var start = System.currentTimeMillis()
        val result = dispatcher.recents(::unlocked) {
            log.record("$source · unavailable, checking again")
            delay(120)
            start = System.currentTimeMillis()
        }
        log.result(source, start, result)
        if (result == ActionResult.Accepted && mode == RecoveryMode.AutoSwipe) {
            val accepted = SystemClock.elapsedRealtime()
            val overlay = controller ?: return@launch
            fun eligible() = controller === overlay && log.recovery.value == mode &&
                app.buttonVisible.value && unlocked() && overlay.canSwipeRecents()
            if (!eligible() || !overlay.watchOutsideTouches(true)) return@launch
            val ready = try {
                automaticSwipeReady(::eligible, { SystemClock.elapsedRealtime() - accepted },
                    { unchangedForeground(start) })
            } finally {
                overlay.watchOutsideTouches(false)
            }
            val now = System.currentTimeMillis()
            if (ready && now - start in 2100L..2400L && eligible()) {
                log.result("$source automatic swipe", now, swipeRecents(log::record))
            }
        } else if (result == ActionResult.Accepted && canSwipe()) {
            val accepted = SystemClock.elapsedRealtime()
            delay(500)
            val candidate = unchangedForeground(start)
            if (canSwipe()) log.swipeWindow.remember(start, accepted, candidate)
        } else if (result == ActionResult.Accepted && mode == RecoveryMode.Retry) {
            val accepted = SystemClock.elapsedRealtime()
            recoverRecents(
                allowed = { log.recovery.value == mode && app.buttonVisible.value && unlocked() },
                elapsed = { SystemClock.elapsedRealtime() - accepted },
                foreground = { unchangedForeground(start) }
            ) {
                val now = System.currentTimeMillis()
                if (now - start in 850L..1150L) {
                    log.result("$source retry", now, dispatcher.retryRecents())
                }
            }
        } else if (result != ActionResult.Accepted && result != ActionResult.Locked) {
            Toast.makeText(this@NavigationAccessibilityService,
                "Couldn’t open Recent apps on this screen.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun createController(): OverlayController {
        val windowContext = if (Build.VERSION.SDK_INT >= 31) {
            val display = getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)
            createWindowContext(display, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, null)
        } else this
        val context = ContextThemeWrapper(windowContext, R.style.NaviTheme)
        return OverlayController(
            context, windowContext.getSystemService(WindowManager::class.java), app.launcher, app.recentsLog,
            { command ->
                if (unlocked() && !dispatcher.run(command)) {
                    val label = command.label
                    Toast.makeText(this, "$label is unavailable on this screen.", Toast.LENGTH_SHORT).show()
                }
            },
            ::requestRecents,
            { position -> scope?.launch { app.settings.move(position) } },
            { scope?.launch { app.settings.show(false) } },
            { visible -> app.buttonVisible.value = visible }
        )
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        clearOverlay()
        reconcile()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit
    override fun onInterrupt() { clearOverlay(); reconcile() }
    override fun onUnbind(intent: Intent?): Boolean { disconnect(); return super.onUnbind(intent) }
    override fun onDestroy() { disconnect(); super.onDestroy() }

    private fun disconnect() {
        if (scope != null) app.recentsLog.record("Service disconnected")
        if (receiverRegistered) unregisterReceiver(systemChanges)
        receiverRegistered = false
        scope?.cancel()
        scope = null
        settings = null
        clearOverlay()
        app.disableService = null
        app.backAvailable = null
        app.serviceConnected.value = false
    }
}
