package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.AppSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "kuro_settings")

class SettingsDataStore(private val context: Context) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    companion object {
        private val KEY_APP_SETTINGS = stringPreferencesKey("app_settings_json")
        private val KEY_SEEDED = booleanPreferencesKey("has_seeded_samples")
        private val KEY_ONBOARDING_DONE = booleanPreferencesKey("has_completed_onboarding")
    }

    val onboardingCompletedFlow: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[KEY_ONBOARDING_DONE] == true
    }

    suspend fun isOnboardingCompleted(): Boolean {
        return context.dataStore.data.first()[KEY_ONBOARDING_DONE] == true
    }

    suspend fun setOnboardingCompleted(completed: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[KEY_ONBOARDING_DONE] = completed
        }
    }

    val settingsFlow: Flow<AppSettings> = context.dataStore.data.map { prefs ->
        val raw = prefs[KEY_APP_SETTINGS]
        if (raw.isNullOrBlank()) {
            AppSettings()
        } else {
            runCatching { json.decodeFromString<AppSettings>(raw) }.getOrDefault(AppSettings())
        }
    }

    suspend fun getSettings(): AppSettings = settingsFlow.first()

    suspend fun updateSettings(transform: (AppSettings) -> AppSettings): AppSettings {
        var next = AppSettings()
        context.dataStore.edit { prefs ->
            val current = prefs[KEY_APP_SETTINGS]?.let {
                runCatching { json.decodeFromString<AppSettings>(it) }.getOrNull()
            } ?: AppSettings()
            next = transform(current)
            prefs[KEY_APP_SETTINGS] = json.encodeToString(next)
        }
        return next
    }

    suspend fun setSettings(settings: AppSettings) {
        context.dataStore.edit { prefs ->
            prefs[KEY_APP_SETTINGS] = json.encodeToString(settings)
        }
    }

    suspend fun hasSeeded(): Boolean {
        return context.dataStore.data.first()[KEY_SEEDED] == true
    }

    suspend fun markSeeded() {
        context.dataStore.edit { prefs ->
            prefs[KEY_SEEDED] = true
        }
    }
}
