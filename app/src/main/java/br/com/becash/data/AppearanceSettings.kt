package br.com.becash.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.map

private val Context.settingsStore by preferencesDataStore(name = "appearance")

class AppearanceSettings(private val context: Context) {
    private val themeKey = stringPreferencesKey("theme")
    val theme = context.settingsStore.data.map { preferences -> preferences[themeKey] ?: "SYSTEM" }

    suspend fun setTheme(value: String) {
        require(value in setOf("SYSTEM", "LIGHT", "DARK"))
        context.settingsStore.edit { it[themeKey] = value }
    }
}
