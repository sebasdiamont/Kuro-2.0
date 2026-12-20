package com.example.ui.components

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.account.AccountSyncPreferences
import com.example.data.account.AccountTransparencySummary
import com.example.data.account.VerificationPurpose
import com.example.ui.theme.KuroMonoFont
import com.example.ui.theme.LocalKuroColors
import com.example.ui.theme.LocalKuroStrings
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun KuroAccountModalDialog(
    accountState: AccountTransparencySummary,
    isBusy: Boolean = false,
    authError: String? = null,
    onClearError: () -> Unit = {},
    onSignInOrCreate: (email: String, password: String, displayName: String, createIfMissing: Boolean, prefs: AccountSyncPreferences) -> Unit,
    onSwitchAccount: (accountId: String, password: String) -> Unit,
    onVerifySignInCode: (code: String) -> Unit = {},
    onResendSignInCode: () -> Unit = {},
    onCancelPendingSignIn: () -> Unit = {},
    onSignOut: () -> Unit,
    onDeleteAccount: () -> Unit,
    onUpdateSyncPrefs: (AccountSyncPreferences) -> Unit,
    onSyncNow: () -> Unit,
    onLinkSyncFolder: (Uri) -> Unit,
    onUnlinkSyncFolder: () -> Unit,
    onExportAccountFile: (Uri) -> Unit,
    onImportAccountFile: (Uri, email: String, password: String) -> Unit,
    onSaveVerificationEndpoint: (String) -> Unit = {},
    onDismiss: () -> Unit
) {
    val kuro = LocalKuroColors.current
    val s = LocalKuroStrings.current
    val en = s.isEnglish

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = kuro.bgCard,
            shape = RoundedCornerShape(24.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 24.dp)
                .border(1.dp, kuro.border, RoundedCornerShape(24.dp))
                .testTag("account_modal_dialog")
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 18.dp, end = 8.dp, top = 14.dp, bottom = 10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(kuro.accentSubtle)
                        ) {
                            Icon(
                                imageVector = Icons.Default.AccountCircle,
                                contentDescription = null,
                                tint = kuro.accent,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Column {
                            Text(
                                text = if (en) "Optional Kuro Account" else "Cuenta opcional de Kuro",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = kuro.textPrimary
                            )
                            Text(
                                text = if (en) "Zero servers · 100% transparent" else "Sin servidores · 100% transparente",
                                style = MaterialTheme.typography.labelSmall,
                                color = kuro.textSecondary
                            )
                        }
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = if (en) "Close" else "Cerrar",
                            tint = kuro.textSecondary
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(kuro.border)
                )

                Column(
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 580.dp)
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp)
                ) {
                    KuroAccountManagerContent(
                        accountState = accountState,
                        isBusy = isBusy,
                        authError = authError,
                        onClearError = onClearError,
                        onSignInOrCreate = onSignInOrCreate,
                        onSwitchAccount = onSwitchAccount,
                        onVerifySignInCode = onVerifySignInCode,
                        onResendSignInCode = onResendSignInCode,
                        onCancelPendingSignIn = onCancelPendingSignIn,
                        onSignOut = onSignOut,
                        onDeleteAccount = onDeleteAccount,
                        onUpdateSyncPrefs = onUpdateSyncPrefs,
                        onSyncNow = onSyncNow,
                        onLinkSyncFolder = onLinkSyncFolder,
                        onUnlinkSyncFolder = onUnlinkSyncFolder,
                        onExportAccountFile = onExportAccountFile,
                        onImportAccountFile = onImportAccountFile,
                        onSaveVerificationEndpoint = onSaveVerificationEndpoint
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun KuroAccountManagerContent(
    accountState: AccountTransparencySummary,
    isBusy: Boolean = false,
    authError: String? = null,
    onClearError: () -> Unit = {},
    onSignInOrCreate: (email: String, password: String, displayName: String, createIfMissing: Boolean, prefs: AccountSyncPreferences) -> Unit,
    onSwitchAccount: (accountId: String, password: String) -> Unit,
    onVerifySignInCode: (code: String) -> Unit = {},
    onResendSignInCode: () -> Unit = {},
    onCancelPendingSignIn: () -> Unit = {},
    onSignOut: () -> Unit,
    onDeleteAccount: () -> Unit,
    onUpdateSyncPrefs: (AccountSyncPreferences) -> Unit,
    onSyncNow: () -> Unit,
    onLinkSyncFolder: (Uri) -> Unit,
    onUnlinkSyncFolder: () -> Unit,
    onExportAccountFile: (Uri) -> Unit,
    onImportAccountFile: (Uri, email: String, password: String) -> Unit,
    onSaveVerificationEndpoint: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val kuro = LocalKuroColors.current
    val s = LocalKuroStrings.current
    val en = s.isEnglish

    var isCreateMode by remember(accountState.savedAccounts.size) {
        mutableStateOf(accountState.savedAccounts.isEmpty())
    }
    var emailDraft by remember { mutableStateOf("") }
    var displayNameDraft by remember { mutableStateOf("") }
    var passwordDraft by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var draftPrefs by remember(accountState.syncPrefs) { mutableStateOf(accountState.syncPrefs) }
    var switchTargetId by remember { mutableStateOf<String?>(null) }
    var switchPasswordDraft by remember { mutableStateOf("") }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var showExcludedDetails by remember { mutableStateOf(false) }

    val folderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri != null) {
            onLinkSyncFolder(treeUri)
        }
    }

    val exportAccountLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        if (uri != null) {
            onExportAccountFile(uri)
        }
    }

    val importAccountLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            onImportAccountFile(uri, emailDraft, passwordDraft)
        }
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        // 100% Transparency notice
        Surface(
            color = kuro.bgElevated,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, kuro.border, RoundedCornerShape(16.dp))
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(14.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Default.Shield, null, tint = kuro.success, modifier = Modifier.size(18.dp))
                    Text(
                        text = if (en) "How Kuro accounts work (100% transparent)" else "Cómo funciona tu cuenta (100% transparente)",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = kuro.textPrimary
                    )
                }
                Text(
                    text = if (en) {
                        "• Kuro works completely without signing in.\n" +
                            "• Zero external Kuro servers or subscriptions: your email profile is stored locally and you can optionally link your own Google Drive / device folder or export a .kuroacct file.\n" +
                            "• You decide with switches below exactly which data is saved."
                    } else {
                        "• Kuro funciona completamente sin iniciar sesión.\n" +
                            "• Cero servidores externos ni pagos: tu perfil con correo se guarda en tu dispositivo y opcionalmente puedes vincular tu propia carpeta de Google Drive / almacenamiento o exportar un archivo .kuroacct.\n" +
                            "• Tú decides con los interruptores exactamente qué se guarda."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = kuro.textSecondary
                )
                Text(
                    text = if (showExcludedDetails) {
                        if (en) {
                            "Never uploaded or included: Private Vault files & password, translation/AI API keys, downloaded AI models, and heavy CBZ/PDF/EPUB/video files."
                        } else {
                            "Nunca se incluye ni sube: Bóveda Privada y su clave, claves API de IA/traducción, modelos IA descargados ni archivos pesados CBZ/PDF/EPUB/vídeo."
                        }
                    } else {
                        if (en) "Tap to see what is NEVER saved →" else "Toca para ver qué NUNCA se guarda →"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = kuro.accent,
                    modifier = Modifier
                        .clickable { showExcludedDetails = !showExcludedDetails }
                        .padding(top = 2.dp)
                )
            }
        }

        if (accountState.isSignedIn) {
            // Active Signed-In Profile Card
            val lastSyncText = remember(accountState.lastSyncAtMs, en) {
                if (accountState.lastSyncAtMs <= 0L) {
                    if (en) "Not synced yet" else "Aún sin sincronizar"
                } else {
                    val fmt = SimpleDateFormat("dd MMM HH:mm", if (en) Locale.US else Locale("es", "ES"))
                    fmt.format(Date(accountState.lastSyncAtMs))
                }
            }
            val sizeLabel = remember(accountState.snapshotSizeBytes) {
                val kb = accountState.snapshotSizeBytes / 1024f
                if (kb < 1f) "${accountState.snapshotSizeBytes} B" else String.format(Locale.US, "%.1f KB", kb)
            }

            Surface(
                color = kuro.accentSubtle.copy(alpha = 0.35f),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.2.dp, kuro.accent.copy(alpha = 0.55f), RoundedCornerShape(18.dp))
                    .testTag("account_signed_in_card")
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(14.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(kuro.accent)
                        ) {
                            Text(
                                text = (accountState.displayName.ifBlank { accountState.email }).take(1).uppercase(),
                                color = Color.White,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = accountState.displayName.ifBlank { accountState.email.substringBefore("@") },
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = kuro.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = accountState.email,
                                fontFamily = KuroMonoFont,
                                style = MaterialTheme.typography.labelSmall,
                                color = kuro.accent,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (en) {
                                    "Last saved: $lastSyncText · Size: $sizeLabel"
                                } else {
                                    "Último guardado: $lastSyncText · Tamaño: $sizeLabel"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = kuro.textSecondary
                            )
                        }
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = null,
                            tint = kuro.success,
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Button(
                            enabled = !isBusy,
                            onClick = onSyncNow,
                            colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                            modifier = Modifier.heightIn(min = 44.dp).testTag("account_sync_now_btn")
                        ) {
                            if (isBusy) {
                                CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                            } else {
                                Icon(Icons.Default.CloudSync, null, modifier = Modifier.size(16.dp))
                            }
                            Spacer(Modifier.width(6.dp))
                            Text(if (en) "Save & sync now" else "Guardar y sincronizar", maxLines = 1, softWrap = false)
                        }

                        OutlinedButton(
                            enabled = !isBusy,
                            onClick = {
                                val cleanPrefix = accountState.email.substringBefore("@")
                                    .replace(Regex("[^a-zA-Z0-9._-]"), "_")
                                    .ifBlank { "kuro" }
                                exportAccountLauncher.launch("kuro_account_${cleanPrefix}.kuroacct")
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.heightIn(min = 44.dp)
                        ) {
                            Icon(Icons.Default.UploadFile, null, tint = kuro.accent, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (en) "Export .kuroacct" else "Exportar .kuroacct", color = kuro.textPrimary, maxLines = 1, softWrap = false)
                        }

                        OutlinedButton(
                            enabled = !isBusy,
                            onClick = onSignOut,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.heightIn(min = 44.dp).testTag("account_sign_out_btn")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Logout, null, tint = kuro.textSecondary, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (en) "Sign out" else "Cerrar sesión", color = kuro.textPrimary, maxLines = 1, softWrap = false)
                        }
                    }
                }
            }

            // Optional user-owned Google Drive / Folder Sync
            Surface(
                color = kuro.bgElevated,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, kuro.border, RoundedCornerShape(16.dp))
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(14.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = if (!accountState.syncFolderUri.isNullOrBlank()) Icons.Default.CloudDone else Icons.Default.FolderOpen,
                            contentDescription = null,
                            tint = if (!accountState.syncFolderUri.isNullOrBlank()) kuro.success else kuro.accent,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = if (en) "Optional cloud / Drive sync folder" else "Carpeta de sincronización (Drive / móvil)",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = kuro.textPrimary
                        )
                    }
                    Text(
                        text = if (!accountState.syncFolderUri.isNullOrBlank()) {
                            if (en) "Linked folder: ${accountState.syncFolderLabel} (syncs automatically without paid servers)."
                            else "Carpeta vinculada: ${accountState.syncFolderLabel} (se actualiza sin servidores de pago)."
                        } else {
                            if (en) "Optionally pick a folder in Google Drive or your device so your selected progress follows you if you reinstall."
                            else "Opcionalmente elige una carpeta en Google Drive o en tu teléfono para conservar tu progreso elegido aunque reinstales la app."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = kuro.textSecondary
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { folderPicker.launch(null) },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f).heightIn(min = 44.dp)
                        ) {
                            Icon(Icons.Default.FolderOpen, null, tint = kuro.accent, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (accountState.syncFolderUri.isNullOrBlank()) {
                                    if (en) "Link Drive / folder" else "Vincular Drive / carpeta"
                                } else {
                                    if (en) "Change folder" else "Cambiar carpeta"
                                },
                                color = kuro.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (!accountState.syncFolderUri.isNullOrBlank()) {
                            TextButton(
                                onClick = onUnlinkSyncFolder,
                                modifier = Modifier.heightIn(min = 44.dp)
                            ) {
                                Text(if (en) "Unlink" else "Desvincular", color = kuro.danger)
                            }
                        }
                    }
                }
            }

            // Granular transparent data selection
            SelectiveSyncPreferencesCard(
                prefs = accountState.syncPrefs,
                accountState = accountState,
                onPrefsChanged = onUpdateSyncPrefs
            )

            // Delete local profile
            OutlinedButton(
                onClick = { showDeleteConfirm = true },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp)
            ) {
                Icon(Icons.Default.DeleteOutline, null, tint = kuro.danger, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    text = if (en) "Remove this email profile from device" else "Eliminar perfil de este dispositivo",
                    color = kuro.danger
                )
            }
        } else if (accountState.pendingSignIn != null) {
            val pending = requireNotNull(accountState.pendingSignIn)
            var otpDraft by remember(pending.expiresAtMs, pending.email) { mutableStateOf("") }
            var nowMs by remember(pending.resendAvailableAtMs, pending.expiresAtMs) {
                mutableLongStateOf(System.currentTimeMillis())
            }
            LaunchedEffect(pending.resendAvailableAtMs, pending.expiresAtMs) {
                while (true) {
                    nowMs = System.currentTimeMillis()
                    if (nowMs >= pending.resendAvailableAtMs && nowMs >= pending.expiresAtMs) break
                    delay(1_000L)
                }
            }
            val resendLeftSec = ((pending.resendAvailableAtMs - nowMs + 999L) / 1000L).coerceAtLeast(0L)
            val expiresLeftMin = ((pending.expiresAtMs - nowMs) / 60_000L).coerceAtLeast(0L)

            Surface(
                color = kuro.bgElevated,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.2.dp, kuro.accent.copy(alpha = 0.5f), RoundedCornerShape(18.dp))
                    .testTag("account_otp_card")
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(16.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Default.Email, null, tint = kuro.accent, modifier = Modifier.size(20.dp))
                        Text(
                            text = if (pending.purpose == VerificationPurpose.SIGN_UP) {
                                if (en) "Confirm your email to create account" else "Confirma tu correo para crear la cuenta"
                            } else {
                                if (en) "Verify your sign-in code" else "Verifica tu código de acceso"
                            },
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = kuro.textPrimary
                        )
                    }
                    Text(
                        text = if (pending.purpose == VerificationPurpose.SIGN_UP) {
                            if (en) {
                                "We sent a 6-digit verification code strictly to ${pending.maskedEmail}. Check your inbox (and spam folder) to finish creating your account."
                            } else {
                                "Enviamos un código de 6 dígitos exclusivamente a ${pending.maskedEmail}. Revisa tu bandeja de entrada (y spam) para terminar de crear tu cuenta."
                            }
                        } else {
                            if (en) {
                                "We sent a 6-digit verification code strictly to ${pending.maskedEmail}. Check your inbox (and spam folder) to continue signing in."
                            } else {
                                "Enviamos un código de 6 dígitos exclusivamente a ${pending.maskedEmail}. Revisa tu bandeja de entrada (y spam) para continuar."
                            }
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = kuro.textSecondary
                    )
                    Text(
                        text = if (en) {
                            "Expires in ~${expiresLeftMin} min · ${pending.attemptsRemaining} attempt(s) left"
                        } else {
                            "Expira en ~${expiresLeftMin} min · ${pending.attemptsRemaining} intento(s) disponible(s)"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = kuro.textMuted
                    )

                    OutlinedTextField(
                        value = otpDraft,
                        onValueChange = { raw ->
                            val digitsOnly = raw.filter { it.isDigit() }.take(6)
                            otpDraft = digitsOnly
                            onClearError()
                        },
                        label = { Text(if (en) "6-digit code" else "Código de 6 dígitos") },
                        placeholder = { Text("123456") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth().testTag("account_otp_input")
                    )

                    if (!authError.isNullOrBlank()) {
                        Text(
                            text = authError,
                            style = MaterialTheme.typography.labelMedium,
                            color = kuro.danger,
                            modifier = Modifier.padding(horizontal = 4.dp)
                        )
                    }

                    Button(
                        enabled = !isBusy && otpDraft.length == 6,
                        onClick = { onVerifySignInCode(otpDraft) },
                        colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("account_otp_verify_btn")
                    ) {
                        if (isBusy) {
                            CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                        }
                        Text(
                            text = if (pending.purpose == VerificationPurpose.SIGN_UP) {
                                if (en) "Verify & create account" else "Verificar y crear cuenta"
                            } else {
                                if (en) "Verify and sign in" else "Verificar e iniciar sesión"
                            },
                            fontWeight = FontWeight.Bold
                        )
                    }

                    Row(
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        TextButton(
                            enabled = !isBusy && resendLeftSec == 0L,
                            onClick = {
                                otpDraft = ""
                                onResendSignInCode()
                            }
                        ) {
                            Text(
                                text = if (resendLeftSec > 0L) {
                                    if (en) "Resend in ${resendLeftSec}s" else "Reenviar en ${resendLeftSec}s"
                                } else {
                                    if (en) "Resend code" else "Reenviar código"
                                },
                                color = if (resendLeftSec == 0L) kuro.accent else kuro.textMuted
                            )
                        }
                        TextButton(
                            enabled = !isBusy,
                            onClick = onCancelPendingSignIn
                        ) {
                            Text(if (en) "Cancel" else "Cancelar", color = kuro.textSecondary)
                        }
                    }
                }
            }
        } else {
            // Signed-Out Sign In / Create Account Flow
            EmailVerificationServerCard(
                currentUrl = accountState.verificationServerUrl,
                isConfigured = accountState.verificationServerConfigured,
                isBusy = isBusy,
                onSaveEndpoint = onSaveVerificationEndpoint
            )

            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(kuro.bgElevated)
                    .border(1.dp, kuro.border, RoundedCornerShape(14.dp))
                    .padding(4.dp)
            ) {
                listOf(
                    false to (if (en) "Sign in" else "Iniciar sesión"),
                    true to (if (en) "Create account" else "Crear cuenta")
                ).forEach { (createFlag, label) ->
                    val sel = isCreateMode == createFlag
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 42.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (sel) kuro.accent else Color.Transparent)
                            .clickable {
                                isCreateMode = createFlag
                                onClearError()
                            }
                            .padding(horizontal = 10.dp)
                            .testTag(if (createFlag) "account_mode_create" else "account_mode_signin")
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                            color = if (sel) Color.White else kuro.textSecondary
                        )
                    }
                }
            }

            OutlinedTextField(
                value = emailDraft,
                onValueChange = {
                    emailDraft = it
                    onClearError()
                },
                label = { Text(if (en) "Email address" else "Correo electrónico") },
                placeholder = { Text("name@email.com") },
                leadingIcon = { Icon(Icons.Default.Email, null, tint = kuro.accent) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                modifier = Modifier.fillMaxWidth().testTag("account_email_input")
            )

            AnimatedVisibility(visible = isCreateMode) {
                OutlinedTextField(
                    value = displayNameDraft,
                    onValueChange = { displayNameDraft = it },
                    label = { Text(if (en) "Display name (optional)" else "Nombre o apodo (opcional)") },
                    leadingIcon = { Icon(Icons.Default.Person, null, tint = kuro.textSecondary) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            OutlinedTextField(
                value = passwordDraft,
                onValueChange = {
                    passwordDraft = it
                    onClearError()
                },
                label = { Text(if (en) "Password (min 4 chars)" else "Contraseña (mín. 4 caracteres)") },
                leadingIcon = { Icon(Icons.Default.Lock, null, tint = kuro.textSecondary) },
                trailingIcon = {
                    IconButton(onClick = { showPassword = !showPassword }) {
                        Icon(
                            imageVector = if (showPassword) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                            contentDescription = null,
                            tint = kuro.textMuted
                        )
                    }
                },
                singleLine = true,
                visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                modifier = Modifier.fillMaxWidth().testTag("account_password_input")
            )

            if (!authError.isNullOrBlank()) {
                Text(
                    text = authError,
                    style = MaterialTheme.typography.labelMedium,
                    color = kuro.danger,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            }

            // Show user-selectable save toggles BEFORE creating/signing in so it is 100% transparent up front
            SelectiveSyncPreferencesCard(
                prefs = draftPrefs,
                accountState = accountState,
                onPrefsChanged = { draftPrefs = it }
            )

            Button(
                enabled = !isBusy && emailDraft.isNotBlank() && passwordDraft.isNotBlank(),
                onClick = {
                    onSignInOrCreate(emailDraft, passwordDraft, displayNameDraft, isCreateMode, draftPrefs)
                },
                colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 50.dp)
                    .testTag("account_submit_btn")
            ) {
                if (isBusy) {
                    CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                }
                Text(
                    text = if (isCreateMode) {
                        if (en) "Create account & save chosen items" else "Crear cuenta y guardar lo elegido"
                    } else {
                        if (en) "Sign in with email" else "Iniciar sesión con correo"
                    },
                    fontWeight = FontWeight.Bold
                )
            }

            OutlinedButton(
                enabled = !isBusy,
                onClick = { importAccountLauncher.launch(arrayOf("application/octet-stream", "application/json", "*/*")) },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp)
            ) {
                Icon(Icons.Default.UploadFile, null, tint = kuro.accent, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    text = if (en) "Restore & sign in from .kuroacct file" else "Restaurar e iniciar sesión desde archivo .kuroacct",
                    color = kuro.textPrimary
                )
            }

            if (accountState.savedAccounts.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = if (en) "Saved profiles on this device" else "Perfiles guardados en este dispositivo",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = kuro.textSecondary
                    )
                    accountState.savedAccounts.forEach { acc ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(kuro.bgElevated)
                                .border(1.dp, kuro.border, RoundedCornerShape(12.dp))
                                .clickable {
                                    switchPasswordDraft = ""
                                    switchTargetId = acc.accountId
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = acc.displayName.ifBlank { acc.email },
                                    style = MaterialTheme.typography.labelLarge,
                                    color = kuro.textPrimary
                                )
                                Text(
                                    text = acc.email,
                                    fontFamily = KuroMonoFont,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = kuro.textSecondary
                                )
                            }
                            Text(
                                text = if (en) "Enter" else "Entrar",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = kuro.accent
                            )
                        }
                    }
                }
            }
        }
    }

    if (switchTargetId != null) {
        val targetAcc = accountState.savedAccounts.firstOrNull { it.accountId == switchTargetId }
        if (targetAcc != null) {
            AlertDialog(
                onDismissRequest = { switchTargetId = null },
                containerColor = kuro.bgCard,
                title = {
                    Text(
                        text = if (en) "Unlock ${targetAcc.email}" else "Entrar a ${targetAcc.email}",
                        color = kuro.textPrimary
                    )
                },
                text = {
                    OutlinedTextField(
                        value = switchPasswordDraft,
                        onValueChange = { switchPasswordDraft = it },
                        label = { Text(if (en) "Password" else "Contraseña") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        modifier = Modifier.fillMaxWidth()
                    )
                },
                confirmButton = {
                    Button(
                        enabled = switchPasswordDraft.isNotBlank(),
                        onClick = {
                            val id = targetAcc.accountId
                            val pw = switchPasswordDraft
                            switchTargetId = null
                            switchPasswordDraft = ""
                            onSwitchAccount(id, pw)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = kuro.accent)
                    ) { Text(if (en) "Sign in" else "Entrar") }
                },
                dismissButton = {
                    TextButton(onClick = { switchTargetId = null }) {
                        Text(if (en) "Cancel" else "Cancelar", color = kuro.textSecondary)
                    }
                }
            )
        }
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            containerColor = kuro.bgCard,
            title = {
                Text(
                    text = if (en) "Remove account profile?" else "¿Eliminar perfil de cuenta?",
                    color = kuro.danger
                )
            },
            text = {
                Text(
                    text = if (en) {
                        "This removes the saved email profile and its sync snapshot from this device. Your library books, manga, and local files will NOT be deleted."
                    } else {
                        "Se borrará el perfil de correo y su copia de sincronización en este dispositivo. Tus libros, mangas y archivos locales NO se borrarán."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = kuro.textSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteConfirm = false
                        onDeleteAccount()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.danger)
                ) { Text(if (en) "Remove profile" else "Eliminar perfil") }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text(if (en) "Cancel" else "Cancelar", color = kuro.textSecondary)
                }
            }
        )
    }
}

@Composable
private fun EmailVerificationServerCard(
    currentUrl: String,
    isConfigured: Boolean,
    isBusy: Boolean,
    onSaveEndpoint: (String) -> Unit
) {
    val kuro = LocalKuroColors.current
    val en = LocalKuroStrings.current.isEnglish
    var expanded by remember(isConfigured) { mutableStateOf(!isConfigured) }
    var urlDraft by remember(currentUrl) { mutableStateOf(currentUrl) }

    Surface(
        color = kuro.bgElevated,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(
                1.dp,
                if (isConfigured) kuro.success.copy(alpha = 0.4f) else kuro.accent.copy(alpha = 0.5f),
                RoundedCornerShape(16.dp)
            )
            .testTag("account_otp_server_card")
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded }
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = if (isConfigured) Icons.Default.CloudDone else Icons.Default.Email,
                        contentDescription = null,
                        tint = if (isConfigured) kuro.success else kuro.accent,
                        modifier = Modifier.size(18.dp)
                    )
                    Column {
                        Text(
                            text = if (en) "Email verification server (HTTPS)" else "Servidor de verificación de correo (HTTPS)",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = kuro.textPrimary
                        )
                        Text(
                            text = if (isConfigured) {
                                if (en) "Connected · codes go strictly to the email inbox" else "Conectado · el código llega solo al correo"
                            } else {
                                if (en) "Required to create accounts and sign in" else "Necesario para crear cuenta e iniciar sesión"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isConfigured) kuro.success else kuro.textSecondary
                        )
                    }
                }
                Text(
                    text = if (expanded) {
                        if (en) "Hide" else "Ocultar"
                    } else {
                        if (en) "Change" else "Cambiar"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = kuro.accent
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = if (en) {
                            "Paste only your public HTTPS Worker URL (see docs/EMAIL_OTP_SETUP.md). Never paste API keys or passwords here."
                        } else {
                            "Solo pega la URL HTTPS pública del Worker (mira docs/EMAIL_OTP_SETUP.md). Nunca pegues claves API ni contraseñas aquí."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = kuro.textSecondary
                    )
                    OutlinedTextField(
                        value = urlDraft,
                        onValueChange = { urlDraft = it },
                        label = { Text(if (en) "HTTPS endpoint URL" else "URL HTTPS del servidor") },
                        placeholder = { Text("https://kuro-otp.example.workers.dev") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                        modifier = Modifier.fillMaxWidth().testTag("account_otp_server_input")
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Button(
                            enabled = !isBusy && urlDraft.isNotBlank(),
                            onClick = { onSaveEndpoint(urlDraft) },
                            colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f).heightIn(min = 44.dp).testTag("account_otp_server_save_btn")
                        ) {
                            Text(if (en) "Save server" else "Guardar servidor", maxLines = 1, softWrap = false)
                        }
                        if (isConfigured) {
                            OutlinedButton(
                                enabled = !isBusy,
                                onClick = {
                                    urlDraft = ""
                                    onSaveEndpoint("")
                                },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.heightIn(min = 44.dp)
                            ) {
                                Text(if (en) "Remove" else "Quitar", color = kuro.danger, maxLines = 1, softWrap = false)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SelectiveSyncPreferencesCard(
    prefs: AccountSyncPreferences,
    accountState: AccountTransparencySummary,
    onPrefsChanged: (AccountSyncPreferences) -> Unit
) {
    val kuro = LocalKuroColors.current
    val en = LocalKuroStrings.current.isEnglish

    Surface(
        color = kuro.bgElevated,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, kuro.border, RoundedCornerShape(16.dp))
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(14.dp)
        ) {
            Text(
                text = if (en) "Choose what gets saved (100% under your control)" else "Decide qué se guarda (100% bajo tu control)",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = kuro.textPrimary
            )
            Text(
                text = if (en) "Disabled switches are completely excluded from your account file." else "Las opciones desactivadas quedan totalmente excluidas de tu perfil.",
                style = MaterialTheme.typography.labelSmall,
                color = kuro.textSecondary,
                modifier = Modifier.padding(bottom = 6.dp)
            )

            AccountToggleRow(
                title = if (en) "Reading progress & favorites" else "Progreso de lectura y favoritos",
                subtitle = if (en) {
                    "Current page, read status, last read (${accountState.progressTitlesCount} titles)"
                } else {
                    "Página actual, estado leído, última lectura (${accountState.progressTitlesCount} títulos)"
                },
                checked = prefs.saveReadingProgress,
                onCheckedChange = { onPrefsChanged(prefs.copy(saveReadingProgress = it)) }
            )
            AccountToggleRow(
                title = if (en) "Series & collections" else "Series y colecciones",
                subtitle = if (en) {
                    "Volume order & custom shelves (${accountState.seriesCount} series, ${accountState.collectionsCount} collections)"
                } else {
                    "Orden de tomos y estanterías (${accountState.seriesCount} series, ${accountState.collectionsCount} colecciones)"
                },
                checked = prefs.saveSeriesAndCollections,
                onCheckedChange = { onPrefsChanged(prefs.copy(saveSeriesAndCollections = it)) }
            )
            AccountToggleRow(
                title = if (en) "Bookmarks & reading notes" else "Marcadores y notas de lectura",
                subtitle = if (en) {
                    "Saved pages & highlights (${accountState.bookmarksCount} items)"
                } else {
                    "Páginas guardadas y anotaciones (${accountState.bookmarksCount} elementos)"
                },
                checked = prefs.saveBookmarksAndNotes,
                onCheckedChange = { onPrefsChanged(prefs.copy(saveBookmarksAndNotes = it)) }
            )
            AccountToggleRow(
                title = if (en) "Basic app preferences" else "Ajustes básicos de la app",
                subtitle = if (en) {
                    "Theme, accent color, language, reader direction & AdGuard toggle"
                } else {
                    "Tema, color de acento, idioma, dirección de lectura y AdGuard"
                },
                checked = prefs.saveAppPreferences,
                onCheckedChange = { onPrefsChanged(prefs.copy(saveAppPreferences = it)) }
            )
            AccountToggleRow(
                title = if (en) "Web browser bookmarks" else "Marcadores del navegador web",
                subtitle = if (en) {
                    "Saved sites & folders (${accountState.webBookmarksCount} bookmarks)"
                } else {
                    "Sitios guardados y carpetas (${accountState.webBookmarksCount} marcadores)"
                },
                checked = prefs.saveWebBookmarks,
                onCheckedChange = { onPrefsChanged(prefs.copy(saveWebBookmarks = it)) }
            )
        }
    }
}

@Composable
private fun AccountToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val kuro = LocalKuroColors.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 6.dp, horizontal = 4.dp)
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = kuro.textPrimary
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = kuro.textSecondary
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(checkedTrackColor = kuro.accent)
        )
    }
}
