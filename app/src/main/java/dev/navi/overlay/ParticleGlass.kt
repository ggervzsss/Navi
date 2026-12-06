package dev.navi.overlay

import android.graphics.*
import androidx.core.graphics.withScale
import kotlin.math.*

/** Artwork in a 56-unit coordinate space. The input window keeps its full size as the glass tucks. */
internal class ParticleGlass {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }
    private val fill = LinearGradient(8f, 2f, 40f, 54f, intArrayOf(
        0xeb505156.toInt(), 0xed25262b.toInt(), 0xe918191c.toInt()), null, Shader.TileMode.CLAMP)
    private val rim = LinearGradient(10f, 0f, 42f, 55f, intArrayOf(
        0xffd7d8dc.toInt(), 0xff626368.toInt(), 0xff343539.toInt(), 0xff88898d.toInt()), null, Shader.TileMode.CLAMP)

    fun draw(canvas: Canvas, width: Int, height: Int, tuckProgress: Float, edge: Float,
             time: Float, pulse: Float, focus: Boolean) {
        canvas.withScale(width / 56f, height / 56f) {
            val attached = abs(edge)
            val tuck = tuckProgress * attached
            val side = if (edge < 0f) -1f else 1f
            val cx = 28f + side * 24f * tuck
            val halfWidth = 24f - 8f * tuck
            val halfHeight = 24f - 4f * tuck
            val radius = min(halfWidth, halfHeight)

            // Only the backing attaches. The lens and its particle field keep their shape.
            if (attached > 0f) {
                val nose = 2f + 30f * tuck
                val far = 80f
                val left = if (side > 0f) nose else 56f - far
                val right = if (side > 0f) far else 56f - nose
                val top = 2f + 4f * tuck
                val shellRadius = 26f - 8f * tuck
                paint.style = Paint.Style.FILL
                paint.shader = null
                paint.color = Color.argb((234 * attached).toInt(), 26, 27, 30)
                canvas.drawRoundRect(left, top, right, 56f - top, shellRadius, shellRadius, paint)
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = .8f
                paint.color = Color.argb((112 * attached).toInt(), 155, 157, 163)
                canvas.drawRoundRect(left, top, right, 56f - top, shellRadius, shellRadius, paint)
            }

            paint.style = Paint.Style.FILL
            paint.color = Color.WHITE
            paint.shader = fill
            canvas.drawRoundRect(cx - halfWidth, 28f - halfHeight, cx + halfWidth, 28f + halfHeight, radius, radius, paint)
            paint.shader = rim
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = if (focus) 2.4f else 1f
            canvas.drawRoundRect(cx - halfWidth, 28f - halfHeight, cx + halfWidth, 28f + halfHeight, radius, radius, paint)
            paint.shader = null
            val opacity = 1f - tuck
            // Bounded drift keeps the dashes spread across the lens even after hours on screen.
            if (opacity > 0f) for (i in 0 until 23) {
                val orbit = sqrt((i + .7f) / 23f) * 17f
                val drift = .18f * sin(time * .24f + i * 1.7f)
                val angle = i * 2.39996f + time * .16f + drift + pulse * .13f
                val c = cos(angle)
                val s = sin(angle)
                val r = orbit * (1f + pulse * .10f)
                val x = cx + c * r
                val y = 28f + s * r * .88f
                val length = 1.05f + (i % 4) * .35f
                paint.color = Color.argb(((128 + (i * 31 % 128)) * opacity).toInt(), 243, 244, 247)
                paint.strokeWidth = 1.15f + (i % 3) * .23f + pulse * .35f
                canvas.drawLine(x - s*length, y + c*length, x + s*length, y - c*length, paint)
            }
            if (tuck > 0f) {
                paint.color = Color.argb((225 * tuck).toInt(), 236, 237, 240)
                paint.strokeWidth = 2f
                val grip = cx - side * 4f * tuck
                canvas.drawLine(grip, 21f, grip, 35f, paint)
            }
        }
    }
}
