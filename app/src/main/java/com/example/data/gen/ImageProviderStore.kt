package com.example.data.gen

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

/**
 * Atomic JSON store for custom and preset image providers under `filesDir/kuro_generated/providers.json`.
 * Never stores plaintext API keys (those live in [ImageProviderCredentialVault]).
 */
object ImageProviderStore {

    private const val FILE_NAME = "providers.json"
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        isLenient = true
        explicitNulls = false
    }
    private val fileLock = Any()

    private fun configFile(context: Context): File =
        File(GeneratedImageStore.rootDir(context), FILE_NAME)

    suspend fun loadConfig(context: Context): ImageProviderSettingsConfig = withContext(Dispatchers.IO) {
        synchronized(fileLock) {
            val file = configFile(context)
            if (!file.exists()) return@withContext ImageProviderSettingsConfig()
            val raw = runCatching { file.readText(Charsets.UTF_8) }.getOrNull().orEmpty()
            if (raw.isBlank()) return@withContext ImageProviderSettingsConfig()
            runCatching { json.decodeFromString<ImageProviderSettingsConfig>(raw) }
                .getOrElse { ImageProviderSettingsConfig() }
        }
    }

    suspend fun saveConfig(context: Context, config: ImageProviderSettingsConfig) = withContext(Dispatchers.IO) {
        synchronized(fileLock) {
            val target = configFile(context)
            target.parentFile?.mkdirs()
            val tmp = File(target.parentFile, "${target.name}.tmp")
            val encoded = json.encodeToString(config)
            tmp.writeText(encoded, Charsets.UTF_8)
            if (!tmp.renameTo(target)) {
                target.writeText(encoded, Charsets.UTF_8)
                tmp.delete()
            }
        }
    }
}
