package dev.navi.setup

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.navi.R
import dev.navi.actions.AppLauncher
import dev.navi.preferences.AppShortcut
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Choose which installed apps the floating menu's Apps control shows, and in what order. The chosen
 * apps lead the page as a reorderable list. Every launchable app follows as an icon grid: tap to add or remove.
 */
@Composable internal fun AppPicker(
    saved: List<AppShortcut>, available: List<AppShortcut>?, launcher: AppLauncher, onDone: () -> Unit,
    toggle: (AppShortcut, Boolean) -> Unit, reorder: (String, Int) -> Unit
) {
    var query by rememberSaveable { mutableStateOf("") }
    val selected = remember(saved) { saved.map { it.id }.toSet() }
    val installed = remember(available) { available?.associateBy { it.id } }
    val matches = remember(available, query) {
        available.orEmpty().filter { it.label.contains(query, true) || it.packageName.contains(query, true) }
    }
    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
        Box(Modifier.glassBackdrop().safeDrawingPadding(), contentAlignment = Alignment.TopCenter) {
            LazyVerticalGrid(GridCells.Adaptive(80.dp), Modifier.widthIn(max = 600.dp).fillMaxWidth(),
                contentPadding = PaddingValues(start = PageEdge, end = PageEdge, bottom = 32.dp, top = 12.dp)) {
                item(key = "title", span = { GridItemSpan(maxLineSpan) }) {
                    Column {
                        // The back arrow hangs into the margin so its glyph sits on the page edge.
                        Row(Modifier.offset(x = (-12).dp).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                            ToolButton(R.drawable.back, "Back to setup", true, onDone)
                            Text("Choose apps", style = MaterialTheme.typography.headlineSmall,
                                modifier = Modifier.semantics { heading() })
                        }
                        Text("Chosen apps appear as icons when you open Apps from the floating menu. Tap one there to launch it.",
                            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 4.dp))
                        SectionHeading(if (saved.isEmpty()) "In your menu" else "In your menu · ${saved.size}", top = 20.dp)
                    }
                }
                item(key = "chosen", span = { GridItemSpan(maxLineSpan) }) {
                    Group {
                        if (saved.isEmpty()) Text("Tap apps below to add them.", style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = GroupInset, vertical = 16.dp))
                        for ((index, app) in saved.withIndex()) {
                            if (index > 0) RowDivider()
                            val missing = installed != null && app.id !in installed
                            Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(start = GroupInset, end = 4.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                AppIcon(app, launcher, 36.dp, Modifier.alpha(if (missing) .38f else 1f))
                                Column(Modifier.weight(1f).padding(start = 14.dp)) {
                                    Text(installed?.get(app.id)?.label ?: app.label, style = MaterialTheme.typography.bodyLarge,
                                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    if (missing) Text("Unavailable", style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.error)
                                }
                                ToolButton(R.drawable.up, "Move ${app.label} up", index > 0) { reorder(app.id, -1) }
                                ToolButton(R.drawable.down, "Move ${app.label} down", index < saved.lastIndex) { reorder(app.id, 1) }
                                ToolButton(R.drawable.remove, "Remove ${app.label}", true) { toggle(app, false) }
                            }
                        }
                    }
                }
                item(key = "search", span = { GridItemSpan(maxLineSpan) }) {
                    Column {
                        SectionHeading("All apps")
                        OutlinedTextField(query, { query = it }, label = { Text("Search installed apps") }, singleLine = true,
                            shape = MaterialTheme.shapes.small,
                            colors = OutlinedTextFieldDefaults.colors(unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                                focusedContainerColor = MaterialTheme.colorScheme.surface, unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp))
                        if (available == null || matches.isEmpty()) Text(if (available == null) "Loading apps…" else "No matching apps.",
                            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 8.dp))
                    }
                }
                items(matches, key = { "app/${it.id}" }) { app ->
                    val chosen = app.id in selected
                    Column(Modifier.clip(MaterialTheme.shapes.medium)
                        .toggleable(chosen, role = Role.Checkbox) { toggle(app, it) }
                        .padding(vertical = 10.dp, horizontal = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Box {
                            AppIcon(app, launcher, 52.dp)
                            if (chosen) Box(Modifier.align(Alignment.TopEnd).offset(6.dp, (-6).dp).size(22.dp)
                                .background(MaterialTheme.colorScheme.primary, CircleShape)
                                .border(2.dp, MaterialTheme.colorScheme.background, CircleShape), contentAlignment = Alignment.Center) {
                                Icon(painterResource(R.drawable.check), null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onPrimary)
                            }
                        }
                        Text(app.label, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodySmall,
                            textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis,
                            color = if (chosen) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

/** An app's launcher icon, drawn off the main thread once and then cached with the overlay's icons. */
@Composable private fun AppIcon(app: AppShortcut, launcher: AppLauncher, size: Dp, modifier: Modifier = Modifier) {
    val px = with(LocalDensity.current) { size.roundToPx() }
    // Scoped to the app, so a row that now shows another app (after a reorder) never keeps the old icon.
    val bitmap by key(app.id, px) {
        produceState(launcher.cachedIcon(app, px)) {
            if (value == null) value = withContext(Dispatchers.IO) { launcher.icon(app, px) }
        }
    }
    val image = remember(bitmap) { bitmap?.asImageBitmap() }
    if (image != null) Image(image, null, modifier.size(size))
    else Box(modifier.size(size).clip(RoundedCornerShape(size * .28f)).background(Color(0x14FFFFFF)))
}

@Composable private fun ToolButton(icon: Int, label: String, enabled: Boolean, action: () -> Unit) {
    IconButton(onClick = action, enabled = enabled) {
        Icon(painterResource(icon), label, Modifier.size(21.dp))
    }
}
