package com.example.util

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.chisweDataStore by preferencesDataStore(name = "chiswe_prefs")

class ThemePreferenceStore(private val context: Context) {
    private val darkThemeKey = booleanPreferencesKey("dark_theme")

    val darkThemeFlow: Flow<Boolean?> = context.chisweDataStore.data.map { prefs ->
        prefs[darkThemeKey]
    }

    suspend fun setDarkTheme(enabled: Boolean) {
        context.chisweDataStore.edit { prefs ->
            prefs[darkThemeKey] = enabled
        }
    }
}
