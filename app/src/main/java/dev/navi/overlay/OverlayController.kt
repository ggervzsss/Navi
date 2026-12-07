package dev.navi.overlay

import android.animation.ValueAnimator
import android.view.animation.DecelerateInterpolator
import android.content.Context
import android.graphics.PixelFormat
import android.graphics.Point
import android.os.Build
import android.os.Looper
import dev.navi.actions.allMenuActions
import dev.navi.actions.NaviAction
import dev.navi.actions.AppShortcuts
import dev.navi.preferences.UserSettings
import dev.navi.preferences.Favorite
import android.view.*
import android.view.accessibility.AccessibilityManager
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.*
import android.window.OnBackInvokedDispatcher
import dev.navi.R
import dev.navi.preferences.Position
import kotlin.math.roundToInt

// Covers the snap, tuck, and pulse animations that follow a release.
private const val BOOST_LINGER_MS = 600L

/** Owns only the button-sized input window and, while open, a focusable menu window. */
internal class OverlayController(
    private val context: Context,
    private val wm: WindowManager,
    private val shortcuts: AppShortcuts,
    private val navigate: (NaviAction) -> Unit,
    private val save: (Position) -> Unit,
    private val hide: () -> Unit,
    private val reportVisibility: (Boolean) -> Unit
) {
    private val size = context.resources.getDimensionPixelSize(R.dimen.button_size)
    private val attachmentReach = context.dp(24)
    private var button: NaviButton? = null
    private var fan: FanMenu? = null
    private var menuLayout = emptyMap<NaviAction, Int>()
    private var menuActions = allMenuActions
    private var fanCache: FanMenu? = null
    private var panel: ControlsPanel? = null
    private var favorites: List<Favorite> = emptyList()
    private var position = Position()
    private var downX = 0
    private var downY = 0
    private var dragX = 0f
    private var settle: ValueAnimator? = null
    private var dragBounds: Travel? = null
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

    fun show(settings: UserSettings) {
        val saved = settings.position
        val savedFavorites = settings.favorites
        val reduceMotion = settings.reduceMotion
        menuLayout = settings.menuLayout
        fanCache?.positions = menuLayout
        if (settings.menuActions != menuActions) {
            menuActions = settings.menuActions
            fanCache?.setActions(menuActions)
        }
        button?.gestures = settings.gestures
        if (favorites != savedFavorites) {
            favorites = savedFavorites
            panel?.favoritesChanged()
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
            button?.let { selectAction(it.gestures.getValue(gesture)) }
        }, startMove = {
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
            moveButtonTo((downX + dx.roundToInt()).coerceIn(bounds.minX, bounds.maxX),
                (downY + dy.roundToInt()).coerceIn(bounds.minY, bounds.maxY), bounds)
        }, finishMove = { commit ->
            val bounds = dragBounds
            dragBounds = null
            val next = if (commit && bounds != null) bounds.snapped(buttonParams.x, buttonParams.y,
                dragX, ViewConfiguration.get(context).scaledTouchSlop) else position
            finishPlacement(next)
        }, toggleTuck = { finishPlacement(position.copy(tucked = !position.tucked)) },
            aim = { x, y -> fan?.aim(x, y) }, releaseHeld = { fan?.release(it) },
            cancelHeld = { if (fan != null) dismissMenu(true) },
            endTouch = { button?.postDelayed(relax, BOOST_LINGER_MS) }, hideButton = hide, reportVisibility = reportVisibility)
        view.gestures = settings.gestures
        view.reduceMotion = reduceMotion
        view.edgeAttachment = if (saved.right) 1f else -1f
        view.dock(saved.tucked, false)
        place()
        wm.addView(view, buttonParams)
        button = view
        // Build the menu before the first hold needs it.
        Looper.myQueue().addIdleHandler { if (button === view && fanCache == null) fanCache = newFan(view); false }
        view.setOnApplyWindowInsetsListener { v, insets ->
            if (dragBounds == null) v.post { if (button === v) place() }
            insets
        }
    }

    private fun finishPlacement(next: Position) {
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
        settle = ValueAnimator.ofInt(from, to).apply {
            duration = 180
            interpolator = DecelerateInterpolator()
            addUpdateListener { moveButtonTo(it.animatedValue as Int, bounds.y(next), bounds) }
        }
        settle?.start()
    }

    private fun place() {
        // An inset callback can be dispatched by any window move, including a snap animation.
        if (dragBounds != null || settle?.isRunning == true) return
        val bounds = travel()
        moveButtonTo(bounds.x(position), bounds.y(position), bounds)
    }

    private fun moveButtonTo(x: Int, y: Int, bounds: Travel) {
        button?.edgeAttachment = bounds.attachment(x, attachmentReach)
        if (buttonParams.x == x && buttonParams.y == y) return
        buttonParams.x = x
        buttonParams.y = y
        button?.takeIf { it.isAttachedToWindow }?.let { wm.updateViewLayout(it, buttonParams) }
    }

    private fun openMenu() {
        val anchor = button ?: return
        if (fan != null) return
        dismissMenu(false)
        val menu = fanCache ?: newFan(anchor).also { fanCache = it }
        menu.reset(position.right)
        wm.addView(menu, params(-1, -1, true).apply { title = "Navi controls" })
        fan = menu
        menu.animate().cancel()
        menu.alpha = 1f
        if (anchor.motionAllowed) {
            menu.alpha = .5f
            menu.animate().alpha(1f).setDuration(100).start()
        }
        menu.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        bindBack(menu)
    }

    private fun newFan(anchor: NaviButton) = FanMenu(context, anchor, position.right, menuActions, menuLayout, ::selectAction) { dismissMenu(true) }

    private fun selectAction(action: NaviAction) {
        val closingFan = fan != null
        dismissMenu(false)
        when (action) {
            NaviAction.OpenMenu -> openMenu()
            NaviAction.Volume -> openPanel(ControlPage.Media)
            NaviAction.Brightness -> openPanel(ControlPage.Brightness)
            NaviAction.Favorites -> openPanel(ControlPage.Favorites)
            NaviAction.Screenshot -> captureScreen()
            NaviAction.Back -> {
                val anchor = button
                if (closingFan && anchor != null) {
                    // Give Android a frame to return input focus to the app underneath the fan.
                    anchor.postOnAnimation {
                        anchor.postOnAnimation {
                            if (button === anchor && fan == null && panel == null) navigate(action)
                        }
                    }
                } else navigate(action)
            }
            NaviAction.Recents, NaviAction.Lock, NaviAction.Power -> navigate(action)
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
        val controls = ControlsPanel(context, shortcuts, { favorites }, page, { dismissMenu(true) }, ::openMenu) {
            panel?.let { wm.updateViewLayout(it, panelParams(it)) }
        }
        wm.addView(controls, panelParams(controls))
        panel = controls
        if (button?.motionAllowed == true) {
            controls.translationY = context.dp(8).toFloat()
            controls.animate().translationY(0f).setDuration(130).start()
        }
        bindBack(controls)
    }

    private fun bindBack(view: View) {
        if (Build.VERSION.SDK_INT >= 33) view.findOnBackInvokedDispatcher()?.registerOnBackInvokedCallback(
            OnBackInvokedDispatcher.PRIORITY_DEFAULT) { dismissMenu(true) }
    }

    private fun panelParams(scroll: ControlsPanel): WindowManager.LayoutParams {
        val area = usableSize()
        val margin = context.dp(8)
        val width = minOf(context.dp(280), (area.x - 2 * margin).coerceAtLeast(1))
        scroll.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec((area.y - 2 * margin).coerceAtLeast(1), View.MeasureSpec.AT_MOST))
        return params(width, scroll.measuredHeight, true).apply {
            title = "Navi controls"
            x = (area.x - width) / 2
            y = maxOf(margin, area.y - height - context.dp(24))
        }
    }

    private fun dismissMenu(restoreFocus: Boolean) {
        fan?.let { wm.removeViewImmediate(it) }
        fan = null
        panel?.let { wm.removeViewImmediate(it) }
        panel = null
        if (restoreFocus) button?.apply {
            requestFocus()
            if (context.getSystemService(AccessibilityManager::class.java).isTouchExplorationEnabled)
                performAccessibilityAction(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null)
        }
    }

    fun remove() {
        dismissMenu(false)
        settle?.cancel()
        dragBounds = null
        val old = button
        old?.removeCallbacks(relax)
        buttonParams.preferredDisplayModeId = 0
        fanCache = null
        button = null
        old?.let { it.cancelInput(); wm.removeViewImmediate(it) }
    }
}
