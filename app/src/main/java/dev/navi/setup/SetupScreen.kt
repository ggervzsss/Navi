package dev.navi.setup

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import dev.navi.R
import dev.navi.ButtonState
import androidx.compose.ui.res.stringResource
import dev.navi.actions.RecentsLog
import dev.navi.actions.AppLauncher
import dev.navi.actions.AppShortcut
import dev.navi.actions.MenuItem
import dev.navi.actions.Gesture
import dev.navi.actions.NaviAction
import dev.navi.actions.allMenuActions
import dev.navi.actions.defaultMenuActions
import dev.navi.actions.defaultGestures
import dev.navi.overlay.NaviButton

@Composable internal fun SetupScreen(state: SetupState, log: RecentsLog, onShow: (Boolean) -> Unit, onReduceMotion: (Boolean) -> Unit, onAssign: (Gesture, NaviAction) -> Unit, onMenu: (List<MenuItem>, Map<MenuItem, Int>) -> Unit, launcher: AppLauncher, onAgree: () -> Unit, onSettings: () -> Unit, onAddTile: () -> Unit, onRetry: () -> Unit, onChooseApps: () -> Unit, onClose: () -> Unit, onTheme: (Boolean) -> Unit,
    usageAllowed: Boolean, onUsageAccess: () -> Unit, onRecents: (Boolean) -> Unit,
    onLogoPlaced: (Rect) -> Unit = {}, showLogo: Boolean = true) {
    var disclosure by rememberSaveable { mutableStateOf(false) }
    var editingMenu by rememberSaveable { mutableStateOf(false) }
    val gestures = state.settings?.gestures ?: defaultGestures
    var editing by rememberSaveable { mutableStateOf<Gesture?>(null) }
    // Setup keeps its place while the menu editor is open.
    val scroll = rememberScrollState()
    val settings = state.settings
    var diagnostics by rememberSaveable { mutableStateOf(false) }
    if (diagnostics) {
        RecentsLogPage(log, usageAllowed) { diagnostics = false }
        return
    }
    if (editingMenu && settings != null) {
        BackHandler { editingMenu = false }
        MenuEditorPage(settings.menuActions, settings.menuLayout, settings.position.right, launcher,
            dismiss = { editingMenu = false }, save = { actions, layout -> onMenu(actions, layout); editingMenu = false })
        return
    }
    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
        Box(Modifier.glassBackdrop().safeDrawingPadding(), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = 600.dp).fillMaxWidth().verticalScroll(scroll)
                .padding(horizontal = PageEdge).padding(top = 12.dp, bottom = 32.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Image(painterResource(R.drawable.orbital_lens), null, Modifier.size(60.dp).offset(x = (-8).dp)
                        .onGloballyPositioned { onLogoPlaced(it.boundsInRoot()) }, alpha = if (showLogo) 1f else 0f)
                    Text("Navi", modifier = Modifier.weight(1f).offset(x = (-16).dp), style = MaterialTheme.typography.headlineLarge)
                    ThemeSwitch(onTheme)
                    if (state.buttonVisible) IconButton(onClick = onClose, modifier = Modifier.frosted(CircleShape)) {
                        Icon(painterResource(R.drawable.close), "Close setup", Modifier.size(20.dp))
                    }
                }
                Spacer(Modifier.height(16.dp))
                StatusCard(state, onShow, { disclosure = true }, onSettings, onRetry, onAddTile, gestures)

                SectionHeading("Gestures")
                Group {
                    for (gesture in Gesture.entries) {
                        if (gesture != Gesture.SingleTap) RowDivider()
                        val action = gestures.getValue(gesture)
                        SettingRow(gesture.label, action.label, action.icon, enabled = settings != null) { editing = gesture }
                    }
                }

                SectionHeading("Menu")
                Group {
                    val menuCount = settings?.menuActions?.size ?: defaultMenuActions.size
                    val shortcuts = settings?.menuActions?.count { it is AppShortcut } ?: 0
                    val summary = if (shortcuts == 0) "$menuCount of ${allMenuActions.size} shown"
                        else "${menuCount - shortcuts} actions · $shortcuts ${if (shortcuts == 1) "app" else "apps"}"
                    SettingRow("Customize menu", summary, R.drawable.control_center,
                        enabled = settings != null) { editingMenu = true }
                    RowDivider()
                    val count = settings?.apps?.size ?: 0
                    SettingRow("Choose apps", if (count == 0) "Apps panel" else "$count in Apps panel", R.drawable.apps, onClick = onChooseApps)
                    RowDivider()
                    RecentsSwitch(settings?.showRecents, usageAllowed, onUsageAccess, onRecents)
                }

                SectionHeading("Accessibility")
                Group {
                    val reduceMotion = settings?.reduceMotion == true
                    Row(Modifier.fillMaxWidth().toggleable(value = reduceMotion, enabled = settings != null,
                        role = Role.Switch, onValueChange = onReduceMotion).heightIn(min = 56.dp)
                        .padding(horizontal = GroupInset, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Reduce motion", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                        Switch(checked = reduceMotion, onCheckedChange = null)
                    }
                    if (state.recoveryGranted) {
                        RowDivider()
                        Column(Modifier.padding(horizontal = GroupInset, vertical = 14.dp)) {
                            Text("Quick Settings switch", style = MaterialTheme.typography.titleMedium)
                            Text("Tap the tile to turn off Navi’s accessibility service and button. Tap again to restore both. Hide button keeps the service on.",
                                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    if (state.enabled && settings?.consent == true) {
                        RowDivider()
                        SettingRow("Manage accessibility access", onClick = onSettings)
                    }
                }

                SectionHeading("Diagnostics")
                Group {
                    SettingRow("Recents log", if (log.enabled.collectAsState().value) "Recording" else "Off",
                        R.drawable.recents) { diagnostics = true }
                }
            }
        }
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
        text = { Text("Navi uses Android’s accessibility service to place a movable button over apps and run the actions you choose, including navigation, screenshots, opening notifications, Quick Settings and Android’s power menu, and locking the screen. It handles touches on its own controls. On the HOT 70, you can also let Navi swipe up and hold after a missed Recent apps request, automatically or when you ask again. During the automatic check, a touch outside Navi cancels the wait. It does not read screen content or record touches in other apps. The optional recent apps list and Recents log can use separate Android usage access. Navi never shares your app history.\n\nYou can turn off Navi in Android Accessibility settings at any time.") },
        confirmButton = { TextButton(onClick = { disclosure = false; onAgree() }) { Text("Agree and continue") } },
        dismissButton = { TextButton(onClick = { disclosure = false }) { Text("Cancel") } }
    )
}

@Composable private fun RecentsSwitch(enabled: Boolean?, allowed: Boolean, request: () -> Unit, change: (Boolean) -> Unit) {
    var explain by rememberSaveable { mutableStateOf(false) }
    val checked = enabled == true && allowed
    Row(Modifier.fillMaxWidth().toggleable(value = checked, enabled = enabled != null, role = Role.Switch,
        onValueChange = { if (it && !allowed) explain = true else change(it) })
        .heightIn(min = 56.dp).padding(horizontal = GroupInset, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f)) {
            Text("Show recent apps", style = MaterialTheme.typography.bodyLarge)
            Text(if (enabled == true && !allowed) "Usage access required"
                else "Up to five apps opposite the floating controls",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = null)
    }
    if (explain) AlertDialog(onDismissRequest = { explain = false },
        title = { Text("Show recent apps?") },
        text = { Text("When you open the menu, Navi uses Android usage access to find apps you used in the last 24 hours. Your history stays on this device and Navi doesn’t save it.\n\nSelect ${stringResource(R.string.app_name)} in Usage access and allow access. You can turn the list off here at any time.") },
        confirmButton = { TextButton(onClick = { explain = false; request() }) { Text("Open usage access") } },
        dismissButton = { TextButton(onClick = { explain = false }) { Text("Cancel") } })
}

@Composable internal fun SectionHeading(title: String, top: Dp = 22.dp) {
    Text(title, Modifier.padding(start = 6.dp, top = top, bottom = 10.dp).semantics { heading() },
        style = MaterialTheme.typography.titleLarge)
}

@Composable internal fun RowDivider() {
    HorizontalDivider(Modifier.padding(start = GroupInset), color = MaterialTheme.colorScheme.outlineVariant)
}

/** The one row every setting uses: a title, its current value and a chevron. */
@Composable private fun SettingRow(title: String, value: String? = null, icon: Int? = null, enabled: Boolean = true, onClick: () -> Unit) {
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    Row(Modifier.fillMaxWidth().clickable(enabled = enabled, role = Role.Button, onClick = onClick)
        .heightIn(min = 56.dp).padding(horizontal = GroupInset, vertical = 10.dp).alpha(if (enabled) 1f else .38f),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (icon != null) Box(Modifier.size(34.dp).background(MaterialTheme.colorScheme.onSurface.copy(alpha = .065f), CircleShape),
            contentAlignment = Alignment.Center) {
            Icon(painterResource(icon), null, Modifier.size(19.dp))
        }
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        if (value != null) Text(value, Modifier.widthIn(max = 150.dp), style = MaterialTheme.typography.bodyMedium,
            color = quiet, textAlign = TextAlign.End)
        Icon(painterResource(R.drawable.forward), null, Modifier.size(18.dp), tint = quiet)
    }
}

@Composable private fun ThemeSwitch(onTheme: (Boolean) -> Unit) {
    val dark = isSystemInDarkTheme()
    Row(Modifier.frosted(CircleShape).selectableGroup()) {
        for (night in listOf(false, true)) {
            val selected = dark == night
            Box(Modifier.size(48.dp).clip(CircleShape).selectable(selected, role = Role.RadioButton,
                onClick = { if (!selected) onTheme(night) }).padding(4.dp)
                .background(if (selected) MaterialTheme.colorScheme.primary else Color.Transparent, CircleShape),
                contentAlignment = Alignment.Center) {
                Icon(painterResource(if (night) R.drawable.moon else R.drawable.brightness),
                    if (night) "Dark mode" else "Light mode", Modifier.size(21.dp),
                    tint = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface)
            }
        }
    }
}

@Composable private fun StatusCard(state: SetupState, onShow: (Boolean) -> Unit, enable: () -> Unit,
    settings: () -> Unit, retry: () -> Unit, addTile: () -> Unit, gestures: Map<Gesture, NaviAction>) {
    val mode = state.mode
    val working = mode == ButtonState.On
    val action = when (mode) {
        ButtonState.Disabled, ButtonState.Checking -> "Enable in Android Settings"
        ButtonState.Paused -> "Show button"
        ButtonState.Disconnected -> "Open Accessibility settings"
        ButtonState.Missing -> "Retry button"
        ButtonState.On -> "Hide button"
    }
    val act = {
        when (mode) {
            ButtonState.Disabled, ButtonState.Checking -> enable()
            ButtonState.Paused -> onShow(true)
            ButtonState.Disconnected -> settings()
            ButtonState.Missing -> retry()
            ButtonState.On -> onShow(false)
        }
    }
    var lastGesture by remember(gestures) { mutableStateOf<Gesture?>(null) }
    LaunchedEffect(lastGesture) {
        if (lastGesture != null) {
            kotlinx.coroutines.delay(2400)
            lastGesture = null
        }
    }
    val accent = colorResource(R.color.accent)
    val glow = colorResource(R.color.glow)
    Column(Modifier.fillMaxWidth().frosted(MaterialTheme.shapes.extraLarge)
        .drawWithCache {
            // The practice lens sits inside a broad reflection that falls away behind the text.
            val center = Offset(size.width - 66.dp.toPx(), 64.dp.toPx())
            val radius = 142.dp.toPx()
            val light = Brush.radialGradient(colorStops = arrayOf(
                0f to glow.copy(alpha = .83f), .45f to glow.copy(alpha = .26f),
                .52f to Color.White.copy(alpha = .24f), .53f to Color.White.copy(alpha = .04f),
                .77f to glow.copy(alpha = .12f), .78f to Color.White.copy(alpha = .27f),
                1f to Color.White.copy(alpha = 0f)), center = center, radius = radius)
            onDrawBehind { drawCircle(light, radius, center) }
        }.padding(horizontal = dimensionResource(R.dimen.panel_padding)).padding(top = 18.dp, bottom = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(Modifier.weight(1f)) {
                Text("Floating button", Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Canvas(Modifier.size(9.dp)) {
                        if (working) drawCircle(accent)
                        else drawCircle(accent, size.minDimension / 2 - 1.dp.toPx(), style = Stroke(1.5.dp.toPx()))
                    }
                    val status = if (working && state.settings?.position?.tucked == true) "Tucked" else state.status
                    Text(status, style = MaterialTheme.typography.labelLarge, color = accent)
                }
            }
            Practice(state.settings?.reduceMotion == true, gestures) { lastGesture = it }
        }
        Spacer(Modifier.height(10.dp))
        val name = stringResource(R.string.app_name)
        val body = when (mode) {
            ButtonState.Disabled, ButtonState.Checking -> if (state.settings?.offFromTile == true && state.recoveryGranted)
                "Navi is off. Tap the $name tile to restore accessibility access and the floating button."
            else "Allow accessibility access to navigate across apps. Navi doesn’t read your screen."
            ButtonState.Paused -> "The accessibility service is still on. Tap Show button to resume or use the tile to turn Navi off."
            ButtonState.Disconnected -> "Access is on, but the service is disconnected. If the button stays hidden, open Accessibility, select $name, turn it off, wait a few seconds and turn it back on."
            ButtonState.Missing -> "Android hasn’t displayed the button. Try again. If it stays hidden, switch $name off in Accessibility, wait a few seconds and switch it back on."
            ButtonState.On -> if (state.settings?.position?.tucked == true)
                "Touch the tab or drag it inward to bring the full button back."
            else "Drag to move the button. Drag to the screen edge to tuck it away."
        }
        val feedback = lastGesture?.let { "${it.label} recognized. ${gestures.getValue(it).label}." }
        Text(feedback ?: body, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, minLines = 2,
            color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        if (mode == ButtonState.Disconnected && state.lastExit != null) {
            Text(state.lastExit, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodySmall)
        }
        Spacer(Modifier.height(16.dp))
        val size = Modifier.fillMaxWidth().heightIn(min = 48.dp)
        // Hiding the button is rarely wanted, so it does not get the screen's loudest control.
        if (working) OutlinedButton(onClick = act, enabled = state.settings != null, shape = MaterialTheme.shapes.small, modifier = size,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)) { Text(action) }
        else Button(onClick = act, enabled = state.settings != null, shape = MaterialTheme.shapes.small, modifier = size) { Text(action) }
        if (mode == ButtonState.Missing) {
            TextButton(onClick = settings, modifier = size) { Text("Open Accessibility settings") }
        }
        TextButton(onClick = addTile, modifier = size) {
            Icon(painterResource(R.drawable.plus), null, Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Add to Quick Settings")
        }
    }
}

@Composable private fun Practice(reduceMotion: Boolean, gestures: Map<Gesture, NaviAction>, onGesture: (Gesture) -> Unit) {
    val report by rememberUpdatedState(onGesture)
    Column(Modifier.widthIn(max = 100.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        AndroidView(factory = { context ->
            NaviButton(context, { report(it) }).apply { contentDescription = "Practice Navi button" }
        }, update = { it.reduceMotion = reduceMotion; it.gestures = gestures }, modifier = Modifier.size(72.dp))
        Text("Practice button", style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center)
    }
}
