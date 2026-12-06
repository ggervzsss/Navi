package dev.navi.overlay

import dev.navi.preferences.Position
import kotlin.math.roundToInt

internal data class Travel(val minX: Int, val minY: Int, val maxX: Int, val maxY: Int) {
    fun x(position: Position) = if (position.right) maxX else minX

    // Signed proximity lets the artwork peel away from the physical edge during a drag.
    fun attachment(x: Int, reach: Int): Float {
        val left = x - minX
        val right = maxX - x
        val amount = (1f - minOf(left, right) / reach.toFloat()).coerceIn(0f, 1f)
        return if (left < right) -amount else amount
    }

    fun y(position: Position) = minY + ((maxY - minY) * position.fraction.coerceIn(0f, 1f)).roundToInt()
    fun snapped(x: Int, y: Int, dx: Float = 0f, slop: Int = 0) = Position(
        tucked = (x <= minX && dx < -slop) || (x >= maxX && dx > slop),
        right = x - minX >= maxX - x,
        fraction = if (maxY == minY) 0.5f else ((y - minY).toFloat() / (maxY - minY)).coerceIn(0f, 1f)
    )
}
