package dev.navi.preferences

import android.content.Context
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.map
import java.util.Base64

private val Context.naviStore by preferencesDataStore("navi")
data class Position(val right: Boolean = true, val fraction: Float = 0.68f, val tucked: Boolean = false)
data class Favorite(val packageName: String, val activityName: String, val label: String) {
    val id get() = "$packageName/$activityName"
}

data class UserSettings(
    val showButton: Boolean = true, val position: Position = Position(), val consent: Boolean = false,
    val favorites: List<Favorite> = emptyList(), val reduceMotion: Boolean = false
)

// Each line preserves the order. App labels may themselves contain punctuation or line breaks.
internal fun encodeFavorites(favorites: List<Favorite>) = favorites.joinToString("\n") {
    val label = Base64.getEncoder().encodeToString(it.label.toByteArray(Charsets.UTF_8))
    "${it.id}|$label"
}

internal fun decodeFavorites(text: String): List<Favorite> = text.lineSequence().mapNotNull { line ->
    val parts = line.split('|', limit = 2)
    val component = parts.first().split('/', limit = 2)
    if (parts.size != 2 || component.size != 2 || component.any(String::isBlank)) return@mapNotNull null
    val label = try { String(Base64.getDecoder().decode(parts[1]), Charsets.UTF_8) }
        catch (_: IllegalArgumentException) { return@mapNotNull null }
    Favorite(component[0], component[1], label)
}.distinctBy { it.id }.toList()

internal object Keys {
    val favorites = stringPreferencesKey("ordered_favorites")
    val shown = booleanPreferencesKey("show_button")
    val tucked = booleanPreferencesKey("tucked")
    val reduceMotion = booleanPreferencesKey("reduce_motion")
    val right = booleanPreferencesKey("right_edge")
    val fraction = floatPreferencesKey("vertical_fraction")
    val consent = booleanPreferencesKey("disclosure_accepted")
}

internal fun Preferences.toSettings() = UserSettings(
    showButton = this[Keys.shown] ?: true,
    position = Position(this[Keys.right] ?: true, this[Keys.fraction]?.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0.68f,
        this[Keys.tucked] ?: false),
    reduceMotion = this[Keys.reduceMotion] ?: false,
    consent = this[Keys.consent] ?: false,
    favorites = decodeFavorites(this[Keys.favorites].orEmpty())
)

class SettingsRepository(context: Context) {
    private val store = context.applicationContext.naviStore
    val settings = store.data.map { it.toSettings() }

    suspend fun show(value: Boolean) { store.edit { it[Keys.shown] = value } }
    suspend fun reduceMotion(value: Boolean) { store.edit { it[Keys.reduceMotion] = value } }
    suspend fun acceptDisclosure() { store.edit { it[Keys.consent] = true } }
    suspend fun editFavorites(edit: (List<Favorite>) -> List<Favorite>) {
        store.edit { it[Keys.favorites] = encodeFavorites(edit(decodeFavorites(it[Keys.favorites].orEmpty())).distinctBy { app -> app.id }) }
    }
    suspend fun move(position: Position) {
        store.edit {
            it[Keys.right] = position.right
            it[Keys.tucked] = position.tucked
            it[Keys.fraction] = position.fraction.coerceIn(0f, 1f)
        }
    }
}
