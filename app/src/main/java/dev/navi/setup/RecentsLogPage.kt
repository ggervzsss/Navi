package dev.navi.setup

import android.content.ClipData
import android.content.ClipboardManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import dev.navi.R
import dev.navi.actions.LOG_LIMIT
import dev.navi.actions.RecentsLog
import dev.navi.actions.RecoveryMode
import dev.navi.actions.supportsRecentsRecovery

private val recoveryOptions = listOf(
    Triple(RecoveryMode.Retry, "Retry missed requests",
        "Repeat the command once if the app stays in front. Late data can cause an extra toggle."),
    Triple(RecoveryMode.Swipe, "Swipe on second request",
        "If nothing opens, wait 2 seconds and ask again within 6 seconds to swipe up and hold."),
    Triple(RecoveryMode.AutoSwipe, "Swipe automatically",
        "If the app stays in front for about 2 seconds, Navi swipes up and holds once. A new touch cancels the wait. Late data can interrupt a touch.")
)

@Composable internal fun RecentsLogPage(log: RecentsLog, usageAllowed: Boolean, close: () -> Unit) {
    BackHandler(onBack = close)
    val enabled by log.enabled.collectAsState()
    val lines by log.entries.collectAsState()
    val context = LocalContext.current
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
        Box(Modifier.glassBackdrop().safeDrawingPadding(), contentAlignment = Alignment.TopCenter) {
            LazyColumn(Modifier.widthIn(max = 600.dp).fillMaxWidth(),
                contentPadding = PaddingValues(start = PageEdge, end = PageEdge, top = 12.dp, bottom = 32.dp)) {
                item {
                    Row(Modifier.offset(x = (-12).dp), verticalAlignment = Alignment.CenterVertically) {
                        ToolButton(R.drawable.back, "Back to setup", true, close)
                        Text("Recents log", style = MaterialTheme.typography.headlineSmall,
                            modifier = Modifier.semantics { heading() })
                    }
                    Spacer(Modifier.height(12.dp))
                    Group {
                        Row(Modifier.fillMaxWidth().toggleable(enabled, role = Role.Switch, onValueChange = log::enable)
                            .padding(horizontal = GroupInset, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("Record Recents attempts", Modifier.weight(1f))
                            Switch(checked = enabled, onCheckedChange = null)
                        }
                        Text("Keeps the last $LOG_LIMIT events on this phone, including times, Navi gestures, menu activity and Android’s replies. No app names or screen content.",
                            Modifier.padding(horizontal = GroupInset).padding(bottom = 14.dp),
                            style = MaterialTheme.typography.bodyMedium, color = quiet)
                    }
                    if (supportsRecentsRecovery) {
                        val mode by log.recovery.collectAsState()
                        Spacer(Modifier.height(12.dp))
                        Group {
                            for ((option, title, detail) in recoveryOptions) {
                                val selected = mode == option
                                Row(Modifier.fillMaxWidth().toggleable(selected, enabled = usageAllowed || selected,
                                    role = Role.Switch, onValueChange = { log.setRecovery(if (it) option else RecoveryMode.Off) })
                                    .padding(horizontal = GroupInset, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text(title, Modifier.weight(1f))
                                    Switch(checked = selected, enabled = usageAllowed || selected, onCheckedChange = null)
                                }
                                Text(detail,
                                    Modifier.padding(horizontal = GroupInset).padding(bottom = 12.dp),
                                    style = MaterialTheme.typography.bodyMedium, color = quiet)
                            }
                            Text("Choose one option. All need Usage access and the stock launcher. Navi checks up to two minutes of local activity, even with recording off.",
                                Modifier.padding(horizontal = GroupInset).padding(bottom = 14.dp),
                                style = MaterialTheme.typography.bodyMedium, color = quiet)
                        }
                    }
                    Text("With Usage access, each log entry checks for a launcher transition for up to 1.5 seconds or until the next request. A possible miss is only a hint.",
                        Modifier.padding(vertical = 14.dp), style = MaterialTheme.typography.bodyMedium, color = quiet)
                    if (enabled) OutlinedButton(onClick = { log.record("User reported a miss") },
                        modifier = Modifier.fillMaxWidth()) { Text("Mark a missed attempt") }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Events", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                        TextButton(onClick = {
                            context.getSystemService(ClipboardManager::class.java)
                                .setPrimaryClip(ClipData.newPlainText("Navi Recents log", log.report()))
                            if (Build.VERSION.SDK_INT < 33)
                                Toast.makeText(context, "Log copied", Toast.LENGTH_SHORT).show()
                        }, enabled = lines.isNotEmpty()) { Text("Copy log") }
                        TextButton(onClick = log::clear, enabled = lines.isNotEmpty()) { Text("Clear") }
                    }
                    if (lines.isEmpty()) Text("No events yet", color = quiet, style = MaterialTheme.typography.bodyMedium)
                }
                items(lines) { line ->
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Column(Modifier.padding(vertical = 10.dp)) {
                        Text(line.substringBefore("  "), color = quiet, style = MaterialTheme.typography.bodySmall)
                        Text(line.substringAfter("  "), style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        }
    }
}
