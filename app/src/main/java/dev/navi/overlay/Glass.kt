package dev.navi.overlay

import android.content.Context
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Shader
import android.graphics.drawable.Drawable
import dev.navi.R

/** Neutral controls pick up color from the app below. Text panels use denser, themed frost. */
internal object Glass {
    const val SCRIM = 0xA5151515.toInt()
    const val SHADOW = 0x49303030
    val silver = intArrayOf(0xFFFFFFFF.toInt(), 0xFFE2E2E2.toInt())
    /** Lit upper left, quiet sides, bounced light lower right. */
    val rim = intArrayOf(0xF2FFFFFF.toInt(), 0x38FFFFFF, 0x24FFFFFF, 0x8CFFFFFF.toInt())
    const val RIM_SOFT = 0x52FFFFFF
    const val INK = 0xFFFAFAFA.toInt()
    const val INK_ON_SILVER = 0xFF222222.toInt()
    /** A slider's empty track and the tiles inside a sheet: clear frost with a faint rim. */
    const val TRACK = 0x24FFFFFF
    /** A trace from the button to a control: lit where it leaves the button, fading as it arrives. */
    val trace = intArrayOf(0x99FFFFFF.toInt(), 0x33FFFFFF)
    /** A soft dark line under each trace keeps it visible over a light app. */
    const val TRACE_SHADE = 0x52050608
}

/** A round frosted control. [active] crossfades it to solid silver. */
internal class GlassDisc(private val glass: ParticleGlass) : Drawable() {
    var active = 0f
        set(value) {
            if (field == value) return
            field = value
            invalidateSelf()
        }
    override fun draw(canvas: Canvas) {
        glass.drawDisc(canvas, bounds.width().toFloat(), active)
    }

    override fun setAlpha(alpha: Int) = Unit
    override fun setColorFilter(filter: ColorFilter?) = Unit
    @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
}

/** A rounded sheet for text. [inset] leaves room for the shadow inside the view's bounds. */
internal class GlassSheet(context: Context, private val radius: Float, private val inset: Float = 0f,
    private val sheet: IntArray = intArrayOf(context.getColor(R.color.sheet_start), context.getColor(R.color.sheet_end))
) : Drawable() {
    private val density = context.resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var fill: Shader? = null
    private var frost: Shader? = null
    private var rim: Shader? = null

    override fun onBoundsChange(bounds: android.graphics.Rect) {
        val l = bounds.left + inset
        val t = bounds.top + inset
        val r = bounds.right - inset
        val b = bounds.bottom - inset
        fill = LinearGradient(l, t, r, b, sheet, null, Shader.TileMode.CLAMP)
        // The frost is strongest along the top edge, where light enters the glass.
        frost = LinearGradient(l, t, l, t + minOf(b - t, 96f * density), 0x1FFFFFFF, 0, Shader.TileMode.CLAMP)
        rim = LinearGradient(l, t, r, b, Glass.rim, null, Shader.TileMode.CLAMP)
    }

    override fun draw(canvas: Canvas) {
        val l = bounds.left + inset
        val t = bounds.top + inset
        val r = bounds.right - inset
        val b = bounds.bottom - inset
        paint.style = Paint.Style.FILL
        paint.color = -1
        paint.shader = fill
        paint.setShadowLayer(if (inset > 0f) inset * .75f else 6f * density, 0f, 3f * density, Glass.SHADOW)
        canvas.drawRoundRect(l, t, r, b, radius, radius, paint)
        paint.clearShadowLayer()
        paint.shader = frost
        canvas.drawRoundRect(l, t, r, b, radius, radius, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = density
        paint.shader = rim
        paint.alpha = 150
        val half = density / 2
        canvas.drawRoundRect(l + half, t + half, r - half, b - half, radius - half, radius - half, paint)
        paint.alpha = 255
        paint.shader = null
    }

    override fun setAlpha(alpha: Int) = Unit
    override fun setColorFilter(filter: ColorFilter?) = Unit
    @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
}

/** A clear frosted tile inside a sheet: steppers, app cells and the switch track. */
internal class GlassTile(private val density: Float, private val radius: Float = -1f, private val fill: Int,
    private val stroke: Int) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun draw(canvas: Canvas) {
        val corner = if (radius < 0f) minOf(bounds.width(), bounds.height()) / 2f else radius
        val half = density / 2
        paint.style = Paint.Style.FILL
        paint.color = fill
        canvas.drawRoundRect(bounds.left + half, bounds.top + half, bounds.right - half, bounds.bottom - half, corner, corner, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = density
        paint.color = stroke
        canvas.drawRoundRect(bounds.left + half, bounds.top + half, bounds.right - half, bounds.bottom - half, corner, corner, paint)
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
