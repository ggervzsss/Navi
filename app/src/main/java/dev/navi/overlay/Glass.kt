package dev.navi.overlay

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.drawable.Drawable
import kotlin.math.min

/**
 * The overlay's one material, modeled on the frosted tiles of XOS 16's control center. Navi cannot blur
 * the app underneath, and cross-window blur is off on many phones, so the frost is built from layers:
 * a dark base that keeps white marks legible over light apps, a white frost that is brighter at the top,
 * a soft specular sheen, and a rim lit from the upper left with light bouncing back at the lower right.
 * A selected control turns solid silver, like an active tile. Sheets carry text over unknown content,
 * so they stay nearly opaque and keep the frost, rim and shadow.
 */
internal object Glass {
    const val SCRIM = 0x8C050608.toInt()
    const val SHADOW = 0x6B000000
    const val BASE = 0x9E15171B.toInt()
    /** White frost over the base, top to bottom. The last stop is light bounced up from below. */
    val frost = intArrayOf(0x47FFFFFF, 0x12FFFFFF, 0x1CFFFFFF)
    val frostStops = floatArrayOf(0f, .62f, 1f)
    val sheet = intArrayOf(0xF4313338.toInt(), 0xF81D1E22.toInt(), 0xFA151619.toInt())
    val silver = intArrayOf(0xFFFFFFFF.toInt(), 0xFFDCDDE2.toInt())
    /** Lit upper left, quiet sides, bounced light lower right. */
    val rim = intArrayOf(0xF2FFFFFF.toInt(), 0x38FFFFFF, 0x24FFFFFF, 0x8CFFFFFF.toInt())
    const val RIM_SOFT = 0x52FFFFFF
    const val SHEEN = 0x3DFFFFFF
    const val INK = 0xFFF4F5F7.toInt()
    const val INK_ON_SILVER = 0xFF141518.toInt()
    const val DASH = 0xF3F4F7
    /** A slider's empty track and the tiles inside a sheet: clear frost with a faint rim. */
    const val TRACK = 0x24FFFFFF
    const val TILE = 0x17FFFFFF
    const val TILE_RIM = 0x2EFFFFFF
    /** A trace from the button to a control: lit where it leaves the button, fading as it arrives. */
    val trace = intArrayOf(0x99F4F5F7.toInt(), 0x33F4F5F7)
    /** A soft dark line under each trace keeps it visible over a light app. */
    const val TRACE_SHADE = 0x52050608
}

/** A round frosted control. [active] crossfades it to solid silver. */
internal class GlassDisc(private val density: Float) : Drawable() {
    var active = 0f
        set(value) {
            if (field == value) return
            field = value
            invalidateSelf()
        }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var frost: Shader? = null
    private var sheen: Shader? = null
    private var rim: Shader? = null
    private var silver: Shader? = null

    override fun onBoundsChange(bounds: android.graphics.Rect) {
        val l = bounds.left.toFloat()
        val t = bounds.top.toFloat()
        val r = bounds.right.toFloat()
        val b = bounds.bottom.toFloat()
        frost = LinearGradient(l, t, l, b, Glass.frost, Glass.frostStops, Shader.TileMode.CLAMP)
        sheen = RadialGradient(bounds.exactCenterX() - bounds.width() * .12f, t + bounds.height() * .22f,
            bounds.width() * .42f, Glass.SHEEN, 0, Shader.TileMode.CLAMP)
        rim = LinearGradient(l, t, r, b, Glass.rim, null, Shader.TileMode.CLAMP)
        silver = LinearGradient(l, t, r, b, Glass.silver, null, Shader.TileMode.CLAMP)
    }

    override fun draw(canvas: Canvas) {
        val cx = bounds.exactCenterX()
        val cy = bounds.exactCenterY()
        val radius = min(bounds.width(), bounds.height()) / 2f - .75f * density
        paint.style = Paint.Style.FILL
        paint.shader = null
        paint.color = Glass.BASE
        paint.setShadowLayer(8f * density, 0f, 3f * density, Glass.SHADOW)
        canvas.drawCircle(cx, cy, radius, paint)
        paint.clearShadowLayer()
        paint.color = -1
        paint.shader = frost
        canvas.drawCircle(cx, cy, radius, paint)
        paint.shader = sheen
        canvas.drawCircle(cx, cy, radius, paint)
        if (active > 0f) {
            paint.shader = silver
            paint.alpha = (255 * active).toInt()
            canvas.drawCircle(cx, cy, radius, paint)
            paint.alpha = 255
        }
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1.2f * density
        paint.shader = rim
        canvas.drawCircle(cx, cy, radius, paint)
        paint.shader = null
    }

    override fun setAlpha(alpha: Int) = Unit
    override fun setColorFilter(filter: ColorFilter?) = Unit
    @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
}

/** A rounded sheet for text. [inset] leaves room for the shadow inside the view's bounds. */
internal class GlassSheet(private val density: Float, private val radius: Float, private val inset: Float = 0f) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var fill: Shader? = null
    private var frost: Shader? = null
    private var rim: Shader? = null

    override fun onBoundsChange(bounds: android.graphics.Rect) {
        val l = bounds.left + inset
        val t = bounds.top + inset
        val r = bounds.right - inset
        val b = bounds.bottom - inset
        fill = LinearGradient(l, t, r, b, Glass.sheet, null, Shader.TileMode.CLAMP)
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
internal class GlassTile(private val density: Float, private val radius: Float = -1f, private val fill: Int = Glass.TILE,
    private val stroke: Int = Glass.TILE_RIM) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun draw(canvas: Canvas) {
        val corner = if (radius < 0f) min(bounds.width(), bounds.height()) / 2f else radius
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
