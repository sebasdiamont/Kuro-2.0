package com.example.data.music

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.webkit.CookieManager
import com.example.data.music.bitchord.BitChordInnertube
import com.example.data.music.bitchord.BitChordStreamResolver
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.nio.ByteBuffer
import java.security.KeyStore
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Encrypted persistent session store for YouTube Music login in Kuro Music.
 * Uses AndroidKeyStore AES-256-GCM to protect account cookies and computes SAPISIDHASH headers
 * for authenticated WEB_REMIX Innertube requests without writing plaintext secrets to disk.
 */
class YtmAccountManager private constructor(context: Context) {

    private val appContext = context.applicationContext
    private val prefs by lazy {
        appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }
    private val keyLock = Any()

    @Volatile
    private var cachedCookies: String = ""

    private val _session = MutableStateFlow(loadInitialSession())
    val session: StateFlow<YtmAccountSession> = _session.asStateFlow()

    init {
        if (_session.value.isSignedIn) {
            cachedCookies = decryptCookiesLocked()
            if (!hasAuthCookies(cachedCookies)) {
                signOut(clearWebCookies = false)
            }
        }
    }

    fun hasValidSession(): Boolean {
        val c = getSessionCookies()
        return _session.value.isSignedIn && hasAuthCookies(c)
    }

    fun getSessionCookies(): String {
        val current = cachedCookies
        if (current.isNotBlank()) return current
        if (!_session.value.isSignedIn) return ""
        val loaded = synchronized(keyLock) { decryptCookiesLocked() }
        cachedCookies = loaded
        return loaded
    }

    fun saveSessionCookies(
        rawCookies: String,
        accountName: String = "",
        accountHandle: String = "",
        accountEmail: String = "",
        avatarUrl: String = ""
    ): Boolean {
        val clean = normalizeCookieHeader(rawCookies)
        if (!hasAuthCookies(clean)) return false
        synchronized(keyLock) {
            val encrypted = encryptTextLocked(clean) ?: return false
            prefs.edit()
                .putBoolean(KEY_SIGNED_IN, true)
                .putString(KEY_COOKIES_ENC, encrypted)
                .putString(KEY_NAME, accountName.trim())
                .putString(KEY_HANDLE, accountHandle.trim())
                .putString(KEY_EMAIL, accountEmail.trim())
                .putString(KEY_AVATAR, avatarUrl.trim())
                .putLong(KEY_SYNCED_MS, System.currentTimeMillis())
                .apply()
            cachedCookies = clean
        }
        val changed = BitChordInnertube.cookie != clean
        BitChordInnertube.cookie = clean
        if (changed) {
            BitChordStreamResolver.onSessionChanged()
        }
        _session.value = YtmAccountSession(
            isSignedIn = true,
            accountName = accountName.trim().ifBlank { _session.value.accountName },
            accountHandle = accountHandle.trim().ifBlank { _session.value.accountHandle },
            accountEmail = accountEmail.trim().ifBlank { _session.value.accountEmail },
            avatarUrl = avatarUrl.trim().ifBlank { _session.value.avatarUrl },
            lastSyncedMs = System.currentTimeMillis()
        )
        return true
    }

    fun updateProfile(
        accountName: String,
        accountHandle: String,
        accountEmail: String,
        avatarUrl: String
    ) {
        if (!_session.value.isSignedIn) return
        val cleanName = accountName.trim().ifBlank { _session.value.accountName }
        val cleanHandle = accountHandle.trim().ifBlank { _session.value.accountHandle }
        val cleanEmail = accountEmail.trim().ifBlank { _session.value.accountEmail }
        val cleanAvatar = avatarUrl.trim().ifBlank { _session.value.avatarUrl }
        val now = System.currentTimeMillis()
        synchronized(keyLock) {
            prefs.edit()
                .putString(KEY_NAME, cleanName)
                .putString(KEY_HANDLE, cleanHandle)
                .putString(KEY_EMAIL, cleanEmail)
                .putString(KEY_AVATAR, cleanAvatar)
                .putLong(KEY_SYNCED_MS, now)
                .apply()
        }
        _session.value = _session.value.copy(
            accountName = cleanName,
            accountHandle = cleanHandle,
            accountEmail = cleanEmail,
            avatarUrl = cleanAvatar,
            lastSyncedMs = now
        )
    }

    fun signOut(clearWebCookies: Boolean = true) {
        synchronized(keyLock) {
            prefs.edit().clear().apply()
            cachedCookies = ""
        }
        BitChordInnertube.cookie = null
        BitChordStreamResolver.onSessionChanged()
        _session.value = YtmAccountSession()
        if (clearWebCookies) {
            expireYoutubeAuthWebCookies()
        }
    }

    private fun expireYoutubeAuthWebCookies() {
        runCatching {
            val cm = CookieManager.getInstance()
            val authKeys = listOf(
                "SAPISID", "__Secure-3PAPISID", "__Secure-1PAPISID",
                "SID", "__Secure-3PSID", "__Secure-1PSID",
                "HSID", "SSID", "APISID", "LOGIN_INFO", "LSID"
            )
            val targets = listOf(
                "https://music.youtube.com" to ".youtube.com",
                "https://www.youtube.com" to ".youtube.com",
                "https://accounts.google.com" to ".google.com"
            )
            for ((origin, domain) in targets) {
                for (name in authKeys) {
                    cm.setCookie(origin, "$name=; Max-Age=0; Path=/; Domain=$domain; Secure")
                    cm.setCookie(origin, "$name=; Max-Age=0; Path=/")
                }
            }
            cm.flush()
        }
    }

    private fun loadInitialSession(): YtmAccountSession {
        val signedIn = prefs.getBoolean(KEY_SIGNED_IN, false)
        if (!signedIn) return YtmAccountSession()
        return YtmAccountSession(
            isSignedIn = true,
            accountName = prefs.getString(KEY_NAME, "").orEmpty(),
            accountHandle = prefs.getString(KEY_HANDLE, "").orEmpty(),
            accountEmail = prefs.getString(KEY_EMAIL, "").orEmpty(),
            avatarUrl = prefs.getString(KEY_AVATAR, "").orEmpty(),
            lastSyncedMs = prefs.getLong(KEY_SYNCED_MS, 0L)
        )
    }

    private fun encryptTextLocked(plain: String): String? = runCatching {
        val secretKey = getOrCreateMasterKey()
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey)
        val iv = cipher.iv
        val cipherBytes = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        val packed = ByteBuffer.allocate(4 + iv.size + cipherBytes.size)
            .putInt(iv.size)
            .put(iv)
            .put(cipherBytes)
            .array()
        Base64.encodeToString(packed, Base64.NO_WRAP)
    }.getOrNull()

    private fun decryptCookiesLocked(): String {
        val encoded = prefs.getString(KEY_COOKIES_ENC, null) ?: return ""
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
            String(cipher.doFinal(cipherText), Charsets.UTF_8)
        }.getOrDefault("")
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
        private const val KEY_ALIAS = "kuro_ytm_session_master_key_v1"
        private const val PREFS_NAME = "kuro_ytm_session_enc"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"

        private const val KEY_SIGNED_IN = "signed_in"
        private const val KEY_COOKIES_ENC = "cookies_enc"
        private const val KEY_NAME = "account_name"
        private const val KEY_HANDLE = "account_handle"
        private const val KEY_EMAIL = "account_email"
        private const val KEY_AVATAR = "avatar_url"
        private const val KEY_SYNCED_MS = "synced_ms"

        @Volatile
        private var instance: YtmAccountManager? = null

        fun getInstance(context: Context): YtmAccountManager {
            return instance ?: synchronized(this) {
                instance ?: YtmAccountManager(context.applicationContext).also { instance = it }
            }
        }

        fun normalizeCookieHeader(raw: String): String {
            val map = LinkedHashMap<String, String>()
            raw.split(';').forEach { segment ->
                val idx = segment.indexOf('=')
                if (idx > 0) {
                    val key = segment.substring(0, idx).trim()
                    val value = segment.substring(idx + 1).trim()
                    if (key.isNotEmpty() && value.isNotEmpty()) {
                        map[key] = value
                    }
                }
            }
            return map.entries.joinToString("; ") { "${it.key}=${it.value}" }
        }

        fun mergeCookieStrings(vararg cookieStrings: String?): String {
            val map = LinkedHashMap<String, String>()
            cookieStrings.forEach { header ->
                header?.split(';')?.forEach { segment ->
                    val idx = segment.indexOf('=')
                    if (idx > 0) {
                        val key = segment.substring(0, idx).trim()
                        val value = segment.substring(idx + 1).trim()
                        if (key.isNotEmpty() && value.isNotEmpty()) {
                            map[key] = value
                        }
                    }
                }
            }
            return map.entries.joinToString("; ") { "${it.key}=${it.value}" }
        }

        fun extractCookieValue(cookieHeader: String, name: String): String? {
            cookieHeader.split(';').forEach { segment ->
                val idx = segment.indexOf('=')
                if (idx > 0) {
                    val k = segment.substring(0, idx).trim()
                    if (k == name) {
                        return segment.substring(idx + 1).trim().takeIf { it.isNotEmpty() }
                    }
                }
            }
            return null
        }

        fun hasAuthCookies(cookieHeader: String): Boolean {
            if (cookieHeader.isBlank()) return false
            val hasSapisid = !extractCookieValue(cookieHeader, "SAPISID").isNullOrBlank() ||
                !extractCookieValue(cookieHeader, "__Secure-3PAPISID").isNullOrBlank() ||
                !extractCookieValue(cookieHeader, "__Secure-1PAPISID").isNullOrBlank()
            val hasSid = !extractCookieValue(cookieHeader, "SID").isNullOrBlank() ||
                !extractCookieValue(cookieHeader, "__Secure-3PSID").isNullOrBlank() ||
                !extractCookieValue(cookieHeader, "HSID").isNullOrBlank()
            return hasSapisid && hasSid
        }

        fun buildSapisidAuthHeader(
            cookieHeader: String,
            origin: String = "https://music.youtube.com"
        ): String? {
            if (cookieHeader.isBlank()) return null
            val sapisid = extractCookieValue(cookieHeader, "SAPISID")
            val secure3p = extractCookieValue(cookieHeader, "__Secure-3PAPISID")
            val secure1p = extractCookieValue(cookieHeader, "__Secure-1PAPISID")
            val primary = sapisid ?: secure3p ?: secure1p ?: return null
            val ts = System.currentTimeMillis() / 1000L
            val authParts = ArrayList<String>(3)
            authParts.add("SAPISIDHASH ${ts}_${sha1Hex("$ts $primary $origin")}")
            if (!secure1p.isNullOrBlank()) {
                authParts.add("SAPISID1PHASH ${ts}_${sha1Hex("$ts $secure1p $origin")}")
            }
            if (!secure3p.isNullOrBlank()) {
                authParts.add("SAPISID3PHASH ${ts}_${sha1Hex("$ts $secure3p $origin")}")
            }
            return authParts.joinToString(" ")
        }

        private fun sha1Hex(input: String): String {
            val digest = MessageDigest.getInstance("SHA-1").digest(input.toByteArray(Charsets.UTF_8))
            return buildString(digest.size * 2) {
                digest.forEach { b ->
                    val v = b.toInt() and 0xFF
                    if (v < 16) append('0')
                    append(v.toString(16))
                }
            }
        }
    }
}
