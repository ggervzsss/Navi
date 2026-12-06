package dev.navi.overlay

import android.content.Context
import android.graphics.PixelFormat
import android.graphics.Point
import android.os.Build
import dev.navi.actions.AppShortcuts
import dev.navi.preferences.Favorite
import android.view.*
import android.view.accessibility.AccessibilityManager
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.*
import android.window.OnBackInvokedDispatcher
import dev.navi.R
import dev.navi.preferences.Position
import kotlin.math.roundToInt

/** Owns only the button-sized input window and, while open, a focusable menu window. */
internal class OverlayController(
    private val context: Context,
    private val wm: WindowManager,
    private val shortcuts: AppShortcuts,
    private val navigate: (Command) -> Unit,
    private val save: (Position) -> Unit,
    private val hide: () -> Unit
) {
    private val size = context.resources.getDimensionPixelSize(R.dimen.button_size)
    private var button: NaviButton? = null
    private var panel: ControlsPanel? = null
    private var favorites: List<Favorite> = emptyList()
    private var position = Position()
    private var downX = 0
    private var downY = 0
    private var dragBounds: Travel? = null
    private val buttonParams = params(size, size, false).apply { title = "Navi button" }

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
        val edge = context.dp(10)
        val top = context.dp(12)
        return Travel(edge, top, maxOf(edge, area.x - size - edge), maxOf(top, area.y - size - top))
    }

    fun show(saved: Position, savedFavorites: List<Favorite>) {
        if (favorites != savedFavorites) {
            favorites = savedFavorites
            panel?.favoritesChanged()
        }
        if (button != null && saved == position) return
        position = saved
        val view = button ?: NaviButton(context, { action ->
            if (action == Command.OpenMenu) openMenu() else navigate(action)
        }, {
            downX = buttonParams.x
            downY = buttonParams.y
        }, { dx, dy ->
            val bounds = dragBounds ?: travel().also { dragBounds = it }
            moveButtonTo(
                (downX + dx.roundToInt()).coerceIn(bounds.minX, bounds.maxX),
                (downY + dy.roundToInt()).coerceIn(bounds.minY, bounds.maxY)
            )
        }, { commit ->
            dragBounds = null
            if (commit) {
                position = travel().snapped(buttonParams.x, buttonParams.y)
                save(position)
            }
            place()
        })
        if (button == null) {
            place()
            wm.addView(view, buttonParams)
            button = view
            view.setOnApplyWindowInsetsListener { v, insets ->
                if (dragBounds == null) v.post { if (button === v) place() }
                insets
            }
        } else place()
    }

    private fun place() {
        // Moving the overlay can redispatch insets. Only the finger owns placement during a drag.
        if (dragBounds != null) return
        val bounds = travel()
        moveButtonTo(bounds.x(position), bounds.y(position))
    }

    private fun moveButtonTo(x: Int, y: Int) {
        if (buttonParams.x == x && buttonParams.y == y) return
        buttonParams.x = x
        buttonParams.y = y
        button?.takeIf { it.isAttachedToWindow }?.let { wm.updateViewLayout(it, buttonParams) }
    }

    private fun openMenu() {
        if (panel != null || button == null) return
        val scroll = ControlsPanel(context, shortcuts, { favorites }, { dismissMenu(true) }, hide) {
            panel?.let { wm.updateViewLayout(it, panelParams(it)) }
        }
        wm.addView(scroll, panelParams(scroll))
        panel = scroll
        if (Build.VERSION.SDK_INT >= 33) scroll.findOnBackInvokedDispatcher()?.registerOnBackInvokedCallback(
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
            val inward = if (position.right) buttonParams.x - width - margin else buttonParams.x + size + margin
            x = inward.coerceIn(margin, maxOf(margin, area.x - width - margin))
            y = (buttonParams.y + size - height).coerceIn(margin, maxOf(margin, area.y - height - margin))
        }
    }

    private fun dismissMenu(restoreFocus: Boolean) {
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
        val old = button
        button = null
        old?.let { it.cancelInput(); wm.removeViewImmediate(it) }
    }
}
