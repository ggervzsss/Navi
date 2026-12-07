package dev.navi.overlay

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Shader
import android.graphics.drawable.Drawable
import kotlin.math.min

/**
 * The overlay's one material. Navi cannot see or blur the app underneath, so its glass is smoked:
 * a translucent graphite tint, a lit rim and a soft shadow. Controls carry only an icon and stay
 * translucent. Sheets carry text over unknown content, so they are opaque and keep only the rim and shadow.
 */
internal object Glass {
    const val SCRIM = 0x73050608
    const val SHADOW = 0x70000000
    val control = intArrayOf(0xC84C4D54.toInt(), 0xC8232428.toInt(), 0xC8131417.toInt())
    val sheet = intArrayOf(0xFF3A3B40.toInt(), 0xFF222327.toInt(), 0xFF191A1D.toInt())
    val silver = intArrayOf(0xFFFAFAFC.toInt(), 0xFFD1D2D8.toInt())
    val rim = intArrayOf(0xFFD7D8DC.toInt(), 0xFF626368.toInt(), 0xFF343539.toInt(), 0xFF88898D.toInt())
    const val RIM_SOFT = 0x8A8F9098.toInt()
    const val INK = 0xFFE1E2E6.toInt()
    const val INK_ON_SILVER = 0xFF141518.toInt()
    const val DASH = 0xF3F4F7
    const val TRACK = 0x66090A0C
    /** A trace from the button to a control: lit where it leaves the button, fading as it arrives. */
    val trace = intArrayOf(0x8CE1E2E6.toInt(), 0x38E1E2E6)
    /** A soft dark line under each trace keeps it visible over a light app. */
    const val TRACE_SHADE = 0x52050608
}

/** A round control. [active] crossfades the smoked fill to silver. */
internal class GlassDisc(private val density: Float) : Drawable() {
    var active = 0f
        set(value) {
            if (field == value) return
            field = value
            invalidateSelf()
        }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var smoked: Shader? = null
    private var silver: Shader? = null

    override fun onBoundsChange(bounds: android.graphics.Rect) {
        val l = bounds.left.toFloat()
        val t = bounds.top.toFloat()
        smoked = LinearGradient(l, t, bounds.right.toFloat(), bounds.bottom.toFloat(), Glass.control, null, Shader.TileMode.CLAMP)
        silver = LinearGradient(l, t, bounds.right.toFloat(), bounds.bottom.toFloat(), Glass.silver, null, Shader.TileMode.CLAMP)
    }

    override fun draw(canvas: Canvas) {
        val cx = bounds.exactCenterX()
        val cy = bounds.exactCenterY()
        val radius = min(bounds.width(), bounds.height()) / 2f - .5f * density
        paint.style = Paint.Style.FILL
        paint.alpha = 255
        paint.shader = smoked
        paint.setShadowLayer(7f * density, 0f, 3f * density, Glass.SHADOW)
        canvas.drawCircle(cx, cy, radius, paint)
        paint.clearShadowLayer()
        if (active > 0f) {
            paint.shader = silver
            paint.alpha = (255 * active).toInt()
            canvas.drawCircle(cx, cy, radius, paint)
        }
        paint.shader = null
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = density
        paint.color = blend(Glass.RIM_SOFT, -1, active)
        canvas.drawCircle(cx, cy, radius, paint)
    }

    override fun setAlpha(alpha: Int) = Unit
    override fun setColorFilter(filter: ColorFilter?) = Unit
    @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
}

/** A rounded sheet for text. [inset] leaves room for the shadow inside the view's bounds. */
internal class GlassSheet(private val density: Float, private val radius: Float, private val inset: Float = 0f) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var fill: Shader? = null

    override fun onBoundsChange(bounds: android.graphics.Rect) {
        fill = LinearGradient(bounds.left.toFloat(), bounds.top.toFloat(), bounds.right.toFloat(), bounds.bottom.toFloat(),
            Glass.sheet, null, Shader.TileMode.CLAMP)
    }

    override fun draw(canvas: Canvas) {
        val l = bounds.left + inset
        val t = bounds.top + inset
        val r = bounds.right - inset
        val b = bounds.bottom - inset
        paint.style = Paint.Style.FILL
        paint.shader = fill
        paint.setShadowLayer(if (inset > 0f) inset * .75f else 6f * density, 0f, 3f * density, Glass.SHADOW)
        canvas.drawRoundRect(l, t, r, b, radius, radius, paint)
        paint.clearShadowLayer()
        paint.shader = null
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = density
        paint.color = Glass.RIM_SOFT
        val half = density / 2
        canvas.drawRoundRect(l + half, t + half, r - half, b - half, radius - half, radius - half, paint)
    }

    override fun setAlpha(alpha: Int) = Unit
    override fun setColorFilter(filter: ColorFilter?) = Unit
    @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
}

internal fun blend(from: Int, to: Int, amount: Float): Int {
    val t = amount.coerceIn(0f, 1f)
    fun channel(shift: Int) = ((from ushr shift and 0xFF) + ((to ushr shift and 0xFF) - (from ushr shift and 0xFF)) * t).toInt() and 0xFF
    return (channel(24) shl 24) or (channel(16) shl 16) or (channel(8) shl 8) or channel(0)
}
