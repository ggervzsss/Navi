package dev.navi.overlay

import dev.navi.actions.MenuItem
import dev.navi.actions.allMenuActions
import kotlin.math.abs
import kotlin.math.roundToInt

/** Stable IDs keep saved upper, lower, and inward placements when the fan changes shape. */
internal object MenuSlots {
    data class Spot(val id: Int, val inward: Int, val down: Int, val label: String)

    // Clockwise down the outer arc, followed by three nearer alternatives.
    val spots = listOf(
        Spot(0, 18, -178, "Highest"), Spot(1, 78, -163, "High"),
        Spot(4, 131, -123, "Upper"), Spot(5, 168, -69, "Upper middle"),
        Spot(8, 182, 0, "Middle"), Spot(11, 168, 69, "Lower middle"),
        Spot(10, 131, 123, "Lower"), Spot(13, 78, 163, "Low"), Spot(12, 18, 178, "Lowest"),
        Spot(3, 50, -75, "Near upper"), Spot(7, 92, 0, "Near middle"), Spot(9, 50, 75, "Near lower")
    )
    val slots = spots.map { it.id }
    // Each list runs from top to bottom and mirrors about the button. Past nine controls the fan adds
    // the nearer spots, above and below the button, before the one level with it.
    private val byCount = listOf(emptyList(), listOf(7), listOf(3, 9), listOf(4, 8, 10),
        listOf(1, 5, 11, 13), listOf(1, 5, 8, 11, 13), listOf(0, 4, 5, 11, 10, 12),
        listOf(0, 1, 4, 8, 10, 13, 12), listOf(0, 1, 4, 5, 11, 10, 13, 12),
        listOf(0, 1, 4, 5, 8, 11, 10, 13, 12), listOf(0, 1, 4, 3, 5, 11, 9, 10, 13, 12),
        listOf(0, 1, 4, 3, 5, 8, 11, 9, 10, 13, 12),
        // Keep the default eleven in place when the optional control or app fills the empty inner spot.
        listOf(0, 1, 4, 3, 5, 8, 11, 9, 10, 13, 12, 7))
    val defaults: Map<MenuItem, Int> = allMenuActions.zip(byCount[allMenuActions.size]).toMap()

    fun layout(actions: List<MenuItem>, saved: Map<MenuItem, Int>): Map<MenuItem, Int> {
        val preferred = if (saved.isEmpty()) actions.zip(byCount[actions.size]).toMap() else saved
        val result = mutableMapOf<MenuItem, Int>()
        // Reserve visible choices first. Keep hidden actions' positions when there is room.
        val candidates = (actions + allMenuActions).distinct()
        for (action in candidates) {
            val slot = preferred[action] ?: continue
            if (slot in slots && slot !in result.values) result[action] = slot
        }
        for (action in candidates) if (action !in result) {
            if (result.size == slots.size && action !in actions) break
            val slot = defaults[action]?.takeUnless { it in result.values }
                ?: slots.firstOrNull { it !in result.values }
                ?: result.keys.lastOrNull { it !in actions }?.let { result.remove(it) }
                ?: break
            result[action] = slot
        }
        return result
    }

    fun move(layout: Map<MenuItem, Int>, action: MenuItem, to: Int): Map<MenuItem, Int> {
        val from = layout.getValue(action)
        val occupant = layout.entries.find { it.value == to }?.key
        return layout.toMutableMap().apply {
            if (occupant != null) put(occupant, from)
            put(action, to)
        }
    }
}

internal data class MenuPoint(val x: Int, val y: Int) {
    fun distanceSquared(other: MenuPoint): Long {
        val dx = (x - other.x).toLong()
        val dy = (y - other.y).toLong()
        return dx * dx + dy * dy
    }
}

/** Fit the visible fan only. Keep valid spokes in place before moving clipped targets. */
internal fun fitMenuSlots(slots: List<Int>, hub: MenuPoint, right: Boolean, width: Int, height: Int,
    radius: Int, spacing: Int, reserveRecents: Boolean = false): Map<Int, MenuPoint> {
    val direction = if (right) -1 else 1
    val scale = spacing / 60f
    // Near a corner, fit displaced controls along the edge before using the opposite strip.
    // Never sacrifice a control to make room for recents on a very small display.
    if (reserveRecents) {
        val strip = minOf((164 * scale).roundToInt(), width - (236 * scale).roundToInt())
        if (strip > 0) {
            val offset = if (right) strip else 0
            val local = fitMenuSlots(slots, hub.copy(x = hub.x - offset), right, width - strip, height, radius, spacing)
            if (local.size == slots.size) return local.mapValues { (_, p) -> p.copy(x = p.x + offset) }
        }
    }
    fun point(inward: Int, down: Int) = MenuPoint(hub.x + direction * inward, hub.y + down)
    fun fits(p: MenuPoint) = p.x in radius..width - radius && p.y in radius..height - radius
    fun apart(a: MenuPoint, b: MenuPoint) =
        abs(a.x - b.x) >= radius * 2 || abs(a.y - b.y) >= radius * 2
    val arc = MenuSlots.spots.associate { it.id to point((it.inward * scale).roundToInt(), (it.down * scale).roundToInt()) }
    val placed = mutableMapOf<Int, MenuPoint>()
    fun available(p: MenuPoint) = fits(p) && apart(p, hub) && placed.values.all { apart(p, it) }
    for (slot in slots) {
        val preferred = arc.getValue(slot)
        if (available(preferred)) placed[slot] = preferred
    }
    if (placed.size == slots.size) return placed

    // At corners prefer other spokes. A compact grid supplies room on especially short displays.
    val grid = buildList {
        // A partial row at the top or bottom can fit between the arc and the edge. Use it
        // before stretching a full menu another column away from the thumb.
        val rows = (-slots.size..slots.size).map { it * spacing } + listOf(radius - hub.y, height - radius - hub.y)
        for (col in 0..slots.size) for (offset in rows) {
            val p = point(col * spacing, offset)
            if (fits(p) && apart(p, hub)) add(p)
        }
    }
    // A spot past the screen's edge is sought at the nearest point on screen, which keeps a crowded fan compact.
    fun onScreen(p: MenuPoint) = MenuPoint(p.x.coerceIn(radius, maxOf(radius, width - radius)),
        p.y.coerceIn(radius, maxOf(radius, height - radius)))
    fun nearest(points: Collection<MenuPoint>, preferred: MenuPoint) = points.filter(::available)
        .minWithOrNull(compareBy<MenuPoint> { it.distanceSquared(onScreen(preferred)) }.thenBy { it.distanceSquared(hub) })
    for (slot in slots) if (slot !in placed) {
        val preferred = arc.getValue(slot)
        val target = nearest(arc.values, preferred) ?: nearest(grid, preferred) ?: break
        placed[slot] = target
    }
    if (placed.size < slots.size) {
        placed.clear()
        for (slot in slots) placed[slot] = nearest(grid, arc.getValue(slot)) ?: break
    }
    return placed
}

internal data class RecentBounds(val left: Int, val top: Int, val width: Int, val height: Int, val count: Int)

/** Use the free strip opposite the fitted fan, including when spokes move near a corner. */
internal fun fitRecents(width: Int, height: Int, hub: MenuPoint, right: Boolean, controls: Collection<MenuPoint>,
    count: Int, density: Float): RecentBounds? {
    fun px(dp: Int) = (dp * density).roundToInt()
    val margin = px(8)
    val edge = (controls + hub).minOf { if (right) it.x else width - it.x }
    val available = edge - px(26) - 2 * margin
    val rows = minOf(count, (height - 2 * margin - 2 * px(5)) / px(52))
    if (available < px(68) || rows < 1) return null
    val w = minOf(available, px(148))
    val h = rows * px(52) + 2 * px(5)
    val top = (hub.y - h / 2).coerceIn(margin, height - margin - h)
    return RecentBounds(if (right) margin else width - margin - w, top, w, h, rows)
}
