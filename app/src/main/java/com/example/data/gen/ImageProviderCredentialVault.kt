package com.example.data.gen

import android.content.Context
import com.example.data.aichat.AiChatUrlValidator
import com.example.data.reader.SecureTranslationCredentialStore

/**
 * Encrypted credential storage for cloud/custom image generation provider API keys.
 * Uses Android Keystore AES-256-GCM via [SecureTranslationCredentialStore] under an
 * isolated "imgprov_" namespace so keys never touch plaintext JSON files or logs.
 */
class ImageProviderCredentialVault(context: Context) {

    private val delegate = SecureTranslationCredentialStore(context.applicationContext)

    fun saveApiKey(providerId: String, rawApiKey: String) {
        delegate.saveApiKey(scopedKey(providerId), rawApiKey)
    }

    fun getApiKey(providerId: String): String = delegate.getApiKey(scopedKey(providerId))

    fun hasApiKey(providerId: String): Boolean = delegate.hasApiKey(scopedKey(providerId))

    fun getMaskedHint(providerId: String): String = delegate.getMaskedHint(scopedKey(providerId))

    fun deleteApiKey(providerId: String) {
        delegate.deleteApiKey(scopedKey(providerId))
    }

    private fun scopedKey(providerId: String): String =
        "imgprov_${AiChatUrlValidator.sanitizeId(providerId)}"
}
