package dev.navi.setup

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import dev.navi.R
import dev.navi.ButtonState
import androidx.compose.ui.res.stringResource
import dev.navi.actions.Gesture
import dev.navi.actions.NaviAction
import dev.navi.actions.allMenuActions
import dev.navi.actions.defaultGestures
import dev.navi.overlay.Glass
import dev.navi.overlay.NaviButton

/** Containers share one edge and text inside them shares another, on every setup page. */
internal val PageEdge = 20.dp
internal val GroupInset = 16.dp

// Two corner sizes: one for containers and one for the controls inside them.
private val NaviShapes = Shapes(extraSmall = RoundedCornerShape(8.dp), small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(14.dp), large = RoundedCornerShape(24.dp), extraLarge = RoundedCornerShape(24.dp))

// Five sizes carry every page: 30 for the app name, 22 and 18 for titles, 16 for rows and 14 for support.
private val NaviType = Typography().run {
    copy(
        headlineLarge = headlineLarge.copy(fontSize = 30.sp, lineHeight = 36.sp, fontWeight = FontWeight.Medium, letterSpacing = (-0.6).sp),
        headlineSmall = headlineSmall.copy(fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.Medium, letterSpacing = (-0.3).sp),
        titleLarge = titleLarge.copy(fontSize = 18.sp, lineHeight = 24.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.sp),
        titleMedium = titleMedium.copy(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.sp),
        bodyLarge = bodyLarge.copy(fontSize = 16.sp, lineHeight = 22.sp, letterSpacing = 0.sp),
        bodyMedium = bodyMedium.copy(fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = 0.sp),
        bodySmall = bodySmall.copy(fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = 0.sp),
        labelLarge = labelLarge.copy(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.sp)
    )
}

@Composable fun NaviTheme(content: @Composable () -> Unit) {
    val base = darkColorScheme()
    MaterialTheme(colorScheme = base.copy(
        primary = colorResource(R.color.primary), onPrimary = colorResource(R.color.on_primary),
        background = colorResource(R.color.paper), onBackground = colorResource(R.color.ink),
        surface = colorResource(R.color.surface), onSurface = colorResource(R.color.ink),
        onSurfaceVariant = colorResource(R.color.muted), outlineVariant = colorResource(R.color.line),
        secondary = colorResource(R.color.primary), onSecondary = colorResource(R.color.on_primary),
        secondaryContainer = colorResource(R.color.line), onSecondaryContainer = colorResource(R.color.ink),
        surfaceContainerHigh = colorResource(R.color.surface), outline = colorResource(R.color.outline),
        surfaceContainerHighest = colorResource(R.color.raised), surfaceTint = colorResource(R.color.primary)
    ), typography = NaviType, shapes = NaviShapes, content = content)
}

@Composable internal fun SetupScreen(state: SetupState, onShow: (Boolean) -> Unit, onReduceMotion: (Boolean) -> Unit, onAssign: (Gesture, NaviAction) -> Unit, onMenu: (List<NaviAction>, Map<NaviAction, Int>) -> Unit, onAgree: () -> Unit, onSettings: () -> Unit, onAddTile: () -> Unit, onRetry: () -> Unit, onChooseApps: () -> Unit, onClose: () -> Unit, onLogoPlaced: (Rect) -> Unit = {}, showLogo: Boolean = true) {
    var disclosure by rememberSaveable { mutableStateOf(false) }
    var editingMenu by rememberSaveable { mutableStateOf(false) }
    val gestures = state.settings?.gestures ?: defaultGestures
    var editing by rememberSaveable { mutableStateOf<Gesture?>(null) }
    // Setup keeps its place while the menu editor is open.
    val scroll = rememberScrollState()
    val settings = state.settings
    if (editingMenu && settings != null) {
        BackHandler { editingMenu = false }
        MenuEditorPage(settings.menuActions, settings.menuLayout, settings.position.right,
            dismiss = { editingMenu = false }, save = { actions, layout -> onMenu(actions, layout); editingMenu = false })
        return
    }
    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
        Box(Modifier.glassBackdrop().safeDrawingPadding(), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = 600.dp).fillMaxWidth().verticalScroll(scroll)
                .padding(horizontal = PageEdge).padding(top = 12.dp, bottom = 32.dp)) {
                Row(Modifier.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Image(painterResource(R.drawable.orbital_lens), null, Modifier.size(40.dp).background(colorResource(R.color.surface), CircleShape)
                        .onGloballyPositioned { onLogoPlaced(it.boundsInRoot()) }, alpha = if (showLogo) 1f else 0f)
                    Text("Navi", modifier = Modifier.weight(1f), style = MaterialTheme.typography.headlineLarge)
                    if (state.buttonVisible) TextButton(onClick = onClose) { Text("Close setup") }
                }
                Spacer(Modifier.height(20.dp))
                StatusCard(state, onShow, { disclosure = true }, onSettings, onRetry)
                TextButton(onClick = onAddTile, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                    Text("Add to Quick Settings")
                }

                SectionHeading("Gestures")
                Group {
                    for (gesture in Gesture.entries) {
                        SettingRow(gesture.label, gestures.getValue(gesture).label, enabled = settings != null) { editing = gesture }
                        RowDivider()
                    }
                    Practice(settings?.reduceMotion == true, gestures)
                }

                SectionHeading("Menu")
                Group {
                    val menuCount = settings?.menuActions?.size ?: allMenuActions.size
                    SettingRow("Customize menu", "$menuCount of ${allMenuActions.size} shown",
                        enabled = settings != null) { editingMenu = true }
                    RowDivider()
                    val count = settings?.apps?.size ?: 0
                    SettingRow("Choose apps", if (count == 0) "None" else "$count chosen", onClick = onChooseApps)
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
                            Text("One-tap recovery", style = MaterialTheme.typography.titleMedium)
                            Text("If the button disappears, tap the tile with the exclamation mark. The ADB grant lets Navi restart its own enabled accessibility service.",
                                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    if (state.enabled && settings?.consent == true) {
                        RowDivider()
                        SettingRow("Manage accessibility access", onClick = onSettings)
                    }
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
        text = { Text("Navi uses Android’s accessibility service to place a movable button over apps and run the actions you choose, including navigation, screenshots, opening notifications, Quick Settings and Android’s power menu, and locking the screen. It handles touches on its own controls. It does not read screen content, record touches in other apps, or collect or share activity data.\n\nYou can turn off Navi in Android Accessibility settings at any time.") },
        confirmButton = { TextButton(onClick = { disclosure = false; onAgree() }) { Text("Agree and continue") } },
        dismissButton = { TextButton(onClick = { disclosure = false }) { Text("Cancel") } }
    )
}

@Composable internal fun SectionHeading(title: String, top: Dp = 28.dp) {
    Text(title, Modifier.padding(start = GroupInset, top = top, bottom = 10.dp).semantics { heading() },
        style = MaterialTheme.typography.titleLarge)
}

// Setup's groups are the overlay's frosted glass, laid flat: a faint white frost brighter at the top and a rim lit from above.
private val GroupFrost = Brush.verticalGradient(listOf(Color(0x1CFFFFFF), Color(0x0DFFFFFF)))
private val GroupRim = Brush.verticalGradient(listOf(Color(0x3DFFFFFF), Color(0x0FFFFFFF)))

/** Related rows share one frosted surface. Groups never nest. */
@Composable internal fun Group(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val shape = MaterialTheme.shapes.large
    Column(modifier.fillMaxWidth().clip(shape).background(GroupFrost).border(1.dp, GroupRim, shape), content = content)
}

/**
 * Two soft, cool glows behind every setup page. Glass reads as glass only with something behind it,
 * and these echo the light XOS's frosted panels pick up from the wallpaper.
 */
internal fun Modifier.glassBackdrop() = drawWithCache {
    val upper = Brush.radialGradient(listOf(Color(0x2B9AA9BD), Color.Transparent),
        center = Offset(size.width * .95f, size.height * .02f), radius = size.width * 1.05f)
    val lower = Brush.radialGradient(listOf(Color(0x1C7F8DA3), Color.Transparent),
        center = Offset(0f, size.height * .78f), radius = size.width * .95f)
    onDrawBehind {
        drawRect(upper)
        drawRect(lower)
    }
}

@Composable internal fun RowDivider() {
    HorizontalDivider(Modifier.padding(start = GroupInset), color = MaterialTheme.colorScheme.outlineVariant)
}

/** The one row every setting uses: a title, its current value and a chevron. */
@Composable private fun SettingRow(title: String, value: String? = null, enabled: Boolean = true, onClick: () -> Unit) {
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    Row(Modifier.fillMaxWidth().clickable(enabled = enabled, role = Role.Button, onClick = onClick)
        .heightIn(min = 56.dp).padding(horizontal = GroupInset, vertical = 10.dp).alpha(if (enabled) 1f else .38f),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        if (value != null) Text(value, Modifier.widthIn(max = 150.dp), style = MaterialTheme.typography.bodyMedium,
            color = quiet, textAlign = TextAlign.End)
        Icon(painterResource(R.drawable.forward), null, Modifier.size(18.dp), tint = quiet)
    }
}

@Composable private fun StatusCard(state: SetupState, onShow: (Boolean) -> Unit, enable: () -> Unit, settings: () -> Unit, retry: () -> Unit) {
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
    val shape = MaterialTheme.shapes.large
    // The card is the same smoked glass as the floating controls, made opaque for text.
    val fill = remember { Glass.sheet.map { Color(it) } }
    val rim = remember { Glass.rim.map { Color(it).let { c -> c.copy(alpha = c.alpha * .7f) } } }
    Column(Modifier.fillMaxWidth().clip(shape).background(Brush.linearGradient(fill)).border(1.dp, Brush.linearGradient(rim), shape)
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
        Text("Floating button", Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val dot = MaterialTheme.colorScheme.primary
            Canvas(Modifier.size(8.dp)) {
                if (working) drawCircle(dot)
                else drawCircle(dot, size.minDimension / 2 - 1.dp.toPx(), style = Stroke(1.5.dp.toPx()))
            }
            val status = if (working && state.settings?.position?.tucked == true) "Tucked" else state.status
            Text(status, style = MaterialTheme.typography.labelLarge)
        }
        Spacer(Modifier.height(12.dp))
        val name = stringResource(R.string.app_name)
        val body = when (mode) {
            ButtonState.Disabled, ButtonState.Checking -> "Give Navi accessibility access to navigate across apps. Navi does not read your screen."
            ButtonState.Paused -> "Your button is hidden. Tap the $name tile or Show button to resume."
            ButtonState.Disconnected -> "Access is on, but the service is disconnected. If the button stays hidden, open Accessibility, select $name, turn it off, wait a few seconds and turn it back on."
            ButtonState.Missing -> "Android hasn’t displayed the button. Try again. If it stays hidden, switch $name off in Accessibility, wait a few seconds and switch it back on."
            ButtonState.On -> if (state.settings?.position?.tucked == true)
                "Touch the tab or drag it inward to bring the full button back."
            else "Drag to move. Drag all the way to an edge to tuck the button, then touch the tab to restore it."
        }
        Text(body, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        if (mode == ButtonState.Disconnected && state.lastExit != null) {
            Text(state.lastExit, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodySmall)
        }
        Spacer(Modifier.height(18.dp))
        val size = Modifier.fillMaxWidth().heightIn(min = 48.dp)
        // Hiding the button is rarely wanted, so it does not get the screen's loudest control.
        if (working) OutlinedButton(onClick = act, enabled = state.settings != null, shape = MaterialTheme.shapes.small, modifier = size,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)) { Text(action) }
        else Button(onClick = act, enabled = state.settings != null, shape = MaterialTheme.shapes.small, modifier = size) { Text(action) }
        if (mode == ButtonState.Missing) {
            TextButton(onClick = settings, modifier = size) { Text("Open Accessibility settings") }
        }
    }
}

@Composable private fun Practice(reduceMotion: Boolean, gestures: Map<Gesture, NaviAction>) {
    var lastGesture by rememberSaveable(gestures) { mutableStateOf<Gesture?>(null) }
    val response = lastGesture?.let { "${it.label} recognized. ${gestures.getValue(it).label}." }
        ?: "Try a gesture here without leaving setup."
    val report by rememberUpdatedState<(Gesture) -> Unit> { lastGesture = it }
    Column(Modifier.fillMaxWidth().padding(horizontal = GroupInset).padding(top = 22.dp, bottom = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        AndroidView(factory = { context ->
            NaviButton(context, { report(it) }).apply { contentDescription = "Practice Navi button" }
        }, update = { it.reduceMotion = reduceMotion; it.gestures = gestures }, modifier = Modifier.size(dimensionResource(R.dimen.button_size)))
        Spacer(Modifier.height(12.dp))
        Text("Practice button", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(2.dp))
        Text(response, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    }
}
