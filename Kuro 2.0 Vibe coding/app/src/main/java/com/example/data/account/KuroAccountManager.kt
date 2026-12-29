package com.example.data.account

import android.content.Context
import android.net.Uri
import android.util.Base64
import androidx.documentfile.provider.DocumentFile
import com.example.BuildConfig
import com.example.data.local.KuroDatabase
import com.example.data.local.SettingsDataStore
import com.example.data.local.toDomain
import com.example.data.local.toEntity
import com.example.data.model.AppSettings
import com.example.data.model.BookBookmark
import com.example.data.model.BookNote
import com.example.data.model.Bookmark
import com.example.data.model.Collection
import com.example.data.model.MangaItem
import com.example.data.model.ReadingProgressBackupItem
import com.example.data.model.ReadingStatus
import com.example.data.model.Series
import com.example.data.model.WebBookmark
import com.example.data.repository.BookNotesStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.net.URI
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Locale
import java.util.concurrent.TimeUnit
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * Granular, 100% transparent preferences controlling exactly what an optional Kuro account saves.
 * Private Vault files, API keys, AI model weights, and heavy local media files are NEVER stored here.
 */
@Serializable
data class AccountSyncPreferences(
    val saveReadingProgress: Boolean = true,
    val saveSeriesAndCollections: Boolean = true,
    val saveBookmarksAndNotes: Boolean = true,
    val saveAppPreferences: Boolean = false,
    val saveWebBookmarks: Boolean = false
)

@Serializable
data class StoredAccountRecord(
    val accountId: String,
    val email: String,
    val displayName: String = "",
    val passwordSaltBase64: String,
    val passwordHashBase64: String,
    val createdAtMs: Long = System.currentTimeMillis(),
    val lastSyncAtMs: Long = 0L,
    val syncFolderUri: String? = null,
    val syncFolderLabel: String = "",
    val syncPrefs: AccountSyncPreferences = AccountSyncPreferences()
)

@Serializable
data class AccountRegistryState(
    val activeAccountId: String? = null,
    val accounts: List<StoredAccountRecord> = emptyList()
)

@Serializable
data class AccountAppPreferencesSnapshot(
    val themeName: String? = null,
    val accentColor: String? = null,
    val useCustomColors: Boolean? = null,
    val language: String? = null,
    val defaultReadingDirectionName: String? = null,
    val swipeSensitivityName: String? = null,
    val keepScreenAwake: Boolean? = null,
    val autoSaveProgress: Boolean? = null,
    val adGuardDnsEnabled: Boolean? = null
)

@Serializable
data class KuroAccountSnapshot(
    val schemaVersion: Int = 1,
    val accountId: String,
    val email: String,
    val displayName: String = "",
    val updatedAtMs: Long = System.currentTimeMillis(),
    val syncPrefs: AccountSyncPreferences = AccountSyncPreferences(),
    val readingProgress: List<ReadingProgressBackupItem>? = null,
    val series: List<Series>? = null,
    val collections: List<Collection>? = null,
    val bookmarks: List<Bookmark>? = null,
    val bookBookmarks: List<BookBookmark>? = null,
    val bookNotes: List<BookNote>? = null,
    val appPreferences: AccountAppPreferencesSnapshot? = null,
    val webBookmarks: List<WebBookmark>? = null
)

enum class VerificationPurpose(val wireValue: String) {
    SIGN_UP("signup"),
    SIGN_IN("signin"),
    SWITCH("switch")
}

data class PendingSignInVerification(
    val purpose: VerificationPurpose,
    val email: String,
    val maskedEmail: String,
    val expiresAtMs: Long,
    val resendAvailableAtMs: Long,
    val attemptsRemaining: Int
)

data class AccountTransparencySummary(
    val isSignedIn: Boolean = false,
    val email: String = "",
    val displayName: String = "",
    val lastSyncAtMs: Long = 0L,
    val syncFolderUri: String? = null,
    val syncFolderLabel: String = "",
    val syncPrefs: AccountSyncPreferences = AccountSyncPreferences(),
    val savedAccounts: List<StoredAccountRecord> = emptyList(),
    val progressTitlesCount: Int = 0,
    val seriesCount: Int = 0,
    val collectionsCount: Int = 0,
    val bookmarksCount: Int = 0,
    val webBookmarksCount: Int = 0,
    val snapshotSizeBytes: Long = 0L,
    val verificationServerUrl: String = "",
    val verificationServerConfigured: Boolean = false,
    val pendingSignIn: PendingSignInVerification? = null
) {
    val activeEmail: String?
        get() = email.ifBlank { null }

    val activeDisplayName: String
        get() = displayName
}

data class AccountSyncOutcome(
    val messageEs: String,
    val messageEn: String,
    val restoredProgressCount: Int = 0,
    val syncedToFolder: Boolean = false
)

sealed class SignInStepResult {
    data class Verified(val outcome: AccountSyncOutcome) : SignInStepResult()
    data class VerificationRequired(
        val verification: PendingSignInVerification,
        val messageEs: String,
        val messageEn: String
    ) : SignInStepResult()
}

class KuroAccountManager(
    private val context: Context,
    private val db: KuroDatabase,
    private val settingsStore: SettingsDataStore,
    private val bookNotesStore: BookNotesStore
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = true
    }
    private val lock = Any()
    private val accountsDir: File by lazy {
        File(context.filesDir, "kuro_accounts").apply { mkdirs() }
    }
    private val registryFile: File by lazy {
        File(accountsDir, "registry.json")
    }

    @Serializable
    private data class OtpRequestPayload(
        val email: String,
        val purpose: String,
        val language: String
    )

    @Serializable
    private data class OtpVerifyPayload(
        val email: String,
        val purpose: String,
        val code: String
    )

    @Serializable
    private data class OtpServerResponse(
        val ok: Boolean = false,
        val verified: Boolean = false,
        val expiresInSec: Long? = null,
        val resendAfterSec: Long? = null,
        val attemptsRemaining: Int? = null,
        val error: String? = null
    )

    private data class InternalOtpChallenge(
        val purpose: VerificationPurpose,
        val accountId: String,
        val email: String,
        val displayNameOverride: String?,
        val syncPrefsOverride: AccountSyncPreferences?,
        val newAccountSaltBase64: String? = null,
        val newAccountHashBase64: String? = null,
        val expiresAtMs: Long,
        val resendAvailableAtMs: Long,
        val attemptsRemaining: Int
    )

    private val prefs by lazy {
        context.getSharedPreferences(OTP_PREFS_NAME, Context.MODE_PRIVATE)
    }

    private val otpHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .writeTimeout(10, TimeUnit.SECONDS)
            .callTimeout(20, TimeUnit.SECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
    }

    @Volatile
    private var activeChallenge: InternalOtpChallenge? = null

    private val _state = MutableStateFlow(AccountTransparencySummary())
    val state: StateFlow<AccountTransparencySummary> = _state.asStateFlow()

    fun getConfiguredVerificationEndpoint(): String {
        val saved = prefs.getString(KEY_OTP_ENDPOINT, "").orEmpty().trim()
        if (saved.isNotEmpty()) return normalizeHttpsEndpoint(saved).orEmpty()
        val builtIn = BuildConfig.KURO_EMAIL_OTP_ENDPOINT.trim()
        return if (builtIn.isNotEmpty()) normalizeHttpsEndpoint(builtIn).orEmpty() else ""
    }

    suspend fun saveVerificationEndpoint(rawUrl: String, isEnglish: Boolean = false): Result<String> = withContext(Dispatchers.IO) {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) {
            prefs.edit().remove(KEY_OTP_ENDPOINT).apply()
            synchronized(lock) { activeChallenge = null }
            refreshState()
            return@withContext Result.success("")
        }
        val normalized = normalizeHttpsEndpoint(trimmed)
            ?: return@withContext Result.failure(
                IllegalArgumentException(
                    if (isEnglish) "Enter a valid HTTPS server URL (e.g. https://kuro-otp.yourname.workers.dev)."
                    else "Ingresa una URL HTTPS válida (por ej. https://kuro-otp.tunombre.workers.dev)."
                )
            )
        prefs.edit().putString(KEY_OTP_ENDPOINT, normalized).apply()
        synchronized(lock) { activeChallenge = null }
        refreshState()
        Result.success(normalized)
    }

    suspend fun refreshState() = withContext(Dispatchers.IO) {
        val reg = readRegistry()
        val active = reg.accounts.firstOrNull { it.accountId == reg.activeAccountId }
        val snapFile = active?.let { snapshotFileFor(it.accountId) }
        val snapBytes = if (snapFile != null && snapFile.exists()) snapFile.length() else 0L

        val mangas = runCatching { db.mangaDao().getAll() }.getOrDefault(emptyList())
        val series = runCatching { db.seriesDao().getAll() }.getOrDefault(emptyList())
        val cols = runCatching { db.collectionDao().getAll() }.getOrDefault(emptyList())
        val bms = runCatching { db.bookmarkDao().getAll() }.getOrDefault(emptyList())
        bookNotesStore.awaitWarmUp()
        val bookNotesCount = bookNotesStore.getAllNotes().size
        val bookBmsCount = bookNotesStore.getAllBookmarks().size
        val settings = runCatching { settingsStore.getSettings() }.getOrDefault(AppSettings())

        val pendingSummary = synchronized(lock) {
            val ch = activeChallenge
            if (ch != null && System.currentTimeMillis() > ch.expiresAtMs) {
                activeChallenge = null
                null
            } else {
                ch?.toPublic()
            }
        }
        val endpoint = getConfiguredVerificationEndpoint()

        _state.value = AccountTransparencySummary(
            isSignedIn = active != null,
            email = active?.email.orEmpty(),
            displayName = active?.displayName.orEmpty(),
            lastSyncAtMs = active?.lastSyncAtMs ?: 0L,
            syncFolderUri = active?.syncFolderUri,
            syncFolderLabel = active?.syncFolderLabel.orEmpty(),
            syncPrefs = active?.syncPrefs ?: AccountSyncPreferences(),
            savedAccounts = reg.accounts,
            progressTitlesCount = mangas.size,
            seriesCount = series.size,
            collectionsCount = cols.size,
            bookmarksCount = bms.size + bookNotesCount + bookBmsCount,
            webBookmarksCount = settings.webBookmarks.size,
            snapshotSizeBytes = snapBytes,
            verificationServerUrl = endpoint,
            verificationServerConfigured = endpoint.isNotEmpty(),
            pendingSignIn = if (active == null) pendingSummary else null
        )
    }

    fun isValidEmail(raw: String): Boolean {
        val trimmed = raw.trim()
        if (trimmed.isEmpty() || trimmed.length > 160) return false
        return android.util.Patterns.EMAIL_ADDRESS.matcher(trimmed).matches()
    }

    suspend fun beginCreateOrSignIn(
        emailInput: String,
        passwordInput: String,
        displayNameInput: String,
        createNewIfMissing: Boolean,
        initialPrefs: AccountSyncPreferences? = null,
        isEnglish: Boolean = false
    ): Result<SignInStepResult> = withContext(Dispatchers.IO) {
        val cleanEmail = emailInput.trim().lowercase(Locale.ROOT)
        if (!isValidEmail(cleanEmail)) {
            return@withContext Result.failure(
                IllegalArgumentException(
                    if (isEnglish) "Enter a valid email address." else "Ingresa un correo electrónico válido."
                )
            )
        }
        if (passwordInput.length < 4) {
            return@withContext Result.failure(
                IllegalArgumentException(
                    if (isEnglish) "Password must be at least 4 characters." else "La contraseña debe tener al menos 4 caracteres."
                )
            )
        }

        val endpoint = requireConfiguredEndpoint(isEnglish)
            .getOrElse { return@withContext Result.failure(it) }

        val existing = synchronized(lock) {
            val reg = readRegistry()
            reg.accounts.firstOrNull { it.email.equals(cleanEmail, ignoreCase = true) }
        }

        if (existing != null) {
            val verified = verifyPassword(passwordInput, existing.passwordSaltBase64, existing.passwordHashBase64)
            if (!verified) {
                return@withContext Result.failure(
                    IllegalArgumentException(
                        if (isEnglish) "Incorrect password for this email." else "Contraseña incorrecta para este correo."
                    )
                )
            }
            val serverResp = requestRemoteOtp(endpoint, existing.email, VerificationPurpose.SIGN_IN, isEnglish)
                .getOrElse { return@withContext Result.failure(it) }
            val challenge = storeRemoteChallenge(
                purpose = VerificationPurpose.SIGN_IN,
                accountId = existing.accountId,
                email = existing.email,
                displayNameOverride = displayNameInput.trim().takeIf { it.isNotBlank() },
                syncPrefsOverride = initialPrefs,
                serverResp = serverResp
            )
            refreshState()
            return@withContext Result.success(
                SignInStepResult.VerificationRequired(
                    verification = challenge.toPublic(),
                    messageEs = "Enviamos un código de 6 dígitos al correo ${challenge.toPublic().maskedEmail}",
                    messageEn = "We sent a 6-digit code to ${challenge.toPublic().maskedEmail}"
                )
            )
        }

        if (!createNewIfMissing) {
            return@withContext Result.failure(
                IllegalArgumentException(
                    if (isEnglish) {
                        "No local profile found for this email. Switch to \"Create account\" or import your .kuroacct file."
                    } else {
                        "No hay un perfil local para ese correo. Usa \"Crear cuenta\" o importa tu archivo .kuroacct."
                    }
                )
            )
        }

        // Account creation MUST also verify email ownership via the HTTPS server before saving the profile
        val serverResp = requestRemoteOtp(endpoint, cleanEmail, VerificationPurpose.SIGN_UP, isEnglish)
            .getOrElse { return@withContext Result.failure(it) }
        val salt = generateSalt()
        val passwordHash = hashPassword(passwordInput, salt)
        val challenge = storeRemoteChallenge(
            purpose = VerificationPurpose.SIGN_UP,
            accountId = sha256Hex(cleanEmail).take(16),
            email = cleanEmail,
            displayNameOverride = displayNameInput.trim().ifBlank { cleanEmail.substringBefore("@") },
            syncPrefsOverride = initialPrefs ?: AccountSyncPreferences(),
            newAccountSaltBase64 = Base64.encodeToString(salt, Base64.NO_WRAP),
            newAccountHashBase64 = passwordHash,
            serverResp = serverResp
        )
        refreshState()
        Result.success(
            SignInStepResult.VerificationRequired(
                verification = challenge.toPublic(),
                messageEs = "Enviamos un código de 6 dígitos al correo ${challenge.toPublic().maskedEmail} para confirmar tu cuenta",
                messageEn = "We sent a 6-digit code to ${challenge.toPublic().maskedEmail} to verify your new account"
            )
        )
    }

    suspend fun beginSwitchSavedAccount(
        accountId: String,
        passwordInput: String,
        isEnglish: Boolean = false
    ): Result<SignInStepResult> = withContext(Dispatchers.IO) {
        val target = synchronized(lock) {
            readRegistry().accounts.firstOrNull { it.accountId == accountId }
        } ?: return@withContext Result.failure(
            IllegalArgumentException(if (isEnglish) "Account not found." else "Cuenta no encontrada.")
        )

        if (!verifyPassword(passwordInput, target.passwordSaltBase64, target.passwordHashBase64)) {
            return@withContext Result.failure(
                IllegalArgumentException(if (isEnglish) "Incorrect password." else "Contraseña incorrecta.")
            )
        }

        val endpoint = requireConfiguredEndpoint(isEnglish)
            .getOrElse { return@withContext Result.failure(it) }
        val serverResp = requestRemoteOtp(endpoint, target.email, VerificationPurpose.SWITCH, isEnglish)
            .getOrElse { return@withContext Result.failure(it) }
        val challenge = storeRemoteChallenge(
            purpose = VerificationPurpose.SWITCH,
            accountId = target.accountId,
            email = target.email,
            displayNameOverride = null,
            syncPrefsOverride = null,
            serverResp = serverResp
        )
        refreshState()
        Result.success(
            SignInStepResult.VerificationRequired(
                verification = challenge.toPublic(),
                messageEs = "Enviamos un código de 6 dígitos al correo ${challenge.toPublic().maskedEmail}",
                messageEn = "We sent a 6-digit code to ${challenge.toPublic().maskedEmail}"
            )
        )
    }

    suspend fun verifySignInCode(
        codeInput: String,
        isEnglish: Boolean = false
    ): Result<AccountSyncOutcome> = withContext(Dispatchers.IO) {
        val cleanCode = codeInput.filter { it.isDigit() }
        if (cleanCode.length != OTP_LENGTH) {
            return@withContext Result.failure(
                IllegalArgumentException(
                    if (isEnglish) "Enter the 6-digit verification code from your email." else "Ingresa el código de 6 dígitos que llegó a tu correo."
                )
            )
        }

        val endpoint = requireConfiguredEndpoint(isEnglish)
            .getOrElse { return@withContext Result.failure(it) }

        val now = System.currentTimeMillis()
        val challenge = synchronized(lock) {
            val ch = activeChallenge ?: return@withContext Result.failure(
                IllegalArgumentException(
                    if (isEnglish) "No pending verification code. Request a new one." else "No hay ningún código pendiente. Solicita uno nuevo."
                )
            )
            if (now > ch.expiresAtMs) {
                activeChallenge = null
                refreshStateUnsafe()
                return@withContext Result.failure(
                    IllegalArgumentException(
                        if (isEnglish) "The verification code expired. Request a new one." else "El código expiró. Solicita uno nuevo."
                    )
                )
            }
            ch
        }

        val verifyResult = verifyRemoteOtp(endpoint, challenge.email, challenge.purpose, cleanCode, isEnglish)
        if (verifyResult.isFailure) {
            val nextAttempts = synchronized(lock) {
                val cur = activeChallenge
                if (cur != null && cur.email == challenge.email && cur.purpose == challenge.purpose) {
                    val serverAttempts = (verifyResult.exceptionOrNull() as? OtpServerException)?.attemptsRemaining
                    val remaining = serverAttempts ?: (cur.attemptsRemaining - 1).coerceAtLeast(0)
                    activeChallenge = if (remaining == 0) null else cur.copy(attemptsRemaining = remaining)
                    refreshStateUnsafe()
                    remaining
                } else {
                    0
                }
            }
            val rawMsg = verifyResult.exceptionOrNull()?.message
            val finalMsg = rawMsg?.takeIf { it.isNotBlank() } ?: if (nextAttempts == 0) {
                if (isEnglish) "Too many failed attempts. Request a new code."
                else "Demasiados intentos fallidos. Solicita un nuevo código."
            } else {
                if (isEnglish) "Incorrect code. $nextAttempts attempt(s) left."
                else "Código incorrecto. Te quedan $nextAttempts intento(s)."
            }
            return@withContext Result.failure(IllegalArgumentException(finalMsg))
        }

        // Single-use invalidation after server confirmed inbox ownership
        synchronized(lock) { activeChallenge = null }

        if (challenge.purpose == VerificationPurpose.SIGN_UP) {
            val saltB64 = challenge.newAccountSaltBase64
            val hashB64 = challenge.newAccountHashBase64
            if (saltB64.isNullOrBlank() || hashB64.isNullOrBlank()) {
                refreshState()
                return@withContext Result.failure(
                    IllegalStateException(if (isEnglish) "Account setup state lost. Try again." else "Se perdió el registro pendiente. Intenta de nuevo.")
                )
            }
            val newRecord = StoredAccountRecord(
                accountId = challenge.accountId,
                email = challenge.email,
                displayName = challenge.displayNameOverride.orEmpty().ifBlank { challenge.email.substringBefore("@") },
                passwordSaltBase64 = saltB64,
                passwordHashBase64 = hashB64,
                createdAtMs = System.currentTimeMillis(),
                syncPrefs = challenge.syncPrefsOverride ?: AccountSyncPreferences()
            )
            synchronized(lock) {
                val reg = readRegistry()
                val filtered = reg.accounts.filterNot { it.accountId == newRecord.accountId }
                writeRegistry(reg.copy(activeAccountId = newRecord.accountId, accounts = listOf(newRecord) + filtered))
            }
            val outcome = syncNowInternal(newRecord, pullFromLinkedFolderFirst = false)
            refreshState()
            return@withContext Result.success(
                outcome.copy(
                    messageEs = "Correo verificado y cuenta creada: ${newRecord.email}",
                    messageEn = "Email verified & account created: ${newRecord.email}"
                )
            )
        }

        val updatedRecord = synchronized(lock) {
            val reg = readRegistry()
            val existing = reg.accounts.firstOrNull { it.accountId == challenge.accountId }
                ?: return@withContext Result.failure(
                    IllegalArgumentException(if (isEnglish) "Account not found." else "Cuenta no encontrada.")
                )
            val updated = existing.copy(
                displayName = challenge.displayNameOverride ?: existing.displayName,
                syncPrefs = challenge.syncPrefsOverride ?: existing.syncPrefs
            )
            val nextList = reg.accounts.map { if (it.accountId == updated.accountId) updated else it }
            writeRegistry(reg.copy(activeAccountId = updated.accountId, accounts = nextList))
            updated
        }

        val outcome = syncNowInternal(updatedRecord, pullFromLinkedFolderFirst = true)
        refreshState()
        Result.success(
            outcome.copy(
                messageEs = "Correo verificado e inicio de sesión completado: ${updatedRecord.email}",
                messageEn = "Email verified & signed in as ${updatedRecord.email}"
            )
        )
    }

    suspend fun resendSignInCode(isEnglish: Boolean = false): Result<PendingSignInVerification> = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val prev = synchronized(lock) { activeChallenge }
            ?: return@withContext Result.failure(
                IllegalArgumentException(
                    if (isEnglish) "No pending verification request." else "No hay ninguna verificación pendiente."
                )
            )
        val remainingSec = ((prev.resendAvailableAtMs - now + 999L) / 1000L).coerceAtLeast(0L)
        if (remainingSec > 0L) {
            return@withContext Result.failure(
                IllegalArgumentException(
                    if (isEnglish) "Wait ${remainingSec}s before requesting another code."
                    else "Espera ${remainingSec}s antes de pedir otro código."
                )
            )
        }
        val endpoint = requireConfiguredEndpoint(isEnglish)
            .getOrElse { return@withContext Result.failure(it) }
        val serverResp = requestRemoteOtp(endpoint, prev.email, prev.purpose, isEnglish)
            .getOrElse { return@withContext Result.failure(it) }
        val fresh = storeRemoteChallenge(
            purpose = prev.purpose,
            accountId = prev.accountId,
            email = prev.email,
            displayNameOverride = prev.displayNameOverride,
            syncPrefsOverride = prev.syncPrefsOverride,
            newAccountSaltBase64 = prev.newAccountSaltBase64,
            newAccountHashBase64 = prev.newAccountHashBase64,
            serverResp = serverResp
        )
        refreshState()
        Result.success(fresh.toPublic())
    }

    suspend fun cancelPendingSignIn() = withContext(Dispatchers.IO) {
        synchronized(lock) { activeChallenge = null }
        refreshState()
    }

    suspend fun signOut() = withContext(Dispatchers.IO) {
        val active = activeAccount()
        if (active != null) {
            runCatching { syncNowInternal(active, pullFromLinkedFolderFirst = false) }
        }
        synchronized(lock) {
            activeChallenge = null
            val reg = readRegistry()
            writeRegistry(reg.copy(activeAccountId = null))
        }
        refreshState()
    }

    suspend fun deleteActiveAccount(): Result<Unit> = withContext(Dispatchers.IO) {
        val active = activeAccount() ?: return@withContext Result.success(Unit)
        synchronized(lock) {
            activeChallenge = null
            val reg = readRegistry()
            val remaining = reg.accounts.filterNot { it.accountId == active.accountId }
            writeRegistry(reg.copy(activeAccountId = null, accounts = remaining))
        }
        runCatching { snapshotFileFor(active.accountId).delete() }
        refreshState()
        Result.success(Unit)
    }

    suspend fun updateSyncPreferences(prefs: AccountSyncPreferences): Result<AccountSyncOutcome> = withContext(Dispatchers.IO) {
        val active = activeAccount() ?: return@withContext Result.failure(IllegalStateException("Not signed in"))
        val updated = active.copy(syncPrefs = prefs)
        synchronized(lock) {
            val reg = readRegistry()
            writeRegistry(reg.copy(accounts = reg.accounts.map { if (it.accountId == updated.accountId) updated else it }))
        }
        val outcome = syncNowInternal(updated, pullFromLinkedFolderFirst = false)
        refreshState()
        Result.success(outcome)
    }

    suspend fun linkSyncFolder(treeUri: Uri): Result<String> = withContext(Dispatchers.IO) {
        val active = activeAccount() ?: return@withContext Result.failure(IllegalStateException("Not signed in"))
        val docTree = DocumentFile.fromTreeUri(context, treeUri)
        val label = docTree?.name?.takeIf { it.isNotBlank() } ?: "Google Drive / Documents"
        val updated = active.copy(syncFolderUri = treeUri.toString(), syncFolderLabel = label)
        synchronized(lock) {
            val reg = readRegistry()
            writeRegistry(reg.copy(accounts = reg.accounts.map { if (it.accountId == updated.accountId) updated else it }))
        }
        syncNowInternal(updated, pullFromLinkedFolderFirst = true)
        refreshState()
        Result.success(label)
    }

    suspend fun unlinkSyncFolder() = withContext(Dispatchers.IO) {
        val active = activeAccount() ?: return@withContext
        val updated = active.copy(syncFolderUri = null, syncFolderLabel = "")
        synchronized(lock) {
            val reg = readRegistry()
            writeRegistry(reg.copy(accounts = reg.accounts.map { if (it.accountId == updated.accountId) updated else it }))
        }
        refreshState()
    }

    suspend fun syncNow(): Result<AccountSyncOutcome> = withContext(Dispatchers.IO) {
        val active = activeAccount() ?: return@withContext Result.failure(IllegalStateException("Not signed in"))
        val outcome = syncNowInternal(active, pullFromLinkedFolderFirst = true)
        refreshState()
        Result.success(outcome)
    }

    suspend fun syncIfSignedInSilently() = withContext(Dispatchers.IO) {
        val active = activeAccount() ?: return@withContext
        runCatching {
            syncNowInternal(active, pullFromLinkedFolderFirst = false)
            refreshState()
        }
    }

    suspend fun exportAccountSnapshotToUri(destUri: Uri): Result<Unit> = withContext(Dispatchers.IO) {
        val active = activeAccount() ?: return@withContext Result.failure(IllegalStateException("Not signed in"))
        val snapshot = buildCurrentSnapshot(active)
        val encoded = json.encodeToString(snapshot)
        context.contentResolver.openOutputStream(destUri)?.use { out ->
            out.write(encoded.toByteArray(Charsets.UTF_8))
        } ?: return@withContext Result.failure(IllegalStateException("Cannot write file"))
        Result.success(Unit)
    }

    suspend fun importAndApplyAccountFile(
        sourceUri: Uri,
        emailInput: String,
        passwordInput: String,
        isEnglish: Boolean = false
    ): Result<AccountSyncOutcome> = withContext(Dispatchers.IO) {
        val raw = context.contentResolver.openInputStream(sourceUri)?.use {
            it.bufferedReader(Charsets.UTF_8).readText()
        } ?: return@withContext Result.failure(
            IllegalArgumentException(if (isEnglish) "Could not read file." else "No se pudo leer el archivo.")
        )

        val snap = runCatching { json.decodeFromString<KuroAccountSnapshot>(raw) }.getOrNull()
            ?: return@withContext Result.failure(
                IllegalArgumentException(if (isEnglish) "Invalid .kuroacct file." else "Archivo .kuroacct inválido.")
            )

        val targetEmail = emailInput.trim().lowercase(Locale.ROOT).ifBlank { snap.email }
        if (!targetEmail.equals(snap.email, ignoreCase = true)) {
            return@withContext Result.failure(
                IllegalArgumentException(
                    if (isEnglish) "This file belongs to ${snap.email}." else "Este archivo pertenece a ${snap.email}."
                )
            )
        }
        if (passwordInput.length < 4) {
            return@withContext Result.failure(
                IllegalArgumentException(
                    if (isEnglish) "Enter a password (min 4 characters) to protect this device profile."
                    else "Ingresa una contraseña (mín. 4 caracteres) para proteger el perfil en este dispositivo."
                )
            )
        }

        val existing = synchronized(lock) {
            readRegistry().accounts.firstOrNull { it.email.equals(snap.email, ignoreCase = true) }
        }
        val record = if (existing != null) {
            if (!verifyPassword(passwordInput, existing.passwordSaltBase64, existing.passwordHashBase64)) {
                return@withContext Result.failure(
                    IllegalArgumentException(if (isEnglish) "Incorrect password." else "Contraseña incorrecta.")
                )
            }
            existing.copy(syncPrefs = snap.syncPrefs)
        } else {
            val salt = generateSalt()
            StoredAccountRecord(
                accountId = snap.accountId.ifBlank { sha256Hex(snap.email).take(16) },
                email = snap.email,
                displayName = snap.displayName.ifBlank { snap.email.substringBefore("@") },
                passwordSaltBase64 = Base64.encodeToString(salt, Base64.NO_WRAP),
                passwordHashBase64 = hashPassword(passwordInput, salt),
                createdAtMs = System.currentTimeMillis(),
                syncPrefs = snap.syncPrefs
            )
        }

        synchronized(lock) {
            val reg = readRegistry()
            val others = reg.accounts.filterNot { it.accountId == record.accountId }
            writeRegistry(reg.copy(activeAccountId = record.accountId, accounts = listOf(record) + others))
        }

        val restoredCount = applySnapshotIntoDevice(snap, record.syncPrefs)
        val outcome = syncNowInternal(record, pullFromLinkedFolderFirst = false)
        refreshState()
        Result.success(
            outcome.copy(
                messageEs = "Perfil restaurado (${record.email}) · $restoredCount progreso(s) aplicados",
                messageEn = "Profile restored (${record.email}) · $restoredCount progress item(s) applied",
                restoredProgressCount = restoredCount
            )
        )
    }

    private suspend fun syncNowInternal(
        account: StoredAccountRecord,
        pullFromLinkedFolderFirst: Boolean
    ): AccountSyncOutcome {
        var restoredFromRemote = 0
        val fileName = "kuro_sync_${account.accountId}.kuroacct"

        if (pullFromLinkedFolderFirst && !account.syncFolderUri.isNullOrBlank()) {
            runCatching {
                val tree = DocumentFile.fromTreeUri(context, Uri.parse(account.syncFolderUri))
                val remoteFile = tree?.findFile(fileName)
                if (remoteFile != null && remoteFile.exists()) {
                    val raw = context.contentResolver.openInputStream(remoteFile.uri)?.use {
                        it.bufferedReader(Charsets.UTF_8).readText()
                    }
                    if (!raw.isNullOrBlank()) {
                        val remoteSnap = json.decodeFromString<KuroAccountSnapshot>(raw)
                        if (remoteSnap.updatedAtMs > account.lastSyncAtMs) {
                            restoredFromRemote = applySnapshotIntoDevice(remoteSnap, account.syncPrefs)
                        }
                    }
                }
            }
        }

        val localSnapFile = snapshotFileFor(account.accountId)
        if (pullFromLinkedFolderFirst && restoredFromRemote == 0 && localSnapFile.exists()) {
            runCatching {
                val existingSnap = json.decodeFromString<KuroAccountSnapshot>(localSnapFile.readText())
                if (existingSnap.updatedAtMs > account.lastSyncAtMs) {
                    restoredFromRemote = applySnapshotIntoDevice(existingSnap, account.syncPrefs)
                }
            }
        }

        val freshSnapshot = buildCurrentSnapshot(account)
        val encoded = json.encodeToString(freshSnapshot)
        localSnapFile.writeText(encoded, Charsets.UTF_8)

        var wroteFolder = false
        if (!account.syncFolderUri.isNullOrBlank()) {
            wroteFolder = runCatching {
                val tree = DocumentFile.fromTreeUri(context, Uri.parse(account.syncFolderUri))
                if (tree != null && tree.canWrite()) {
                    val existingDoc = tree.findFile(fileName)
                    val targetDoc = existingDoc ?: tree.createFile("application/octet-stream", fileName)
                    if (targetDoc != null) {
                        context.contentResolver.openOutputStream(targetDoc.uri, "wt")?.use { out ->
                            out.write(encoded.toByteArray(Charsets.UTF_8))
                        }
                        true
                    } else {
                        false
                    }
                } else {
                    false
                }
            }.getOrDefault(false)
        }

        val syncedAt = System.currentTimeMillis()
        synchronized(lock) {
            val reg = readRegistry()
            val updatedAccounts = reg.accounts.map {
                if (it.accountId == account.accountId) it.copy(lastSyncAtMs = syncedAt) else it
            }
            writeRegistry(reg.copy(accounts = updatedAccounts))
        }

        return AccountSyncOutcome(
            messageEs = if (wroteFolder) "Progreso guardado y sincronizado con carpeta" else "Progreso guardado en tu perfil local",
            messageEn = if (wroteFolder) "Progress saved & synced to folder" else "Progress saved to local profile",
            restoredProgressCount = restoredFromRemote,
            syncedToFolder = wroteFolder
        )
    }

    private suspend fun buildCurrentSnapshot(account: StoredAccountRecord): KuroAccountSnapshot {
        val prefs = account.syncPrefs
        val mangas = if (prefs.saveReadingProgress) db.mangaDao().getAll().map { it.toDomain() } else emptyList()
        val series = if (prefs.saveSeriesAndCollections) db.seriesDao().getAll().map { it.toDomain() } else null
        val collections = if (prefs.saveSeriesAndCollections) db.collectionDao().getAll().map { it.toDomain() } else null
        val bookmarks = if (prefs.saveBookmarksAndNotes) db.bookmarkDao().getAll().map { it.toDomain() } else null
        if (prefs.saveBookmarksAndNotes) bookNotesStore.awaitWarmUp()
        val bookBookmarks = if (prefs.saveBookmarksAndNotes) bookNotesStore.getAllBookmarks() else null
        val bookNotes = if (prefs.saveBookmarksAndNotes) bookNotesStore.getAllNotes() else null
        val settings = settingsStore.getSettings()

        val progressList = if (prefs.saveReadingProgress) {
            mangas.map { m ->
                ReadingProgressBackupItem(
                    id = m.id,
                    title = m.title,
                    originalFilename = m.originalFilename,
                    currentPage = m.currentPage,
                    scrollPosition = m.scrollPosition,
                    status = m.status,
                    lastReadDate = m.lastReadDate,
                    isFavorite = m.isFavorite
                )
            }
        } else null

        val appPrefsSnap = if (prefs.saveAppPreferences) {
            AccountAppPreferencesSnapshot(
                themeName = settings.theme.name,
                accentColor = settings.accentColor,
                useCustomColors = settings.useCustomColors,
                language = settings.language,
                defaultReadingDirectionName = settings.defaultReadingDirection.name,
                swipeSensitivityName = settings.swipeSensitivity.name,
                keepScreenAwake = settings.keepScreenAwake,
                autoSaveProgress = settings.autoSaveProgress,
                adGuardDnsEnabled = settings.adGuardDnsEnabled
            )
        } else null

        val webBookmarksSnap = if (prefs.saveWebBookmarks) settings.webBookmarks else null

        return KuroAccountSnapshot(
            schemaVersion = 1,
            accountId = account.accountId,
            email = account.email,
            displayName = account.displayName,
            updatedAtMs = System.currentTimeMillis(),
            syncPrefs = prefs,
            readingProgress = progressList,
            series = series,
            collections = collections,
            bookmarks = bookmarks,
            bookBookmarks = bookBookmarks,
            bookNotes = bookNotes,
            appPreferences = appPrefsSnap,
            webBookmarks = webBookmarksSnap
        )
    }

    private suspend fun applySnapshotIntoDevice(
        snap: KuroAccountSnapshot,
        prefs: AccountSyncPreferences
    ): Int {
        var applied = 0
        if (prefs.saveReadingProgress && !snap.readingProgress.isNullOrEmpty()) {
            val currentMangas = db.mangaDao().getAll().map { it.toDomain() }
            val byId = currentMangas.associateBy { it.id }
            val byTitle = currentMangas.associateBy { "${it.title.lowercase(Locale.ROOT)}|${it.originalFilename.lowercase(Locale.ROOT)}" }
            snap.readingProgress.forEach { p ->
                val target: MangaItem? = byId[p.id] ?: byTitle["${p.title.lowercase(Locale.ROOT)}|${p.originalFilename.lowercase(Locale.ROOT)}"]
                if (target != null && p.lastReadDate >= target.lastReadDate) {
                    val updated = target.copy(
                        currentPage = p.currentPage.coerceIn(1, target.pageCount.coerceAtLeast(1)),
                        scrollPosition = p.scrollPosition,
                        status = if (p.currentPage >= target.pageCount && target.pageCount > 1) ReadingStatus.COMPLETED else p.status,
                        lastReadDate = p.lastReadDate,
                        isFavorite = p.isFavorite || target.isFavorite
                    )
                    db.mangaDao().upsert(updated.toEntity())
                    applied++
                }
            }
        }
        if (prefs.saveSeriesAndCollections) {
            snap.series?.forEach { s ->
                val existing = db.seriesDao().getById(s.id)
                if (existing == null || s.updatedAt > existing.updatedAt) {
                    db.seriesDao().upsert(s.toEntity())
                }
            }
            if (!snap.collections.isNullOrEmpty()) {
                val existingIds = db.collectionDao().getAll().map { it.id }.toSet()
                val toUpsert = snap.collections.filter { it.id !in existingIds }
                if (toUpsert.isNotEmpty()) {
                    db.collectionDao().upsertAll(toUpsert.map { it.toEntity() })
                }
            }
        }
        if (prefs.saveBookmarksAndNotes) {
            bookNotesStore.awaitWarmUp()
            snap.bookmarks?.forEach { bm ->
                db.bookmarkDao().upsert(bm.toEntity())
            }
            snap.bookNotes?.let { notes ->
                if (notes.isNotEmpty()) bookNotesStore.mergeNotes(notes)
            }
            snap.bookBookmarks?.let { bms ->
                if (bms.isNotEmpty()) bookNotesStore.mergeBookmarks(bms)
            }
        }
        if (prefs.saveAppPreferences) {
            snap.appPreferences?.let { ap ->
                settingsStore.updateSettings { cur ->
                    val nextTheme = ap.themeName?.let { name ->
                        runCatching { com.example.data.model.AppThemeMode.valueOf(name) }.getOrNull()
                    } ?: cur.theme
                    val nextDir = ap.defaultReadingDirectionName?.let { name ->
                        runCatching { com.example.data.model.ReadingDirection.valueOf(name) }.getOrNull()
                    } ?: cur.defaultReadingDirection
                    val nextSwipe = ap.swipeSensitivityName?.let { name ->
                        runCatching { com.example.data.model.SwipeSensitivity.valueOf(name) }.getOrNull()
                    } ?: cur.swipeSensitivity
                    cur.copy(
                        theme = nextTheme,
                        accentColor = ap.accentColor ?: cur.accentColor,
                        useCustomColors = ap.useCustomColors ?: cur.useCustomColors,
                        language = ap.language ?: cur.language,
                        defaultReadingDirection = nextDir,
                        swipeSensitivity = nextSwipe,
                        keepScreenAwake = ap.keepScreenAwake ?: cur.keepScreenAwake,
                        autoSaveProgress = ap.autoSaveProgress ?: cur.autoSaveProgress,
                        adGuardDnsEnabled = ap.adGuardDnsEnabled ?: cur.adGuardDnsEnabled
                    )
                }
            }
        }
        if (prefs.saveWebBookmarks && !snap.webBookmarks.isNullOrEmpty()) {
            settingsStore.updateSettings { cur ->
                val existingUrls = cur.webBookmarks.map { it.url }.toSet()
                val added = snap.webBookmarks.filter { it.url !in existingUrls }
                if (added.isEmpty()) cur else cur.copy(webBookmarks = cur.webBookmarks + added)
            }
        }
        return applied
    }

    private fun activeAccount(): StoredAccountRecord? {
        return synchronized(lock) {
            val reg = readRegistry()
            reg.accounts.firstOrNull { it.accountId == reg.activeAccountId }
        }
    }

    private fun snapshotFileFor(accountId: String): File = File(accountsDir, "kuro_sync_${accountId}.kuroacct")

    private fun readRegistry(): AccountRegistryState {
        if (!registryFile.exists()) return AccountRegistryState()
        return runCatching {
            json.decodeFromString<AccountRegistryState>(registryFile.readText(Charsets.UTF_8))
        }.getOrDefault(AccountRegistryState())
    }

    private fun writeRegistry(state: AccountRegistryState) {
        registryFile.writeText(json.encodeToString(state), Charsets.UTF_8)
    }

    private fun generateSalt(): ByteArray {
        val bytes = ByteArray(16)
        SecureRandom().nextBytes(bytes)
        return bytes
    }

    private fun hashPassword(password: String, salt: ByteArray): String {
        return runCatching {
            val spec = PBEKeySpec(password.toCharArray(), salt, 12_000, 256)
            val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            val hash = factory.generateSecret(spec).encoded
            Base64.encodeToString(hash, Base64.NO_WRAP)
        }.getOrElse {
            val digest = MessageDigest.getInstance("SHA-256")
            digest.update(salt)
            Base64.encodeToString(digest.digest(password.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)
        }
    }

    private fun verifyPassword(password: String, saltBase64: String, expectedHashBase64: String): Boolean {
        val salt = runCatching { Base64.decode(saltBase64, Base64.NO_WRAP) }.getOrNull() ?: return false
        val actual = hashPassword(password, salt)
        return MessageDigest.isEqual(actual.toByteArray(Charsets.UTF_8), expectedHashBase64.toByteArray(Charsets.UTF_8))
    }

    private fun sha256Hex(value: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }

    private class OtpServerException(
        override val message: String,
        val attemptsRemaining: Int? = null
    ) : RuntimeException(message)

    private fun requireConfiguredEndpoint(isEnglish: Boolean): Result<String> {
        val endpoint = getConfiguredVerificationEndpoint()
        if (endpoint.isEmpty()) {
            return Result.failure(
                IllegalStateException(
                    if (isEnglish) {
                        "Email verification server is not configured yet. Set an HTTPS verification endpoint below so codes are sent exclusively to the email owner's inbox."
                    } else {
                        "Aún no hay un servidor de verificación de correo configurado. Configura una URL HTTPS abajo para que el código llegue exclusivamente al correo del dueño."
                    }
                )
            )
        }
        return Result.success(endpoint)
    }

    private fun normalizeHttpsEndpoint(raw: String): String? {
        val cleaned = raw.trim().trimEnd('/')
        if (cleaned.isEmpty() || cleaned.length > 260 || cleaned.any { it.isWhitespace() }) return null
        val parsed = runCatching { URI(cleaned) }.getOrNull() ?: return null
        if (!"https".equals(parsed.scheme, ignoreCase = true)) return null
        if (parsed.host.isNullOrBlank()) return null
        if (!parsed.userInfo.isNullOrBlank()) return null
        if (!parsed.query.isNullOrBlank() || !parsed.fragment.isNullOrBlank()) return null
        return cleaned
    }

    private fun requestRemoteOtp(
        endpoint: String,
        email: String,
        purpose: VerificationPurpose,
        isEnglish: Boolean
    ): Result<OtpServerResponse> {
        val bodyJson = json.encodeToString(
            OtpRequestPayload(
                email = email,
                purpose = purpose.wireValue,
                language = if (isEnglish) "en" else "es"
            )
        )
        return postOtpJson("$endpoint/request-code", bodyJson, isEnglish)
    }

    private fun verifyRemoteOtp(
        endpoint: String,
        email: String,
        purpose: VerificationPurpose,
        code: String,
        isEnglish: Boolean
    ): Result<OtpServerResponse> {
        val bodyJson = json.encodeToString(
            OtpVerifyPayload(
                email = email,
                purpose = purpose.wireValue,
                code = code
            )
        )
        val res = postOtpJson("$endpoint/verify-code", bodyJson, isEnglish)
            .getOrElse { return Result.failure(it) }
        if (!res.verified) {
            return Result.failure(
                OtpServerException(
                    res.error?.takeIf { it.isNotBlank() }
                        ?: if (isEnglish) "Incorrect or expired verification code." else "Código incorrecto o expirado.",
                    attemptsRemaining = res.attemptsRemaining
                )
            )
        }
        return Result.success(res)
    }

    private fun postOtpJson(
        url: String,
        bodyJson: String,
        isEnglish: Boolean
    ): Result<OtpServerResponse> {
        return runCatching {
            val req = Request.Builder()
                .url(url)
                .post(bodyJson.toRequestBody(JSON_MEDIA_TYPE))
                .header("Accept", "application/json")
                .build()
            otpHttpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                val parsed = runCatching { json.decodeFromString<OtpServerResponse>(raw) }.getOrNull()
                if (!resp.isSuccessful) {
                    val serverMsg = parsed?.error?.takeIf { it.isNotBlank() }
                    val fallback = when (resp.code) {
                        429 -> if (isEnglish) "Too many requests. Wait a moment before trying again."
                        else "Demasiadas solicitudes. Espera un momento antes de intentar de nuevo."
                        400, 401, 403 -> if (isEnglish) "Invalid or expired code." else "Código inválido o expirado."
                        else -> if (isEnglish) "Verification server error (HTTP ${resp.code})."
                        else "Error del servidor de verificación (HTTP ${resp.code})."
                    }
                    throw OtpServerException(serverMsg ?: fallback, attemptsRemaining = parsed?.attemptsRemaining)
                }
                parsed ?: throw OtpServerException(
                    if (isEnglish) "Invalid response from verification server." else "Respuesta inválida del servidor de verificación."
                )
            }
        }.recoverCatching { err ->
            if (err is OtpServerException) throw err
            throw IllegalStateException(
                if (isEnglish) "Could not reach the email verification server. Check your connection and HTTPS URL."
                else "No se pudo conectar con el servidor de verificación de correo. Revisa tu conexión y la URL HTTPS."
            )
        }
    }

    private fun storeRemoteChallenge(
        purpose: VerificationPurpose,
        accountId: String,
        email: String,
        displayNameOverride: String?,
        syncPrefsOverride: AccountSyncPreferences?,
        newAccountSaltBase64: String? = null,
        newAccountHashBase64: String? = null,
        serverResp: OtpServerResponse
    ): InternalOtpChallenge {
        val now = System.currentTimeMillis()
        val ttlMs = (serverResp.expiresInSec ?: 600L).coerceIn(60L, 1_800L) * 1000L
        val resendMs = (serverResp.resendAfterSec ?: 30L).coerceIn(10L, 300L) * 1000L
        val attempts = (serverResp.attemptsRemaining ?: OTP_MAX_ATTEMPTS).coerceIn(1, 10)
        val challenge = InternalOtpChallenge(
            purpose = purpose,
            accountId = accountId,
            email = email,
            displayNameOverride = displayNameOverride,
            syncPrefsOverride = syncPrefsOverride,
            newAccountSaltBase64 = newAccountSaltBase64,
            newAccountHashBase64 = newAccountHashBase64,
            expiresAtMs = now + ttlMs,
            resendAvailableAtMs = now + resendMs,
            attemptsRemaining = attempts
        )
        synchronized(lock) {
            activeChallenge = challenge
        }
        return challenge
    }

    private fun InternalOtpChallenge.toPublic(): PendingSignInVerification =
        PendingSignInVerification(
            purpose = purpose,
            email = email,
            maskedEmail = maskEmail(email),
            expiresAtMs = expiresAtMs,
            resendAvailableAtMs = resendAvailableAtMs,
            attemptsRemaining = attemptsRemaining
        )

    private fun refreshStateUnsafe() {
        val cur = _state.value
        _state.value = cur.copy(pendingSignIn = if (cur.isSignedIn) null else activeChallenge?.toPublic())
    }

    private fun maskEmail(email: String): String {
        val at = email.indexOf('@')
        if (at <= 1) return email
        val local = email.substring(0, at)
        val domain = email.substring(at)
        val visible = local.take(2)
        return "$visible***$domain"
    }

    companion object {
        private const val OTP_LENGTH = 6
        private const val OTP_MAX_ATTEMPTS = 5
        private const val OTP_PREFS_NAME = "kuro_email_otp_prefs"
        private const val KEY_OTP_ENDPOINT = "otp_endpoint_url"
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}
