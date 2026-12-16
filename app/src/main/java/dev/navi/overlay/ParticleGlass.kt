package dev.navi.overlay

import android.graphics.*
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withScale
import kotlin.math.*

/**
 * Artwork in a 56-unit coordinate space. The input window keeps its full size as the glass tucks.
 *
 * The center stays clear enough to see the app below. Paired gray and white highlights give the lens and
 * its markings contrast over both light and dark apps. Animation only moves the shader matrices.
 */
internal class ParticleGlass {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }
    private val tint = LinearGradient(18f, 4f, 38f, 52f,
        intArrayOf(0x60FFFFFF, 0x42898989, 0x526E6E6E, 0x58FFFFFF),
        floatArrayOf(0f, .44f, .78f, 1f), Shader.TileMode.CLAMP)
    private val reflections = arrayOf(
        RadialGradient(18f, 11f, 18f, 0x40FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP),
        RadialGradient(36f, 49f, 16f, 0x38FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP)
    )
    // A bright highlight, a quiet stretch, and a fainter bounce on the opposite side.
    private val rim = SweepGradient(28f, 28f,
        intArrayOf(0x18FFFFFF, 0xD9FFFFFF.toInt(), 0x18FFFFFF, 0x09FFFFFF, 0xA6FFFFFF.toInt(), 0x12FFFFFF, 0x18FFFFFF),
        floatArrayOf(0f, .09f, .24f, .45f, .59f, .76f, 1f))
    private val silver = LinearGradient(8f, 4f, 48f, 52f, Glass.silver, null, Shader.TileMode.CLAMP)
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
             phase: Float, pulse: Float, focus: Boolean, glint: Float = 0f, reuse: Boolean = false,
             muted: Boolean = false) {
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
            if (muted) drawMuteLight(this, lens)
        }
    }

    /** Menu controls and the editor use the same glass, replacing the particles with an action glyph. */
    fun drawDisc(canvas: Canvas, diameter: Float, active: Float) {
        val scale = diameter / 48f
        canvas.withScale(scale, scale) {
            translate(-4f, -4f)
            val lens = Lens(0f, 0f)
            drawBackdrop(this, lens)
            if (active > 0f) {
                paint.shader = silver
                paint.alpha = (255 * active).toInt()
                drawCircle(28f, 28f, 24f, paint)
                paint.shader = null
                paint.alpha = 255
            }
            drawRim(this, lens, 0f)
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
            paint.color = Color.argb((48 * attached).toInt(), 154, 154, 154)
            canvas.drawRoundRect(shellLeft, shellTop, shellRight, 56f - shellTop, shellRadius, shellRadius, paint)
        }
        move.setTranslate(cx - 28f, 0f)
        paint.style = Paint.Style.FILL
        paint.color = Color.WHITE
        tint.setLocalMatrix(move)
        paint.shader = tint
        // The window leaves four units around the lens, which bounds the shadow.
        paint.setShadowLayer(3f, 0f, 1f, 0x34303030)
        canvas.drawRoundRect(left, top, right, bottom, radius, radius, paint)
        paint.clearShadowLayer()
        for (layer in reflections) {
            layer.setLocalMatrix(move)
            paint.shader = layer
            canvas.drawRoundRect(left, top, right, bottom, radius, radius, paint)
        }
        paint.shader = null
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
            val strength = (128 + (i * 31 % 128)) * opacity
            val weight = 1.15f + (i % 3) * .23f + pulse * .35f
            // Offset the shade slightly so the silver dashes catch light along their top edge.
            paint.color = Color.argb((strength * .85f).toInt(), 65, 65, 65)
            paint.strokeWidth = weight + .55f
            canvas.drawLine(x - s*length, y + c*length + .55f, x + s*length, y - c*length + .55f, paint)
            paint.color = Color.argb(strength.toInt(), 255, 255, 255)
            paint.strokeWidth = weight
            canvas.drawLine(x - s*length, y + c*length, x + s*length, y - c*length, paint)
        }

        drawRim(canvas, lens, glint)

        if (focus) {
            paint.color = 0xFF414141.toInt()
            paint.strokeWidth = 3.2f
            canvas.drawRoundRect(left - 2.4f, top - 2.4f, right + 2.4f, bottom + 2.4f, radius + 2.4f, radius + 2.4f, paint)
            paint.color = Color.WHITE
            paint.strokeWidth = 1.8f
            canvas.drawRoundRect(left - 2.4f, top - 2.4f, right + 2.4f, bottom + 2.4f, radius + 2.4f, radius + 2.4f, paint)
        }
        if (tuck > 0f) {
            val grip = cx - side * 4f * tuck
            paint.color = Color.argb((240 * tuck).toInt(), 65, 65, 65)
            paint.strokeWidth = 4f
            canvas.drawLine(grip, 21f, grip, 35f, paint)
            paint.color = Color.argb((255 * tuck).toInt(), 255, 255, 255)
            paint.strokeWidth = 2f
            canvas.drawLine(grip, 21f, grip, 35f, paint)
        }
    }

    // Inset on the inward rim, sliding above the grip when tucked. Keep it out of the cached lens.
    private fun drawMuteLight(canvas: Canvas, lens: Lens) = with(lens) {
        val x = cx - side * (14f - 9f * tuck)
        val y = 14f + tuck
        paint.style = Paint.Style.FILL
        paint.color = 0x35FF394C
        canvas.drawCircle(x, y, 6f, paint)
        paint.color = 0xD9FFFFFF.toInt()
        canvas.drawCircle(x, y, 4.5f, paint)
        paint.color = 0xFFE62940.toInt()
        canvas.drawCircle(x, y, 3.6f, paint)
        paint.color = 0x99FFFFFF.toInt()
        canvas.drawCircle(x - 1f, y - 1.3f, 1f, paint)
    }

    private fun drawRim(canvas: Canvas, lens: Lens, glint: Float) = with(lens) {
        // The highlight rests at the upper left, 225 degrees clockwise from the sweep's start.
        turn.setRotate(196f + glint, 28f, 28f)
        turn.postTranslate(cx - 28f, 0f)
        rim.setLocalMatrix(turn)
        paint.color = Color.WHITE
        paint.shader = rim
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1.05f
        canvas.drawRoundRect(left + .55f, top + .55f, right - .55f, bottom - .55f, radius - .55f, radius - .55f, paint)
        paint.shader = null
    }
}
