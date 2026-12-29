package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.audio.AudiobookTtsController
import com.example.data.model.AppSettings
import com.example.data.model.PrivateVaultItemMeta
import com.example.ui.modals.TtsVoicePickerDialog
import com.example.ui.theme.KuroMonoFont
import com.example.ui.theme.LocalKuroColors
import com.example.ui.theme.LocalKuroStrings
import com.example.ui.theme.t
import kotlinx.coroutines.launch

@Composable
private fun EditorialSelectorPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val kuro = LocalKuroColors.current
    androidx.compose.foundation.layout.Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .heightIn(min = 40.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) kuro.accentSubtle else kuro.bgSurface)
            .border(0.75.dp, if (selected) kuro.accent else kuro.border, RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = if (selected) kuro.accent else kuro.textSecondary,
            maxLines = 1,
            softWrap = false
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsVaultManagerCard(
    settings: AppSettings,
    vaultConfigured: Boolean,
    vaultUnlocked: Boolean,
    vaultItems: List<PrivateVaultItemMeta>,
    vaultDiskBytes: Long = 0L,
    vaultDiskCount: Int = 0,
    onUnlockVault: suspend (CharArray) -> Boolean,
    onLockVault: () -> Unit,
    onChangeVaultPassword: suspend (CharArray, CharArray, CharArray) -> Result<Unit>,
    onExportDecryptedVault: suspend (Uri, Set<String>) -> Pair<Int, Int>,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onShowMessage: (String) -> Unit
) {
    val kuro = LocalKuroColors.current
    val s = LocalKuroStrings.current
    val scope = rememberCoroutineScope()

    var showUnlockDialog by remember { mutableStateOf(false) }
    var unlockInput by remember { mutableStateOf("") }
    var unlockError by remember { mutableStateOf<String?>(null) }

    var showChangePwDialog by remember { mutableStateOf(false) }
    var curPw by remember { mutableStateOf("") }
    var newPw by remember { mutableStateOf("") }
    var confirmPw by remember { mutableStateOf("") }
    var changePwError by remember { mutableStateOf<String?>(null) }

    var showExportVaultDialog by remember { mutableStateOf(false) }
    val selectedVaultExportIds = remember { mutableStateListOf<String>() }

    val exportVaultTreeLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri != null && selectedVaultExportIds.isNotEmpty()) {
            val targets = selectedVaultExportIds.toSet()
            scope.launch {
                val (ok, fail) = onExportDecryptedVault(treeUri, targets)
                onShowMessage(
                    if (fail == 0) s.t("$ok archivo(s) privados exportados descifrados.", "$ok private file(s) exported decrypted.")
                    else s.t("$ok exportado(s), $fail con error.", "$ok exported, $fail failed.")
                )
                showExportVaultDialog = false
                selectedVaultExportIds.clear()
            }
        }
    }

    Surface(
        color = kuro.bgCard,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(0.75.dp, kuro.border, RoundedCornerShape(14.dp))
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.Lock, null, tint = kuro.accentSecondary, modifier = Modifier.size(18.dp))
                Text(
                    s.t("Biblioteca Privada Cifrada (AES-256)", "Encrypted Private Library (AES-256)"),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = kuro.textPrimary
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            val vaultSizeLabel = String.format("%.1f MB", vaultDiskBytes / (1024f * 1024f))
            Text(
                text = when {
                    !vaultConfigured -> s.t(
                        "Aún no se ha configurado contraseña maestra en la sección Privado. No existe ninguna contraseña predeterminada.",
                        "No master password has been set in the Private section yet. There is no default password."
                    )
                    vaultUnlocked -> s.t(
                        "Bóveda desbloqueada (${vaultItems.size} elementos · $vaultSizeLabel). Al salir de la app se vuelve a bloquear automáticamente.",
                        "Vault unlocked (${vaultItems.size} items · $vaultSizeLabel). It automatically locks again when leaving the app."
                    )
                    else -> s.t(
                        "Bóveda bloqueada ($vaultDiskCount archivo(s) cifrado(s) · $vaultSizeLabel). Requiere contraseña para gestionar, cambiar clave, eliminar o exportar.",
                        "Vault locked ($vaultDiskCount encrypted file(s) · $vaultSizeLabel). Password required to manage, change key, delete, or export."
                    )
                },
                style = MaterialTheme.typography.bodySmall,
                color = kuro.textSecondary
            )

            Spacer(modifier = Modifier.height(12.dp))
            HorizontalDivider(thickness = 0.75.dp, color = kuro.borderSubtle)
            Spacer(modifier = Modifier.height(12.dp))

            Text(s.t("Tiempo de autobloqueo por inactividad", "Inactivity auto-lock timeout"), style = MaterialTheme.typography.labelMedium, color = kuro.textPrimary)
            Spacer(modifier = Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                listOf(0 to s.t("Solo al salir", "On exit only"), 60 to "1 min", 300 to "5 min", 900 to "15 min").forEach { (secs, label) ->
                    EditorialSelectorPill(
                        label = label,
                        selected = settings.privateVaultAutoLockSeconds == secs,
                        onClick = { onUpdateSettings { it.copy(privateVaultAutoLockSeconds = secs) } }
                    )
                }
            }

            if (vaultConfigured) {
                Spacer(modifier = Modifier.height(12.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (!vaultUnlocked) {
                        Button(
                            onClick = {
                                unlockInput = ""
                                unlockError = null
                                showUnlockDialog = true
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("settings_vault_unlock_button")
                        ) {
                            Icon(Icons.Default.LockOpen, null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(s.t("Desbloquear para gestionar", "Unlock to manage"), maxLines = 1, softWrap = false)
                        }
                    } else {
                        OutlinedButton(
                            onClick = onLockVault,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("settings_vault_lock_button")
                        ) {
                            Icon(Icons.Default.Lock, null, tint = kuro.textPrimary, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(s.t("Bloquear ahora", "Lock now"), color = kuro.textPrimary, maxLines = 1, softWrap = false)
                        }
                        OutlinedButton(
                            onClick = {
                                curPw = ""
                                newPw = ""
                                confirmPw = ""
                                changePwError = null
                                showChangePwDialog = true
                            },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("settings_vault_change_pw_button")
                        ) {
                            Icon(Icons.Default.Key, null, tint = kuro.accent, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(s.t("Cambiar clave", "Change key"), color = kuro.textPrimary, maxLines = 1, softWrap = false)
                        }
                        Button(
                            enabled = vaultItems.isNotEmpty(),
                            onClick = {
                                selectedVaultExportIds.clear()
                                showExportVaultDialog = true
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = kuro.accentSecondary),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("settings_vault_export_button")
                        ) {
                            Icon(Icons.Default.FileDownload, null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(s.t("Exportar descifrado", "Export decrypted"), maxLines = 1, softWrap = false)
                        }
                    }
                }
            }
        }
    }

    if (showUnlockDialog) {
        AlertDialog(
            onDismissRequest = { showUnlockDialog = false },
            containerColor = kuro.bgCard,
            shape = RoundedCornerShape(16.dp),
            title = { Text(s.t("Desbloquear Biblioteca Privada", "Unlock Private Library"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = kuro.textPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        s.t(
                            "Introduce tu contraseña maestra actual para acceder a la gestión y exportación del contenido privado.",
                            "Enter your current master password to manage and export private content."
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = kuro.textSecondary
                    )
                    OutlinedTextField(
                        value = unlockInput,
                        onValueChange = { unlockInput = it; unlockError = null },
                        label = { Text(s.t("Contraseña maestra", "Master password")) },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        modifier = Modifier.fillMaxWidth()
                    )
                    unlockError?.let {
                        Text(it, style = MaterialTheme.typography.labelSmall, color = kuro.danger)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        scope.launch {
                            val chars = unlockInput.toCharArray()
                            val ok = onUnlockVault(chars)
                            chars.fill('\u0000')
                            if (ok) {
                                unlockInput = ""
                                showUnlockDialog = false
                            } else {
                                unlockError = s.t("Contraseña incorrecta", "Incorrect password")
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) { Text(s.t("Desbloquear", "Unlock")) }
            },
            dismissButton = {
                TextButton(onClick = { showUnlockDialog = false }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(s.t("Cancelar", "Cancel"), color = kuro.textSecondary)
                }
            }
        )
    }

    if (showChangePwDialog) {
        AlertDialog(
            onDismissRequest = { showChangePwDialog = false },
            containerColor = kuro.bgCard,
            shape = RoundedCornerShape(16.dp),
            title = { Text(s.t("Cambiar contraseña maestra", "Change master password"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = kuro.textPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        s.t(
                            "Se reenvolverá la clave maestra con PBKDF2-SHA256 sin tener que volver a cifrar los archivos uno por uno.",
                            "The master key will be re-wrapped with PBKDF2-SHA256 without having to re-encrypt files one by one."
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = kuro.textSecondary
                    )
                    OutlinedTextField(
                        value = curPw,
                        onValueChange = { curPw = it; changePwError = null },
                        label = { Text(s.t("Contraseña actual", "Current password")) },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = newPw,
                        onValueChange = { newPw = it; changePwError = null },
                        label = { Text(s.t("Nueva contraseña (mín. 4)", "New password (min. 4)")) },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = confirmPw,
                        onValueChange = { confirmPw = it; changePwError = null },
                        label = { Text(s.t("Confirmar nueva contraseña", "Confirm new password")) },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    changePwError?.let {
                        Text(it, style = MaterialTheme.typography.labelSmall, color = kuro.danger)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        scope.launch {
                            val c = curPw.toCharArray()
                            val n = newPw.toCharArray()
                            val r = confirmPw.toCharArray()
                            val res = onChangeVaultPassword(c, n, r)
                            c.fill('\u0000')
                            n.fill('\u0000')
                            r.fill('\u0000')
                            if (res.isSuccess) {
                                curPw = ""; newPw = ""; confirmPw = ""
                                showChangePwDialog = false
                                onShowMessage(s.t("Contraseña privada actualizada correctamente", "Private password updated successfully"))
                            } else {
                                changePwError = res.exceptionOrNull()?.message ?: s.t("No se pudo cambiar la contraseña", "Could not change password")
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) { Text(s.t("Guardar clave", "Save key")) }
            },
            dismissButton = {
                TextButton(onClick = { showChangePwDialog = false }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(s.t("Cancelar", "Cancel"), color = kuro.textSecondary)
                }
            }
        )
    }

    if (showExportVaultDialog) {
        AlertDialog(
            onDismissRequest = { showExportVaultDialog = false },
            containerColor = kuro.bgCard,
            shape = RoundedCornerShape(16.dp),
            title = { Text(s.t("Exportar elementos privados descifrados", "Export decrypted private items"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = kuro.textPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        s.t(
                            "Los archivos seleccionados se descifrarán únicamente en la carpeta externa de destino que autorices.",
                            "Selected files will be decrypted only into the destination folder you authorize."
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = kuro.textSecondary
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = {
                            selectedVaultExportIds.clear()
                            selectedVaultExportIds.addAll(vaultItems.map { it.id })
                        }) { Text(s.t("Todos", "All"), color = kuro.accent) }
                        TextButton(onClick = { selectedVaultExportIds.clear() }) {
                            Text(s.t("Ninguno", "None"), color = kuro.textSecondary)
                        }
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 220.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(kuro.bgSurface)
                            .border(0.75.dp, kuro.borderSubtle, RoundedCornerShape(10.dp))
                            .verticalScroll(rememberScrollState())
                    ) {
                        vaultItems.forEach { item ->
                            val checked = item.id in selectedVaultExportIds
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(if (checked) kuro.accentSubtle.copy(alpha = 0.25f) else kuro.bgSurface)
                                    .clickable {
                                        if (checked) selectedVaultExportIds.remove(item.id)
                                        else selectedVaultExportIds.add(item.id)
                                    }
                                    .padding(horizontal = 8.dp, vertical = 6.dp)
                            ) {
                                Checkbox(
                                    checked = checked,
                                    onCheckedChange = {
                                        if (checked) selectedVaultExportIds.remove(item.id)
                                        else selectedVaultExportIds.add(item.id)
                                    },
                                    colors = CheckboxDefaults.colors(checkedColor = kuro.accent)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(item.title, style = MaterialTheme.typography.labelMedium, color = kuro.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("${item.contentType.name} · .${item.formatExt}", fontFamily = KuroMonoFont, style = MaterialTheme.typography.labelSmall, color = kuro.textMuted)
                                }
                            }
                            HorizontalDivider(thickness = 0.75.dp, color = kuro.borderSubtle)
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = selectedVaultExportIds.isNotEmpty(),
                    onClick = { exportVaultTreeLauncher.launch(null) },
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) { Text(s.t("Elegir carpeta (${selectedVaultExportIds.size})", "Choose folder (${selectedVaultExportIds.size})")) }
            },
            dismissButton = {
                TextButton(onClick = { showExportVaultDialog = false }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(s.t("Cancelar", "Cancel"), color = kuro.textSecondary)
                }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsTtsAudiobookCard(
    settings: AppSettings,
    controller: AudiobookTtsController?,
    onPersistTtsPrefs: (String, String, Float, Float) -> Unit,
    onShowMessage: (String) -> Unit
) {
    val kuro = LocalKuroColors.current
    val s = LocalKuroStrings.current
    val context = LocalContext.current

    Surface(
        color = kuro.bgCard,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(0.75.dp, kuro.border, RoundedCornerShape(14.dp))
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.RecordVoiceOver, null, tint = kuro.accent, modifier = Modifier.size(18.dp))
                Text(s.t("Audiolibro y Voz (TTS)", "Audiobook & Voice (TTS)"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = kuro.textPrimary)
            }
            Spacer(modifier = Modifier.height(6.dp))
            if (controller == null) {
                Text(s.t("Controlador TTS no inicializado.", "TTS controller not initialized."), style = MaterialTheme.typography.bodySmall, color = kuro.textMuted)
                return@Column
            }
            val ttsState by controller.state.collectAsStateWithLifecycle()
            var rateDraft by remember(ttsState.speechRate) { mutableFloatStateOf(ttsState.speechRate) }
            var pitchDraft by remember(ttsState.pitch) { mutableFloatStateOf(ttsState.pitch) }
            var showAllVoicesDialog by remember { mutableStateOf(false) }

            val spanishVoicesCount = remember(ttsState.availableVoices) {
                ttsState.availableVoices.count { it.isSpanish() }
            }

            Text(
                text = if (ttsState.isReady) {
                    s.t(
                        "Motores: ${ttsState.availableEngines.size} · Voces en español: $spanishVoicesCount · Totales: ${ttsState.availableVoices.size}",
                        "Engines: ${ttsState.availableEngines.size} · Spanish voices: $spanishVoicesCount · Total: ${ttsState.availableVoices.size}"
                    )
                } else {
                    ttsState.statusMessage ?: s.t(
                        "Motor TTS inicializándose o no disponible en el dispositivo.",
                        "TTS engine initializing or unavailable on this device."
                    )
                },
                fontFamily = if (ttsState.isReady) KuroMonoFont else MaterialTheme.typography.bodySmall.fontFamily,
                style = MaterialTheme.typography.bodySmall,
                color = kuro.textSecondary
            )
            if (ttsState.isReady && !ttsState.statusMessage.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(ttsState.statusMessage!!, style = MaterialTheme.typography.bodySmall, color = kuro.warning)
            }

            if (ttsState.availableEngines.isNotEmpty()) {
                Spacer(modifier = Modifier.height(12.dp))
                HorizontalDivider(thickness = 0.75.dp, color = kuro.borderSubtle)
                Spacer(modifier = Modifier.height(10.dp))
                Text(s.t("Motor TTS", "TTS Engine"), style = MaterialTheme.typography.labelMedium, color = kuro.textPrimary)
                Spacer(modifier = Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    ttsState.availableEngines.forEach { eng ->
                        EditorialSelectorPill(
                            label = eng.label,
                            selected = ttsState.selectedEnginePackage == eng.packageName,
                            onClick = {
                                controller.initTts(eng.packageName, "", rateDraft, pitchDraft)
                                onPersistTtsPrefs(eng.packageName, "", rateDraft, pitchDraft)
                            }
                        )
                    }
                }
            }

            if (ttsState.availableVoices.isNotEmpty()) {
                Spacer(modifier = Modifier.height(12.dp))
                HorizontalDivider(thickness = 0.75.dp, color = kuro.borderSubtle)
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        if (spanishVoicesCount > 0) {
                            s.t("Voces en español y destacadas", "Spanish & featured voices")
                        } else {
                            s.t("Voces disponibles", "Available voices")
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = kuro.textPrimary
                    )
                    TextButton(onClick = { showAllVoicesDialog = true }) {
                        Text(s.t("Ver todas (${ttsState.availableVoices.size})", "View all (${ttsState.availableVoices.size})"), color = kuro.accent)
                    }
                }
                val highlightedVoices = remember(ttsState.availableVoices, ttsState.selectedVoiceName) {
                    val spanish = ttsState.availableVoices.filter { it.isSpanish() }
                    val selected = ttsState.availableVoices.firstOrNull { it.name == ttsState.selectedVoiceName }
                    val base = if (spanish.isNotEmpty()) spanish else ttsState.availableVoices
                    if (selected != null && base.none { it.name == selected.name }) listOf(selected) + base else base
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    highlightedVoices.forEach { voice ->
                        val offlineTag = when {
                            !voice.isInstalled -> s.t("Descarga", "Download")
                            voice.isNetworkRequired -> s.t("Red", "Network")
                            else -> "Offline"
                        }
                        val regionLabel = if (voice.isSpanish()) voice.spanishRegionLabel() else voice.localeTag
                        EditorialSelectorPill(
                            label = "$regionLabel (${voice.localeTag} · $offlineTag)",
                            selected = ttsState.selectedVoiceName == voice.name,
                            onClick = {
                                controller.selectVoice(voice.name)
                                onPersistTtsPrefs(ttsState.selectedEnginePackage, voice.name, rateDraft, pitchDraft)
                            }
                        )
                    }
                }
            }

            if (showAllVoicesDialog) {
                TtsVoicePickerDialog(
                    controller = controller,
                    onPersistVoicePrefs = onPersistTtsPrefs,
                    onDismiss = { showAllVoicesDialog = false }
                )
            }

            Spacer(modifier = Modifier.height(12.dp))
            HorizontalDivider(thickness = 0.75.dp, color = kuro.borderSubtle)
            Spacer(modifier = Modifier.height(10.dp))
            Text("${s.t("Velocidad", "Speed")}: ${String.format("%.2fx", rateDraft)}", fontFamily = KuroMonoFont, style = MaterialTheme.typography.labelMedium, color = kuro.textPrimary)
            Slider(
                value = rateDraft,
                onValueChange = {
                    rateDraft = it
                    controller.setSpeechRate(it)
                },
                onValueChangeFinished = {
                    onPersistTtsPrefs(ttsState.selectedEnginePackage, ttsState.selectedVoiceName, rateDraft, pitchDraft)
                },
                valueRange = 0.5f..2.2f
            )

            Text("${s.t("Tono", "Pitch")}: ${String.format("%.2fx", pitchDraft)}", fontFamily = KuroMonoFont, style = MaterialTheme.typography.labelMedium, color = kuro.textPrimary)
            Slider(
                value = pitchDraft,
                onValueChange = {
                    pitchDraft = it
                    controller.setPitch(it)
                },
                onValueChangeFinished = {
                    onPersistTtsPrefs(ttsState.selectedEnginePackage, ttsState.selectedVoiceName, rateDraft, pitchDraft)
                },
                valueRange = 0.6f..1.6f
            )

            Spacer(modifier = Modifier.height(4.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Button(
                    enabled = ttsState.isReady,
                    onClick = { controller.speakSample() },
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Icon(Icons.Default.VolumeUp, null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(s.t("Probar voz", "Test voice"), maxLines = 1, softWrap = false)
                }
                OutlinedButton(
                    onClick = { controller.refreshVoices() },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Icon(Icons.Default.Refresh, null, tint = kuro.textPrimary, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(s.t("Refrescar", "Refresh"), color = kuro.textPrimary, maxLines = 1, softWrap = false)
                }
                OutlinedButton(
                    onClick = {
                        runCatching { context.startActivity(controller.openInstallTtsDataIntent()) }
                            .onFailure { onShowMessage(s.t("No se pudo abrir el instalador de voces de Android", "Could not open Android voice installer")) }
                    },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Icon(Icons.Default.Download, null, tint = kuro.accent, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(s.t("Voces offline", "Offline voices"), color = kuro.textPrimary, maxLines = 1, softWrap = false)
                }
                OutlinedButton(
                    onClick = {
                        runCatching { context.startActivity(controller.openSystemTtsSettingsIntent()) }
                            .onFailure { onShowMessage(s.t("Ajustes TTS no disponibles en este dispositivo", "TTS settings not available on this device")) }
                    },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Icon(Icons.Default.Settings, null, tint = kuro.textPrimary, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(s.t("Ajustes TTS", "TTS Settings"), color = kuro.textPrimary, maxLines = 1, softWrap = false)
                }
            }
        }
    }
}

@Composable
fun IncompleteExportWarningDialog(
    warnings: List<String>,
    onConfirmAnyway: () -> Unit,
    onDismiss: () -> Unit
) {
    val kuro = LocalKuroColors.current
    val s = LocalKuroStrings.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = kuro.bgCard,
        shape = RoundedCornerShape(16.dp),
        icon = { Icon(Icons.Default.Warning, null, tint = kuro.warning) },
        title = {
            Text(
                s.t("Obra(s) con descarga incompleta", "Work(s) with incomplete downloads"),
                style = MaterialTheme.typography.titleMedium,
                color = kuro.textPrimary,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    s.t(
                        "Las siguientes obras seleccionadas tienen capítulos o imágenes faltantes. Si las exportas ahora, la copia externa estará incompleta:",
                        "The following selected works are missing chapters or images. If you export them now, the external copy will be incomplete:"
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = kuro.textSecondary
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 180.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(kuro.bgSurface)
                        .border(0.75.dp, kuro.borderSubtle, RoundedCornerShape(10.dp))
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    warnings.forEachIndexed { idx, w ->
                        Text(
                            w,
                            style = MaterialTheme.typography.labelSmall,
                            color = kuro.warning,
                            modifier = Modifier.padding(vertical = 4.dp)
                        )
                        if (idx < warnings.lastIndex) {
                            HorizontalDivider(thickness = 0.75.dp, color = kuro.borderSubtle)
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirmAnyway,
                colors = ButtonDefaults.buttonColors(containerColor = kuro.warning),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text(s.t("Exportar de todos modos", "Export anyway"))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(s.t("Cancelar", "Cancel"), color = kuro.textSecondary)
            }
        }
    )
}
