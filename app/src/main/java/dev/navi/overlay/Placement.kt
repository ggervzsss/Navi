package dev.navi.overlay

import dev.navi.preferences.Position
import kotlin.math.roundToInt

internal data class Travel(val minX: Int, val minY: Int, val maxX: Int, val maxY: Int) {
    fun x(position: Position) = if (position.right) maxX else minX
    fun y(position: Position) = minY + ((maxY - minY) * position.fraction.coerceIn(0f, 1f)).roundToInt()
    fun snapped(x: Int, y: Int) = Position(
        right = x - minX >= maxX - x,
        fraction = if (maxY == minY) 0.5f else ((y - minY).toFloat() / (maxY - minY)).coerceIn(0f, 1f)
    )
}
