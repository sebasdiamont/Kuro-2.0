package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.AppSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "kuro_settings")

class SettingsDataStore(private val context: Context) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val decodeLock = Any()
    @Volatile
    private var cachedRawKey: String? = null
    @Volatile
    private var cachedMigratedFlag: Boolean = false
    @Volatile
    private var cachedGoogleSearchMigratedFlag: Boolean = false
    @Volatile
    private var cachedSettings: AppSettings? = null

    companion object {
        private val KEY_APP_SETTINGS = stringPreferencesKey("app_settings_json")
        private val KEY_SEEDED = booleanPreferencesKey("has_seeded_samples")
        private val KEY_ONBOARDING_DONE = booleanPreferencesKey("has_completed_onboarding")
        private val KEY_MANGA_GAP_ZERO_MIGRATED = booleanPreferencesKey("migrated_manga_gap_zero_v1")
        private val KEY_GOOGLE_SEARCH_MIGRATED = booleanPreferencesKey("migrated_google_default_search_v1")
    }

    private fun decodeCachedSettings(
        raw: String?,
        migrated: Boolean,
        googleSearchMigrated: Boolean
    ): AppSettings {
        cachedSettings?.let { existing ->
            if (cachedRawKey == raw &&
                cachedMigratedFlag == migrated &&
                cachedGoogleSearchMigratedFlag == googleSearchMigrated
            ) {
                return existing
            }
        }
        return synchronized(decodeLock) {
            cachedSettings?.let { existing ->
                if (cachedRawKey == raw &&
                    cachedMigratedFlag == migrated &&
                    cachedGoogleSearchMigratedFlag == googleSearchMigrated
                ) {
                    return@synchronized existing
                }
            }
            val base = if (raw.isNullOrBlank()) {
                AppSettings()
            } else {
                runCatching { json.decodeFromString<AppSettings>(raw) }.getOrDefault(AppSettings())
            }
            val normalizedGap = normalizeLegacyMangaGap(base, migrated)
            val normalized = normalizeGoogleDefaultSearch(normalizedGap, googleSearchMigrated)
            cachedRawKey = raw
            cachedMigratedFlag = migrated
            cachedGoogleSearchMigratedFlag = googleSearchMigrated
            cachedSettings = normalized
            normalized
        }
    }

    private fun normalizeGoogleDefaultSearch(settings: AppSettings, alreadyMigrated: Boolean): AppSettings {
        if (alreadyMigrated) return settings
        return if (settings.webSearchEngine.equals("duckduckgo", ignoreCase = true) || settings.webSearchEngine.isBlank()) {
            settings.copy(webSearchEngine = "google")
        } else {
            settings
        }
    }

    private fun normalizeLegacyMangaGap(settings: AppSettings, alreadyMigrated: Boolean): AppSettings {
        if (alreadyMigrated) return settings
        val migratedProfiles = settings.mangaProfiles.map { profile ->
            if (profile.isBuiltIn && (profile.pageGapDp == 6 || profile.pageGapDp == 8)) {
                profile.copy(pageGapDp = 0)
            } else {
                profile
            }
        }
        val legacyGap = settings.readerSettings.mangaPageGapDp
        val nextGap = if (legacyGap == 6 || legacyGap == 8) 0 else legacyGap
        return settings.copy(
            readerSettings = settings.readerSettings.copy(mangaPageGapDp = nextGap),
            mangaProfiles = migratedProfiles
        )
    }

    val onboardingCompletedFlow: Flow<Boolean> = context.dataStore.data
        .map { prefs -> prefs[KEY_ONBOARDING_DONE] == true }
        .distinctUntilChanged()

    suspend fun isOnboardingCompleted(): Boolean {
        return context.dataStore.data.first()[KEY_ONBOARDING_DONE] == true
    }

    suspend fun setOnboardingCompleted(completed: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[KEY_ONBOARDING_DONE] = completed
        }
    }

    val settingsFlow: Flow<AppSettings> = context.dataStore.data
        .map { prefs ->
            decodeCachedSettings(
                raw = prefs[KEY_APP_SETTINGS],
                migrated = prefs[KEY_MANGA_GAP_ZERO_MIGRATED] == true,
                googleSearchMigrated = prefs[KEY_GOOGLE_SEARCH_MIGRATED] == true
            )
        }
        .distinctUntilChanged()
        .flowOn(Dispatchers.Default)

    suspend fun getSettings(): AppSettings = settingsFlow.first()

    suspend fun updateSettings(transform: (AppSettings) -> AppSettings): AppSettings {
        var next = AppSettings()
        context.dataStore.edit { prefs ->
            val current = decodeCachedSettings(
                raw = prefs[KEY_APP_SETTINGS],
                migrated = prefs[KEY_MANGA_GAP_ZERO_MIGRATED] == true,
                googleSearchMigrated = prefs[KEY_GOOGLE_SEARCH_MIGRATED] == true
            )
            next = transform(current)
            val encoded = json.encodeToString(next)
            prefs[KEY_APP_SETTINGS] = encoded
            prefs[KEY_MANGA_GAP_ZERO_MIGRATED] = true
            prefs[KEY_GOOGLE_SEARCH_MIGRATED] = true
            synchronized(decodeLock) {
                cachedRawKey = encoded
                cachedMigratedFlag = true
                cachedGoogleSearchMigratedFlag = true
                cachedSettings = next
            }
        }
        return next
    }

    suspend fun setSettings(settings: AppSettings) {
        context.dataStore.edit { prefs ->
            val encoded = json.encodeToString(settings)
            prefs[KEY_APP_SETTINGS] = encoded
            prefs[KEY_MANGA_GAP_ZERO_MIGRATED] = true
            prefs[KEY_GOOGLE_SEARCH_MIGRATED] = true
            synchronized(decodeLock) {
                cachedRawKey = encoded
                cachedMigratedFlag = true
                cachedGoogleSearchMigratedFlag = true
                cachedSettings = settings
            }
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
