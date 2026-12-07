package dev.navi.setup

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.triStateToggleable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import dev.navi.R
import dev.navi.actions.Gesture
import dev.navi.actions.NaviAction
import dev.navi.actions.allMenuActions
import dev.navi.actions.defaultGestures
import dev.navi.overlay.NaviButton

@Composable fun NaviTheme(content: @Composable () -> Unit) {
    val base = darkColorScheme()
    MaterialTheme(colorScheme = base.copy(
        primary = colorResource(R.color.primary), onPrimary = colorResource(R.color.on_primary),
        background = colorResource(R.color.paper), onBackground = colorResource(R.color.ink),
        surface = colorResource(R.color.surface), onSurface = colorResource(R.color.ink),
        onSurfaceVariant = colorResource(R.color.muted), outlineVariant = colorResource(R.color.line),
        secondary = colorResource(R.color.primary), onSecondary = colorResource(R.color.on_primary),
        secondaryContainer = colorResource(R.color.line), onSecondaryContainer = colorResource(R.color.ink),
        surfaceContainerHigh = colorResource(R.color.surface), outline = Color(0xFF797A80),
        surfaceContainerHighest = Color(0xFF35363B), surfaceTint = colorResource(R.color.primary)
    ), content = content)
}

@Composable internal fun SetupScreen(state: SetupState, onShow: (Boolean) -> Unit, onReduceMotion: (Boolean) -> Unit, onAssign: (Gesture, NaviAction) -> Unit, onMenuActions: (List<NaviAction>) -> Unit, onMenuLayout: (Map<NaviAction, Int>) -> Unit, onAgree: () -> Unit, onSettings: () -> Unit, onFavorites: () -> Unit, onClose: () -> Unit, onLogoPlaced: (Rect) -> Unit = {}, showLogo: Boolean = true) {
    var disclosure by rememberSaveable { mutableStateOf(false) }
    var editingLayout by rememberSaveable { mutableStateOf(false) }
    var editingMenu by rememberSaveable { mutableStateOf(false) }
    val gestures = state.settings?.gestures ?: defaultGestures
    var editing by rememberSaveable { mutableStateOf<Gesture?>(null) }
    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
        Box(Modifier.safeDrawingPadding(), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = 600.dp).fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp).padding(top = 16.dp, bottom = 28.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Image(painterResource(R.drawable.orbital_lens), null, Modifier.size(43.dp).background(Color(0xFF232428), CircleShape)
                        .onGloballyPositioned { onLogoPlaced(it.boundsInRoot()) }, alpha = if (showLogo) 1f else 0f)
                    Text("Navi", modifier = Modifier.weight(1f), style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Medium, letterSpacing = (-1).sp)
                    if (state.buttonVisible) TextButton(onClick = onClose) { Text("Close setup") }
                }
                Spacer(Modifier.height(20.dp))
                StatusCard(state, onShow, { disclosure = true }, onSettings)
                Spacer(Modifier.height(26.dp))
                SectionHeading("Gestures")
                Spacer(Modifier.height(4.dp))
                for (gesture in Gesture.entries) {
                    if (gesture != Gesture.SingleTap) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    GestureRow(gesture, gestures.getValue(gesture), state.settings != null) { editing = gesture }
                }
                Spacer(Modifier.height(16.dp))
                Practice(state.settings?.reduceMotion == true, gestures)
                Spacer(Modifier.height(14.dp))
                val menuCount = state.settings?.menuActions?.size ?: allMenuActions.size
                SettingsLink("Open menu actions", "$menuCount of ${allMenuActions.size} selected",
                    enabled = state.settings != null) { editingMenu = true }
                Spacer(Modifier.height(8.dp))
                SettingsLink("Menu layout", if (state.settings?.menuLayout.isNullOrEmpty()) "Automatic" else "Custom",
                    enabled = state.settings != null) { editingLayout = true }
                Spacer(Modifier.height(8.dp))
                val count = state.settings?.favorites?.size ?: 0
                SettingsLink("Favorite apps", if (count == 0) "Choose apps for the controls menu" else "$count saved",
                    onClick = onFavorites)
                val reduceMotion = state.settings?.reduceMotion == true
                Row(Modifier.fillMaxWidth().toggleable(value = reduceMotion, enabled = state.settings != null,
                    role = Role.Switch, onValueChange = onReduceMotion).padding(vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text("Reduce motion", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                    Switch(checked = reduceMotion, onCheckedChange = null)
                }
                if (state.enabled && state.settings?.consent == true) {
                    TextButton(onClick = onSettings) { Text("Manage accessibility access") }
                }
            }
        }
    }
    if (editingLayout) state.settings?.let { settings ->
        MenuLayoutDialog(settings.menuActions, settings.menuLayout, settings.position.right,
            dismiss = { editingLayout = false }, save = { onMenuLayout(it); editingLayout = false })
    }
    if (editingMenu) state.settings?.let { settings ->
        MenuActionsDialog(settings.menuActions, dismiss = { editingMenu = false }, save = {
            onMenuActions(it)
            editingMenu = false
        })
    }
    editing?.let { gesture ->
        AlertDialog(onDismissRequest = { editing = null },
            title = { Text(gesture.label) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()).selectableGroup()) {
                    for (action in NaviAction.entries) {
                        val selected = gestures.getValue(gesture) == action
                        Row(Modifier.fillMaxWidth().selectable(selected, role = Role.RadioButton, onClick = {
                            onAssign(gesture, action)
                            editing = null
                        }).heightIn(min = 48.dp).padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            RadioButton(selected, onClick = null)
                            Column {
                                Text(action.label, style = MaterialTheme.typography.bodyLarge)
                                action.detail?.let { Text(it, style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant) }
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { editing = null }) { Text("Cancel") } })
    }
    if (disclosure) AlertDialog(
        onDismissRequest = { disclosure = false }, title = { Text("Allow accessibility access?") },
        text = { Text("Navi uses Android’s accessibility service to place a movable button over apps and run the actions you choose, including navigation, screenshots, opening Android’s power menu and locking the screen. It handles touches on its own controls. It does not read screen content, record touches in other apps, or collect or share activity data.\n\nYou can turn off Navi in Android Accessibility settings at any time.") },
        confirmButton = { TextButton(onClick = { disclosure = false; onAgree() }) { Text("Agree and continue") } },
        dismissButton = { TextButton(onClick = { disclosure = false }) { Text("Cancel") } }
    )
}

@Composable private fun SettingsLink(title: String, summary: String, enabled: Boolean = true, onClick: () -> Unit) {
    Surface(onClick = onClick, enabled = enabled, shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(summary, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            }
            Icon(painterResource(R.drawable.forward), null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable private fun MenuActionsDialog(initial: List<NaviAction>, dismiss: () -> Unit, save: (List<NaviAction>) -> Unit) {
    var draft by rememberSaveable { mutableStateOf(initial) }
    val allState = when (draft.size) {
        0 -> ToggleableState.Off
        allMenuActions.size -> ToggleableState.On
        else -> ToggleableState.Indeterminate
    }
    AlertDialog(onDismissRequest = dismiss, title = { Text("Open menu actions") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Text("Choose at least one action to show in the floating menu.", style = MaterialTheme.typography.bodyMedium)
            Row(Modifier.fillMaxWidth().triStateToggleable(allState, role = Role.Checkbox, onClick = {
                draft = if (allState == ToggleableState.On) emptyList() else allMenuActions
            }).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TriStateCheckbox(allState, onClick = null)
                Text("Select all", fontWeight = FontWeight.Medium)
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            for (action in allMenuActions) {
                val checked = action in draft
                Row(Modifier.fillMaxWidth().toggleable(checked, role = Role.Checkbox, onValueChange = { include ->
                    draft = if (include) draft + action else draft - action
                }).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Checkbox(checked, onCheckedChange = null)
                    Text(action.label)
                }
            }
        }
    }, confirmButton = {
        TextButton(enabled = draft.isNotEmpty(), onClick = { save(draft) }) { Text("Save") }
    }, dismissButton = { TextButton(onClick = dismiss) { Text("Cancel") } })
}

@Composable private fun StatusCard(state: SetupState, onShow: (Boolean) -> Unit, enable: () -> Unit, settings: () -> Unit) {
    val enabled = state.enabled && state.settings?.consent == true
    val paused = state.settings?.showButton == false
    val action = when {
        !enabled -> "Enable in Android Settings"
        paused -> "Show button"
        !state.buttonVisible -> "Open Android Settings"
        else -> "Hide button"
    }
    val shape = RoundedCornerShape(dimensionResource(R.dimen.panel_radius))
    Column(Modifier.fillMaxWidth().clip(shape)
        .background(Brush.linearGradient(listOf(Color(0xFF333439), Color(0xFF202125), Color(0xFF17181B))))
        .border(1.dp, Brush.linearGradient(listOf(Color(0xFF808187), Color(0xFF36373A), Color(0xFF525358))), shape)
        .drawWithCache {
            // A softly lit orbital horizon links setup to the launcher's silver lens.
            val radius = size.width * .54f
            val center = Offset(size.width * 1.09f, -radius * .48f)
            val light = Brush.radialGradient(colorStops = arrayOf(
                0f to Color(0x005D5E63), .88f to Color(0x105D5E63),
                .982f to Color(0x586E7077), .994f to Color(0xBBE1E2E5),
                1f to Color(0x30696A70)), center = center, radius = radius)
            onDrawBehind { drawCircle(light, radius, center) }
        }.padding(dimensionResource(R.dimen.panel_padding))) {
        Text("Floating button", style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Medium, letterSpacing = (-0.7).sp, color = colorResource(R.color.on_card))
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            val accent = colorResource(R.color.accent)
            Canvas(Modifier.size(8.dp)) {
                if (state.status == "On") drawCircle(accent)
                else drawCircle(accent, size.minDimension / 2 - 1.dp.toPx(), style = Stroke(1.5.dp.toPx()))
            }
            val status = if (state.status == "On" && state.settings?.position?.tucked == true) "Tucked" else state.status
            Text(status, color = colorResource(R.color.card_soft), style = MaterialTheme.typography.labelLarge)
        }
        Spacer(Modifier.height(14.dp))
        val body = when {
            !enabled -> "Give Navi accessibility access to navigate across apps. Navi does not read your screen."
            state.settings?.position?.tucked == true && !paused && state.buttonVisible -> "Touch the tab or drag it inward to bring the full button back."
            paused -> "Your button is hidden. Show it to pick up where you left off."
            !state.connected -> "Android is reconnecting Navi. If the button stays hidden, turn Navi off and on in Accessibility settings."
            !state.buttonVisible -> "Navi is connected, but Android hasn’t displayed the button."
            else -> "Drag to move. Drag all the way to an edge to tuck the button, then touch the tab to restore it."
        }
        Text(body, color = colorResource(R.color.on_card), style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(16.dp))
        Button(onClick = {
            when {
                !enabled -> enable()
                paused -> onShow(true)
                !state.buttonVisible -> settings()
                else -> onShow(false)
            }
        }, enabled = state.settings != null, shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            colors = ButtonDefaults.buttonColors(containerColor = colorResource(R.color.accent), contentColor = colorResource(R.color.on_accent))) {
            Text(action, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable private fun SectionHeading(title: String) {
    Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
}

@Composable private fun GestureRow(gesture: Gesture, action: NaviAction, enabled: Boolean, edit: () -> Unit) {
    val ink = MaterialTheme.colorScheme.primary
    Row(Modifier.fillMaxWidth().clickable(enabled = enabled, role = Role.Button, onClick = edit)
        .heightIn(min = 55.dp).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(32.dp).background(ink.copy(alpha = 0.09f), CircleShape), contentAlignment = Alignment.Center) {
            Icon(painterResource(action.icon), null, Modifier.size(20.dp), tint = ink)
        }
        Text(gesture.label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
        Text(action.label, Modifier.widthIn(max = 120.dp), style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Icon(painterResource(R.drawable.forward), null, Modifier.size(16.dp), tint = ink)
    }
}

@Composable private fun Practice(reduceMotion: Boolean, gestures: Map<Gesture, NaviAction>) {
    var lastGesture by rememberSaveable(gestures) { mutableStateOf<Gesture?>(null) }
    val response = lastGesture?.let { "${it.label} recognized. ${gestures.getValue(it).label}." }
        ?: "Try a gesture here without leaving setup."
    val report by rememberUpdatedState<(Gesture) -> Unit> { lastGesture = it }
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.surface)
        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp)).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Column(Modifier.weight(1f)) {
            Text("Practice button", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(3.dp))
            Text(response, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        AndroidView(factory = { context ->
            NaviButton(context, { report(it) }).apply { contentDescription = "Practice Navi button" }
        }, update = { it.reduceMotion = reduceMotion; it.gestures = gestures }, modifier = Modifier.size(dimensionResource(R.dimen.button_size)))
    }
}
