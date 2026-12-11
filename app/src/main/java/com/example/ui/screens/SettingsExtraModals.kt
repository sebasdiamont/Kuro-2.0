package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material3.FilterChip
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
import kotlinx.coroutines.launch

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
                    if (fail == 0) "$ok archivo(s) privados exportados descifrados."
                    else "$ok exportado(s), $fail con error."
                )
                showExportVaultDialog = false
                selectedVaultExportIds.clear()
            }
        }
    }

    Surface(
        color = kuro.bgCard,
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, kuro.border, RoundedCornerShape(18.dp))
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.Lock, null, tint = kuro.accentSecondary, modifier = Modifier.size(18.dp))
                Text("Biblioteca Privada Cifrada (AES-256)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = kuro.textPrimary)
            }
            Spacer(modifier = Modifier.height(8.dp))
            val vaultSizeLabel = String.format("%.1f MB", vaultDiskBytes / (1024f * 1024f))
            Text(
                text = when {
                    !vaultConfigured -> "Aún no se ha configurado contraseña maestra en la sección Privado. No existe ninguna contraseña predeterminada."
                    vaultUnlocked -> "Bóveda desbloqueada (${vaultItems.size} elementos · $vaultSizeLabel). Al salir de la app se vuelve a bloquear automáticamente."
                    else -> "Bóveda bloqueada ($vaultDiskCount archivo(s) cifrado(s) · $vaultSizeLabel). Requiere contraseña para gestionar, cambiar clave, eliminar o exportar."
                },
                style = MaterialTheme.typography.bodySmall,
                color = kuro.textSecondary
            )
            Spacer(modifier = Modifier.height(10.dp))

            Text("Tiempo de autobloqueo por inactividad", style = MaterialTheme.typography.labelMedium, color = kuro.textPrimary)
            Spacer(modifier = Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                listOf(0 to "Solo al salir", 60 to "1 min", 300 to "5 min", 900 to "15 min").forEach { (secs, label) ->
                    FilterChip(
                        selected = settings.privateVaultAutoLockSeconds == secs,
                        onClick = { onUpdateSettings { it.copy(privateVaultAutoLockSeconds = secs) } },
                        label = { Text(label) }
                    )
                }
            }

            if (vaultConfigured) {
                Spacer(modifier = Modifier.height(10.dp))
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
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("settings_vault_unlock_button")
                        ) {
                            Icon(Icons.Default.LockOpen, null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Desbloquear para gestionar", maxLines = 1, softWrap = false)
                        }
                    } else {
                        OutlinedButton(
                            onClick = onLockVault,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("settings_vault_lock_button")
                        ) {
                            Icon(Icons.Default.Lock, null, tint = kuro.textPrimary, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Bloquear ahora", color = kuro.textPrimary, maxLines = 1, softWrap = false)
                        }
                        OutlinedButton(
                            onClick = {
                                curPw = ""
                                newPw = ""
                                confirmPw = ""
                                changePwError = null
                                showChangePwDialog = true
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("settings_vault_change_pw_button")
                        ) {
                            Icon(Icons.Default.Key, null, tint = kuro.accent, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Cambiar clave", color = kuro.textPrimary, maxLines = 1, softWrap = false)
                        }
                        Button(
                            enabled = vaultItems.isNotEmpty(),
                            onClick = {
                                selectedVaultExportIds.clear()
                                showExportVaultDialog = true
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = kuro.accentSecondary),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("settings_vault_export_button")
                        ) {
                            Icon(Icons.Default.FileDownload, null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Exportar descifrado", maxLines = 1, softWrap = false)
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
            title = { Text("Desbloquear Biblioteca Privada", color = kuro.textPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Introduce tu contraseña maestra actual para acceder a la gestión y exportación del contenido privado.",
                        style = MaterialTheme.typography.bodySmall,
                        color = kuro.textSecondary
                    )
                    OutlinedTextField(
                        value = unlockInput,
                        onValueChange = { unlockInput = it; unlockError = null },
                        label = { Text("Contraseña maestra") },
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
                                unlockError = "Contraseña incorrecta"
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.accent)
                ) { Text("Desbloquear") }
            },
            dismissButton = {
                TextButton(onClick = { showUnlockDialog = false }) {
                    Text("Cancelar", color = kuro.textSecondary)
                }
            }
        )
    }

    if (showChangePwDialog) {
        AlertDialog(
            onDismissRequest = { showChangePwDialog = false },
            containerColor = kuro.bgCard,
            title = { Text("Cambiar contraseña maestra", color = kuro.textPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Se reenvolverá la clave maestra con PBKDF2-SHA256 sin tener que volver a cifrar los archivos uno por uno.",
                        style = MaterialTheme.typography.bodySmall,
                        color = kuro.textSecondary
                    )
                    OutlinedTextField(
                        value = curPw,
                        onValueChange = { curPw = it; changePwError = null },
                        label = { Text("Contraseña actual") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = newPw,
                        onValueChange = { newPw = it; changePwError = null },
                        label = { Text("Nueva contraseña (mín. 4)") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = confirmPw,
                        onValueChange = { confirmPw = it; changePwError = null },
                        label = { Text("Confirmar nueva contraseña") },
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
                                onShowMessage("Contraseña privada actualizada correctamente")
                            } else {
                                changePwError = res.exceptionOrNull()?.message ?: "No se pudo cambiar la contraseña"
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.accent)
                ) { Text("Guardar clave") }
            },
            dismissButton = {
                TextButton(onClick = { showChangePwDialog = false }) {
                    Text("Cancelar", color = kuro.textSecondary)
                }
            }
        )
    }

    if (showExportVaultDialog) {
        AlertDialog(
            onDismissRequest = { showExportVaultDialog = false },
            containerColor = kuro.bgCard,
            title = { Text("Exportar elementos privados descifrados", color = kuro.textPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Los archivos seleccionados se descifrarán únicamente en la carpeta externa de destino que autorices.",
                        style = MaterialTheme.typography.bodySmall,
                        color = kuro.textSecondary
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = {
                            selectedVaultExportIds.clear()
                            selectedVaultExportIds.addAll(vaultItems.map { it.id })
                        }) { Text("Todos", color = kuro.accent) }
                        TextButton(onClick = { selectedVaultExportIds.clear() }) {
                            Text("Ninguno", color = kuro.textSecondary)
                        }
                    }
                    Column(
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 220.dp)
                            .verticalScroll(rememberScrollState())
                    ) {
                        vaultItems.forEach { item ->
                            val checked = item.id in selectedVaultExportIds
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (checked) kuro.accentSubtle.copy(alpha = 0.45f) else kuro.bgElevated)
                                    .clickable {
                                        if (checked) selectedVaultExportIds.remove(item.id)
                                        else selectedVaultExportIds.add(item.id)
                                    }
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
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
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = selectedVaultExportIds.isNotEmpty(),
                    onClick = { exportVaultTreeLauncher.launch(null) },
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.accent)
                ) { Text("Elegir carpeta (${selectedVaultExportIds.size})") }
            },
            dismissButton = {
                TextButton(onClick = { showExportVaultDialog = false }) {
                    Text("Cancelar", color = kuro.textSecondary)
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
    val context = LocalContext.current

    Surface(
        color = kuro.bgCard,
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, kuro.border, RoundedCornerShape(18.dp))
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.RecordVoiceOver, null, tint = kuro.accent, modifier = Modifier.size(18.dp))
                Text("Audiolibro y Voz (TTS)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = kuro.textPrimary)
            }
            Spacer(modifier = Modifier.height(8.dp))
            if (controller == null) {
                Text("Controlador TTS no inicializado.", style = MaterialTheme.typography.bodySmall, color = kuro.textMuted)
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
                    "Motores: ${ttsState.availableEngines.size} · Voces en español: $spanishVoicesCount · Totales: ${ttsState.availableVoices.size}"
                } else {
                    ttsState.statusMessage ?: "Motor TTS inicializándose o no disponible en el dispositivo."
                },
                style = MaterialTheme.typography.bodySmall,
                color = kuro.textSecondary
            )
            if (ttsState.isReady && !ttsState.statusMessage.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(ttsState.statusMessage!!, style = MaterialTheme.typography.bodySmall, color = kuro.warning)
            }

            if (ttsState.availableEngines.isNotEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                Text("Motor TTS", style = MaterialTheme.typography.labelMedium, color = kuro.textPrimary)
                Spacer(modifier = Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    ttsState.availableEngines.forEach { eng ->
                        FilterChip(
                            selected = ttsState.selectedEnginePackage == eng.packageName,
                            onClick = {
                                controller.initTts(eng.packageName, "", rateDraft, pitchDraft)
                                onPersistTtsPrefs(eng.packageName, "", rateDraft, pitchDraft)
                            },
                            label = { Text(eng.label, maxLines = 1) }
                        )
                    }
                }
            }

            if (ttsState.availableVoices.isNotEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        if (spanishVoicesCount > 0) "Voces en español y destacadas" else "Voces disponibles",
                        style = MaterialTheme.typography.labelMedium,
                        color = kuro.textPrimary
                    )
                    TextButton(onClick = { showAllVoicesDialog = true }) {
                        Text("Ver todas (${ttsState.availableVoices.size})", color = kuro.accent)
                    }
                }
                val highlightedVoices = remember(ttsState.availableVoices, ttsState.selectedVoiceName) {
                    val spanish = ttsState.availableVoices.filter { it.isSpanish() }
                    val selected = ttsState.availableVoices.firstOrNull { it.name == ttsState.selectedVoiceName }
                    val base = if (spanish.isNotEmpty()) spanish else ttsState.availableVoices
                    if (selected != null && base.none { it.name == selected.name }) listOf(selected) + base else base
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    highlightedVoices.forEach { voice ->
                        val offlineTag = when {
                            !voice.isInstalled -> "Descarga"
                            voice.isNetworkRequired -> "Red"
                            else -> "Offline"
                        }
                        val regionLabel = if (voice.isSpanish()) voice.spanishRegionLabel() else voice.localeTag
                        FilterChip(
                            selected = ttsState.selectedVoiceName == voice.name,
                            onClick = {
                                controller.selectVoice(voice.name)
                                onPersistTtsPrefs(ttsState.selectedEnginePackage, voice.name, rateDraft, pitchDraft)
                            },
                            label = { Text("$regionLabel (${voice.localeTag} · $offlineTag)", maxLines = 1) }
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

            Spacer(modifier = Modifier.height(8.dp))
            Text("Velocidad: ${String.format("%.2fx", rateDraft)}", style = MaterialTheme.typography.labelMedium, color = kuro.textPrimary)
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

            Text("Tono: ${String.format("%.2fx", pitchDraft)}", style = MaterialTheme.typography.labelMedium, color = kuro.textPrimary)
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

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Button(
                    enabled = ttsState.isReady,
                    onClick = { controller.speakSample() },
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Icon(Icons.Default.VolumeUp, null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Probar voz", maxLines = 1, softWrap = false)
                }
                OutlinedButton(
                    onClick = { controller.refreshVoices() },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Icon(Icons.Default.Refresh, null, tint = kuro.textPrimary, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Refrescar", color = kuro.textPrimary, maxLines = 1, softWrap = false)
                }
                OutlinedButton(
                    onClick = {
                        runCatching { context.startActivity(controller.openInstallTtsDataIntent()) }
                            .onFailure { onShowMessage("No se pudo abrir el instalador de voces de Android") }
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Icon(Icons.Default.Download, null, tint = kuro.accent, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Voces offline", color = kuro.textPrimary, maxLines = 1, softWrap = false)
                }
                OutlinedButton(
                    onClick = {
                        runCatching { context.startActivity(controller.openSystemTtsSettingsIntent()) }
                            .onFailure { onShowMessage("Ajustes TTS no disponibles en este dispositivo") }
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Icon(Icons.Default.Settings, null, tint = kuro.textPrimary, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Ajustes TTS", color = kuro.textPrimary, maxLines = 1, softWrap = false)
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
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = kuro.bgCard,
        icon = { Icon(Icons.Default.Warning, null, tint = kuro.warning) },
        title = { Text("Obra(s) con descarga incompleta", color = kuro.textPrimary, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    "Las siguientes obras seleccionadas tienen capítulos o imágenes faltantes. Si las exportas ahora, la copia externa estará incompleta:",
                    style = MaterialTheme.typography.bodySmall,
                    color = kuro.textSecondary
                )
                Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 180.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    warnings.forEach { w ->
                        Text("• $w", style = MaterialTheme.typography.labelSmall, color = kuro.warning)
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirmAnyway,
                colors = ButtonDefaults.buttonColors(containerColor = kuro.warning)
            ) {
                Text("Exportar de todos modos")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancelar", color = kuro.textSecondary)
            }
        }
    )
}
