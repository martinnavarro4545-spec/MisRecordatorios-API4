package com.example.app_recordatorios.data

import android.content.Context
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

val Context.dataStore by preferencesDataStore(name = "settings")

class UserPreferences(private val context: Context) {
    companion object {
        val DARK_MODE = booleanPreferencesKey("dark_mode")
        val SHOW_COMPLETED = booleanPreferencesKey("show_completed")
        val SORT_ORDER = stringPreferencesKey("sort_order")
    }

    val preferencesFlow: Flow<AppConfig> = context.dataStore.data.map { prefs ->
        AppConfig(
            isDarkMode = prefs[DARK_MODE] ?: false,
            showCompleted = prefs[SHOW_COMPLETED] ?: true,
            sortOrder = prefs[SORT_ORDER] ?: "DATE_DESC"
        )
    }

    suspend fun toggleDarkMode(enabled: Boolean) {
        context.dataStore.edit { it[DARK_MODE] = enabled }
    }

    suspend fun toggleShowCompleted(enabled: Boolean) {
        context.dataStore.edit { it[SHOW_COMPLETED] = enabled }
    }
}
data class AppConfig(val isDarkMode: Boolean, val showCompleted: Boolean, val sortOrder: String)