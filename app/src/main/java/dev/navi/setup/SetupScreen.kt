package dev.navi.setup

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import dev.navi.R
import dev.navi.overlay.Command
import dev.navi.overlay.NaviButton

@Composable fun NaviTheme(content: @Composable () -> Unit) {
    val base = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()
    MaterialTheme(colorScheme = base.copy(
        primary = colorResource(R.color.primary), onPrimary = colorResource(R.color.on_primary),
        background = colorResource(R.color.paper), onBackground = colorResource(R.color.ink),
        surface = colorResource(R.color.surface), onSurface = colorResource(R.color.ink),
        onSurfaceVariant = colorResource(R.color.muted), outlineVariant = colorResource(R.color.line),
        surfaceContainerHigh = colorResource(R.color.surface)
    ), content = content)
}

@Composable internal fun SetupScreen(state: SetupState, onShow: (Boolean) -> Unit, onAgree: () -> Unit, onSettings: () -> Unit, onFavorites: () -> Unit) {
    var disclosure by rememberSaveable { mutableStateOf(false) }
    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
        Box(Modifier.safeDrawingPadding(), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = 600.dp).fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp).padding(top = 16.dp, bottom = 28.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(painterResource(R.drawable.launcher), null, Modifier.size(34.dp), tint = Color.Unspecified)
                    Text("Navi", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, letterSpacing = (-1).sp)
                }
                Spacer(Modifier.height(20.dp))
                StatusCard(state, onShow, { disclosure = true }, onSettings)
                Spacer(Modifier.height(26.dp))
                SectionHeading("Gestures")
                Spacer(Modifier.height(4.dp))
                GestureRow(Command.Back, "Single tap", "Back")
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                GestureRow(Command.Recents, "Double tap", "Recent apps")
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                GestureRow(Command.OpenMenu, "Long press", "Controls menu")
                Spacer(Modifier.height(16.dp))
                Practice()
                Spacer(Modifier.height(14.dp))
                Surface(onClick = onFavorites, shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Favorite apps", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            val count = state.settings?.favorites?.size ?: 0
                            Text(if (count == 0) "Choose apps for the controls menu" else "$count saved",
                                color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                        }
                        Icon(painterResource(R.drawable.forward), null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.primary)
                    }
                }
                if (state.enabled && state.settings?.consent == true) {
                    TextButton(onClick = onSettings) { Text("Manage accessibility access") }
                }
            }
        }
    }
    if (disclosure) AlertDialog(
        onDismissRequest = { disclosure = false }, title = { Text("Allow accessibility access?") },
        text = { Text("Navi uses Android’s accessibility service to place a movable button over apps and run Back or Recent apps when you use it. It handles touches on its own controls. It does not read screen content, record touches in other apps, or collect or share activity data.\n\nYou can turn off Navi in Android Accessibility settings at any time.") },
        confirmButton = { TextButton(onClick = { disclosure = false; onAgree() }) { Text("Agree and continue") } },
        dismissButton = { TextButton(onClick = { disclosure = false }) { Text("Cancel") } }
    )
}

@Composable private fun StatusCard(state: SetupState, onShow: (Boolean) -> Unit, enable: () -> Unit, settings: () -> Unit) {
    val enabled = state.enabled && state.settings?.consent == true
    val paused = state.settings?.showButton == false
    val action = when {
        !enabled -> "Enable in Android Settings"
        paused -> "Show button"
        !state.connected -> "Open Android Settings"
        else -> "Hide button"
    }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(dimensionResource(R.dimen.panel_radius)))
        .background(colorResource(R.color.card)).padding(dimensionResource(R.dimen.panel_padding))) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Column(Modifier.weight(1f)) {
                Text("Floating button", fontSize = 26.sp, lineHeight = 31.sp, fontWeight = FontWeight.SemiBold,
                    letterSpacing = (-0.7).sp, color = colorResource(R.color.on_card))
                Spacer(Modifier.height(7.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    val accent = colorResource(R.color.accent)
                    Canvas(Modifier.size(9.dp)) {
                        if (state.status == "On") drawCircle(accent)
                        else drawCircle(accent, size.minDimension / 2 - 1.dp.toPx(), style = Stroke(1.5.dp.toPx()))
                    }
                    Text(state.status, color = colorResource(R.color.card_soft), style = MaterialTheme.typography.labelLarge)
                }
            }
            PlacementDiagram()
        }
        Spacer(Modifier.height(14.dp))
        val body = when {
            !enabled -> "Give Navi accessibility access to navigate across apps. Navi does not read your screen."
            paused -> "Your button is hidden. Show it to pick up where you left off."
            !state.connected -> "Android is reconnecting Navi. If the button stays hidden, turn Navi off and on in Accessibility settings."
            else -> "Drag the button to either edge. Navi remembers where you leave it."
        }
        Text(body, color = colorResource(R.color.on_card), style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(16.dp))
        Button(onClick = {
            when {
                !enabled -> enable()
                paused -> onShow(true)
                !state.connected -> settings()
                else -> onShow(false)
            }
        }, enabled = state.settings != null, shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            colors = ButtonDefaults.buttonColors(containerColor = colorResource(R.color.accent), contentColor = colorResource(R.color.on_accent))) {
            Text(action, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable private fun PlacementDiagram() {
    val line = colorResource(R.color.card_soft)
    val dot = colorResource(R.color.accent)
    val ink = colorResource(R.color.on_accent)
    Canvas(Modifier.size(46.dp, 62.dp)) {
        val u = size.width / 46f
        drawRoundRect(line, Offset(6*u, 2*u), Size(33*u, 58*u), androidx.compose.ui.geometry.CornerRadius(6*u), style = Stroke(1.6f*u))
        drawLine(line, Offset(18*u, 7*u), Offset(26*u, 7*u), 2*u, StrokeCap.Round)
        drawLine(line, Offset(19*u, 55*u), Offset(26*u, 55*u), 1.6f*u, StrokeCap.Round)
        drawCircle(dot, 8*u, Offset(36*u, 37*u))
        drawPath(Path().apply { moveTo(32*u,40*u); lineTo(35*u,35*u); lineTo(37*u,38*u); lineTo(40*u,33*u) }, ink, style = Stroke(1.5f*u, cap = StrokeCap.Round))
    }
}

@Composable private fun SectionHeading(title: String) {
    Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
}

@Composable private fun GestureRow(command: Command, gesture: String, action: String) {
    val ink = MaterialTheme.colorScheme.primary
    Row(Modifier.fillMaxWidth().heightIn(min = 55.dp).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(32.dp).background(ink.copy(alpha = 0.09f), CircleShape), contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(20.dp)) {
                val u = size.width / 24f
                val stroke = Stroke(1.7f*u, cap = StrokeCap.Round)
                when (command) {
                    Command.Back -> {
                        drawLine(ink, Offset(4*u,12*u), Offset(20*u,12*u), stroke.width, StrokeCap.Round)
                        drawPath(Path().apply { moveTo(11*u,5*u); lineTo(4*u,12*u); lineTo(11*u,19*u) }, ink, style = stroke)
                    }
                    Command.Recents -> {
                        drawRect(ink, Offset(8*u,6*u), Size(12*u,14*u), style = stroke)
                        drawLine(ink, Offset(4*u,4*u), Offset(4*u,16*u), stroke.width, StrokeCap.Round)
                    }
                    Command.OpenMenu -> for (y in listOf(7,12,17)) drawLine(ink, Offset(4*u,y*u), Offset(20*u,y*u), stroke.width, StrokeCap.Round)
                }
            }
        }
        Text(gesture, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
        Text(action, Modifier.widthIn(max = 120.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable private fun Practice() {
    var response by rememberSaveable { mutableStateOf("Try a gesture here without leaving setup.") }
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.surface)
        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp)).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Column(Modifier.weight(1f)) {
            Text("Practice button", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(3.dp))
            Text(response, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        AndroidView(factory = { context ->
            NaviButton(context, { response = when (it) {
                Command.Back -> "Single tap recognized. Back."
                Command.Recents -> "Double tap recognized. Recent apps."
                Command.OpenMenu -> "Long press recognized. Controls menu."
            } }).apply { contentDescription = "Practice Navi button" }
        }, modifier = Modifier.size(dimensionResource(R.dimen.button_size)))
    }
}
