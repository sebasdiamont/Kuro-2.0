package com.example.data.reader

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.example.data.local.SettingsDataStore
import com.example.data.model.AppSettings
import com.example.data.model.DEFAULT_TRANSLATION_PROVIDERS
import com.example.data.model.FREE_BUILTIN_PROVIDER_ID
import com.example.data.model.GEMINI_BUILTIN_PROVIDER_ID
import com.example.data.model.MIGRATED_LEGACY_GEMINI_PROVIDER_ID
import com.example.data.model.MLKIT_OFFLINE_PROVIDER_ID
import com.example.data.model.TranslationApiFormat
import com.example.data.model.TranslationAuthMode
import com.example.data.model.TranslationProviderProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.nio.ByteBuffer
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Stores external translation API keys encrypted with an Android Keystore AES-256-GCM key.
 * Keys are never written to plaintext DataStore JSON, never logged, and never exposed in UI once saved.
 */
class SecureTranslationCredentialStore(private val context: Context) {

    private val prefs by lazy {
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    private val keyLock = Any()

    fun saveApiKey(providerId: String, rawApiKey: String) {
        val cleanId = providerId.trim()
        val cleanKey = rawApiKey.trim()
        if (cleanId.isEmpty()) return
        if (cleanKey.isEmpty()) {
            deleteApiKey(cleanId)
            return
        }
        synchronized(keyLock) {
            val secretKey = getOrCreateMasterKey()
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, secretKey)
            val iv = cipher.iv
            val cipherBytes = cipher.doFinal(cleanKey.toByteArray(Charsets.UTF_8))
            val packed = ByteBuffer.allocate(4 + iv.size + cipherBytes.size)
                .putInt(iv.size)
                .put(iv)
                .put(cipherBytes)
                .array()
            val encoded = Base64.encodeToString(packed, Base64.NO_WRAP)
            val suffix = computeMaskedSuffix(cleanKey)
            prefs.edit()
                .putString(KEY_PREFIX + cleanId, encoded)
                .putString(MASK_PREFIX + cleanId, suffix)
                .apply()
        }
    }

    fun getApiKey(providerId: String): String {
        val cleanId = providerId.trim()
        if (cleanId.isEmpty()) return ""
        synchronized(keyLock) {
            val encoded = prefs.getString(KEY_PREFIX + cleanId, null) ?: return ""
            return runCatching {
                val packed = Base64.decode(encoded, Base64.NO_WRAP)
                if (packed.size < 4 + 12 + 16) return ""
                val buf = ByteBuffer.wrap(packed)
                val ivLen = buf.int
                if (ivLen !in 12..16 || buf.remaining() <= 16) return ""
                val iv = ByteArray(ivLen)
                buf.get(iv)
                val cipherText = ByteArray(buf.remaining())
                buf.get(cipherText)
                val cipher = Cipher.getInstance(TRANSFORMATION)
                cipher.init(Cipher.DECRYPT_MODE, getOrCreateMasterKey(), GCMParameterSpec(128, iv))
                String(cipher.doFinal(cipherText), Charsets.UTF_8).trim()
            }.getOrDefault("")
        }
    }

    fun hasApiKey(providerId: String): Boolean {
        val cleanId = providerId.trim()
        if (cleanId.isEmpty()) return false
        return !prefs.getString(KEY_PREFIX + cleanId, null).isNullOrBlank()
    }

    fun getMaskedHint(providerId: String): String {
        val cleanId = providerId.trim()
        if (!hasApiKey(cleanId)) return ""
        val suffix = prefs.getString(MASK_PREFIX + cleanId, null).orEmpty()
        return if (suffix.isNotEmpty()) "••••••••$suffix" else "••••••••"
    }

    fun deleteApiKey(providerId: String) {
        val cleanId = providerId.trim()
        if (cleanId.isEmpty()) return
        synchronized(keyLock) {
            prefs.edit()
                .remove(KEY_PREFIX + cleanId)
                .remove(MASK_PREFIX + cleanId)
                .apply()
        }
    }

    suspend fun migrateLegacyPlaintextKeyIfNeeded(settingsDataStore: SettingsDataStore) {
        withContext(Dispatchers.IO) {
            val current = settingsDataStore.getSettings()
            val legacyKey = current.geminiApiKey.trim()
            if (legacyKey.isEmpty()) return@withContext

            if (!hasApiKey(MIGRATED_LEGACY_GEMINI_PROVIDER_ID)) {
                saveApiKey(MIGRATED_LEGACY_GEMINI_PROVIDER_ID, legacyKey)
            }

            val legacyModel = current.bookTranslationGeminiModel
                .ifBlank { current.readerSettings.mangaTranslationGeminiModel }
                .trim()

            settingsDataStore.updateSettings { s ->
                val normalizedList = ensureBuiltInProviders(s.translationProviders)
                val withMigratedProfile = if (normalizedList.any { it.id == MIGRATED_LEGACY_GEMINI_PROVIDER_ID }) {
                    normalizedList
                } else {
                    normalizedList + TranslationProviderProfile(
                        id = MIGRATED_LEGACY_GEMINI_PROVIDER_ID,
                        name = "Gemini (Migrado)",
                        format = TranslationApiFormat.GEMINI_API,
                        baseUrl = "https://generativelanguage.googleapis.com/v1beta",
                        modelId = legacyModel,
                        authMode = TranslationAuthMode.HEADER_KEY,
                        authHeaderName = "x-goog-api-key",
                        timeoutSeconds = 60,
                        isBuiltIn = false
                    )
                }
                s.copy(
                    geminiApiKey = "", // Erase plaintext credential from DataStore
                    translationProviders = withMigratedProfile
                )
            }
        }
    }

    private fun getOrCreateMasterKey(): SecretKey {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = ks.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "kuro_tx_cred_master_key_v1"
        private const val PREFS_NAME = "kuro_tx_credentials_enc"
        private const val KEY_PREFIX = "enc_key_"
        private const val MASK_PREFIX = "mask_"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"

        internal fun computeMaskedSuffix(rawKey: String): String {
            val clean = rawKey.trim()
            return if (clean.length >= 6) clean.takeLast(4) else ""
        }

        fun ensureBuiltInProviders(current: List<TranslationProviderProfile>): List<TranslationProviderProfile> {
            val byId = LinkedHashMap<String, TranslationProviderProfile>()
            DEFAULT_TRANSLATION_PROVIDERS.forEach { byId[it.id] = it }
            current.forEach { prof ->
                if (prof.id.isNotBlank()) {
                    byId[prof.id] = when (prof.id) {
                        FREE_BUILTIN_PROVIDER_ID, MLKIT_OFFLINE_PROVIDER_ID -> {
                            val builtIn = DEFAULT_TRANSLATION_PROVIDERS.first { it.id == prof.id }
                            builtIn.copy(
                                timeoutSeconds = prof.timeoutSeconds.coerceIn(10, 120),
                                maxConcurrency = prof.maxConcurrency.coerceIn(0, 6)
                            )
                        }
                        GEMINI_BUILTIN_PROVIDER_ID -> {
                            val builtIn = DEFAULT_TRANSLATION_PROVIDERS.first { it.id == prof.id }
                            builtIn.copy(
                                name = prof.name.trim().ifBlank { builtIn.name },
                                baseUrl = prof.baseUrl.trim().ifBlank { builtIn.baseUrl },
                                modelId = prof.modelId.trim().ifBlank { builtIn.modelId },
                                authMode = prof.authMode,
                                authHeaderName = prof.authHeaderName.trim().ifBlank { builtIn.authHeaderName },
                                extraHeadersJson = prof.extraHeadersJson.trim(),
                                timeoutSeconds = prof.timeoutSeconds.coerceIn(15, 180),
                                temperature = prof.temperature.coerceIn(0f, 1.5f),
                                maxConcurrency = prof.maxConcurrency.coerceIn(0, 6),
                                isBuiltIn = true
                            )
                        }
                        else -> prof.copy(maxConcurrency = prof.maxConcurrency.coerceIn(0, 6))
                    }
                }
            }
            return byId.values.toList()
        }

        fun resolveProvider(
            providers: List<TranslationProviderProfile>,
            preferredId: String,
            fallbackToFree: Boolean = true
        ): TranslationProviderProfile {
            val merged = ensureBuiltInProviders(providers)
            return merged.firstOrNull { it.id == preferredId }
                ?: if (fallbackToFree) {
                    merged.first { it.id == FREE_BUILTIN_PROVIDER_ID }
                } else {
                    merged.first()
                }
        }

        fun resolvePreferredGeminiProvider(
            providers: List<TranslationProviderProfile>,
            hasApiKey: (String) -> Boolean
        ): TranslationProviderProfile {
            val merged = ensureBuiltInProviders(providers)
            val geminiProfiles = merged.filter { it.format == TranslationApiFormat.GEMINI_API }
            return geminiProfiles.firstOrNull { hasApiKey(it.id) && it.modelId.isNotBlank() }
                ?: geminiProfiles.firstOrNull { hasApiKey(it.id) }
                ?: geminiProfiles.firstOrNull { it.id == MIGRATED_LEGACY_GEMINI_PROVIDER_ID }
                ?: geminiProfiles.firstOrNull { it.id == GEMINI_BUILTIN_PROVIDER_ID }
                ?: DEFAULT_TRANSLATION_PROVIDERS.first { it.id == GEMINI_BUILTIN_PROVIDER_ID }
        }
    }
}

fun AppSettings.normalizedProviders(): List<TranslationProviderProfile> =
    SecureTranslationCredentialStore.ensureBuiltInProviders(translationProviders)

fun AppSettings.resolveMangaProvider(): TranslationProviderProfile =
    SecureTranslationCredentialStore.resolveProvider(translationProviders, readerSettings.mangaTranslationProviderId)

fun AppSettings.resolveBookProvider(): TranslationProviderProfile =
    SecureTranslationCredentialStore.resolveProvider(translationProviders, bookTranslationProviderId)
