package dev.mono.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStoreFile
import dev.mono.core.Grouping
import dev.mono.core.Scope
import dev.mono.core.Sort
import dev.mono.core.SortOrder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

enum class ThemeMode {
    System,
    Light,
    Dark,
}

enum class DarkBackground {
    Charcoal,
    Black,
}

enum class Accent {
    Lavender,
    System,
    Mono,
}

/** List density. Every density keeps rows at least as tall as a comfortable touch target. */
enum class Density(val rowDp: Int) {
    Compact(52),
    Normal(60),
    Comfortable(72),
}

/** The shortest songs the library shows, in seconds. */
val MINIMUM_SECONDS = listOf(0, 10, 30, 60, 90, 120)

const val DEFAULT_MINIMUM_SECONDS = 30

data class Settings(
    val theme: ThemeMode = ThemeMode.System,
    val darkBackground: DarkBackground = DarkBackground.Charcoal,
    val accent: Accent = Accent.Lavender,
    val density: Density = Density.Normal,
    val minimumSeconds: Int = DEFAULT_MINIMUM_SECONDS,
    /** The grouping the library opens with. */
    val grouping: Grouping = Grouping.Songs,
    private val sorts: Map<Scope, SortOrder> = emptyMap(),
    /** Key of the first row visible when the listener last left the library. */
    val anchor: String? = null,
) {
    fun sortFor(scope: Scope): SortOrder = sorts[scope] ?: SortOrder.first(scope)
}

/**
 * Typed access to the preferences. Unknown or invalid stored values fall back to the defaults.
 * Writes run in [scope], the app's own, so one made while the screen closes is not lost.
 */
class SettingsStore(context: Context, private val scope: CoroutineScope) {
    // A damaged file costs the listener their settings, not the app.
    private val store: DataStore<Preferences> =
        PreferenceDataStoreFactory.create(
            corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() }
        ) {
            context.preferencesDataStoreFile("settings")
        }

    val settings: Flow<Settings> = store.data.map { it.toSettings() }

    fun setTheme(value: ThemeMode) = put(THEME, value.name)

    fun setDarkBackground(value: DarkBackground) = put(BACKGROUND, value.name)

    fun setAccent(value: Accent) = put(ACCENT, value.name)

    fun setDensity(value: Density) = put(DENSITY, value.name)

    fun setMinimumSeconds(value: Int) = edit { it[MINIMUM] = value }

    fun setGrouping(value: Grouping) = put(GROUPING, value.name)

    fun setAnchor(key: String?) = edit { if (key == null) it.remove(ANCHOR) else it[ANCHOR] = key }

    fun setSort(scope: Scope, order: SortOrder) = edit {
        it[stringPreferencesKey("sort.${scope.name}")] = order.sort.name
        it[booleanPreferencesKey("descending.${scope.name}")] = order.descending
    }

    private fun put(key: Preferences.Key<String>, value: String) = edit { it[key] = value }

    private fun edit(change: (MutablePreferences) -> Unit) {
        scope.launch { store.edit { change(it) } }
    }

    private fun Preferences.toSettings(): Settings {
        val sorts =
            Scope.entries.associateWith { scope ->
                val sort =
                    this[stringPreferencesKey("sort.${scope.name}")]
                        ?.let { name -> Sort.entries.firstOrNull { it.name == name } }
                        ?.takeIf { it in scope.sorts } ?: scope.sorts.first()
                SortOrder(
                    sort,
                    this[booleanPreferencesKey("descending.${scope.name}")] ?: sort.descendingFirst,
                )
            }
        return Settings(
            theme = enumOf(THEME, ThemeMode.System),
            darkBackground = enumOf(BACKGROUND, DarkBackground.Charcoal),
            accent = enumOf(ACCENT, Accent.Lavender),
            density = enumOf(DENSITY, Density.Normal),
            minimumSeconds =
                this[MINIMUM]?.takeIf { it in MINIMUM_SECONDS } ?: DEFAULT_MINIMUM_SECONDS,
            grouping = enumOf(GROUPING, Grouping.Songs),
            sorts = sorts,
            anchor = this[ANCHOR],
        )
    }

    private inline fun <reified T : Enum<T>> Preferences.enumOf(
        key: Preferences.Key<String>,
        default: T,
    ): T = this[key]?.let { name -> enumValues<T>().firstOrNull { it.name == name } } ?: default

    private companion object {
        val THEME = stringPreferencesKey("theme")
        val BACKGROUND = stringPreferencesKey("background")
        val ACCENT = stringPreferencesKey("accent")
        val DENSITY = stringPreferencesKey("density")
        val GROUPING = stringPreferencesKey("grouping")
        val ANCHOR = stringPreferencesKey("anchor")
        val MINIMUM = intPreferencesKey("minimum")
    }
}
