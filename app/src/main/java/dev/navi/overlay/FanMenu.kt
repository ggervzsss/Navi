package dev.navi.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.TextView
import dev.navi.actions.NaviAction
import dev.navi.R
import kotlin.math.hypot

/** The button keeps the original pointer stream. Taps and accessibility clicks use the same targets. */
@SuppressLint("ViewConstructor") // Created by the overlay controller with a live anchor.
internal class FanMenu(
    context: Context, private val anchor: NaviButton, var right: Boolean, actions: List<NaviAction>, positions: Map<NaviAction, Int>,
    private val choose: (NaviAction) -> Unit, private val close: () -> Unit
) : FrameLayout(context) {
    var positions = positions
        set(value) {
            if (field == value) return
            field = value
            positionsDirty = true
            highlight(null)
            requestLayout()
        }
    private var positionsDirty = true
    private var lastAnchorX = 0
    private var lastAnchorY = 0
    private var fittedPositions = emptyMap<NaviAction, MenuPoint>()
    private val spokes = FanSpokes(resources.displayMetrics.density)
    private val diameter = context.dp(52)
    private val origin = IntArray(2)
    private val anchorOrigin = IntArray(2)
    private val targets = mutableMapOf<NaviAction, ImageButton>()
    private var selected: NaviAction? = null
    private val hub = View(context)
    private val caption = TextView(context)
    private val normal = context.getColor(R.color.primary)
    private val activeInk = context.getColor(R.color.on_primary)

    init {
        accessibilityPaneTitle = "Navi controls"
        setBackgroundColor(0x3808090B)
        isFocusableInTouchMode = true
        setOnClickListener { close() }
        // Outside taps dismiss. Only the actions and the hub need accessibility focus.
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        hub.contentDescription = "Close"
        hub.isFocusable = true
        hub.setOnClickListener { close() }
        addView(hub, anchor.width, anchor.height)
        caption.apply {
            gravity = Gravity.CENTER
            textSize = 14f
            setTextColor(normal)
            setPadding(context.dp(10), context.dp(4), context.dp(10), context.dp(4))
            setBackgroundResource(R.drawable.glass_panel)
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
            visibility = INVISIBLE
        }
        addView(caption, LayoutParams(-2, -2))
        setActions(actions)
    }

    fun setActions(actions: List<NaviAction>) {
        positionsDirty = true
        highlight(null)
        targets.values.forEach { removeView(it) }
        targets.clear()
        for ((index, action) in actions.withIndex()) {
            val target = ImageButton(context).apply {
                contentDescription = action.label
                tooltipText = action.label
                setImageResource(action.icon)
                imageTintList = ColorStateList.valueOf(normal)
                background = lens(false)
                isFocusable = true
                setOnClickListener { choose(action) }
                setOnFocusChangeListener { _, focused ->
                    if (!isInTouchMode) highlight(if (focused) action else null)
                }
            }
            targets[action] = target
            addView(target, index, LayoutParams(diameter, diameter))
        }
    }

    private fun lens(active: Boolean) = GradientDrawable(GradientDrawable.Orientation.TL_BR,
        if (active) intArrayOf(0xFFFAFAFC.toInt(), 0xFFD1D2D8.toInt())
        else intArrayOf(0xF647484E.toInt(), 0xF0202125.toInt(), 0xEF151619.toInt())).apply {
        shape = GradientDrawable.OVAL
        setStroke(context.dp(1), if (active) -1 else 0xB08F9098.toInt())
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        super.onLayout(changed, l, t, r, b)
        getLocationOnScreen(origin)
        anchor.getLocationOnScreen(anchorOrigin)
        val ax = anchorOrigin[0] - origin[0] + anchor.width / 2
        val ay = anchorOrigin[1] - origin[1] + anchor.height / 2
        hub.layout(ax - anchor.width / 2, ay - anchor.height / 2,
            ax - anchor.width / 2 + anchor.width, ay - anchor.height / 2 + anchor.height)
        val radius = diameter / 2
        if (positionsDirty || changed || ax != lastAnchorX || ay != lastAnchorY) {
            fittedPositions = fitPositions(ax, ay)
            lastAnchorX = ax
            lastAnchorY = ay
            positionsDirty = false
        }
        for ((action, target) in targets) {
            val point = fittedPositions[action] ?: continue
            target.layout(point.x - radius, point.y - radius, point.x - radius + diameter, point.y - radius + diameter)
        }
        selected?.let { action ->
            val target = targets.getValue(action)
            val w = caption.measuredWidth
            val h = caption.measuredHeight
            val x = (if (right) target.left - context.dp(8) - w else target.right + context.dp(8))
                .coerceIn(0, maxOf(0, width - w))
            val top = targets.values.minOf { it.top }
            val bottom = targets.values.maxOf { it.bottom }
            val y = if (top >= h) top - h else bottom.coerceAtMost(height - h)
            caption.layout(x, y, x + w, y + h)
        }
    }

    private fun fitPositions(ax: Int, ay: Int): Map<NaviAction, MenuPoint> {
        val layout = MenuSlots.layout(targets.keys.toList(), positions).filterKeys { it in targets }
        val fitted = fitMenuSlots(layout.values.toList(), MenuPoint(ax, ay), right, width, height, diameter / 2, context.dp(60))
        return layout.mapNotNull { (action, slot) -> fitted[slot]?.let { action to it } }.toMap()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        for ((action, point) in fittedPositions) {
            spokes.draw(canvas, lastAnchorX.toFloat(), lastAnchorY.toFloat(), point.x.toFloat(), point.y.toFloat(),
                hub.width / 2f, diameter / 2f, action == selected)
        }
    }

    fun aim(rawX: Float, rawY: Float) {
        val x = rawX - origin[0]
        val y = rawY - origin[1]
        val next = targets.entries.minByOrNull { (_, v) ->
            hypot(x - v.left - diameter / 2, y - v.top - diameter / 2)
        }?.takeIf { (_, v) ->
            v.isLaidOut && hypot(x - v.left - diameter / 2, y - v.top - diameter / 2) <= diameter / 2 + context.dp(6)
        }?.key
        if (next != selected && next != null) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        highlight(next)
    }

    private fun highlight(next: NaviAction?) {
        if (selected == next) return
        selected?.let { targets.getValue(it).apply {
            background = lens(false)
            imageTintList = ColorStateList.valueOf(normal)
        } }
        selected = next
        next?.let { targets.getValue(it).apply {
            background = lens(true)
            imageTintList = ColorStateList.valueOf(activeInk)
        } }
        invalidate()
        caption.text = next?.label
        caption.visibility = if (next == null) INVISIBLE else VISIBLE
        requestLayout()
    }

    /** The controller reuses one menu. Call before each attach. */
    fun reset(right: Boolean) {
        if (this.right != right) positionsDirty = true
        this.right = right
        highlight(null)
    }

    fun release(moved: Boolean) {
        val action = selected
        if (action != null && moved) choose(action) else if (moved) close()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode != KeyEvent.KEYCODE_BACK) return super.dispatchKeyEvent(event)
        if (event.action == KeyEvent.ACTION_UP && !event.isCanceled) close()
        return true
    }
}
