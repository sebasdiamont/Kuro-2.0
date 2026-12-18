package com.example.ui.aichat

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.aichat.AI_CHAT_PROVIDER_ON_DEVICE_ID
import com.example.data.aichat.AiChatLocalModel
import com.example.data.aichat.AiChatLocalModelValidator
import com.example.data.aichat.AiChatProviderFormat
import com.example.data.aichat.AiChatProviderProfile
import com.example.data.aichat.AiChatProxyConfig
import com.example.data.aichat.AiChatUrlValidator
import com.example.data.model.TranslationApiFormat
import com.example.data.model.TranslationAuthMode
import com.example.data.model.TranslationProviderProfile
import com.example.ui.theme.LocalKuroColors

private val GENERAL_SETTINGS_TABS = listOf(
    "Proveedores",
    "Modelos locales",
    "Proxy",
    "Chat y apariencia",
    "Datos"
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiChatGeneralSettingsSheet(
    state: AiChatUiState,
    aiChatViewModel: AiChatViewModel,
    translationProviders: List<TranslationProviderProfile>,
    onImportCharacter: () -> Unit,
    onDismiss: () -> Unit,
    initialTab: Int = 0
) {
    val kuro = LocalKuroColors.current
    val global = state.globalConfig
    val providers = global.normalizedProviders()
    val defaultProvider = providers.firstOrNull { it.id == global.defaultProviderId } ?: providers.first()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var selectedTab by remember(initialTab) { mutableIntStateOf(initialTab.coerceIn(0, GENERAL_SETTINGS_TABS.lastIndex)) }
    var editingProvider by remember { mutableStateOf<AiChatProviderProfile?>(null) }
    var creatingProvider by remember { mutableStateOf(false) }
    var editingLocalModel by remember { mutableStateOf<AiChatLocalModel?>(null) }
    var deletingLocalModel by remember { mutableStateOf<AiChatLocalModel?>(null) }
    var confirmClearAllChats by remember { mutableStateOf(false) }

    val globalBgPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) aiChatViewModel.pickGlobalBackgroundImage(uri)
    }

    val localModelPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) aiChatViewModel.importPrivateLocalModel(uri)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = kuro.bgSurface,
        dragHandle = null
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.90f)
        ) {
            // Pinned header
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                Icon(Icons.Default.Settings, contentDescription = null, tint = kuro.accentSecondary, modifier = Modifier.size(24.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Ajustes de Conversación IA",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = kuro.textPrimary
                    )
                    Text(
                        text = "Configuración general independiente de Imágenes y Traductor",
                        style = MaterialTheme.typography.labelSmall,
                        color = kuro.textSecondary
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, contentDescription = "Cerrar", tint = kuro.textSecondary)
                }
            }

            // Pinned category tabs
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 14.dp, vertical = 4.dp)
            ) {
                GENERAL_SETTINGS_TABS.forEachIndexed { idx, label ->
                    val active = selectedTab == idx
                    Surface(
                        color = if (active) kuro.accentSubtle else kuro.bgCard,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .border(1.dp, if (active) kuro.accent else kuro.border, RoundedCornerShape(10.dp))
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { selectedTab = idx }
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                            color = if (active) kuro.accentSecondary else kuro.textSecondary,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            HorizontalDivider(color = kuro.border)

            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp)
            ) {
                when (selectedTab) {
                    0 -> {
                        // Transparent note about built-in translation-only free provider
                        Surface(
                            color = kuro.bgElevated,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, kuro.borderSubtle, RoundedCornerShape(10.dp))
                        ) {
                            Text(
                                text = "El servicio gratuito integrado de Kuro solo realiza traducción de texto. Para conversar puedes importar cualquier modelo privado local sin internet, o usar Gemini, OpenAI/compatibles, Ollama/LM Studio o un proxy personalizado.",
                                style = MaterialTheme.typography.bodySmall,
                                color = kuro.textSecondary,
                                modifier = Modifier.padding(10.dp)
                            )
                        }

                        // Default model override
                        if (defaultProvider.format == AiChatProviderFormat.LOCAL_PRIVATE_MODEL) {
                            val selectedLocal = global.localModels.firstOrNull { it.id == global.defaultModelId }
                            AiChatSectionCard(
                                title = "Modelo privado predeterminado",
                                subtitle = selectedLocal?.displayName ?: "Ningún modelo privado seleccionado"
                            ) {
                                Text(
                                    text = if (selectedLocal != null) {
                                        "${formatByteSize(selectedLocal.fileSizeBytes)} · contexto ${selectedLocal.contextTokens} tokens · 100% sin conexión"
                                    } else {
                                        "Importa cualquier archivo de modelo en la pestaña «Modelos locales»."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = kuro.textSecondary
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                    OutlinedButton(
                                        onClick = { selectedTab = 1 },
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(Icons.Default.Memory, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Modelos locales")
                                    }
                                    if (selectedLocal != null) {
                                        Button(
                                            onClick = { aiChatViewModel.testProviderConnection(defaultProvider, selectedLocal.id) },
                                            enabled = !state.isTestingConnection,
                                            colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Text(if (state.isTestingConnection) "Probando…" else "Probar modelo")
                                        }
                                    }
                                }
                            }
                        } else {
                            var defaultModelDraft by remember(global.defaultModelId, global.defaultProviderId) {
                                mutableStateOf(global.defaultModelId)
                            }
                            AiChatSectionCard(
                                title = "Modelo predeterminado",
                                subtitle = "Proveedor activo por defecto: ${defaultProvider.name}"
                            ) {
                                OutlinedTextField(
                                    value = defaultModelDraft,
                                    onValueChange = { raw ->
                                        defaultModelDraft = raw.take(120)
                                        aiChatViewModel.updateGlobalConfig { it.copy(defaultModelId = raw.trim()) }
                                    },
                                    label = { Text("ID de modelo predeterminado (manual)") },
                                    placeholder = { Text(defaultProvider.modelExamples.firstOrNull() ?: "gemini-2.5-flash") },
                                    singleLine = true,
                                    colors = kuroTextFieldColors(kuro),
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Button(
                                    onClick = {
                                        aiChatViewModel.testProviderConnection(
                                            defaultProvider,
                                            defaultModelDraft.ifBlank { defaultProvider.modelId }
                                        )
                                    },
                                    enabled = !state.isTestingConnection,
                                    colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    if (state.isTestingConnection) {
                                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = Color.White)
                                        Spacer(Modifier.width(8.dp))
                                        Text("Probando…")
                                    } else {
                                        Text("Probar proveedor predeterminado")
                                    }
                                }
                            }
                        }

                        // Saved reusable providers
                        AiChatSectionCard(
                            title = "Proveedores guardados",
                            subtitle = "Las claves API se almacenan cifradas en el dispositivo (Android Keystore) y nunca se exportan."
                        ) {
                            providers.forEach { p ->
                                val isDefault = p.id == global.defaultProviderId
                                val hint = state.keyHintsByProviderId[p.id]
                                Surface(
                                    color = if (isDefault) kuro.accentSubtle else kuro.bgElevated,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .border(1.dp, if (isDefault) kuro.accent else kuro.border, RoundedCornerShape(12.dp))
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable {
                                            aiChatViewModel.updateGlobalConfig {
                                                it.copy(defaultProviderId = p.id, defaultModelId = p.modelId)
                                            }
                                        }
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        modifier = Modifier.padding(10.dp)
                                    ) {
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier
                                                .size(22.dp)
                                                .clip(CircleShape)
                                                .background(if (isDefault) kuro.accent else kuro.bgInput)
                                                .border(1.dp, if (isDefault) kuro.accent else kuro.borderSubtle, CircleShape)
                                        ) {
                                            if (isDefault) {
                                                Icon(Icons.Default.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                                            }
                                        }
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = p.name,
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                color = kuro.textPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            val subtitleText = if (p.format == AiChatProviderFormat.LOCAL_PRIVATE_MODEL) {
                                                "${global.localModels.size} archivo(s) importado(s) · Sin conexión"
                                            } else {
                                                val keyInfo = when {
                                                    !p.requiresApiKey -> "Sin clave"
                                                    !hint.isNullOrBlank() -> "Clave $hint"
                                                    else -> "Sin clave guardada"
                                                }
                                                "${p.format.shortLabelEs} · ${p.modelId.ifBlank { "modelo manual" }} · $keyInfo"
                                            }
                                            Text(
                                                text = subtitleText,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = if (p.requiresApiKey && hint.isNullOrBlank()) kuro.warning else kuro.textSecondary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        if (p.format == AiChatProviderFormat.LOCAL_PRIVATE_MODEL) {
                                            IconButton(onClick = { selectedTab = 1 }, modifier = Modifier.size(32.dp)) {
                                                Icon(Icons.Default.Memory, contentDescription = "Gestionar modelos locales", tint = kuro.accentSecondary, modifier = Modifier.size(18.dp))
                                            }
                                        } else {
                                            IconButton(onClick = { editingProvider = p }, modifier = Modifier.size(32.dp)) {
                                                Icon(Icons.Default.Edit, contentDescription = "Editar proveedor", tint = kuro.textSecondary, modifier = Modifier.size(17.dp))
                                            }
                                            if (providers.size > 1) {
                                                IconButton(
                                                    onClick = { aiChatViewModel.deleteProviderProfile(p.id) },
                                                    modifier = Modifier.size(32.dp)
                                                ) {
                                                    Icon(Icons.Default.Delete, contentDescription = "Eliminar proveedor", tint = kuro.danger.copy(alpha = 0.85f), modifier = Modifier.size(17.dp))
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                            OutlinedButton(
                                onClick = { creatingProvider = true },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Añadir proveedor o endpoint personalizado")
                            }
                        }

                        // Optional 1-tap import from existing compatible translation providers
                        val compatibleTrans = remember(translationProviders) {
                            translationProviders.filter {
                                it.format != TranslationApiFormat.FREE_BUILTIN &&
                                    it.format != TranslationApiFormat.MLKIT_OFFLINE &&
                                    it.baseUrl.isNotBlank()
                            }
                        }
                        if (compatibleTrans.isNotEmpty()) {
                            AiChatSectionCard(
                                title = "Importar desde el traductor",
                                subtitle = "Copia la configuración y la clave API cifrada sin mostrarla en pantalla ni modificar el traductor."
                            ) {
                                compatibleTrans.forEach { tp ->
                                    val hasKey = remember(tp.id) { aiChatViewModel.hasTranslationProviderKey(tp.id) }
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(kuro.bgElevated)
                                            .border(1.dp, kuro.border, RoundedCornerShape(10.dp))
                                            .padding(horizontal = 10.dp, vertical = 8.dp)
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(tp.name, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, color = kuro.textPrimary)
                                            Text(
                                                text = if (hasKey) "${tp.format.labelEs} · con clave cifrada" else tp.format.labelEs,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = kuro.textSecondary
                                            )
                                        }
                                        TextButton(onClick = { aiChatViewModel.importFromTranslationProvider(tp) }) {
                                            Icon(Icons.Default.FileDownload, contentDescription = null, modifier = Modifier.size(15.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Importar", color = kuro.accentSecondary)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    1 -> {
                        // Private on-device local models (LiteRT-LM)
                        Surface(
                            color = kuro.bgElevated,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, kuro.borderSubtle, RoundedCornerShape(10.dp))
                        ) {
                            Text(
                                text = "100% privado y sin conexión. Los archivos se guardan en una carpeta privada exclusiva de Conversación IA (separada del traductor de manga y libros). Se acepta cualquier tipo de archivo (.gguf, .litertlm, .task, .safetensors, .bin, etc.).",
                                style = MaterialTheme.typography.bodySmall,
                                color = kuro.textSecondary,
                                modifier = Modifier.padding(10.dp)
                            )
                        }

                        Button(
                            onClick = { localModelPicker.launch(arrayOf("*/*")) },
                            enabled = state.modelImportState == null,
                            colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.FileUpload, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Importar modelo privado (cualquier archivo)", fontWeight = FontWeight.SemiBold)
                        }

                        state.modelImportState?.let { imp ->
                            AiChatSectionCard(
                                title = "Importando modelo…",
                                subtitle = imp.fileName
                            ) {
                                val frac = imp.fraction
                                if (frac != null) {
                                    LinearProgressIndicator(
                                        progress = { frac },
                                        color = kuro.accent,
                                        trackColor = kuro.border,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    Text(
                                        text = "${formatByteSize(imp.copiedBytes)} / ${formatByteSize(imp.totalBytes)} (${(frac * 100).toInt()}%)",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = kuro.textSecondary
                                    )
                                } else {
                                    LinearProgressIndicator(
                                        color = kuro.accent,
                                        trackColor = kuro.border,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    Text(
                                        text = "Copiados ${formatByteSize(imp.copiedBytes)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = kuro.textSecondary
                                    )
                                }
                                OutlinedButton(
                                    onClick = aiChatViewModel::cancelLocalModelImport,
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = kuro.danger),
                                    modifier = Modifier.fillMaxWidth()
                                ) { Text("Cancelar importación") }
                            }
                        }

                        val loadedId = state.loadedLocalModelId
                        if (loadedId != null) {
                            val loadedModel = global.localModels.firstOrNull { it.id == loadedId }
                            AiChatSectionCard(
                                title = "Cargado en memoria RAM",
                                subtitle = "${loadedModel?.displayName ?: loadedId} · ${state.loadedLocalBackendLabel.ifBlank { "LiteRT-LM" }}"
                            ) {
                                OutlinedButton(
                                    onClick = aiChatViewModel::unloadActiveLocalModel,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(Icons.Default.Memory, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Liberar RAM (descargar modelo)")
                                }
                            }
                        }

                        AiChatSectionCard(
                            title = "Modelos privados importados (${global.localModels.size})",
                            subtitle = "Toca un modelo para usarlo como predeterminado, o asigna uno distinto a cada personaje desde los ajustes del chat."
                        ) {
                            if (global.localModels.isEmpty()) {
                                Text(
                                    text = "Todavía no has importado ningún modelo privado.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = kuro.textMuted
                                )
                            } else {
                                val onDeviceProvider = providers.firstOrNull { it.id == AI_CHAT_PROVIDER_ON_DEVICE_ID }
                                global.localModels.forEach { model ->
                                    val isDefault = global.defaultProviderId == AI_CHAT_PROVIDER_ON_DEVICE_ID &&
                                        global.defaultModelId == model.id
                                    val present = remember(model.id, model.filePath, model.fileSizeBytes) {
                                        aiChatViewModel.isLocalModelFilePresent(model)
                                    }
                                    Surface(
                                        color = if (isDefault) kuro.accentSubtle else kuro.bgElevated,
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .border(1.dp, if (isDefault) kuro.accent else kuro.border, RoundedCornerShape(12.dp))
                                            .clip(RoundedCornerShape(12.dp))
                                            .clickable(enabled = present) {
                                                aiChatViewModel.selectDefaultLocalModel(model.id)
                                            }
                                    ) {
                                        Column(
                                            verticalArrangement = Arrangement.spacedBy(6.dp),
                                            modifier = Modifier.padding(10.dp)
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                                            ) {
                                                Box(
                                                    contentAlignment = Alignment.Center,
                                                    modifier = Modifier
                                                        .size(22.dp)
                                                        .clip(CircleShape)
                                                        .background(if (isDefault) kuro.accent else kuro.bgInput)
                                                        .border(1.dp, if (isDefault) kuro.accent else kuro.borderSubtle, CircleShape)
                                                ) {
                                                    if (isDefault) {
                                                        Icon(Icons.Default.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                                                    }
                                                }
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = model.displayName,
                                                        style = MaterialTheme.typography.bodyMedium,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = kuro.textPrimary,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    val accel = if (model.preferGpu) "GPU/CPU" else "CPU"
                                                    Text(
                                                        text = "${formatByteSize(model.fileSizeBytes)} · ${model.contextTokens} ctx · $accel",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = if (present) kuro.textSecondary else kuro.danger
                                                    )
                                                    Text(
                                                        text = if (present) model.fileName else "Archivo no encontrado; elimínalo o reimpórtalo.",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = if (present) kuro.textMuted else kuro.danger,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                                IconButton(onClick = { editingLocalModel = model }, modifier = Modifier.size(32.dp)) {
                                                    Icon(Icons.Default.Edit, contentDescription = "Editar modelo", tint = kuro.textSecondary, modifier = Modifier.size(17.dp))
                                                }
                                                IconButton(onClick = { deletingLocalModel = model }, modifier = Modifier.size(32.dp)) {
                                                    Icon(Icons.Default.Delete, contentDescription = "Eliminar modelo", tint = kuro.danger.copy(alpha = 0.85f), modifier = Modifier.size(17.dp))
                                                }
                                            }
                                            if (model.notes.isNotBlank()) {
                                                Text(
                                                    text = model.notes,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = kuro.textSecondary
                                                )
                                            }
                                            if (present && onDeviceProvider != null) {
                                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                    TextButton(
                                                        onClick = { aiChatViewModel.testProviderConnection(onDeviceProvider, model.id) },
                                                        enabled = !state.isTestingConnection
                                                    ) {
                                                        Text(
                                                            text = if (state.isTestingConnection) "Probando…" else "Probar",
                                                            color = kuro.accentSecondary
                                                        )
                                                    }
                                                    if (!isDefault) {
                                                        TextButton(onClick = { aiChatViewModel.selectDefaultLocalModel(model.id) }) {
                                                            Text("Usar por defecto", color = kuro.textPrimary)
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    2 -> {
                        // Proxy settings
                        var enabled by remember(global.proxy) { mutableStateOf(global.proxy.enabled) }
                        var proxyType by remember(global.proxy) { mutableStateOf(global.proxy.type.uppercase().ifBlank { "HTTP" }) }
                        var host by remember(global.proxy) { mutableStateOf(global.proxy.host) }
                        var portText by remember(global.proxy) { mutableStateOf(global.proxy.port.toString()) }
                        var username by remember(global.proxy) { mutableStateOf(global.proxy.username) }
                        var newPassword by remember { mutableStateOf("") }
                        var clearPassword by remember { mutableStateOf(false) }

                        AiChatSectionCard(
                            title = "Proxy de red (opcional)",
                            subtitle = "Enruta las solicitudes de Conversación IA a través de un proxy HTTP o SOCKS. Si usas un proxy inverso por URL, indícalo directamente como URL base del proveedor."
                        ) {
                            AiChatToggleRow(
                                title = "Activar proxy para Conversación IA",
                                checked = enabled,
                                onCheckedChange = { enabled = it }
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                listOf("HTTP", "SOCKS").forEach { t ->
                                    val sel = proxyType == t
                                    Surface(
                                        color = if (sel) kuro.accentSubtle else kuro.bgElevated,
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .border(1.dp, if (sel) kuro.accent else kuro.border, RoundedCornerShape(10.dp))
                                            .clip(RoundedCornerShape(10.dp))
                                            .clickable(enabled = enabled) { proxyType = t }
                                    ) {
                                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 10.dp)) {
                                            Text(t, fontWeight = FontWeight.SemiBold, color = if (sel) kuro.accentSecondary else kuro.textSecondary)
                                        }
                                    }
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                OutlinedTextField(
                                    value = host,
                                    onValueChange = { host = it.take(160) },
                                    label = { Text("Host / IP") },
                                    placeholder = { Text("127.0.0.1") },
                                    enabled = enabled,
                                    singleLine = true,
                                    colors = kuroTextFieldColors(kuro),
                                    modifier = Modifier.weight(2f)
                                )
                                OutlinedTextField(
                                    value = portText,
                                    onValueChange = { portText = it.filter { ch -> ch.isDigit() }.take(5) },
                                    label = { Text("Puerto") },
                                    placeholder = { Text("8080") },
                                    enabled = enabled,
                                    singleLine = true,
                                    colors = kuroTextFieldColors(kuro),
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            OutlinedTextField(
                                value = username,
                                onValueChange = { username = it.take(100) },
                                label = { Text("Usuario (opcional, solo HTTP)") },
                                enabled = enabled && proxyType == "HTTP",
                                singleLine = true,
                                colors = kuroTextFieldColors(kuro),
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = newPassword,
                                onValueChange = { newPassword = it; clearPassword = false },
                                label = {
                                    Text(
                                        if (state.hasProxyPassword && !clearPassword) "Contraseña (guardada cifrada)" else "Contraseña (opcional)"
                                    )
                                },
                                placeholder = { Text(if (state.hasProxyPassword) "Deja vacío para conservar" else "") },
                                enabled = enabled && proxyType == "HTTP",
                                singleLine = true,
                                visualTransformation = PasswordVisualTransformation(),
                                colors = kuroTextFieldColors(kuro),
                                modifier = Modifier.fillMaxWidth()
                            )
                            if (state.hasProxyPassword && !clearPassword) {
                                TextButton(onClick = { clearPassword = true; newPassword = "" }) {
                                    Text("Eliminar contraseña guardada", color = kuro.danger)
                                }
                            }
                            Button(
                                onClick = {
                                    aiChatViewModel.saveProxySettings(
                                        proxy = AiChatProxyConfig(
                                            enabled = enabled,
                                            type = proxyType,
                                            host = host,
                                            port = portText.toIntOrNull() ?: 8080,
                                            username = username
                                        ),
                                        newPasswordOrNull = newPassword.takeIf { it.isNotBlank() },
                                        clearPassword = clearPassword
                                    )
                                    newPassword = ""
                                    clearPassword = false
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                                modifier = Modifier.fillMaxWidth()
                            ) { Text("Guardar proxy") }
                        }
                    }

                    3 -> {
                        // General chat defaults (user name + collapsible subsections)
                        var userNameDraft by remember(global.userDisplayName) { mutableStateOf(global.userDisplayName) }
                        var openMemory by remember { mutableStateOf(true) }
                        var openParams by remember { mutableStateOf(false) }
                        var openAppearance by remember { mutableStateOf(false) }
                        var openInstructions by remember { mutableStateOf(false) }

                        AiChatSectionCard(
                            title = "Identidad del usuario",
                            subtitle = "Se sustituye automáticamente en {{user}} dentro de los mensajes y fichas."
                        ) {
                            OutlinedTextField(
                                value = userNameDraft,
                                onValueChange = { raw ->
                                    userNameDraft = raw.take(60)
                                    aiChatViewModel.updateGlobalConfig {
                                        it.copy(userDisplayName = raw.trim().ifEmpty { "Usuario" })
                                    }
                                },
                                label = { Text("Tu nombre en las conversaciones") },
                                singleLine = true,
                                colors = kuroTextFieldColors(kuro),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        CollapsibleSettingsGroup(
                            title = "Memoria predeterminada",
                            expanded = openMemory,
                            onToggle = { openMemory = !openMemory }
                        ) {
                            AiChatMemoryConfigFields(
                                config = global.defaultMemoryConfig,
                                onChange = { next -> aiChatViewModel.updateGlobalConfig { it.copy(defaultMemoryConfig = next) } }
                            )
                            OutlinedButton(onClick = aiChatViewModel::resetGlobalMemoryConfig, modifier = Modifier.fillMaxWidth()) {
                                Icon(Icons.Default.Restore, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Restaurar memoria predeterminada")
                            }
                        }

                        CollapsibleSettingsGroup(
                            title = "Parámetros de generación predeterminados",
                            expanded = openParams,
                            onToggle = { openParams = !openParams }
                        ) {
                            AiChatGenerationParamsEditorContent(
                                format = defaultProvider.format,
                                params = global.defaultGenerationParams,
                                onChange = { next -> aiChatViewModel.updateGlobalConfig { it.copy(defaultGenerationParams = next) } },
                                onReset = aiChatViewModel::resetGlobalGenerationParams
                            )
                        }

                        CollapsibleSettingsGroup(
                            title = "Apariencia predeterminada",
                            expanded = openAppearance,
                            onToggle = { openAppearance = !openAppearance }
                        ) {
                            AiChatAppearanceEditorContent(
                                appearance = global.defaultAppearance,
                                onChange = { next -> aiChatViewModel.updateGlobalConfig { it.copy(defaultAppearance = next) } },
                                onPickBackground = {
                                    globalBgPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                },
                                onClearBackground = {
                                    aiChatViewModel.updateGlobalConfig {
                                        it.copy(defaultAppearance = it.defaultAppearance.copy(backgroundImagePath = null))
                                    }
                                },
                                onResetDefaults = aiChatViewModel::resetGlobalAppearance
                            )
                        }

                        CollapsibleSettingsGroup(
                            title = "Instrucciones generales del sistema",
                            expanded = openInstructions,
                            onToggle = { openInstructions = !openInstructions }
                        ) {
                            var sysDraft by remember { mutableStateOf(global.defaultExtraInstructions.systemInstructions) }
                            var styleDraft by remember { mutableStateOf(global.defaultExtraInstructions.personalityAndStyle) }
                            OutlinedTextField(
                                value = sysDraft,
                                onValueChange = { raw ->
                                    sysDraft = raw
                                    aiChatViewModel.updateGlobalConfig {
                                        it.copy(defaultExtraInstructions = it.defaultExtraInstructions.copy(systemInstructions = raw.take(4000)))
                                    }
                                },
                                label = { Text("Instrucciones del sistema (todas las charlas)") },
                                minLines = 3,
                                maxLines = 6,
                                colors = kuroTextFieldColors(kuro),
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = styleDraft,
                                onValueChange = { raw ->
                                    styleDraft = raw
                                    aiChatViewModel.updateGlobalConfig {
                                        it.copy(defaultExtraInstructions = it.defaultExtraInstructions.copy(personalityAndStyle = raw.take(4000)))
                                    }
                                },
                                label = { Text("Estilo general de respuesta") },
                                minLines = 2,
                                maxLines = 5,
                                colors = kuroTextFieldColors(kuro),
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedButton(
                                onClick = {
                                    sysDraft = ""
                                    styleDraft = ""
                                    aiChatViewModel.resetGlobalInstructions()
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) { Text("Limpiar instrucciones generales") }
                        }
                    }

                    4 -> {
                        // Data & history management
                        AiChatSectionCard(
                            title = "Almacenamiento e importación",
                            subtitle = "Espacio usado por Conversación IA (personajes, chats, fondos y modelos locales): ${formatByteSize(state.storageBytes)}"
                        ) {
                            Text(
                                text = "${state.characters.size} personaje(s) · ${state.conversationSummaries.size} conversación(es) · ${global.localModels.size} modelo(s) local(es)",
                                style = MaterialTheme.typography.bodySmall,
                                color = kuro.textSecondary
                            )
                            OutlinedButton(onClick = onImportCharacter, modifier = Modifier.fillMaxWidth()) {
                                Icon(Icons.Default.FileUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Importar personaje desde JSON")
                            }
                            Text(
                                text = "Para exportar un personaje, abre «Editar personaje» desde el menú lateral. Las exportaciones jamás incluyen claves API.",
                                style = MaterialTheme.typography.labelSmall,
                                color = kuro.textMuted
                            )
                        }

                        AiChatSectionCard(title = "Limpieza de historial") {
                            Button(
                                onClick = { confirmClearAllChats = true },
                                colors = ButtonDefaults.buttonColors(containerColor = kuro.danger),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Borrar todas las conversaciones")
                            }
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }

    if (creatingProvider || editingProvider != null) {
        AiChatProviderEditorDialog(
            initial = editingProvider,
            existingHint = editingProvider?.let { state.keyHintsByProviderId[it.id] },
            onDismiss = {
                creatingProvider = false
                editingProvider = null
            },
            onSave = { profile, newKey, clearKey ->
                aiChatViewModel.saveProviderProfile(profile, newKey, clearKey)
                creatingProvider = false
                editingProvider = null
            }
        )
    }

    editingLocalModel?.let { model ->
        AiChatLocalModelEditorDialog(
            model = model,
            onDismiss = { editingLocalModel = null },
            onSave = { name, ctx, preferGpu, notes ->
                aiChatViewModel.updateLocalModel(model.id, name, ctx, preferGpu, notes)
                editingLocalModel = null
            }
        )
    }

    deletingLocalModel?.let { model ->
        AlertDialog(
            onDismissRequest = { deletingLocalModel = null },
            containerColor = kuro.bgElevated,
            title = { Text("Eliminar modelo privado", color = kuro.textPrimary) },
            text = {
                Text(
                    "Se eliminará la copia interna de «${model.displayName}» (${formatByteSize(model.fileSizeBytes)}) y su caché de ejecución. Tu archivo original fuera de la app no se tocará.",
                    color = kuro.textSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        deletingLocalModel = null
                        aiChatViewModel.deleteLocalModel(model.id)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.danger)
                ) { Text("Eliminar") }
            },
            dismissButton = {
                TextButton(onClick = { deletingLocalModel = null }) {
                    Text("Cancelar", color = kuro.textSecondary)
                }
            }
        )
    }

    if (confirmClearAllChats) {
        AlertDialog(
            onDismissRequest = { confirmClearAllChats = false },
            containerColor = kuro.bgElevated,
            title = { Text("Borrar todas las conversaciones", color = kuro.textPrimary) },
            text = {
                Text(
                    "Se eliminarán todos los historiales y memorias de conversación. Tus personajes y proveedores guardados se conservarán.",
                    color = kuro.textSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        confirmClearAllChats = false
                        aiChatViewModel.clearAllConversations()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.danger)
                ) { Text("Borrar todo") }
            },
            dismissButton = {
                TextButton(onClick = { confirmClearAllChats = false }) {
                    Text("Cancelar", color = kuro.textSecondary)
                }
            }
        )
    }
}

@Composable
private fun CollapsibleSettingsGroup(
    title: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    content: @Composable () -> Unit
) {
    val kuro = LocalKuroColors.current
    Surface(
        color = kuro.bgCard,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, kuro.border, RoundedCornerShape(14.dp))
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onToggle() }
                    .padding(horizontal = 14.dp, vertical = 12.dp)
            ) {
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = kuro.textPrimary)
                Icon(
                    imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = null,
                    tint = kuro.textSecondary
                )
            }
            AnimatedVisibility(visible = expanded) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 12.dp, bottom = 12.dp)
                ) {
                    HorizontalDivider(color = kuro.border)
                    content()
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AiChatProviderEditorDialog(
    initial: AiChatProviderProfile?,
    existingHint: String?,
    onDismiss: () -> Unit,
    onSave: (AiChatProviderProfile, newApiKeyOrNull: String?, clearApiKey: Boolean) -> Unit
) {
    val kuro = LocalKuroColors.current
    var name by remember { mutableStateOf(initial?.name.orEmpty()) }
    var format by remember { mutableStateOf(initial?.format ?: AiChatProviderFormat.OPENAI_COMPATIBLE) }
    var baseUrl by remember { mutableStateOf(initial?.baseUrl.orEmpty()) }
    var endpointPath by remember { mutableStateOf(initial?.endpointPath.orEmpty()) }
    var modelId by remember { mutableStateOf(initial?.modelId.orEmpty()) }
    var authMode by remember { mutableStateOf(initial?.authMode ?: TranslationAuthMode.BEARER) }
    var authHeaderName by remember { mutableStateOf(initial?.authHeaderName ?: "Authorization") }
    var extraHeadersJson by remember { mutableStateOf(initial?.extraHeadersJson.orEmpty()) }
    var timeoutText by remember { mutableStateOf((initial?.timeoutSeconds ?: 60).toString()) }
    var newApiKey by remember { mutableStateOf("") }
    var clearApiKey by remember { mutableStateOf(false) }
    var showKey by remember { mutableStateOf(false) }

    val warnCleartext = AiChatUrlValidator.shouldWarnCleartextKey(
        rawUrl = baseUrl,
        sendsApiKey = authMode != TranslationAuthMode.NONE
    )
    val urlInvalid = baseUrl.isNotBlank() && !AiChatUrlValidator.isValidHttpUrl(baseUrl)
    val headerError = remember(extraHeadersJson) { AiChatUrlValidator.parseExtraHeaders(extraHeadersJson).errorMessage }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = kuro.bgElevated,
        title = {
            Text(
                text = if (initial == null) "Nuevo proveedor" else "Editar proveedor",
                color = kuro.textPrimary
            )
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(60) },
                    label = { Text("Nombre *") },
                    singleLine = true,
                    colors = kuroTextFieldColors(kuro),
                    modifier = Modifier.fillMaxWidth()
                )

                Text("Formato de API", style = MaterialTheme.typography.labelMedium, color = kuro.textSecondary)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    AiChatProviderFormat.entries
                        .filter { it != AiChatProviderFormat.LOCAL_PRIVATE_MODEL }
                        .forEach { f ->
                        val sel = format == f
                        Surface(
                            color = if (sel) kuro.accentSubtle else kuro.bgCard,
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier
                                .border(1.dp, if (sel) kuro.accent else kuro.border, RoundedCornerShape(8.dp))
                                .clip(RoundedCornerShape(8.dp))
                                .clickable {
                                    format = f
                                    if (f == AiChatProviderFormat.GEMINI_API && authHeaderName.equals("Authorization", true)) {
                                        authMode = TranslationAuthMode.HEADER_KEY
                                        authHeaderName = "x-goog-api-key"
                                    }
                                }
                        ) {
                            Text(
                                text = f.shortLabelEs,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (sel) kuro.accentSecondary else kuro.textSecondary,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = baseUrl,
                    onValueChange = { baseUrl = it.take(300) },
                    label = { Text("URL base o proxy") },
                    placeholder = { Text("https://api.openai.com/v1") },
                    isError = urlInvalid,
                    supportingText = if (urlInvalid) {
                        { Text("Usa http:// o https:// con un host válido.") }
                    } else null,
                    singleLine = true,
                    colors = kuroTextFieldColors(kuro),
                    modifier = Modifier.fillMaxWidth()
                )

                if (warnCleartext) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(kuro.warning.copy(alpha = 0.14f))
                            .padding(8.dp)
                    ) {
                        Icon(Icons.Default.Warning, contentDescription = null, tint = kuro.warning, modifier = Modifier.size(16.dp))
                        Text(
                            text = "Estás enviando una clave API por HTTP sin cifrar a un host remoto. Se recomienda HTTPS.",
                            style = MaterialTheme.typography.labelSmall,
                            color = kuro.textPrimary
                        )
                    }
                }

                OutlinedTextField(
                    value = endpointPath,
                    onValueChange = { endpointPath = it.take(200) },
                    label = { Text("Ruta del endpoint (opcional)") },
                    placeholder = { Text("/chat/completions") },
                    singleLine = true,
                    colors = kuroTextFieldColors(kuro),
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = modelId,
                    onValueChange = { modelId = it.take(120) },
                    label = { Text("Modelo predeterminado (ID manual)") },
                    placeholder = { Text("gemini-2.5-flash / gpt-4.1 / deepseek-chat") },
                    singleLine = true,
                    colors = kuroTextFieldColors(kuro),
                    modifier = Modifier.fillMaxWidth()
                )

                if (format == AiChatProviderFormat.GEMINI_API) {
                    Surface(
                        color = Color(0xFF10B981).copy(alpha = 0.12f),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, Color(0xFF10B981).copy(alpha = 0.35f), RoundedCornerShape(10.dp))
                            .padding(10.dp)
                    ) {
                        Text(
                            text = "Autenticación automática: Google Gemini utiliza tu clave directamente con la cabecera «x-goog-api-key» y el parámetro «?key=». No necesitas configurar tokens Bearer.",
                            style = MaterialTheme.typography.bodySmall,
                            color = kuro.textPrimary
                        )
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("Método de Autenticación", style = MaterialTheme.typography.labelMedium, color = kuro.textPrimary, fontWeight = FontWeight.Bold)
                        Text(
                            text = "Indica cómo viaja tu clave: Bearer (OpenAI/Groq), Cabecera personalizada (x-api-key), Parámetro (?key=) o Sin clave (servidores locales).",
                            style = MaterialTheme.typography.labelSmall,
                            color = kuro.textSecondary
                        )
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        TranslationAuthMode.entries.forEach { mode ->
                            val sel = authMode == mode
                            val short = when (mode) {
                                TranslationAuthMode.NONE -> "Sin clave"
                                TranslationAuthMode.BEARER -> "Bearer"
                                TranslationAuthMode.HEADER_KEY -> "Cabecera"
                                TranslationAuthMode.QUERY_PARAM -> "Query ?key"
                            }
                            Surface(
                                color = if (sel) kuro.accentSubtle else kuro.bgCard,
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier
                                    .border(1.dp, if (sel) kuro.accent else kuro.border, RoundedCornerShape(8.dp))
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { authMode = mode }
                            ) {
                                Text(
                                    text = short,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (sel) kuro.accentSecondary else kuro.textSecondary,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                }

                if (authMode != TranslationAuthMode.NONE) {
                    OutlinedTextField(
                        value = authHeaderName,
                        onValueChange = { authHeaderName = it.take(80) },
                        label = {
                            Text(if (authMode == TranslationAuthMode.QUERY_PARAM) "Nombre del parámetro" else "Nombre de la cabecera")
                        },
                        singleLine = true,
                        colors = kuroTextFieldColors(kuro),
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = newApiKey,
                        onValueChange = { newApiKey = it; clearApiKey = false },
                        label = {
                            Text(
                                if (!existingHint.isNullOrBlank() && !clearApiKey) "Clave API ($existingHint)" else "Clave API"
                            )
                        },
                        placeholder = {
                            Text(if (!existingHint.isNullOrBlank()) "Deja vacío para conservar" else "Pega tu clave API")
                        },
                        leadingIcon = { Icon(Icons.Default.Key, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        trailingIcon = {
                            IconButton(onClick = { showKey = !showKey }) {
                                Icon(
                                    imageVector = if (showKey) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                    contentDescription = if (showKey) "Ocultar" else "Mostrar",
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        },
                        visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                        singleLine = true,
                        colors = kuroTextFieldColors(kuro),
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (!existingHint.isNullOrBlank() && !clearApiKey) {
                        TextButton(onClick = { clearApiKey = true; newApiKey = "" }) {
                            Text("Eliminar clave guardada", color = kuro.danger)
                        }
                    }
                }

                OutlinedTextField(
                    value = extraHeadersJson,
                    onValueChange = { extraHeadersJson = it.take(1500) },
                    label = { Text("Cabeceras extra JSON (opcional)") },
                    placeholder = { Text("{\"HTTP-Referer\": \"https://ejemplo.com\"}") },
                    isError = headerError != null,
                    supportingText = headerError?.let { { Text(it) } },
                    minLines = 2,
                    maxLines = 4,
                    colors = kuroTextFieldColors(kuro),
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = timeoutText,
                    onValueChange = { timeoutText = it.filter { ch -> ch.isDigit() }.take(3) },
                    label = { Text("Tiempo de espera en segundos (15–300)") },
                    singleLine = true,
                    colors = kuroTextFieldColors(kuro),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val base = initial ?: AiChatProviderProfile(id = "", name = name, format = format)
                    onSave(
                        base.copy(
                            name = name,
                            format = format,
                            baseUrl = baseUrl,
                            endpointPath = endpointPath,
                            modelId = modelId,
                            authMode = authMode,
                            authHeaderName = authHeaderName,
                            extraHeadersJson = extraHeadersJson,
                            timeoutSeconds = timeoutText.toIntOrNull() ?: 60
                        ),
                        newApiKey.takeIf { it.isNotBlank() },
                        clearApiKey
                    )
                },
                enabled = name.isNotBlank() && !urlInvalid && headerError == null,
                colors = ButtonDefaults.buttonColors(containerColor = kuro.accent)
            ) { Text("Guardar") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar", color = kuro.textSecondary) }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AiChatLocalModelEditorDialog(
    model: AiChatLocalModel,
    onDismiss: () -> Unit,
    onSave: (displayName: String, contextTokens: Int, preferGpu: Boolean, notes: String) -> Unit
) {
    val kuro = LocalKuroColors.current
    var displayName by remember(model.id) { mutableStateOf(model.displayName) }
    var contextText by remember(model.id) { mutableStateOf(model.contextTokens.toString()) }
    var preferGpu by remember(model.id) { mutableStateOf(model.preferGpu) }
    var notes by remember(model.id) { mutableStateOf(model.notes) }

    val parsedContext = contextText.toIntOrNull()
    val contextOutOfRange = parsedContext != null &&
        (parsedContext < AiChatLocalModelValidator.MIN_CONTEXT_TOKENS ||
            parsedContext > AiChatLocalModelValidator.MAX_CONTEXT_TOKENS)
    val contextValid = parsedContext != null && !contextOutOfRange

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = kuro.bgElevated,
        title = { Text("Editar modelo privado", color = kuro.textPrimary) },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Text(
                    text = "${model.fileName} · ${formatByteSize(model.fileSizeBytes)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = kuro.textSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                OutlinedTextField(
                    value = displayName,
                    onValueChange = { displayName = it.take(60) },
                    label = { Text("Nombre visible *") },
                    singleLine = true,
                    colors = kuroTextFieldColors(kuro),
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = contextText,
                    onValueChange = { contextText = it.filter { ch -> ch.isDigit() }.take(5) },
                    label = { Text("Ventana de contexto (tokens)") },
                    isError = contextOutOfRange || contextText.isBlank(),
                    supportingText = {
                        Text(
                            if (contextOutOfRange || contextText.isBlank()) {
                                "Se ajustará entre ${AiChatLocalModelValidator.MIN_CONTEXT_TOKENS} y ${AiChatLocalModelValidator.MAX_CONTEXT_TOKENS} tokens."
                            } else {
                                "Rango: ${AiChatLocalModelValidator.MIN_CONTEXT_TOKENS}–${AiChatLocalModelValidator.MAX_CONTEXT_TOKENS}. Más contexto consume más RAM."
                            }
                        )
                    },
                    singleLine = true,
                    colors = kuroTextFieldColors(kuro),
                    modifier = Modifier.fillMaxWidth()
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(2048, 4096, 8192).forEach { preset ->
                        val sel = parsedContext == preset
                        Surface(
                            color = if (sel) kuro.accentSubtle else kuro.bgCard,
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier
                                .border(
                                    1.dp,
                                    if (sel) kuro.accent else kuro.border,
                                    RoundedCornerShape(8.dp)
                                )
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { contextText = preset.toString() }
                        ) {
                            Text(
                                text = "$preset tokens",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (sel) kuro.accentSecondary else kuro.textSecondary,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }
                }

                AiChatToggleRow(
                    title = "Usar GPU (OpenCL) si es compatible",
                    subtitle = "Si falla o el dispositivo no lo soporta, cambia automáticamente a CPU.",
                    checked = preferGpu,
                    onCheckedChange = { preferGpu = it }
                )

                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it.take(300) },
                    label = { Text("Notas personales (opcional)") },
                    placeholder = { Text("Ej. cuantización Q4, ideal para roleplay largo") },
                    minLines = 2,
                    maxLines = 4,
                    colors = kuroTextFieldColors(kuro),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val safeCtx = AiChatLocalModelValidator.clampContextTokens(
                        parsedContext ?: model.contextTokens
                    )
                    onSave(displayName.trim(), safeCtx, preferGpu, notes.trim())
                },
                enabled = displayName.isNotBlank() && (contextValid || contextOutOfRange),
                colors = ButtonDefaults.buttonColors(containerColor = kuro.accent)
            ) { Text("Guardar") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar", color = kuro.textSecondary) }
        }
    )
}
