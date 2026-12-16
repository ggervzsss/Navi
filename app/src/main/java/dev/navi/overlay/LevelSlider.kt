package dev.navi.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Bundle
import android.util.TypedValue
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.SeekBar
import androidx.core.graphics.withClip
import dev.navi.R
import dev.navi.actions.Level
import kotlin.math.roundToInt

/**
 * A thick glass slider. The silver fill is the level, with the control's icon at its origin and the
 * value at the far end. Horizontal sliders take touches. The vertical one is driven by the fan.
 */
@SuppressLint("ViewConstructor", "ClickableViewAccessibility")
internal class LevelSlider(
    context: Context, private val vertical: Boolean, icon: Int, private val name: String,
    private val describe: (Level) -> String, private val change: (Int) -> Unit = {}
) : View(context) {
    private val density = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shape = Path()
    private val glyph: Drawable = context.getDrawable(icon)!!.mutate()
    // The vertical scrubber lives over the dimmed app. Horizontal sliders sit on a themed sheet.
    private val track = if (vertical) Glass.TRACK else context.getColor(R.color.switch_track)
    private val trackInk = if (vertical) Glass.INK else context.getColor(R.color.ink)
    private val fillInk = if (vertical) Glass.INK_ON_SILVER else context.getColor(R.color.on_primary)
    private val fillColors = if (vertical) Glass.silver else intArrayOf(trackInk, context.getColor(R.color.primary))
    private var fill: Shader? = null
    var level: Level? = null
        set(value) {
            if (field == value) return
            val stepped = field != null && value != null && field?.value != value.value
            field = value
            isEnabled = value?.adjustable == true
            if (value != null) {
                if (Build.VERSION.SDK_INT >= 30) stateDescription = describe(value)
                if (stepped) sendAccessibilityEvent(AccessibilityEvent.TYPE_VIEW_SELECTED)
            }
            invalidate()
        }

    init {
        isFocusable = true
        contentDescription = name
    }

    private val fraction get() = level?.let { (it.value - it.min).toFloat() / (it.max - it.min).coerceAtLeast(1) } ?: 0f

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        val radius = minOf(w, h) * .36f
        shape.rewind()
        shape.addRoundRect(0f, 0f, w.toFloat(), h.toFloat(), radius, radius, Path.Direction.CW)
        fill = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), fillColors, null, Shader.TileMode.CLAMP)
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val amount = fraction
        canvas.withClip(shape) {
            paint.style = Paint.Style.FILL
            paint.shader = null
            paint.color = track
            drawRect(0f, 0f, w, h, paint)
            paint.shader = fill
            paint.alpha = if (isEnabled) 255 else 96
            if (vertical) drawRect(0f, h * (1f - amount), w, h, paint) else drawRect(0f, 0f, w * amount, h, paint)
            paint.shader = null
        }
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = density
        paint.color = Glass.RIM_SOFT
        canvas.drawPath(shape, paint)

        // Split the icon and value at the fill edge so both halves contrast with their backgrounds.
        val size = (24 * density).roundToInt()
        val edge = (16 * density).roundToInt()
        val iconX = if (vertical) (width - size) / 2 else edge
        val iconY = if (vertical) height - edge - size else (height - size) / 2
        glyph.setBounds(iconX, iconY, iconX + size, iconY + size)
        val label = level?.let(describe)
        paint.style = Paint.Style.FILL
        paint.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        paint.textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 15f, resources.displayMetrics)
        val textWidth = label?.let(paint::measureText) ?: 0f
        val textX = if (vertical) (w - textWidth) / 2 else w - edge - textWidth
        val baseline = if (vertical) edge - paint.ascent() else h / 2 - (paint.ascent() + paint.descent()) / 2
        fun marks(ink: Int) {
            glyph.setTint(ink)
            glyph.draw(canvas)
            paint.color = ink
            if (label != null) canvas.drawText(label, textX, baseline, paint)
        }
        val split = if (vertical) h * (1f - amount) else w * amount
        if (vertical) {
            canvas.withClip(0f, 0f, w, split) { marks(trackInk) }
            canvas.withClip(0f, split, w, h) { marks(fillInk) }
        } else {
            canvas.withClip(split, 0f, w, h) { marks(trackInk) }
            canvas.withClip(0f, 0f, split, h) { marks(fillInk) }
        }
    }

    private fun step(delta: Int): Boolean {
        val current = level ?: return false
        if (!isEnabled) return false
        val next = current.stepped(delta)
        if (next != current.value) change(next)
        return true
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val current = level
        if (vertical || current == null || !isEnabled) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                // The fill's edge stays under the finger. Dragging past either end reaches the limit.
                val position = (event.x / width.coerceAtLeast(1)).coerceIn(0f, 1f)
                val next = (current.min + position * (current.max - current.min)).roundToInt()
                if (next != current.value) {
                    change(next)
                    if (current.max - current.min <= 30) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                }
            }
            MotionEvent.ACTION_UP -> performClick()
        }
        return true
    }

    override fun performClick(): Boolean { super.performClick(); return true }

    override fun onKeyDown(keyCode: Int, event: KeyEvent) = when (keyCode) {
        KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_PLUS, KeyEvent.KEYCODE_EQUALS -> step(1)
        KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_MINUS -> step(-1)
        else -> super.onKeyDown(keyCode, event)
    }

    override fun getAccessibilityClassName(): CharSequence = SeekBar::class.java.name

    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        val current = level ?: return
        info.rangeInfo = AccessibilityNodeInfo.RangeInfo.obtain(AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_INT,
            current.min.toFloat(), current.max.toFloat(), current.value.toFloat())
        if (!isEnabled) return
        if (current.value < current.max) info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD)
        if (current.value > current.min) info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD)
    }

    override fun performAccessibilityAction(action: Int, arguments: Bundle?) = when (action) {
        AccessibilityNodeInfo.ACTION_SCROLL_FORWARD -> step(1)
        AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD -> step(-1)
        else -> super.performAccessibilityAction(action, arguments)
    }
}
