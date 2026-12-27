package io.github.jack4b.lekkos.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import io.github.jack4b.lekkos.core.model.PackageName
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

enum class ThemeMode { DARK, AMOLED, LIGHT, SYSTEM }

data class Settings(
    val theme: ThemeMode = ThemeMode.DARK,
    val dynamicColor: Boolean = true,
    val protectedPackages: Set<PackageName> = emptySet(),
)

class SettingsStore(private val store: DataStore<Preferences>) {
    private val theme = stringPreferencesKey("theme")
    private val dynamicColor = booleanPreferencesKey("dynamic_color")
    private val protectedPackages = stringSetPreferencesKey("protected_packages")

    val settings: Flow<Settings> = store.data.map { prefs ->
        Settings(
            theme = ThemeMode.entries.firstOrNull { it.name == prefs[theme] } ?: ThemeMode.DARK,
            dynamicColor = prefs[dynamicColor] ?: true,
            protectedPackages = prefs[protectedPackages].orEmpty().mapNotNullTo(LinkedHashSet(), PackageName::parse),
        )
    }

    suspend fun setTheme(value: ThemeMode) {
        store.edit { it[theme] = value.name }
    }

    suspend fun setDynamicColor(value: Boolean) {
        store.edit { it[dynamicColor] = value }
    }

    suspend fun setProtected(pkg: PackageName, value: Boolean) {
        store.edit { prefs ->
            val current = prefs[protectedPackages].orEmpty()
            prefs[protectedPackages] = if (value) current + pkg.value else current - pkg.value
        }
    }
}
