package dev.navi.overlay

import android.graphics.*
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withScale
import kotlin.math.*

/**
 * Artwork in a 56-unit coordinate space. The input window keeps its full size as the glass tucks.
 *
 * The lens is liquid glass over a particle field: a dark base for contrast, a white frost that is brighter
 * at the top, a caustic glow where light leaves the bottom, a specular sheen, and a double rim whose
 * highlight drifts with [glint]. Every shader is built once. Animation only moves their matrices.
 */
internal class ParticleGlass {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }
    private val frost = LinearGradient(0f, 4f, 0f, 52f, Glass.frost, Glass.frostStops, Shader.TileMode.CLAMP)
    private val caustic = RadialGradient(28f, 46f, 20f, 0x2EFFFFFF, 0, Shader.TileMode.CLAMP)
    private val sheen = RadialGradient(22f, 13f, 15f, 0x4DFFFFFF, 0, Shader.TileMode.CLAMP)
    // A bright highlight, a quiet stretch, and a fainter bounce on the opposite side.
    private val rim = SweepGradient(28f, 28f,
        intArrayOf(0x33FFFFFF, 0xF5FFFFFF.toInt(), 0x47FFFFFF, 0x24FFFFFF, 0x99FFFFFF.toInt(), 0x2EFFFFFF, 0x33FFFFFF),
        floatArrayOf(0f, .09f, .24f, .45f, .59f, .76f, 1f))
    private val move = Matrix()
    private val turn = Matrix()

    // The still layers, rendered once per size, edge and tuck and redrawn as a single bitmap.
    private var backdrop: Bitmap? = null
    private var backdropKey = 0L

    /**
     * [phase] is the particle field's own clock. [glint] turns the rim's highlight, in degrees from its
     * resting place at the upper left. With [reuse] the still layers come from a cached bitmap, which makes
     * an ambient frame little more than the dashes and the rim. Leave it off while the shape is changing.
     */
    fun draw(canvas: Canvas, width: Int, height: Int, tuckProgress: Float, edge: Float,
             phase: Float, pulse: Float, focus: Boolean, glint: Float = 0f, reuse: Boolean = false) {
        if (width <= 0 || height <= 0) return
        if (reuse) {
            val key = (width.toLong() shl 48) or (height.toLong() shl 32) or
                ((tuckProgress * 255).toInt().toLong() shl 16) or ((edge * 255).toInt() + 255).toLong()
            val cached = backdrop?.takeIf { backdropKey == key } ?: createBitmap(width, height).also {
                Canvas(it).withScale(width / 56f, height / 56f) { drawBackdrop(this, Lens(tuckProgress, edge)) }
                backdrop = it
                backdropKey = key
            }
            canvas.drawBitmap(cached, 0f, 0f, null)
        }
        canvas.withScale(width / 56f, height / 56f) {
            val lens = Lens(tuckProgress, edge)
            if (!reuse) drawBackdrop(this, lens)
            drawLive(this, lens, phase, pulse, focus, glint)
        }
    }

    /** The lens's shape in the 56-unit space as the glass tucks against an edge. */
    private class Lens(tuckProgress: Float, edge: Float) {
        val attached = abs(edge)
        val tuck = tuckProgress * attached
        val side = if (edge < 0f) -1f else 1f
        val cx = 28f + side * 24f * tuck
        val halfWidth = 24f - 8f * tuck
        val halfHeight = 24f - 4f * tuck
        val radius = min(halfWidth, halfHeight)
        val left = cx - halfWidth
        val top = 28f - halfHeight
        val right = cx + halfWidth
        val bottom = 28f + halfHeight
    }

    private fun drawBackdrop(canvas: Canvas, lens: Lens) = with(lens) {
        // Only the backing attaches. The lens and its particle field keep their shape.
        if (attached > 0f) {
            val nose = 2f + 30f * tuck
            val far = 80f
            val shellLeft = if (side > 0f) nose else 56f - far
            val shellRight = if (side > 0f) far else 56f - nose
            val shellTop = 2f + 4f * tuck
            val shellRadius = 26f - 8f * tuck
            paint.style = Paint.Style.FILL
            paint.shader = null
            paint.color = Color.argb((150 * attached).toInt(), 21, 23, 27)
            canvas.drawRoundRect(shellLeft, shellTop, shellRight, 56f - shellTop, shellRadius, shellRadius, paint)
            paint.color = Color.argb((30 * attached).toInt(), 255, 255, 255)
            canvas.drawRoundRect(shellLeft, shellTop, shellRight, 56f - shellTop, shellRadius, shellRadius, paint)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = .7f
            paint.color = Color.argb((80 * attached).toInt(), 255, 255, 255)
            canvas.drawRoundRect(shellLeft, shellTop, shellRight, 56f - shellTop, shellRadius, shellRadius, paint)
        }
        move.setTranslate(cx - 28f, 0f)
        paint.style = Paint.Style.FILL
        paint.shader = null
        paint.color = Glass.BASE
        // The window leaves four units around the lens, which bounds the shadow.
        paint.setShadowLayer(3f, 0f, 1f, Glass.SHADOW)
        canvas.drawRoundRect(left, top, right, bottom, radius, radius, paint)
        paint.clearShadowLayer()
        paint.color = Color.WHITE
        // The sheen is a reflection on the glass's surface, lit from the upper left.
        for (layer in arrayOf(frost, caustic, sheen)) {
            layer.setLocalMatrix(move)
            paint.shader = layer
            canvas.drawRoundRect(left, top, right, bottom, radius, radius, paint)
        }
        // A faint inner edge gives the glass thickness.
        paint.shader = null
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = .6f
        paint.color = 0x1FFFFFFF
        canvas.drawRoundRect(left + 2f, top + 2f, right - 2f, bottom - 2f, radius - 2f, radius - 2f, paint)
    }

    private fun drawLive(canvas: Canvas, lens: Lens, phase: Float, pulse: Float, focus: Boolean, glint: Float) = with(lens) {
        val opacity = 1f - tuck
        // Bounded drift keeps the dashes spread across the lens however long the button has been used.
        paint.shader = null
        paint.style = Paint.Style.STROKE
        if (opacity > 0f) for (i in 0 until 23) {
            val orbit = sqrt((i + .7f) / 23f) * 17f
            val drift = .18f * sin(phase * .24f + i * 1.7f)
            val angle = i * 2.39996f + phase * .16f + drift + pulse * .13f
            val c = cos(angle)
            val s = sin(angle)
            val r = orbit * (1f + pulse * .10f)
            val x = cx + c * r
            val y = 28f + s * r * .88f
            val length = 1.05f + (i % 4) * .35f
            paint.color = (((128 + (i * 31 % 128)) * opacity).toInt() shl 24) or Glass.DASH
            paint.strokeWidth = 1.15f + (i % 3) * .23f + pulse * .35f
            canvas.drawLine(x - s*length, y + c*length, x + s*length, y - c*length, paint)
        }

        // The highlight rests at the upper left, 225 degrees clockwise from the sweep's start.
        turn.setRotate(196f + glint, 28f, 28f)
        turn.postTranslate(cx - 28f, 0f)
        rim.setLocalMatrix(turn)
        paint.color = Color.WHITE
        paint.shader = rim
        paint.strokeWidth = 1.15f
        canvas.drawRoundRect(left + .55f, top + .55f, right - .55f, bottom - .55f, radius - .55f, radius - .55f, paint)
        paint.shader = null

        if (focus) {
            paint.color = Color.WHITE
            paint.strokeWidth = 1.8f
            canvas.drawRoundRect(left - 2.4f, top - 2.4f, right + 2.4f, bottom + 2.4f, radius + 2.4f, radius + 2.4f, paint)
        }
        if (tuck > 0f) {
            paint.color = Color.argb((225 * tuck).toInt(), 236, 237, 240)
            paint.strokeWidth = 2f
            val grip = cx - side * 4f * tuck
            canvas.drawLine(grip, 21f, grip, 35f, paint)
        }
    }
}
