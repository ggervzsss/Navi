package dev.navi.overlay

import android.graphics.Canvas
import android.graphics.Paint
import kotlin.math.hypot
import kotlin.math.roundToInt

/** A dotted spoke stops short of both lenses. Its dark rim keeps it legible over light apps. */
internal class FanSpokes(private val density: Float) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    fun draw(canvas: Canvas, hubX: Float, hubY: Float, x: Float, y: Float,
             hubRadius: Float, targetRadius: Float, active: Boolean) {
        val dx = x - hubX
        val dy = y - hubY
        val distance = hypot(dx, dy)
        val gap = 5f * density
        val span = distance - hubRadius - targetRadius - 2 * gap
        if (span < 0f) return
        val intervals = (span / (8f * density)).roundToInt()
        val radius = (if (active) 1.8f else 1.45f) * density
        for (i in 0..intervals) {
            val along = hubRadius + gap + if (intervals == 0) span / 2 else span * i / intervals
            val dotX = hubX + dx * along / distance
            val dotY = hubY + dy * along / distance
            paint.color = 0x8A24252B.toInt()
            canvas.drawCircle(dotX, dotY, radius + .6f * density, paint)
            paint.color = if (active) 0xFFFAFAFC.toInt() else 0xB6AFB0B8.toInt()
            canvas.drawCircle(dotX, dotY, radius, paint)
        }
    }
}
