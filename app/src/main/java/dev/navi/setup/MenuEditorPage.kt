package dev.navi.setup

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import dev.navi.actions.NaviAction
import dev.navi.actions.allMenuActions
import dev.navi.overlay.Glass
import dev.navi.overlay.MenuSlots
import dev.navi.overlay.ParticleGlass

/**
 * One page for the whole menu: which actions it shows and where each one sits. The board previews the
 * menu as the choices change. Nothing is saved until Save. System Back cancels.
 */
@Composable internal fun MenuEditorPage(shown: List<NaviAction>, saved: Map<NaviAction, Int>, right: Boolean,
    dismiss: () -> Unit, save: (List<NaviAction>, Map<NaviAction, Int>) -> Unit) {
    var actions by rememberSaveable { mutableStateOf(shown) }
    var draft by rememberSaveable { mutableStateOf(saved) }
    var selected by rememberSaveable { mutableStateOf<NaviAction?>(null) }
    val layout = remember(actions, draft) { MenuSlots.layout(actions, draft) }
    fun move(action: NaviAction, to: Int) {
        if (layout[action] != to) draft = MenuSlots.move(layout, action, to)
        selected = null
    }
    fun include(action: NaviAction, value: Boolean) {
        actions = allMenuActions.filter { if (it == action) value else it in actions }
        if (!value && selected == action) selected = null
    }

    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
        Box(Modifier.glassBackdrop().safeDrawingPadding(), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = 600.dp).fillMaxWidth()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp).padding(top = 12.dp).heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = dismiss) { Text("Cancel") }
                    Text("Customize menu", Modifier.weight(1f).semantics { heading() }, textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.titleLarge)
                    TextButton(enabled = actions.isNotEmpty(), onClick = { save(actions, draft) }) { Text("Save") }
                }
                Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = PageEdge)
                    .padding(top = 8.dp, bottom = 32.dp)) {
                    Group {
                        // The physical dock edge stays the same in RTL languages.
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                            Box(Modifier.fillMaxWidth().padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
                                SlotBoard(actions, layout, selected, right, select = { selected = it }, move = ::move)
                            }
                        }
                        RowDivider()
                        // One line says what to do next, beside the way back to the automatic arc.
                        val status = when {
                            actions.isEmpty() -> "Choose at least one action"
                            selected != null -> "Move ${selected?.label}: tap a spot"
                            else -> "Drag an action, or tap it and then a spot"
                        }
                        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = GroupInset, end = 4.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Text(status, Modifier.weight(1f).padding(vertical = 10.dp).semantics { liveRegion = LiveRegionMode.Polite },
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (selected != null) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
                            TextButton(enabled = draft.isNotEmpty(), onClick = { draft = emptyMap(); selected = null }) {
                                Text("Reset positions")
                            }
                        }
                    }

                    SectionHeading("Actions", top = 20.dp)
                    Group {
                        for ((index, action) in allMenuActions.withIndex()) {
                            if (index > 0) RowDivider()
                            val checked = action in actions
                            val tone = if (checked) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                            Row(Modifier.fillMaxWidth().toggleable(checked, role = Role.Checkbox, onValueChange = { include(action, it) })
                                .heightIn(min = 56.dp).padding(horizontal = GroupInset, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                                Icon(painterResource(action.icon), null, Modifier.size(24.dp), tint = tone)
                                Text(action.label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, color = tone)
                                Checkbox(checked, onCheckedChange = null)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable private fun SlotBoard(actions: List<NaviAction>, layout: Map<NaviAction, Int>, selected: NaviAction?,
    right: Boolean, select: (NaviAction?) -> Unit, move: (NaviAction, Int) -> Unit) {
    val density = LocalDensity.current
    val hubArt = remember { ParticleGlass() }
    val targetRadius = 26.dp
    val inwardReach = MenuSlots.spots.maxOf { it.inward }
    val verticalReach = MenuSlots.spots.maxOf { it.down }
    val boardWidth = inwardReach.dp + targetRadius * 2
    val boardHeight = verticalReach.dp * 2 + targetRadius * 2
    var dragging by remember { mutableStateOf<NaviAction?>(null) }
    var delta by remember { mutableStateOf(Offset.Zero) }
    val palette = MaterialTheme.colorScheme
    // The same glass as the floating menu, so the editor previews what the menu shows.
    val base = remember { Color(Glass.BASE) }
    val frost = remember { Brush.verticalGradient(Glass.frost.map { Color(it) }) }
    val silver = remember { Brush.linearGradient(Glass.silver.map { Color(it) }) }
    val rim = remember { Color(Glass.RIM_SOFT) }
    val trace = remember { Glass.trace.map { Color(it) } }
    val origins = remember(right, density) {
        MenuSlots.spots.associate { spot ->
            val x = if (right) inwardReach - spot.inward else spot.inward
            spot.id to Offset(x * density.density, (verticalReach + spot.down) * density.density)
        }
    }
    fun dropSlot(from: Int): Int? {
        val destination = origins.getValue(from) + delta
        return origins.minByOrNull { (_, origin) -> (origin - destination).getDistanceSquared() }
            ?.takeIf { (_, origin) -> (origin - destination).getDistance() <= 32f * density.density }?.key
    }

    Box(Modifier.horizontalScroll(rememberScrollState())) {
        Box(Modifier.size(boardWidth, boardHeight)) {
            val hubX = if (right) inwardReach.dp else 0.dp
            Canvas(Modifier.matchParentSize()) {
                // The same traces as the menu: one to every action, brighter for the one being moved.
                val radius = targetRadius.toPx()
                val gap = 5.dp.toPx()
                val hub = Offset(hubX.toPx() + radius, verticalReach.dp.toPx() + radius)
                fun center(action: NaviAction) = origins.getValue(layout.getValue(action)) + Offset(radius, radius) +
                    if (action == dragging) delta else Offset.Zero
                val moving = dragging ?: selected
                // No trace shows through a control's glass or an empty spot's ring.
                val glass = Path()
                for (spot in MenuSlots.spots) {
                    val action = actions.find { layout[it] == spot.id }
                    if (action == null) glass.addOval(Rect(origins.getValue(spot.id) + Offset(radius, radius), 12.dp.toPx()))
                    else glass.addOval(Rect(center(action), radius * (if (action == dragging) 1.12f else 1f) + gap * .6f))
                }
                clipPath(glass, ClipOp.Difference) {
                    for (action in actions) {
                        val target = center(action)
                        val reach = (target - hub).getDistance()
                        val from = 22.dp.toPx() + gap
                        val to = reach - radius - gap
                        if (to > from) {
                            val direction = (target - hub) / reach
                            val start = hub + direction * from
                            val end = hub + direction * to
                            if (action == moving) drawLine(palette.primary.copy(alpha = .78f), start, end, 1.5.dp.toPx(), StrokeCap.Round)
                            else drawLine(Brush.linearGradient(trace, start, end), start, end, 1.dp.toPx(), StrokeCap.Round)
                        }
                    }
                }
            }
            Box(Modifier.offset(hubX, verticalReach.dp).size(52.dp), contentAlignment = Alignment.Center) {
                Canvas(Modifier.size(48.dp).semantics { contentDescription = "Navi button" }) {
                    // Drawn free of the edge, so the board shows the whole button.
                    hubArt.draw(drawContext.canvas.nativeCanvas, size.width.toInt(), size.height.toInt(),
                        0f, 0f, 0f, 0f, false)
                }
            }
            for (spot in MenuSlots.spots) key(spot.id) {
                val slot = spot.id
                val action = actions.find { layout[it] == slot }
                val active = action != null && action == selected
                val moving = action != null && action == dragging
                val destination = dragging?.let { dropSlot(layout.getValue(it)) } == slot
                val label = "${action?.label ?: "Empty spot"}, ${spot.label}"
                val dragModifier = if (action == null) Modifier else Modifier.pointerInput(action, origins) {
                    detectDragGestures(onDragStart = {
                        dragging = action
                        select(action)
                        delta = Offset.Zero
                    }, onDragEnd = {
                        dropSlot(slot)?.let { move(action, it) }
                        dragging = null
                        delta = Offset.Zero
                    }, onDragCancel = {
                        dragging = null
                        delta = Offset.Zero
                    }) { change, amount -> change.consume(); delta += amount }
                }
                Box(Modifier.offset((if (right) inwardReach - spot.inward else spot.inward).dp, (verticalReach + spot.down).dp)
                    .size(52.dp).zIndex(if (moving) 1f else 0f)
                    .then(dragModifier)
                    .graphicsLayer {
                        translationX = if (moving) delta.x else 0f
                        translationY = if (moving) delta.y else 0f
                        scaleX = if (moving) 1.12f else 1f
                        scaleY = scaleX
                    }
                    .clip(CircleShape)
                    .then(if (action != null) Modifier
                        .then(if (active) Modifier.background(silver) else Modifier.background(base).background(frost))
                        .border(if (destination) 2.dp else 1.dp,
                            if (active || destination) palette.primary else rim, CircleShape)
                        else Modifier)
                    .semantics {
                        contentDescription = label
                        this.selected = active
                    }
                    .clickable(enabled = action != null || selected != null, role = Role.Button) {
                        if (selected != null) move(selected, slot) else select(action)
                    }, contentAlignment = Alignment.Center) {
                    if (action != null) Icon(painterResource(action.icon), null, Modifier.size(24.dp),
                        tint = if (active) palette.onPrimary else palette.primary)
                    else Box(Modifier.size(if (destination) 30.dp else 18.dp)
                        .border(if (destination) 2.dp else 1.dp,
                            if (destination || selected != null) palette.primary else palette.outline, CircleShape))
                }
            }
        }
    }
}
