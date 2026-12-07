package dev.navi.setup

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import dev.navi.actions.NaviAction
import dev.navi.overlay.MenuSlots
import dev.navi.overlay.FanSpokes
import dev.navi.overlay.ParticleGlass

@Composable internal fun MenuLayoutDialog(actions: List<NaviAction>, saved: Map<NaviAction, Int>, right: Boolean,
    dismiss: () -> Unit, save: (Map<NaviAction, Int>) -> Unit) {
    var draft by rememberSaveable { mutableStateOf(saved) }
    var selected by rememberSaveable { mutableStateOf<NaviAction?>(null) }
    val layout = remember(actions, draft) { MenuSlots.layout(actions, draft) }
    fun move(action: NaviAction, to: Int) {
        if (layout[action] != to) draft = MenuSlots.move(layout, action, to)
        selected = null
    }

    AlertDialog(onDismissRequest = dismiss, title = { Text("Menu layout") }, text = {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Drag an action, or tap it and then a spot. Moving onto another action swaps them.",
                style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(12.dp))
            // The physical dock edge stays the same in RTL languages.
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                SlotBoard(actions, layout, selected, right, select = { selected = it }, move = ::move)
            }
            Text(selected?.let { "Move ${it.label}" } ?: "Navi button on the ${if (right) "right" else "left"} edge",
                Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.bodyMedium)
            TextButton(enabled = draft.isNotEmpty(), onClick = { draft = emptyMap(); selected = null }) {
                Text("Reset to automatic")
            }
        }
    }, confirmButton = { TextButton(onClick = { save(draft) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = dismiss) { Text("Cancel") } })
}

@Composable private fun SlotBoard(actions: List<NaviAction>, layout: Map<NaviAction, Int>, selected: NaviAction?,
    right: Boolean, select: (NaviAction?) -> Unit, move: (NaviAction, Int) -> Unit) {
    val density = LocalDensity.current
    val hubArt = remember { ParticleGlass() }
    val spokes = remember(density) { FanSpokes(density.density) }
    val targetRadius = 26.dp
    val inwardReach = MenuSlots.spots.maxOf { it.inward }
    val verticalReach = MenuSlots.spots.maxOf { it.down }
    val boardWidth = inwardReach.dp + targetRadius * 2
    val boardHeight = verticalReach.dp * 2 + targetRadius * 2
    var dragging by remember { mutableStateOf<NaviAction?>(null) }
    var delta by remember { mutableStateOf(Offset.Zero) }
    val palette = MaterialTheme.colorScheme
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
        Box(Modifier.size(boardWidth, boardHeight).clipToBounds()) {
            val hubX = if (right) inwardReach.dp else 0.dp
            Canvas(Modifier.matchParentSize()) {
                val radius = targetRadius.toPx()
                val center = Offset(radius, radius)
                val hx = hubX.toPx() + radius
                val hy = verticalReach.dp.toPx() + radius
                for (action in actions) {
                    val pos = origins.getValue(layout.getValue(action)) + center +
                        if (action == dragging) delta else Offset.Zero
                    spokes.draw(drawContext.canvas.nativeCanvas, hx, hy, pos.x, pos.y,
                        22.dp.toPx(), radius, action == selected)
                }
            }
            Box(Modifier.offset(hubX, verticalReach.dp).size(52.dp), contentAlignment = Alignment.Center) {
                Canvas(Modifier.size(48.dp).semantics { contentDescription = "Navi button" }) {
                    hubArt.draw(drawContext.canvas.nativeCanvas, size.width.toInt(), size.height.toInt(),
                        0f, if (right) 1f else -1f, 0f, 0f, false)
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
                    }
                    .clip(CircleShape)
                    .then(if (action != null) Modifier
                        .background(if (active) palette.primary else palette.surfaceContainerHighest)
                        .border(if (destination) 2.dp else 1.dp,
                            if (active || destination) palette.primary else palette.outlineVariant, CircleShape)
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
                        .background(palette.surface, CircleShape)
                        .border(if (destination) 2.dp else 1.dp,
                            if (destination || selected != null) palette.primary else palette.outline, CircleShape))
                }
            }
        }
    }
}
