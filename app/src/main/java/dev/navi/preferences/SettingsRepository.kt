package dev.navi.preferences

import android.content.Context
import dev.navi.overlay.MenuSlots
import dev.navi.actions.AppShortcut
import dev.navi.actions.MenuItem
import dev.navi.actions.Gesture
import dev.navi.actions.NaviAction
import dev.navi.actions.allMenuActions
import dev.navi.actions.defaultGestures
import dev.navi.actions.defaultMenuActions
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.map
import java.util.Base64

private val Context.naviStore by preferencesDataStore("navi")
data class Position(val right: Boolean = true, val fraction: Float = 0.68f, val tucked: Boolean = false)
data class UserSettings(
    val showButton: Boolean = true, val position: Position = Position(), val consent: Boolean = false,
    val apps: List<AppShortcut> = emptyList(), val reduceMotion: Boolean = false,
    val gestures: Map<Gesture, NaviAction> = defaultGestures,
    val menuActions: List<MenuItem> = defaultMenuActions,
    val menuLayout: Map<MenuItem, Int> = emptyMap(),
    val showRecents: Boolean = false,
    val offFromTile: Boolean = false
)

// Each line preserves the order. App labels may themselves contain punctuation or line breaks.
internal fun encodeApps(apps: List<AppShortcut>) = apps.joinToString("\n") {
    val label = Base64.getEncoder().encodeToString(it.label.toByteArray(Charsets.UTF_8))
    "${it.id}|$label"
}

internal fun decodeApps(text: String): List<AppShortcut> = text.lineSequence().mapNotNull { line ->
    val parts = line.split('|', limit = 2)
    val component = parts.first().split('/', limit = 2)
    if (parts.size != 2 || component.size != 2 || component.any(String::isBlank)) return@mapNotNull null
    val label = try { String(Base64.getDecoder().decode(parts[1]), Charsets.UTF_8) }
        catch (_: IllegalArgumentException) { return@mapNotNull null }
    AppShortcut(component[0], component[1], label)
}.distinctBy { it.id }.toList()

internal object Keys {
    val slots = allMenuActions.associateWith { intPreferencesKey("menu_slot_${it.key}") }
    val menuActions = stringSetPreferencesKey("menu_actions")
    val shortcuts = stringPreferencesKey("menu_shortcuts")
    val shortcutSlots = stringSetPreferencesKey("menu_shortcut_slots")
    val gestures = Gesture.entries.associateWith { stringPreferencesKey("gesture_${it.key}") }
    // Named for the favorites list it replaced, so chosen apps survive the upgrade.
    val apps = stringPreferencesKey("ordered_favorites")
    val shown = booleanPreferencesKey("show_button")
    val offFromTile = booleanPreferencesKey("off_from_tile")
    val tucked = booleanPreferencesKey("tucked")
    val reduceMotion = booleanPreferencesKey("reduce_motion")
    val showRecents = booleanPreferencesKey("show_recent_apps")
    val right = booleanPreferencesKey("right_edge")
    val fraction = floatPreferencesKey("vertical_fraction")
    val consent = booleanPreferencesKey("disclosure_accepted")
}

private fun Preferences.menuItems(): List<MenuItem> {
    val keys = this[Keys.menuActions]
    val builtIns = if (keys == null) defaultMenuActions else allMenuActions.filter { it.key in keys }
    val shortcuts = decodeApps(this[Keys.shortcuts].orEmpty()).take(MenuSlots.slots.size - builtIns.size)
    return (builtIns + shortcuts).ifEmpty { defaultMenuActions }
}

private fun Preferences.menuPositions(items: List<MenuItem>): Map<MenuItem, Int> {
    val saved = mutableMapOf<MenuItem, Int>()
    for ((action, key) in Keys.slots) this[key]?.let { saved[action] = it }
    val shortcuts = items.filterIsInstance<AppShortcut>().associateBy { it.id }
    for (entry in this[Keys.shortcutSlots].orEmpty()) {
        val app = shortcuts[entry.substringBefore('|')] ?: continue
        saved[app] = entry.substringAfter('|').toIntOrNull() ?: continue
    }
    return if (saved.values.none { it in MenuSlots.slots }) emptyMap() else MenuSlots.layout(items, saved)
}

internal fun Preferences.toSettings(): UserSettings {
    val items = menuItems()
    return UserSettings(
        showButton = this[Keys.shown] ?: true,
        offFromTile = this[Keys.offFromTile] ?: false,
        position = Position(this[Keys.right] ?: true, this[Keys.fraction]?.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0.68f,
            this[Keys.tucked] ?: false),
        reduceMotion = this[Keys.reduceMotion] ?: false,
        showRecents = this[Keys.showRecents] ?: false,
        consent = this[Keys.consent] ?: false,
        gestures = Gesture.entries.associateWith { gesture ->
            val key = this[Keys.gestures.getValue(gesture)]
            NaviAction.entries.find { it.key == key } ?: gesture.default
        },
        menuActions = items,
        menuLayout = menuPositions(items),
        apps = decodeApps(this[Keys.apps].orEmpty())
    )
}

internal fun MutablePreferences.putMenu(actions: List<MenuItem>, layout: Map<MenuItem, Int>) {
    val builtIns = actions.filterIsInstance<NaviAction>()
    val shortcuts = actions.filterIsInstance<AppShortcut>()
    require(actions.size in 1..MenuSlots.slots.size && builtIns.all { it in allMenuActions })
    require(builtIns.distinct().size == builtIns.size && shortcuts.distinctBy { it.id }.size == shortcuts.size)
    if (builtIns == defaultMenuActions) remove(Keys.menuActions)
    else this[Keys.menuActions] = builtIns.mapTo(mutableSetOf()) { it.key }
    if (shortcuts.isEmpty()) remove(Keys.shortcuts) else this[Keys.shortcuts] = encodeApps(shortcuts)

    val saved = if (layout.isEmpty()) layout else MenuSlots.layout(actions, layout)
    for ((action, key) in Keys.slots) {
        val slot = saved[action]
        if (slot == null) remove(key) else this[key] = slot
    }
    if (shortcuts.isEmpty() || saved.isEmpty()) remove(Keys.shortcutSlots)
    else this[Keys.shortcutSlots] = shortcuts.mapTo(mutableSetOf()) { "${it.id}|${saved.getValue(it)}" }
}

class SettingsRepository(context: Context) {
    private val store = context.applicationContext.naviStore
    val settings = store.data.map { it.toSettings() }

    suspend fun setMenuLayout(layout: Map<MenuItem, Int>) {
        store.edit { it.putMenu(it.menuItems(), layout) }
    }

    suspend fun setMenuActions(actions: List<MenuItem>) {
        store.edit { it.putMenu(actions, it.menuPositions(it.menuItems())) }
    }

    /** Save both kinds of target and their positions atomically, independently of the Apps panel. */
    suspend fun setMenu(actions: List<MenuItem>, layout: Map<MenuItem, Int>) {
        store.edit { it.putMenu(actions, layout) }
    }

    suspend fun assign(gesture: Gesture, action: NaviAction) {
        val key = Keys.gestures.getValue(gesture)
        store.edit { if (action == gesture.default) it.remove(key) else it[key] = action.key }
    }
    suspend fun markTileOff(value: Boolean) { store.edit { it[Keys.offFromTile] = value } }
    suspend fun show(value: Boolean) { store.edit { it[Keys.shown] = value } }
    suspend fun reduceMotion(value: Boolean) { store.edit { it[Keys.reduceMotion] = value } }
    suspend fun showRecents(value: Boolean) { store.edit { it[Keys.showRecents] = value } }
    suspend fun acceptDisclosure() { store.edit { it[Keys.consent] = true } }
    suspend fun editApps(edit: (List<AppShortcut>) -> List<AppShortcut>) {
        store.edit { it[Keys.apps] = encodeApps(edit(decodeApps(it[Keys.apps].orEmpty())).distinctBy { app -> app.id }) }
    }
    suspend fun move(position: Position) {
        store.edit {
            it[Keys.right] = position.right
            it[Keys.tucked] = position.tucked
            it[Keys.fraction] = position.fraction.coerceIn(0f, 1f)
        }
    }
}
