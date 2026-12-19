package dev.navi.overlay

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.provider.Settings
import android.view.animation.LinearInterpolator
import android.content.Context
import android.graphics.PixelFormat
import android.graphics.Point
import android.os.Build
import android.media.AudioManager
import dev.navi.actions.Microphone
import kotlinx.coroutines.Job
import dev.navi.actions.RecentsLog
import dev.navi.actions.supportsRecentsRecovery
import dev.navi.actions.defaultMenuActions
import dev.navi.actions.NaviAction
import dev.navi.actions.MenuItem
import dev.navi.actions.AppLauncher
import dev.navi.actions.systemActions
import dev.navi.preferences.UserSettings
import dev.navi.actions.AppShortcut
import android.view.*
import android.view.accessibility.AccessibilityManager
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.*
import android.window.OnBackInvokedDispatcher
import dev.navi.R
import dev.navi.withAppTheme
import dev.navi.preferences.Position
import kotlin.math.roundToInt

// Covers the snap, tuck, and pulse animations that follow a release.
private const val BOOST_LINGER_MS = 700L
// The edge spring is at rest well inside this window.
private const val SETTLE_SECONDS = .6f
// Longest wait for Android to hand input focus back to the app under a closing menu.
private const val FOCUS_TIMEOUT_MS = 250L
// Opacity of the button once it has been left alone over another app.
private const val REST_ALPHA = .50f

/** Owns only the button-sized input window and, while open, a focusable menu window. */
internal class OverlayController(
    private val context: Context,
    private val wm: WindowManager,
    private val launcher: AppLauncher,
    private val log: RecentsLog,
    private val navigate: (NaviAction) -> Unit,
    private val requestRecents: (String) -> Job?,
    private val save: (Position) -> Unit,
    private val hide: () -> Unit,
    private val reportVisibility: (Boolean) -> Unit
) {
    private val size = context.resources.getDimensionPixelSize(R.dimen.button_size)
    private val attachmentReach = context.dp(24)
    private var button: NaviButton? = null
    private var fan: FanMenu? = null
    private var showRecents = false
    private var menuLayout = emptyMap<MenuItem, Int>()
    private var menuActions: List<MenuItem> = defaultMenuActions
    private val microphone by lazy { Microphone(context.getSystemService(AudioManager::class.java)) }

    private var panel: ControlsPanel? = null
    private var apps: List<AppShortcut> = emptyList()
    private var position = Position()
    private var downX = 0
    private var downY = 0
    private var dragX = 0f
    private var settle: ValueAnimator? = null
    private var dragBounds: Travel? = null
    // A fan or panel that is animating out. It no longer takes input.
    private var closing: View? = null
    // An action waiting for input focus to return to the app under a closing menu.
    private var awaitingFocus: Runnable? = null
    private var layoutQueued = false
    private val flush = Runnable {
        layoutQueued = false
        button?.takeIf { it.isAttachedToWindow }?.let { wm.updateViewLayout(it, buttonParams) }
    }
    private val buttonParams = params(size, size, false).apply { title = "Navi button" }
    // The fastest mode at the current resolution, or 0 when the display has a single refresh rate.
    @Suppress("DEPRECATION")
    private val peakModeId = wm.defaultDisplay.run {
        val sameSize = supportedModes.filter { it.physicalWidth == mode.physicalWidth && it.physicalHeight == mode.physicalHeight }
        val fastest = sameSize.maxByOrNull { it.refreshRate }
        if (fastest == null || sameSize.all { it.refreshRate >= fastest.refreshRate - 1f }) 0 else fastest.modeId
    }
    private val relax = Runnable { boost(false) }

    /** Requests the display's fastest mode while Navi is being touched or is animating. */
    private fun boost(on: Boolean) {
        val id = if (on) peakModeId else 0
        if (buttonParams.preferredDisplayModeId == id) return
        buttonParams.preferredDisplayModeId = id
        button?.takeIf { it.isAttachedToWindow }?.let { wm.updateViewLayout(it, buttonParams) }
    }

    private fun params(w: Int, h: Int, focusable: Boolean) = WindowManager.LayoutParams(
        w, h, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
            (if (focusable) 0 else WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE),
        PixelFormat.TRANSLUCENT
    ).apply {
        gravity = Gravity.TOP or Gravity.LEFT
        softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING
        // Menus and panels animate, so they ask for the display's fastest mode while they are open.
        if (focusable) preferredDisplayModeId = peakModeId
        if (Build.VERSION.SDK_INT >= 30) fitInsetsTypes = WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()
    }

    @Suppress("DEPRECATION")
    private fun usableSize(): Point {
        if (Build.VERSION.SDK_INT < 30) return Point().also { wm.defaultDisplay.getSize(it) }
        val metrics = wm.currentWindowMetrics
        val bars = metrics.windowInsets.getInsetsIgnoringVisibility(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
        val ime = button?.rootWindowInsets?.getInsets(WindowInsets.Type.ime())?.bottom ?: 0
        return Point(metrics.bounds.width() - bars.left - bars.right,
            metrics.bounds.height() - bars.top - maxOf(bars.bottom, ime))
    }

    private fun travel(): Travel {
        val area = usableSize()
        val top = context.dp(12)
        return Travel(0, top, maxOf(0, area.x - size), maxOf(top, area.y - size - top))
    }

    // The tested gesture starts within the HOT 70's bottom navigation area.
    // Fail closed for immersive apps, keyboards, rotation and different display sizes.
    fun canSwipeRecents(): Boolean {
        if (!supportsRecentsRecovery || Build.VERSION.SDK_INT < 36 || fan != null || panel != null) return false
        val anchor = button ?: return false
        val insets = anchor.rootWindowInsets ?: return false
        val metrics = wm.currentWindowMetrics
        val bounds = metrics.bounds
        // XOS can omit the navigation-bar source entirely in gesture mode, even
        // on Settings. Reject an explicitly hidden bar and full-screen apps.
        val hasBar = metrics.windowInsets.getInsetsIgnoringVisibility(WindowInsets.Type.navigationBars()).bottom > 0
        return anchor.isShown && anchor.display?.displayId == Display.DEFAULT_DISPLAY &&
            bounds.width() == 720 && bounds.height() == 1576 &&
            metrics.windowInsets.isVisible(WindowInsets.Type.statusBars()) &&
            (!hasBar || metrics.windowInsets.isVisible(WindowInsets.Type.navigationBars())) &&
            !insets.isVisible(WindowInsets.Type.ime()) && !metrics.windowInsets.isVisible(WindowInsets.Type.ime()) &&
            !context.getSystemService(AccessibilityManager::class.java).isTouchExplorationEnabled &&
            Settings.Secure.getInt(context.contentResolver, "navigation_mode", -1) == 2
    }

    // Subscribe only for the short automatic check. The touch still goes to its app.
    fun watchOutsideTouches(enabled: Boolean): Boolean {
        val anchor = button?.takeIf { it.isAttachedToWindow } ?: return false
        val flag = WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
        val current = buttonParams.flags
        buttonParams.flags = if (enabled) current or flag else current and flag.inv()
        return try {
            wm.updateViewLayout(anchor, buttonParams)
            true
        } catch (_: IllegalArgumentException) {
            buttonParams.flags = current
            false
        }
    }

    fun refreshMicrophone() {
        val anchor = button ?: return
        val enabled = NaviAction.Microphone in menuActions || NaviAction.Microphone in anchor.gestures.values
        anchor.microphoneMuted = if (enabled) microphone.read() else null
        fan?.updateMicrophone()
    }

    fun show(settings: UserSettings) {
        val saved = settings.position
        val savedApps = settings.apps
        val reduceMotion = settings.reduceMotion
        if (showRecents != settings.showRecents) {
            showRecents = settings.showRecents
            if (fan != null) dismissMenu(false)
        }
        menuLayout = settings.menuLayout
        fan?.positions = menuLayout
        if (settings.menuActions != menuActions) {
            menuActions = settings.menuActions
            fan?.setActions(menuActions)
        }
        button?.gestures = settings.gestures
        refreshMicrophone()
        if (apps != savedApps) {
            apps = savedApps
            panel?.appsChanged()
        }
        button?.reduceMotion = reduceMotion
        if (reduceMotion) settle?.end()
        if (button != null && saved == position) return
        position = saved
        val existing = button
        if (existing != null) {
            existing.dock(saved.tucked, false)
            place()
            return
        }
        val view = NaviButton(context, { gesture ->
            button?.let {
                val action = it.gestures.getValue(gesture)
                if (action != NaviAction.Recents && action != NaviAction.OpenMenu)
                    log.record("${gesture.label} · other assignment")
                selectAction(action, gesture.label)
            }
        }, startMove = {
            cancelRecents()
            button?.removeCallbacks(relax)
            boost(true)
            downX = buttonParams.x
            downY = buttonParams.y
        }, move = { dx, dy ->
            val bounds = dragBounds ?: travel().also {
                dismissMenu(false)
                settle?.cancel()
                dragBounds = it
            }
            dragX = dx
            // Touch samples can arrive several times a frame. The window moves once per frame.
            moveButtonTo((downX + dx.roundToInt()).coerceIn(bounds.minX, bounds.maxX),
                (downY + dy.roundToInt()).coerceIn(bounds.minY, bounds.maxY), bounds, defer = true)
        }, finishMove = { commit ->
            log.swipeWindow.clear()
            log.record(if (commit) "Drag" else "Drag cancelled")
            val bounds = dragBounds
            dragBounds = null
            val velocity = if (commit) button?.releaseVelocityX ?: 0f else 0f
            val next = if (commit && bounds != null) bounds.snapped(buttonParams.x, buttonParams.y,
                dragX, ViewConfiguration.get(context).scaledTouchSlop, velocity) else position
            finishPlacement(next, velocity)
        }, toggleTuck = { log.swipeWindow.clear(); finishPlacement(position.copy(tucked = !position.tucked)) },
            aim = { x, y -> fan?.aim(x, y) }, releaseHeld = { fan?.release(it) },
            cancelHeld = { if (fan != null) dismissMenu(true, animate = true) },
            endTouch = { button?.postDelayed(relax, BOOST_LINGER_MS) }, hideButton = hide, reportVisibility = reportVisibility,
            outsideTouch = { checkingActions?.cancel() },
            restAlpha = REST_ALPHA)
        view.gestures = settings.gestures
        view.reduceMotion = reduceMotion
        view.edgeAttachment = if (saved.right) 1f else -1f
        view.dock(saved.tucked, false)
        place()
        wm.addView(view, buttonParams)
        button = view
        refreshMicrophone()
        view.setOnApplyWindowInsetsListener { v, insets ->
            if (dragBounds == null) v.post { if (button === v) place() }
            insets
        }
    }

    /** [velocityX] is the release speed in pixels per second. The snap continues the throw. */
    private fun finishPlacement(next: Position, velocityX: Float = 0f) {
        val view = button ?: return
        settle?.cancel()
        if (next.tucked) dismissMenu(false)
        if (next != position) {
            position = next
            save(next)
        }
        view.dock(next.tucked, true)
        val bounds = travel()
        val from = buttonParams.x
        val to = bounds.x(next)
        if (from == to || !view.motionAllowed) { place(); return }
        val y = bounds.y(next)
        val spring = EdgeSpring()
        // Android's animator scale shortens the animation, so the same scale applies to the carried speed.
        val scale = Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        settle = ValueAnimator.ofFloat(0f, SETTLE_SECONDS).apply {
            duration = (SETTLE_SECONDS * 1000).toLong()
            interpolator = LinearInterpolator()
            addUpdateListener {
                val x = spring.position(it.animatedValue as Float, from.toFloat(), to.toFloat(), velocityX * scale)
                moveButtonTo(x.roundToInt().coerceIn(bounds.minX, bounds.maxX), y, bounds)
            }
            addListener(object : AnimatorListenerAdapter() {
                private var cancelled = false
                override fun onAnimationCancel(animation: Animator) { cancelled = true }
                override fun onAnimationEnd(animation: Animator) { if (!cancelled) moveButtonTo(to, y, bounds) }
            })
        }
        settle?.start()
    }

    private fun place() {
        // An inset callback can be dispatched by any window move, including a snap animation.
        if (dragBounds != null || settle?.isRunning == true) return
        val bounds = travel()
        moveButtonTo(bounds.x(position), bounds.y(position), bounds)
    }

    /** With [defer] the window is repositioned once on the next frame, however often this is called. */
    private fun moveButtonTo(x: Int, y: Int, bounds: Travel, defer: Boolean = false) {
        button?.edgeAttachment = bounds.attachment(x, attachmentReach)
        if (buttonParams.x == x && buttonParams.y == y) return
        buttonParams.x = x
        buttonParams.y = y
        val view = button?.takeIf { it.isAttachedToWindow } ?: return
        if (defer) {
            if (!layoutQueued) {
                layoutQueued = true
                view.postOnAnimation(flush)
            }
            return
        }
        if (layoutQueued) {
            view.removeCallbacks(flush)
            layoutQueued = false
        }
        wm.updateViewLayout(view, buttonParams)
    }

    private fun openMenu() {
        val anchor = button ?: return
        if (fan != null) return
        dismissMenu(false, animate = true)
        // Keep a folded fan only through its exit animation, never for the entire idle session.
        if (closing is FanMenu) finishClosing()
        refreshMicrophone()
        val menu = newFan(anchor)
        menu.enter(anchor.motionAllowed)
        wm.addView(menu, params(-1, -1, true).apply { title = "Navi controls" })
        fan = menu
        log.record("Menu opened")
        anchor.engaged = true
        // The fan is not attached until the next frame, so the button gives the haptic.
        anchor.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        bindBack(menu)
    }

    private fun newFan(anchor: NaviButton) = FanMenu(context.withAppTheme(), anchor, position.right, menuActions, menuLayout,
        launcher, showRecents, ::launchRecent, { action, slide ->
            selectAction(action, if (slide) "Menu slide" else "Menu tap")
        }) {
        dismissMenu(true, animate = true)
    }

    private fun launchRecent(app: AppShortcut) {
        dismissMenu(false)
        if (launcher.launch(app) != null) {
            Toast.makeText(context, "Couldn’t open ${app.label}.", Toast.LENGTH_SHORT).show()
        }
    }

    private var pendingRecents: Runnable? = null
    private var checkingActions: Job? = null

    private fun cancelRecents() {
        if (checkingActions?.isActive == true) {
            checkingActions?.cancel()
            log.record("Recents check cancelled · new input or overlay removed")
        }
        checkingActions = null
        pendingRecents?.let {
            button?.removeCallbacks(it)
            log.record("Recents cancelled · controls changed")
        }
        pendingRecents = null
    }

    private fun selectAction(action: MenuItem, source: String) {
        cancelRecents()
        if (action == NaviAction.Recents) {
            if (fan == null) {
                dismissMenu(false)
                checkingActions = requestRecents(source)
                return
            }
            // On the HOT 70, focus returns before the closing surface has settled.
            val anchor = button ?: return
            log.record("$source · waiting for focus")
            val request = Runnable {
                pendingRecents = null
                if (button === anchor && fan == null && panel == null) checkingActions = requestRecents(source)
            }
            pendingRecents = request
            dismissMenu(false) {
                if (pendingRecents === request) {
                    if (supportsRecentsRecovery) anchor.postDelayed(request, 100)
                    else anchor.postOnAnimation(request)
                }
            }
            return
        }
        if (action != NaviAction.OpenMenu) log.swipeWindow.clear()
        if (action is AppShortcut) {
            dismissMenu(false)
            launcher.launch(action, "Customize menu")?.let { Toast.makeText(context, it, Toast.LENGTH_LONG).show() }
            return
        }
        if (action !is NaviAction) return
        if (action == NaviAction.Back && fan != null) {
            // Back goes to whichever window has input focus, so it waits until the menu has given focus up.
            val anchor = button
            dismissMenu(false, animate = true) { if (button === anchor && fan == null && panel == null) navigate(action) }
            return
        }
        // A fan folds away under an arriving panel. System actions need the screen clear at once.
        dismissMenu(false, animate = action !in systemActions)
        when (action) {
            NaviAction.OpenMenu -> openMenu()
            NaviAction.Volume -> openPanel(ControlPage.Media)
            NaviAction.Brightness -> openPanel(ControlPage.Brightness)
            NaviAction.Apps -> openPanel(ControlPage.Apps)
            NaviAction.Microphone -> {
                val message = microphone.toggle(button?.microphoneMuted)
                refreshMicrophone()
                Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
            }
            NaviAction.Screenshot -> captureScreen()
            else -> navigate(action)
        }
    }

    private fun captureScreen() {
        val anchor = button ?: return
        // Let SurfaceFlinger present the unobstructed app before asking Android to capture it.
        anchor.visibility = View.INVISIBLE
        anchor.postOnAnimation {
            anchor.postOnAnimation {
                if (button === anchor) {
                    // Queue restoration first so even an unavailable action restores the button.
                    anchor.postDelayed({ anchor.visibility = View.VISIBLE }, 800)
                    navigate(NaviAction.Screenshot)
                }
            }
        }
    }

    private fun openPanel(page: ControlPage) {
        val controls = ControlsPanel(context.withAppTheme(), launcher, { apps }, page, { dismissMenu(true, animate = true) }, ::openMenu) {
            panel?.let { wm.updateViewLayout(it, panelParams(it)) }
        }
        wm.addView(controls, panelParams(controls))
        panel = controls
        button?.engaged = true
        if (button?.motionAllowed == true) {
            // The sheet's shadow margin is taller than this travel, so nothing clips as it rises.
            controls.alpha = 0f
            controls.translationY = context.dp(12).toFloat()
            controls.animate().alpha(1f).translationY(0f).setDuration(Motion.STANDARD).setInterpolator(Motion.enter).start()
        }
        bindBack(controls)
    }

    private fun bindBack(view: View) {
        if (Build.VERSION.SDK_INT >= 33) view.findOnBackInvokedDispatcher()?.registerOnBackInvokedCallback(
            OnBackInvokedDispatcher.PRIORITY_DEFAULT) { dismissMenu(true, animate = true) }
    }

    private fun panelParams(sheet: ControlsPanel): WindowManager.LayoutParams {
        val area = usableSize()
        val margin = context.dp(8)
        // The window includes the room the sheet leaves for its shadow.
        val width = minOf(context.dp(300) + 2 * sheet.inset, (area.x - 2 * margin).coerceAtLeast(1))
        sheet.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec((area.y - 2 * margin).coerceAtLeast(1), View.MeasureSpec.AT_MOST))
        return params(width, sheet.measuredHeight, true).apply {
            title = "Navi controls"
            x = (area.x - width) / 2
            y = maxOf(margin, area.y - height - context.dp(24) + sheet.inset)
        }
    }

    private fun finishClosing() {
        awaitingFocus?.let { button?.removeCallbacks(it) }
        awaitingFocus = null
        val view = closing ?: return
        closing = null
        (view as? FanMenu)?.focusLost = null
        view.animate().cancel()
        if (view.isAttachedToWindow) wm.removeViewImmediate(view)
    }

    /**
     * With [animate] the fan folds into the button or the panel sinks away, and stops taking input at once.
     * [whenInputReturns] runs once Android has moved input focus from a closing fan to the app underneath.
     */
    private fun dismissMenu(restoreFocus: Boolean, animate: Boolean = false, whenInputReturns: (() -> Unit)? = null) {
        val open: View? = fan ?: panel
        if (open != null && whenInputReturns == null) log.swipeWindow.clear()
        if (fan != null && restoreFocus) log.record("Menu dismissed")
        if (fan != null && panel != null) panel?.let { wm.removeViewImmediate(it) }
        fan = null
        panel = null
        button?.engaged = false
        if (open != null || !animate) finishClosing()
        if (open != null) {
            val moving = animate && button?.motionAllowed == true
            val waiting = whenInputReturns.takeIf { open is FanMenu }
            if ((moving || waiting != null) && open.isAttachedToWindow) {
                closing = open
                val attributes = open.layoutParams as WindowManager.LayoutParams
                attributes.flags = attributes.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                wm.updateViewLayout(open, attributes)
                // The window stays until it has both folded away and, when asked, given up input focus.
                var folded = !moving
                var returned = waiting == null
                fun settle() { if (folded && returned && closing === open) finishClosing() }
                if (waiting != null && open is FanMenu) {
                    val arrive = object : Runnable {
                        override fun run() {
                            if (returned) return
                            returned = true
                            open.focusLost = null
                            button?.removeCallbacks(this)
                            awaitingFocus = null
                            waiting()
                            // This can run inside the window's own focus callback, so removal waits a turn.
                            button?.post { settle() } ?: settle()
                        }
                    }
                    open.focusLost = { arrive.run() }
                    awaitingFocus = arrive
                    button?.postDelayed(arrive, FOCUS_TIMEOUT_MS)
                }
                val done = { folded = true; settle() }
                when {
                    !moving -> open.alpha = 0f
                    open is FanMenu -> open.exit(done)
                    else -> open.animate().alpha(0f).translationY(context.dp(8).toFloat())
                        .setDuration(Motion.EXIT).setInterpolator(Motion.exit).withEndAction(done).start()
                }
            } else {
                wm.removeViewImmediate(open)
                whenInputReturns?.invoke()
            }
        }
        // Nothing was open, so nothing holds input focus.
        else whenInputReturns?.invoke()
        if (restoreFocus) button?.apply {
            requestFocus()
            if (context.getSystemService(AccessibilityManager::class.java).isTouchExplorationEnabled)
                performAccessibilityAction(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null)
        }
    }

    fun remove() {
        log.swipeWindow.clear()
        cancelRecents()
        dismissMenu(false)
        finishClosing()
        settle?.cancel()
        dragBounds = null
        val old = button
        old?.removeCallbacks(relax)
        old?.removeCallbacks(flush)
        layoutQueued = false
        buttonParams.preferredDisplayModeId = 0
        button = null
        old?.let { it.cancelInput(); wm.removeViewImmediate(it) }
    }
}
