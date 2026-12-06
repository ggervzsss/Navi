package dev.navi.setup

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import dev.navi.R
import dev.navi.preferences.Favorite

@Composable internal fun FavoritePicker(
    saved: List<Favorite>, available: List<Favorite>?, onDone: () -> Unit,
    toggle: (Favorite, Boolean) -> Unit, reorder: (String, Int) -> Unit
) {
    var query by rememberSaveable { mutableStateOf("") }
    val selected = remember(saved) { saved.map { it.id }.toSet() }
    val installed = remember(available) { available?.associateBy { it.id } }
    val candidates = remember(available, selected, query) {
        available.orEmpty().filter { it.id !in selected && (it.label.contains(query, true) || it.packageName.contains(query, true)) }
    }
    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
        Box(Modifier.safeDrawingPadding(), contentAlignment = Alignment.TopCenter) {
            LazyColumn(Modifier.widthIn(max = 600.dp).fillMaxWidth(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 28.dp, top = 8.dp)) {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ToolButton(R.drawable.back, "Back to setup", true, onDone)
                        Text("Favorite apps", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Medium,
                            modifier = Modifier.semantics { heading() })
                    }
                    Spacer(Modifier.height(20.dp))
                    Text("In your menu", style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
                    if (saved.isEmpty()) Text("Add apps below to open them from the floating button.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 8.dp))
                }
                itemsIndexed(saved, key = { _, app -> "saved/${app.id}" }) { index, app ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(installed?.get(app.id)?.label ?: app.label, fontWeight = FontWeight.Medium)
                            if (installed != null && app.id !in installed) Text("Unavailable",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                        }
                        ToolButton(R.drawable.up, "Move ${app.label} up", index > 0) { reorder(app.id, -1) }
                        ToolButton(R.drawable.down, "Move ${app.label} down", index < saved.lastIndex) { reorder(app.id, 1) }
                        ToolButton(R.drawable.remove, "Remove ${app.label}", true) { toggle(app, false) }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
                item {
                    Spacer(Modifier.height(24.dp))
                    Text("Add an app", style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
                    OutlinedTextField(query, { query = it }, label = { Text("Search installed apps") }, singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        colors = OutlinedTextFieldDefaults.colors(unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                            focusedContainerColor = MaterialTheme.colorScheme.surface, unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp))
                    if (available == null || candidates.isEmpty()) Text(when {
                        available == null -> "Loading apps…"
                        query.isNotBlank() -> "No matching apps."
                        else -> "All available apps are in your menu."
                    }, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                items(candidates, key = { "add/${it.id}" }) { app ->
                    ListItem(headlineContent = { Text(app.label) }, supportingContent = { Text(app.packageName) },
                        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.background),
                        trailingContent = {
                            TextButton(onClick = { toggle(app, true) }, modifier = Modifier.semantics { contentDescription = "Add ${app.label}" }) { Text("Add") }
                        })
                }
            }
        }
    }
}

@Composable private fun ToolButton(icon: Int, label: String, enabled: Boolean, action: () -> Unit) {
    IconButton(onClick = action, enabled = enabled) {
        Icon(painterResource(icon), label, Modifier.size(21.dp))
    }
}
