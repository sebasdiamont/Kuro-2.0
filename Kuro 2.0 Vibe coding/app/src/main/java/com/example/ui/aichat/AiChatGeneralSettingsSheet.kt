package com.example.ui.aichat

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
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
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import com.example.data.aichat.AI_CHAT_MAX_PERSONAS
import com.example.data.aichat.AI_CHAT_PROVIDER_ON_DEVICE_ID
import com.example.data.aichat.AiChatLocalModel
import com.example.data.aichat.AiChatLocalModelValidator
import com.example.data.aichat.AiChatProviderFormat
import com.example.data.aichat.AiChatProviderProfile
import com.example.data.aichat.AiChatProxyConfig
import com.example.data.aichat.AiChatRepoDownloadStatus
import com.example.data.aichat.AiChatUncensoredCatalog
import com.example.data.aichat.AiChatUrlValidator
import com.example.data.aichat.AiChatUserPersona
import com.example.data.model.TranslationApiFormat
import com.example.data.model.TranslationAuthMode
import com.example.data.model.TranslationProviderProfile
import com.example.ui.theme.KuroMonoFont
import com.example.ui.theme.LocalKuroColors
import java.util.Locale

// Sub-page IDs (0, 1, 2 preserved for direct call-site routing):
// 0 = Hub principal
// 1 = Modelos locales y mini repositorio sin censura
// 2 = Proveedores, claves API y modelo para traducir
// 3 = Tu perfil, estilo y respuestas
// 4 = Memoria predeterminada
// 5 = Apariencia predeterminada
// 6 = Proxy de red
// 7 = Almacenamiento y datos

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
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

    var section by remember(initialTab) { mutableIntStateOf(initialTab.coerceIn(0, 7)) }
    var localModelTab by remember { mutableIntStateOf(0) } // 0 = Instalados, 1 = Catálogo, 2 = Avanzado
    var catalogSearch by remember { mutableStateOf("") }
    var catalogFilter by remember { mutableStateOf("Todos") }
    var catalogSort by remember { mutableStateOf("Recomendados") }
    var catalogSortMenuExpanded by remember { mutableStateOf(false) }
    var providerSlot by remember { mutableIntStateOf(0) } // 0 = Mensajes, 1 = Traducir
    var profileTab by remember { mutableIntStateOf(0) } // 0 = Identidad, 1 = Parámetros, 2 = Reglas

    var editingProvider by remember { mutableStateOf<AiChatProviderProfile?>(null) }
    var creatingProvider by remember { mutableStateOf(false) }
    var editingLocalModel by remember { mutableStateOf<AiChatLocalModel?>(null) }
    var deletingLocalModel by remember { mutableStateOf<AiChatLocalModel?>(null) }
    var creatingPersona by remember { mutableStateOf(false) }
    var editingPersona by remember { mutableStateOf<AiChatUserPersona?>(null) }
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

    BackHandler(enabled = section != 0) {
        section = 0
    }

    val defaultChatLabel = remember(defaultProvider, global.defaultModelId, global.localModels) {
        if (defaultProvider.format == AiChatProviderFormat.LOCAL_PRIVATE_MODEL) {
            global.localModels.firstOrNull { it.id == global.defaultModelId }?.displayName
                ?: "Sin modelo local"
        } else {
            global.defaultModelId.ifBlank { defaultProvider.modelId.ifBlank { defaultProvider.name } }
        }
    }

    val hasGlobalTxModel = global.translationProviderId != null || !global.translationModelId.isNullOrBlank()
    val globalTxProvider = global.translationProviderId?.let { id -> providers.firstOrNull { it.id == id } } ?: defaultProvider
    val globalTxLabel = remember(hasGlobalTxModel, globalTxProvider, global.translationModelId, global.localModels) {
        if (!hasGlobalTxModel) {
            "Igual que mensajes"
        } else if (globalTxProvider.format == AiChatProviderFormat.LOCAL_PRIVATE_MODEL) {
            val id = global.translationModelId.orEmpty()
            global.localModels.firstOrNull { it.id == id }?.displayName ?: "Modelo local"
        } else {
            global.translationModelId?.takeIf { it.isNotBlank() }
                ?: globalTxProvider.modelId.ifBlank { globalTxProvider.name }
        }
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
            if (section == 0) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp)
                ) {
                    Icon(Icons.Default.Settings, contentDescription = null, tint = kuro.accentSecondary, modifier = Modifier.size(22.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Ajustes de Conversación IA",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = kuro.textPrimary
                        )
                        Text(
                            text = "Configuración independiente de Imágenes y Traductor",
                            style = MaterialTheme.typography.labelSmall,
                            color = kuro.textSecondary
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Cerrar", tint = kuro.textSecondary)
                    }
                }
            } else {
                val sectionTitle = when (section) {
                    1 -> "Modelos locales y catálogo"
                    2 -> "Proveedores y claves API"
                    3 -> "Perfil, estilo y respuestas"
                    4 -> "Memoria predeterminada"
                    5 -> "Apariencia predeterminada"
                    6 -> "Proxy de red"
                    7 -> "Almacenamiento y datos"
                    else -> "Ajustes"
                }
                AiChatSubPageHeader(
                    title = sectionTitle,
                    subtitle = "Conversación IA",
                    onBack = { section = 0 },
                    onClose = onDismiss
                )
            }
            HorizontalDivider(thickness = 0.75.dp, color = kuro.borderSubtle)

            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 14.dp)
            ) {
                when (section) {
                    0 -> {
                        AiChatSectionEyebrow("Modelos activos")
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            AiChatQuickStatusCard(
                                icon = Icons.Default.Memory,
                                label = "Para mensajes",
                                value = defaultChatLabel,
                                hint = defaultProvider.name,
                                accentHighlight = true,
                                onClick = {
                                    providerSlot = 0
                                    section = if (defaultProvider.format == AiChatProviderFormat.LOCAL_PRIVATE_MODEL) 1 else 2
                                },
                                modifier = Modifier.weight(1f)
                            )
                            AiChatQuickStatusCard(
                                icon = Icons.Default.Translate,
                                label = "Para traducir",
                                value = globalTxLabel,
                                hint = if (hasGlobalTxModel) globalTxProvider.name else "Tocar para elegir",
                                accentHighlight = hasGlobalTxModel,
                                onClick = {
                                    providerSlot = 1
                                    section = 2
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }

                        AiChatSectionEyebrow("Inteligencia Artificial")
                        val defaultKeyHint = state.keyHintsByProviderId[defaultProvider.id]
                        val providerKeySummary = when {
                            defaultProvider.format == AiChatProviderFormat.LOCAL_PRIVATE_MODEL -> "Modo local offline"
                            !defaultProvider.requiresApiKey -> "Sin clave requerida"
                            !defaultKeyHint.isNullOrBlank() -> "Clave $defaultKeyHint"
                            else -> "Sin clave guardada"
                        }
                        AiChatGroupedCard {
                            AiChatGroupedMenuRow(
                                icon = Icons.Default.Memory,
                                title = "Modelos locales (sin internet)",
                                subtitle = "Offline · Mini repositorio privado sin censura",
                                badge = "${global.localModels.size}",
                                onClick = { section = 1 }
                            )
                            HorizontalDivider(thickness = 0.75.dp, color = kuro.borderSubtle, modifier = Modifier.padding(start = 46.dp))
                            AiChatGroupedMenuRow(
                                icon = Icons.Default.Key,
                                title = "Proveedores y claves API",
                                subtitle = "${defaultProvider.name} ($providerKeySummary)",
                                badge = "${providers.size}",
                                onClick = {
                                    providerSlot = 0
                                    section = 2
                                }
                            )
                        }

                        AiChatSectionEyebrow("Identidad y estilo")
                        AiChatGroupedCard {
                            AiChatGroupedMenuRow(
                                icon = Icons.Default.Person,
                                title = "Tu nombre, Personas y estilo",
                                subtitle = "${global.userDisplayName} · ${global.personas.size}/$AI_CHAT_MAX_PERSONAS personas · Temp ${global.defaultGenerationParams.temperature}",
                                onClick = { section = 3 }
                            )
                            HorizontalDivider(thickness = 0.75.dp, color = kuro.borderSubtle, modifier = Modifier.padding(start = 46.dp))
                            AiChatGroupedMenuRow(
                                icon = Icons.Default.AutoAwesome,
                                title = "Memoria predeterminada",
                                subtitle = "Ventana ${global.defaultMemoryConfig.contextWindowMessages} msgs · Resumen ${if (global.defaultMemoryConfig.autoSummarizeEnabled) "automático" else "manual"}",
                                onClick = { section = 4 }
                            )
                            HorizontalDivider(thickness = 0.75.dp, color = kuro.borderSubtle, modifier = Modifier.padding(start = 46.dp))
                            AiChatGroupedMenuRow(
                                icon = Icons.Default.Palette,
                                title = "Apariencia predeterminada",
                                subtitle = "Texto ${global.defaultAppearance.fontSizeSp.toInt()}sp · Colores, burbujas y fondo",
                                onClick = { section = 5 }
                            )
                        }

                        AiChatSectionEyebrow("Red y datos")
                        AiChatGroupedCard {
                            AiChatGroupedMenuRow(
                                icon = Icons.Default.Public,
                                title = "Proxy de red",
                                subtitle = if (global.proxy.enabled) {
                                    "${global.proxy.type} ${global.proxy.host}:${global.proxy.port}"
                                } else {
                                    "Conexión directa (desactivado)"
                                },
                                onClick = { section = 6 }
                            )
                            HorizontalDivider(thickness = 0.75.dp, color = kuro.borderSubtle, modifier = Modifier.padding(start = 46.dp))
                            AiChatGroupedMenuRow(
                                icon = Icons.Default.Storage,
                                title = "Almacenamiento y datos",
                                subtitle = "${formatByteSize(state.storageBytes)} · ${state.characters.size} personaje(s) · ${state.conversationSummaries.size} charla(s)",
                                onClick = { section = 7 }
                            )
                        }

                        Text(
                            text = "Nota: El servicio gratuito de Kuro es solo para traducir. Para conversar usa modelos locales offline o tu propia API (Gemini, OpenAI, Ollama, etc.).",
                            style = MaterialTheme.typography.labelSmall,
                            color = kuro.textMuted,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                        )
                    }

                    1 -> {
                        // Active import or loaded-in-RAM banners stay pinned above focused sub-tabs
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
                                        trackColor = kuro.bgInput,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(4.dp)
                                            .clip(RoundedCornerShape(4.dp))
                                    )
                                    Text(
                                        text = "${formatByteSize(imp.copiedBytes)} / ${formatByteSize(imp.totalBytes)} (${(frac * 100).toInt()}%)",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = kuro.textSecondary
                                    )
                                } else {
                                    LinearProgressIndicator(
                                        color = kuro.accent,
                                        trackColor = kuro.bgInput,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(4.dp)
                                            .clip(RoundedCornerShape(4.dp))
                                    )
                                    Text(
                                        text = "Copiados ${formatByteSize(imp.copiedBytes)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = kuro.textSecondary
                                    )
                                }
                                OutlinedButton(
                                    onClick = aiChatViewModel::cancelLocalModelImport,
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = kuro.danger),
                                    modifier = Modifier.fillMaxWidth()
                                ) { Text("Cancelar importación", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) }
                            }
                        }

                        val loadedId = state.loadedLocalModelId
                        if (loadedId != null) {
                            val loadedModel = global.localModels.firstOrNull { it.id == loadedId }
                            val metrics = state.localMetrics
                            val metricsLine = if (metrics.tokensPerSecond > 0.0) {
                                String.format(
                                    Locale.US,
                                    " · %.1f tok/s (%.1fs)",
                                    metrics.tokensPerSecond,
                                    metrics.elapsedMs / 1000.0
                                )
                            } else ""
                            Surface(
                                color = kuro.accentSubtle.copy(alpha = 0.72f),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(1.25.dp, kuro.accent, RoundedCornerShape(14.dp))
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                                ) {
                                    Icon(Icons.Default.Memory, contentDescription = null, tint = kuro.accentSecondary, modifier = Modifier.size(18.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "En memoria RAM",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = kuro.accentSecondary
                                        )
                                        Text(
                                            text = "${loadedModel?.displayName ?: loadedId} · ${state.loadedLocalBackendLabel.ifBlank { "Local" }}$metricsLine",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = kuro.textPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    TextButton(onClick = aiChatViewModel::unloadActiveLocalModel) {
                                        Text("Liberar", color = kuro.accentSecondary, fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }
                        }

                        AiChatSegmentedTabs(
                            options = listOf(
                                "Instalados (${global.localModels.size})",
                                "Catálogo (${AiChatUncensoredCatalog.models.size})",
                                "Avanzado"
                            ),
                            selectedIndex = localModelTab,
                            onSelect = { localModelTab = it }
                        )

                        when (localModelTab) {
                            0 -> {
                                Button(
                                    onClick = { localModelPicker.launch(arrayOf("*/*")) },
                                    enabled = state.modelImportState == null,
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(Icons.Default.FileUpload, contentDescription = null, modifier = Modifier.size(17.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text("Importar archivo (.gguf, .litertlm, etc.)", fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                                }

                                AiChatSectionCard(
                                    title = "Tus modelos privados",
                                    subtitle = "100% sin conexión · Toca uno para activarlo en toda la app."
                                ) {
                                    if (global.localModels.isEmpty()) {
                                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Text(
                                                text = "Todavía no tienes ningún modelo privado instalado.",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = kuro.textSecondary
                                            )
                                            OutlinedButton(
                                                onClick = { localModelTab = 1 },
                                                shape = RoundedCornerShape(10.dp),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Icon(Icons.Default.FileDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                                                Spacer(Modifier.width(6.dp))
                                                Text("Explorar catálogo privado sin censura", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                                            }
                                        }
                                    } else {
                                        val onDeviceProvider = providers.firstOrNull { it.id == AI_CHAT_PROVIDER_ON_DEVICE_ID }
                                        AiChatGroupedListContainer {
                                            global.localModels.forEachIndexed { idx, model ->
                                                val isDefault = global.defaultProviderId == AI_CHAT_PROVIDER_ON_DEVICE_ID &&
                                                    global.defaultModelId == model.id
                                                val present = remember(model.id, model.filePath, model.fileSizeBytes) {
                                                    aiChatViewModel.isLocalModelFilePresent(model)
                                                }
                                                Column(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .background(if (isDefault) kuro.accentSubtle.copy(alpha = 0.65f) else Color.Transparent)
                                                        .clickable(enabled = present) {
                                                            aiChatViewModel.selectDefaultLocalModel(model.id)
                                                        }
                                                        .padding(horizontal = 12.dp, vertical = 10.dp)
                                                ) {
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                                    ) {
                                                        Box(
                                                            contentAlignment = Alignment.Center,
                                                            modifier = Modifier
                                                                .size(20.dp)
                                                                .clip(CircleShape)
                                                                .background(if (isDefault) kuro.accent else kuro.bgInput)
                                                                .border(if (isDefault) 1.25.dp else 0.75.dp, if (isDefault) kuro.accent else kuro.borderSubtle, CircleShape)
                                                        ) {
                                                            if (isDefault) {
                                                                Icon(Icons.Default.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(13.dp))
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
                                                        IconButton(onClick = { editingLocalModel = model }, modifier = Modifier.size(30.dp)) {
                                                            Icon(Icons.Default.Edit, contentDescription = "Editar modelo", tint = kuro.textSecondary, modifier = Modifier.size(16.dp))
                                                        }
                                                        IconButton(onClick = { deletingLocalModel = model }, modifier = Modifier.size(30.dp)) {
                                                            Icon(Icons.Default.Delete, contentDescription = "Eliminar modelo", tint = kuro.danger.copy(alpha = 0.85f), modifier = Modifier.size(16.dp))
                                                        }
                                                    }
                                                    if (model.notes.isNotBlank()) {
                                                        Text(
                                                            text = model.notes,
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = kuro.textSecondary,
                                                            modifier = Modifier.padding(start = 30.dp, top = 4.dp)
                                                        )
                                                    }
                                                    if (present && onDeviceProvider != null) {
                                                        Row(
                                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                            modifier = Modifier.padding(start = 24.dp, top = 2.dp)
                                                        ) {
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
                                                if (idx < global.localModels.lastIndex) {
                                                    HorizontalDivider(thickness = 0.75.dp, color = kuro.borderSubtle)
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            1 -> {
                                val filterOptions = listOf(
                                    "Todos",
                                    "Abliterated",
                                    "Sin censura",
                                    "< 1 GB",
                                    "1–3 GB",
                                    "4–6 GB",
                                    "7+ GB",
                                    "Razonamiento",
                                    "Código",
                                    "Roleplay",
                                    "GGUF",
                                    "LiteRT"
                                )
                                val sortOptions = listOf(
                                    "Recomendados",
                                    "Menor peso",
                                    "Mayor peso",
                                    "Menor RAM",
                                    "Nombre A–Z"
                                )
                                val filteredCatalog = remember(catalogSearch, catalogFilter, catalogSort) {
                                    val query = catalogSearch.trim().lowercase(Locale.ROOT)
                                    val mb = 1024L * 1024L
                                    val base = AiChatUncensoredCatalog.models.filter { spec ->
                                        val hay = "${spec.displayName} ${spec.author} ${spec.badgeLabel} ${spec.summaryEs} ${spec.quantizationLabel}".lowercase(Locale.ROOT)
                                        val matchesSearch = query.isEmpty() || hay.contains(query)
                                        val sizeMb = spec.sizeBytes / mb
                                        val matchesFilter = when (catalogFilter) {
                                            "Abliterated" -> spec.displayName.contains("abliterat", ignoreCase = true) ||
                                                spec.badgeLabel.contains("abliterat", ignoreCase = true) ||
                                                spec.summaryEs.contains("abliterad", ignoreCase = true)
                                            "Sin censura" -> spec.badgeLabel.contains("sin censura", ignoreCase = true) ||
                                                spec.displayName.contains("uncensored", ignoreCase = true) ||
                                                spec.displayName.contains("dolphin", ignoreCase = true) ||
                                                spec.displayName.contains("heretic", ignoreCase = true)
                                            "< 1 GB" -> sizeMb < 1024L
                                            "1–3 GB" -> sizeMb in 1024L..3584L
                                            "4–6 GB" -> sizeMb in 3585L..6656L
                                            "7+ GB" -> sizeMb > 6656L
                                            "Razonamiento" -> spec.badgeLabel.contains("razonamiento", ignoreCase = true) ||
                                                spec.displayName.contains("deepseek", ignoreCase = true) ||
                                                spec.badgeLabel.contains("lógica", ignoreCase = true)
                                            "Código" -> spec.badgeLabel.contains("código", ignoreCase = true) ||
                                                spec.displayName.contains("coder", ignoreCase = true)
                                            "Roleplay" -> spec.badgeLabel.contains("roleplay", ignoreCase = true) ||
                                                spec.summaryEs.contains("roleplay", ignoreCase = true) ||
                                                spec.displayName.contains("hermes", ignoreCase = true) ||
                                                spec.displayName.contains("gemmasutra", ignoreCase = true)
                                            "GGUF" -> spec.isGguf
                                            "LiteRT" -> !spec.isGguf
                                            else -> true
                                        }
                                        matchesSearch && matchesFilter
                                    }
                                    when (catalogSort) {
                                        "Menor peso" -> base.sortedBy { it.sizeBytes }
                                        "Mayor peso" -> base.sortedByDescending { it.sizeBytes }
                                        "Menor RAM" -> base.sortedWith(compareBy({ it.minRamMb }, { it.sizeBytes }))
                                        "Nombre A–Z" -> base.sortedBy { it.displayName.lowercase(Locale.ROOT) }
                                        else -> base
                                    }
                                }

                                Text(
                                    text = "Mini repositorio privado y sin censura · Modelos ligeros offline verificados (GGUF llama.cpp y LiteRT-LM).",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = kuro.textSecondary,
                                    modifier = Modifier.padding(horizontal = 4.dp)
                                )

                                OutlinedTextField(
                                    value = catalogSearch,
                                    onValueChange = { catalogSearch = it },
                                    placeholder = { Text("Buscar modelo, familia o tamaño…", style = MaterialTheme.typography.bodySmall) },
                                    leadingIcon = {
                                        Icon(Icons.Default.Search, contentDescription = null, tint = kuro.textMuted, modifier = Modifier.size(18.dp))
                                    },
                                    trailingIcon = {
                                        if (catalogSearch.isNotEmpty()) {
                                            IconButton(onClick = { catalogSearch = "" }, modifier = Modifier.size(28.dp)) {
                                                Icon(Icons.Default.Close, contentDescription = "Limpiar búsqueda", tint = kuro.textMuted, modifier = Modifier.size(16.dp))
                                            }
                                        }
                                    },
                                    singleLine = true,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.fillMaxWidth()
                                )

                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState())
                                ) {
                                    filterOptions.forEach { option ->
                                        val selected = catalogFilter == option
                                        Surface(
                                            color = if (selected) kuro.accentSubtle else kuro.bgCard.copy(alpha = 0.85f),
                                            shape = RoundedCornerShape(8.dp),
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(8.dp))
                                                .border(
                                                    width = if (selected) 1.25.dp else 0.75.dp,
                                                    color = if (selected) kuro.accent else kuro.borderSubtle,
                                                    shape = RoundedCornerShape(8.dp)
                                                )
                                                .clickable { catalogFilter = option }
                                        ) {
                                            Text(
                                                text = option,
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                                color = if (selected) kuro.accentSecondary else kuro.textSecondary,
                                                maxLines = 1,
                                                softWrap = false,
                                                modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp)
                                            )
                                        }
                                    }
                                }

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 4.dp)
                                ) {
                                    Text(
                                        text = "${filteredCatalog.size} de ${AiChatUncensoredCatalog.models.size} modelos",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = kuro.textMuted
                                    )
                                    Box {
                                        Surface(
                                            color = kuro.bgCard.copy(alpha = 0.9f),
                                            shape = RoundedCornerShape(8.dp),
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(8.dp))
                                                .border(0.75.dp, kuro.borderSubtle, RoundedCornerShape(8.dp))
                                                .clickable { catalogSortMenuExpanded = true }
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                                                modifier = Modifier.padding(start = 10.dp, end = 6.dp, top = 5.dp, bottom = 5.dp)
                                            ) {
                                                Text(
                                                    text = "Orden: $catalogSort",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = kuro.textPrimary
                                                )
                                                Icon(
                                                    imageVector = Icons.Default.ArrowDropDown,
                                                    contentDescription = "Cambiar orden",
                                                    tint = kuro.textSecondary,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        }
                                        DropdownMenu(
                                            expanded = catalogSortMenuExpanded,
                                            onDismissRequest = { catalogSortMenuExpanded = false }
                                        ) {
                                            sortOptions.forEach { sortOpt ->
                                                DropdownMenuItem(
                                                    text = {
                                                        Text(
                                                            text = sortOpt,
                                                            fontWeight = if (catalogSort == sortOpt) FontWeight.Bold else FontWeight.Normal,
                                                            color = if (catalogSort == sortOpt) kuro.accentSecondary else kuro.textPrimary
                                                        )
                                                    },
                                                    onClick = {
                                                        catalogSort = sortOpt
                                                        catalogSortMenuExpanded = false
                                                    }
                                                )
                                            }
                                        }
                                    }
                                }

                                if (filteredCatalog.isEmpty()) {
                                    Surface(
                                        color = kuro.bgCard.copy(alpha = 0.85f),
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .border(0.75.dp, kuro.borderSubtle, RoundedCornerShape(14.dp))
                                    ) {
                                        Column(
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(8.dp),
                                            modifier = Modifier.padding(20.dp)
                                        ) {
                                            Text(
                                                text = "No hay modelos que coincidan con los filtros.",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = kuro.textSecondary
                                            )
                                            TextButton(
                                                onClick = {
                                                    catalogSearch = ""
                                                    catalogFilter = "Todos"
                                                    catalogSort = "Recomendados"
                                                }
                                            ) {
                                                Text("Limpiar filtros", color = kuro.accentSecondary, fontWeight = FontWeight.SemiBold)
                                            }
                                        }
                                    }
                                }

                                filteredCatalog.forEach { spec ->
                                    val installedModel = global.localModels.firstOrNull {
                                        it.repoCatalogId == spec.id || it.id == spec.localModelId
                                    }
                                    val isPresent = remember(
                                        installedModel?.id,
                                        installedModel?.filePath,
                                        installedModel?.fileSizeBytes
                                    ) {
                                        installedModel != null && aiChatViewModel.isLocalModelFilePresent(installedModel)
                                    }
                                    val isDefault = isPresent &&
                                        global.defaultProviderId == AI_CHAT_PROVIDER_ON_DEVICE_ID &&
                                        global.defaultModelId == installedModel?.id
                                    val dlState = state.repoDownloads[spec.id]
                                    val isActiveDl = dlState?.status == AiChatRepoDownloadStatus.DOWNLOADING ||
                                        dlState?.status == AiChatRepoDownloadStatus.VERIFYING

                                    Surface(
                                        color = if (isDefault) kuro.accentSubtle.copy(alpha = 0.72f) else kuro.bgCard.copy(alpha = 0.88f),
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .border(
                                                width = if (isDefault) 1.25.dp else 0.75.dp,
                                                color = if (isDefault) kuro.accent else kuro.borderSubtle,
                                                shape = RoundedCornerShape(14.dp)
                                            )
                                    ) {
                                        Column(
                                            verticalArrangement = Arrangement.spacedBy(8.dp),
                                            modifier = Modifier.padding(14.dp)
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = spec.displayName,
                                                        style = MaterialTheme.typography.bodyMedium,
                                                        fontWeight = FontWeight.Bold,
                                                        color = kuro.textPrimary
                                                    )
                                                    Text(
                                                        text = "${spec.quantizationLabel} · RAM ${(spec.minRamMb / 1000L)} GB+ · ${spec.contextTokens} ctx",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = kuro.textSecondary
                                                    )
                                                }
                                                Text(
                                                    text = spec.badgeLabel,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontFamily = KuroMonoFont,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = kuro.accentSecondary,
                                                    maxLines = 1,
                                                    softWrap = false
                                                )
                                            }

                                            Text(
                                                text = spec.summaryEs,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = kuro.textSecondary
                                            )
                                            Text(
                                                text = "${spec.languagesLabel} · ${spec.author} (${spec.license})",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = kuro.textMuted
                                            )

                                            if (isActiveDl && dlState != null) {
                                                if (dlState.status == AiChatRepoDownloadStatus.VERIFYING) {
                                                    LinearProgressIndicator(
                                                        color = kuro.accent,
                                                        trackColor = kuro.bgInput,
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .height(4.dp)
                                                            .clip(RoundedCornerShape(4.dp))
                                                    )
                                                    Text(
                                                        text = if (spec.sha256.isNotBlank()) "Verificando integridad SHA-256…" else "Verificando cabecera GGUF…",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = kuro.accentSecondary
                                                    )
                                                } else {
                                                    LinearProgressIndicator(
                                                        progress = { dlState.progressFraction },
                                                        color = kuro.accent,
                                                        trackColor = kuro.bgInput,
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .height(4.dp)
                                                            .clip(RoundedCornerShape(4.dp))
                                                    )
                                                    val speedText = if (dlState.bytesPerSecond > 0L) {
                                                        if (dlState.bytesPerSecond >= 1024L * 1024L) {
                                                            String.format(
                                                                Locale.US,
                                                                " · %.1f MB/s",
                                                                dlState.bytesPerSecond / (1024.0 * 1024.0)
                                                            )
                                                        } else {
                                                            " · ${(dlState.bytesPerSecond / 1024L).coerceAtLeast(1L)} KB/s"
                                                        }
                                                    } else ""
                                                    Text(
                                                        text = "${formatByteSize(dlState.downloadedBytes)} / ${formatByteSize(dlState.totalBytes)} (${(dlState.progressFraction * 100).toInt()}%)$speedText",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = kuro.textSecondary
                                                    )
                                                }
                                                OutlinedButton(
                                                    onClick = { aiChatViewModel.cancelUncensoredRepoDownload(spec.id) },
                                                    shape = RoundedCornerShape(10.dp),
                                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = kuro.danger),
                                                    modifier = Modifier.fillMaxWidth()
                                                ) {
                                                    Text("Cancelar descarga", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                                                }
                                            } else if (isPresent && installedModel != null) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                    modifier = Modifier.fillMaxWidth()
                                                ) {
                                                    if (isDefault) {
                                                        Text(
                                                            text = "Activo por defecto (100% offline)",
                                                            style = MaterialTheme.typography.labelSmall,
                                                            fontWeight = FontWeight.SemiBold,
                                                            color = kuro.accentSecondary,
                                                            modifier = Modifier.weight(1f)
                                                        )
                                                    } else {
                                                        Button(
                                                            onClick = { aiChatViewModel.selectDefaultLocalModel(installedModel.id) },
                                                            shape = RoundedCornerShape(10.dp),
                                                            colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                                                            modifier = Modifier.weight(1f)
                                                        ) {
                                                            Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                                                            Spacer(Modifier.width(6.dp))
                                                            Text("Usar en Conversación IA", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                                                        }
                                                    }
                                                    IconButton(
                                                        onClick = { deletingLocalModel = installedModel },
                                                        modifier = Modifier.size(34.dp)
                                                    ) {
                                                        Icon(
                                                            Icons.Default.Delete,
                                                            contentDescription = "Eliminar modelo",
                                                            tint = kuro.danger.copy(alpha = 0.85f),
                                                            modifier = Modifier.size(18.dp)
                                                        )
                                                    }
                                                }
                                            } else {
                                                if (dlState?.status == AiChatRepoDownloadStatus.ERROR && !dlState.errorMessage.isNullOrBlank()) {
                                                    Text(
                                                        text = dlState.errorMessage,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = kuro.danger
                                                    )
                                                }
                                                OutlinedButton(
                                                    onClick = { aiChatViewModel.downloadUncensoredRepoModel(spec) },
                                                    shape = RoundedCornerShape(10.dp),
                                                    modifier = Modifier.fillMaxWidth()
                                                ) {
                                                    Icon(Icons.Default.FileDownload, contentDescription = null, modifier = Modifier.size(17.dp))
                                                    Spacer(Modifier.width(6.dp))
                                                    Text(
                                                        text = if (dlState?.status == AiChatRepoDownloadStatus.ERROR) {
                                                            "Reintentar descarga (${formatByteSize(spec.sizeBytes)})"
                                                        } else {
                                                            "Descargar (${formatByteSize(spec.sizeBytes)})"
                                                        },
                                                        fontWeight = FontWeight.SemiBold,
                                                        maxLines = 1,
                                                        softWrap = false,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            else -> {
                                var customGgufUrl by remember { mutableStateOf("") }
                                AiChatSectionCard(
                                    title = "Descargar modelo GGUF por enlace directo",
                                    subtitle = "Pega un enlace directo /resolve/main/ de Hugging Face u otro servidor HTTP/HTTPS."
                                ) {
                                    OutlinedTextField(
                                        value = customGgufUrl,
                                        onValueChange = { customGgufUrl = it.take(512) },
                                        label = { Text("URL directa del archivo .gguf") },
                                        placeholder = { Text("https://huggingface.co/.../modelo.Q4_K_M.gguf") },
                                        singleLine = true,
                                        colors = kuroTextFieldColors(kuro),
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    Button(
                                        onClick = {
                                            aiChatViewModel.downloadCustomGgufUrl(customGgufUrl)
                                            customGgufUrl = ""
                                        },
                                        enabled = customGgufUrl.isNotBlank(),
                                        shape = RoundedCornerShape(10.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Icon(Icons.Default.FileDownload, contentDescription = null, modifier = Modifier.size(17.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Descargar GGUF (llama.cpp)", fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                                    }
                                }

                                val apiStatus = state.localApiServerStatus
                                var portDraft by remember(global.localApiServerPort) {
                                    mutableStateOf(global.localApiServerPort.toString())
                                }
                                var tokenDraft by remember(global.localApiServerToken) {
                                    mutableStateOf(global.localApiServerToken)
                                }
                                AiChatSectionCard(
                                    title = "Servidor API local OpenAI (127.0.0.1)",
                                    subtitle = if (apiStatus.isRunning) {
                                        "Activo en ${apiStatus.baseUrl} · ${apiStatus.requestsServed} peticiones"
                                    } else {
                                        "Expone /v1/models y /v1/chat/completions (streaming SSE) solo en este dispositivo."
                                    }
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = if (apiStatus.isRunning) "Servidor local encendido" else "Servidor local apagado",
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                color = if (apiStatus.isRunning) kuro.accentSecondary else kuro.textPrimary
                                            )
                                            if (!apiStatus.lastError.isNullOrBlank()) {
                                                Text(
                                                    text = apiStatus.lastError,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = kuro.danger
                                                )
                                            }
                                        }
                                        Switch(
                                            checked = apiStatus.isRunning,
                                            onCheckedChange = { enable ->
                                                val parsedPort = portDraft.toIntOrNull() ?: global.localApiServerPort
                                                aiChatViewModel.toggleLocalApiServer(enable, parsedPort, tokenDraft)
                                            },
                                            colors = SwitchDefaults.colors(checkedTrackColor = kuro.accent)
                                        )
                                    }
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        OutlinedTextField(
                                            value = portDraft,
                                            onValueChange = { raw -> portDraft = raw.filter(Char::isDigit).take(5) },
                                            label = { Text("Puerto") },
                                            singleLine = true,
                                            colors = kuroTextFieldColors(kuro),
                                            modifier = Modifier.width(104.dp)
                                        )
                                        OutlinedTextField(
                                            value = tokenDraft,
                                            onValueChange = { tokenDraft = it.take(128) },
                                            label = { Text("Token Bearer (opcional)") },
                                            singleLine = true,
                                            visualTransformation = PasswordVisualTransformation(),
                                            colors = kuroTextFieldColors(kuro),
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }

                                Text(
                                    text = "Privacidad: Los archivos locales (.gguf, .litertlm, .task, .safetensors, .bin) se guardan en una carpeta privada exclusiva de Conversación IA, separada del traductor.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = kuro.textMuted,
                                    modifier = Modifier.padding(horizontal = 4.dp)
                                )
                            }
                        }
                    }

                    2 -> {
                        AiChatSegmentedTabs(
                            options = listOf("Para mensajes", "Para traducir"),
                            selectedIndex = providerSlot,
                            onSelect = { providerSlot = it }
                        )

                        if (providerSlot == 0) {
                            if (defaultProvider.format == AiChatProviderFormat.LOCAL_PRIVATE_MODEL) {
                                val selectedLocal = global.localModels.firstOrNull { it.id == global.defaultModelId }
                                AiChatSectionCard(
                                    title = "Modelo privado activo",
                                    subtitle = selectedLocal?.displayName ?: "Ningún modelo privado seleccionado"
                                ) {
                                    Text(
                                        text = if (selectedLocal != null) {
                                            "${formatByteSize(selectedLocal.fileSizeBytes)} · contexto ${selectedLocal.contextTokens} tokens · 100% offline"
                                        } else {
                                            "Importa o descarga un modelo en «Modelos locales»."
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = kuro.textSecondary
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                        OutlinedButton(
                                            onClick = { section = 1 },
                                            shape = RoundedCornerShape(10.dp),
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Icon(Icons.Default.Memory, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("Modelos locales", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                                        }
                                        if (selectedLocal != null) {
                                            Button(
                                                onClick = { aiChatViewModel.testProviderConnection(defaultProvider, selectedLocal.id) },
                                                enabled = !state.isTestingConnection,
                                                shape = RoundedCornerShape(10.dp),
                                                colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                                                modifier = Modifier.weight(1f)
                                            ) {
                                                Text(if (state.isTestingConnection) "Probando…" else "Probar", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                                            }
                                        }
                                    }
                                }
                            } else {
                                var defaultModelDraft by remember(global.defaultModelId, global.defaultProviderId) {
                                    mutableStateOf(global.defaultModelId)
                                }
                                AiChatSectionCard(
                                    title = "Modelo de «${defaultProvider.name}»",
                                    subtitle = "Proveedor predeterminado para mensajes"
                                ) {
                                    OutlinedTextField(
                                        value = defaultModelDraft,
                                        onValueChange = { raw ->
                                            defaultModelDraft = raw.take(120)
                                            aiChatViewModel.updateGlobalModelId(raw)
                                        },
                                        label = { Text("ID de modelo predeterminado") },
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
                                        shape = RoundedCornerShape(10.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        if (state.isTestingConnection) {
                                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = Color.White)
                                            Spacer(Modifier.width(8.dp))
                                            Text("Probando…", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                                        } else {
                                            Text("Probar proveedor predeterminado", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                                        }
                                    }
                                }
                            }
                        } else {
                            AiChatSectionCard(
                                title = "Modelo global para traducir",
                                subtitle = "Elige una IA específica para traducir mensajes o usa la misma que mensajes."
                            ) {
                                AiChatToggleRow(
                                    title = "Usar modelo separado para traducir",
                                    subtitle = if (hasGlobalTxModel) "Activo: $globalTxLabel (${globalTxProvider.name})" else "Igual que el modelo de mensajes",
                                    checked = hasGlobalTxModel,
                                    onCheckedChange = { enabled ->
                                        if (enabled) {
                                            val fallbackModel = if (globalTxProvider.format == AiChatProviderFormat.LOCAL_PRIVATE_MODEL) {
                                                global.localModels.firstOrNull()?.id.orEmpty()
                                            } else {
                                                global.defaultModelId.ifBlank { globalTxProvider.modelId }
                                            }
                                            aiChatViewModel.setGlobalTranslationModel(globalTxProvider.id, fallbackModel)
                                        } else {
                                            aiChatViewModel.setGlobalTranslationModel(null, null)
                                        }
                                    }
                                )

                                if (hasGlobalTxModel) {
                                    if (globalTxProvider.format == AiChatProviderFormat.LOCAL_PRIVATE_MODEL) {
                                        if (global.localModels.isEmpty()) {
                                            OutlinedButton(onClick = { section = 1 }, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                                                Icon(Icons.Default.Memory, contentDescription = null, modifier = Modifier.size(16.dp))
                                                Spacer(Modifier.width(6.dp))
                                                Text("Importar o descargar modelo local", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                                            }
                                        } else {
                                            AiChatGroupedListContainer {
                                                global.localModels.forEachIndexed { idx, m ->
                                                    val isSel = global.translationModelId == m.id
                                                    AiChatProviderChoiceRow(
                                                        title = m.displayName,
                                                        subtitle = "${formatByteSize(m.fileSizeBytes)} · ${m.contextTokens} ctx",
                                                        selected = isSel,
                                                        onClick = {
                                                            aiChatViewModel.setGlobalTranslationModel(AI_CHAT_PROVIDER_ON_DEVICE_ID, m.id)
                                                        }
                                                    )
                                                    if (idx < global.localModels.lastIndex) {
                                                        HorizontalDivider(thickness = 0.75.dp, color = kuro.borderSubtle)
                                                    }
                                                }
                                            }
                                        }
                                    } else {
                                        var txDraft by remember(global.translationProviderId, global.translationModelId) {
                                            mutableStateOf(global.translationModelId ?: globalTxProvider.modelId)
                                        }
                                        OutlinedTextField(
                                            value = txDraft,
                                            onValueChange = { raw ->
                                                txDraft = raw.take(120)
                                                aiChatViewModel.setGlobalTranslationModel(globalTxProvider.id, raw.trim())
                                            },
                                            label = { Text("Modelo de traducción (${globalTxProvider.name})") },
                                            placeholder = { Text(globalTxProvider.modelExamples.firstOrNull() ?: "gemini-2.5-flash-lite") },
                                            singleLine = true,
                                            colors = kuroTextFieldColors(kuro),
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                        if (globalTxProvider.modelExamples.isNotEmpty()) {
                                            FlowRow(
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                verticalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                globalTxProvider.modelExamples.forEach { ex ->
                                                    Surface(
                                                        color = kuro.bgElevated,
                                                        shape = RoundedCornerShape(8.dp),
                                                        modifier = Modifier
                                                            .border(0.75.dp, kuro.borderSubtle, RoundedCornerShape(8.dp))
                                                            .clip(RoundedCornerShape(8.dp))
                                                            .clickable {
                                                                txDraft = ex
                                                                aiChatViewModel.setGlobalTranslationModel(globalTxProvider.id, ex)
                                                            }
                                                    ) {
                                                        Text(
                                                            text = ex,
                                                            style = MaterialTheme.typography.labelSmall,
                                                            fontFamily = KuroMonoFont,
                                                            color = kuro.textSecondary,
                                                            maxLines = 1,
                                                            softWrap = false,
                                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        AiChatSectionCard(
                            title = if (providerSlot == 0) {
                                "Proveedores guardados (mensajes)"
                            } else {
                                "Proveedores guardados (para traducir)"
                            },
                            subtitle = "Claves cifradas localmente en Android Keystore."
                        ) {
                            AiChatGroupedListContainer {
                                providers.forEachIndexed { idx, p ->
                                    val isSelected = if (providerSlot == 0) {
                                        p.id == global.defaultProviderId
                                    } else {
                                        hasGlobalTxModel && p.id == globalTxProvider.id
                                    }
                                    val hint = state.keyHintsByProviderId[p.id]
                                    val subtitleText = if (p.format == AiChatProviderFormat.LOCAL_PRIVATE_MODEL) {
                                        "${global.localModels.size} archivo(s) · Sin conexión"
                                    } else {
                                        val keyInfo = when {
                                            !p.requiresApiKey -> "Sin clave"
                                            !hint.isNullOrBlank() -> "Clave $hint"
                                            else -> "Sin clave guardada"
                                        }
                                        "${p.format.shortLabelEs} · ${p.modelId.ifBlank { "manual" }} · $keyInfo"
                                    }
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(if (isSelected) kuro.accentSubtle.copy(alpha = 0.65f) else Color.Transparent)
                                            .clickable {
                                                if (providerSlot == 0) {
                                                    aiChatViewModel.selectGlobalProvider(p.id)
                                                } else {
                                                    val fallbackModel = if (p.format == AiChatProviderFormat.LOCAL_PRIVATE_MODEL) {
                                                        p.modelId.ifBlank { global.localModels.firstOrNull()?.id.orEmpty() }
                                                    } else {
                                                        p.modelId.ifBlank { p.modelExamples.firstOrNull().orEmpty() }
                                                    }
                                                    aiChatViewModel.setGlobalTranslationModel(p.id, fallbackModel)
                                                }
                                            }
                                            .padding(horizontal = 12.dp, vertical = 10.dp)
                                    ) {
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier
                                                .size(20.dp)
                                                .clip(CircleShape)
                                                .background(if (isSelected) kuro.accent else kuro.bgInput)
                                                .border(if (isSelected) 1.25.dp else 0.75.dp, if (isSelected) kuro.accent else kuro.borderSubtle, CircleShape)
                                        ) {
                                            if (isSelected) {
                                                Icon(Icons.Default.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(13.dp))
                                            }
                                        }
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = p.name,
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                                color = kuro.textPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = subtitleText,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = if (p.requiresApiKey && hint.isNullOrBlank()) kuro.warning else kuro.textSecondary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        if (p.format == AiChatProviderFormat.LOCAL_PRIVATE_MODEL) {
                                            IconButton(onClick = { section = 1 }, modifier = Modifier.size(30.dp)) {
                                                Icon(Icons.Default.Memory, contentDescription = "Gestionar modelos locales", tint = kuro.accentSecondary, modifier = Modifier.size(17.dp))
                                            }
                                        } else {
                                            IconButton(onClick = { editingProvider = p }, modifier = Modifier.size(30.dp)) {
                                                Icon(Icons.Default.Edit, contentDescription = "Editar proveedor", tint = kuro.textSecondary, modifier = Modifier.size(16.dp))
                                            }
                                            if (providers.size > 1) {
                                                IconButton(
                                                    onClick = { aiChatViewModel.deleteProviderProfile(p.id) },
                                                    modifier = Modifier.size(30.dp)
                                                ) {
                                                    Icon(Icons.Default.Delete, contentDescription = "Eliminar proveedor", tint = kuro.danger.copy(alpha = 0.85f), modifier = Modifier.size(16.dp))
                                                }
                                            }
                                        }
                                    }
                                    if (idx < providers.lastIndex) {
                                        HorizontalDivider(thickness = 0.75.dp, color = kuro.borderSubtle)
                                    }
                                }
                            }
                            OutlinedButton(
                                onClick = { creatingProvider = true },
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Añadir proveedor o endpoint personalizado", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                            }
                        }

                        val compatibleTrans = remember(translationProviders) {
                            translationProviders.filter {
                                it.format != TranslationApiFormat.FREE_BUILTIN &&
                                    it.format != TranslationApiFormat.MLKIT_OFFLINE &&
                                    it.baseUrl.isNotBlank()
                            }
                        }
                        if (compatibleTrans.isNotEmpty()) {
                            AiChatExpandableCard(
                                title = "Importar desde el traductor",
                                subtitle = "Copia configuración y clave API sin modificar el traductor",
                                badge = "${compatibleTrans.size}",
                                initiallyExpanded = false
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

                    3 -> {
                        var userNameDraft by remember(global.userDisplayName) { mutableStateOf(global.userDisplayName) }
                        var sysDraft by remember(global.defaultExtraInstructions.systemInstructions) {
                            mutableStateOf(global.defaultExtraInstructions.systemInstructions)
                        }
                        var styleDraft by remember(global.defaultExtraInstructions.personalityAndStyle) {
                            mutableStateOf(global.defaultExtraInstructions.personalityAndStyle)
                        }

                        AiChatSegmentedTabs(
                            options = listOf("Identidad", "Parámetros", "Reglas"),
                            selectedIndex = profileTab,
                            onSelect = { profileTab = it }
                        )

                        when (profileTab) {
                            0 -> {
                                AiChatSectionCard(
                                    title = "Tu identidad",
                                    subtitle = "Se sustituye en {{user}} cuando no hay una persona activa."
                                ) {
                                    OutlinedTextField(
                                        value = userNameDraft,
                                        onValueChange = { raw ->
                                            userNameDraft = raw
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

                                val defaultPersonaObj = global.defaultPersonaId?.let { defId ->
                                    global.personas.firstOrNull { it.id == defId }
                                }
                                AiChatSectionCard(
                                    title = "Personas (${global.personas.size} / $AI_CHAT_MAX_PERSONAS)",
                                    subtitle = if (defaultPersonaObj != null) {
                                        "Por defecto: «${defaultPersonaObj.name}». Cambiable desde el compositor del chat."
                                    } else {
                                        "Perfiles reutilizables con tu apariencia, rol o trasfondo."
                                    }
                                ) {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Button(
                                            onClick = { creatingPersona = true },
                                            enabled = global.personas.size < AI_CHAT_MAX_PERSONAS,
                                            shape = RoundedCornerShape(10.dp),
                                            colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text(
                                                if (global.personas.size >= AI_CHAT_MAX_PERSONAS) {
                                                    "Límite de $AI_CHAT_MAX_PERSONAS"
                                                } else {
                                                    "Nueva persona"
                                                },
                                                maxLines = 1,
                                                softWrap = false,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        if (defaultPersonaObj != null) {
                                            OutlinedButton(
                                                onClick = { aiChatViewModel.setDefaultPersona(null) },
                                                shape = RoundedCornerShape(10.dp)
                                            ) {
                                                Text("Quitar fija", maxLines = 1, softWrap = false)
                                            }
                                        }
                                    }

                                    if (global.personas.isEmpty()) {
                                        Text(
                                            text = "Aún no has creado ninguna persona.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = kuro.textMuted
                                        )
                                    } else {
                                        AiChatGroupedListContainer {
                                            global.personas.forEachIndexed { idx, persona ->
                                                val isDefault = global.defaultPersonaId == persona.id
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .background(if (isDefault) kuro.accentSubtle.copy(alpha = 0.65f) else Color.Transparent)
                                                        .padding(horizontal = 10.dp, vertical = 9.dp)
                                                ) {
                                                    IconButton(
                                                        onClick = {
                                                            aiChatViewModel.setDefaultPersona(if (isDefault) null else persona.id)
                                                        },
                                                        modifier = Modifier.size(30.dp)
                                                    ) {
                                                        Icon(
                                                            imageVector = if (isDefault) Icons.Default.Star else Icons.Default.StarBorder,
                                                            contentDescription = if (isDefault) "Quitar persona por defecto" else "Usar por defecto",
                                                            tint = if (isDefault) kuro.accentSecondary else kuro.textMuted,
                                                            modifier = Modifier.size(18.dp)
                                                        )
                                                    }
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Row(
                                                            verticalAlignment = Alignment.CenterVertically,
                                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                        ) {
                                                            Text(
                                                                text = persona.name,
                                                                style = MaterialTheme.typography.bodyMedium,
                                                                fontWeight = FontWeight.SemiBold,
                                                                color = kuro.textPrimary,
                                                                maxLines = 1,
                                                                overflow = TextOverflow.Ellipsis,
                                                                modifier = Modifier.weight(1f, fill = false)
                                                            )
                                                            if (isDefault) {
                                                                Text(
                                                                    text = "Por defecto",
                                                                    style = MaterialTheme.typography.labelSmall,
                                                                    color = kuro.accentSecondary,
                                                                    fontWeight = FontWeight.SemiBold
                                                                )
                                                            }
                                                        }
                                                        if (persona.description.isNotBlank()) {
                                                            Text(
                                                                text = persona.description,
                                                                style = MaterialTheme.typography.labelSmall,
                                                                color = kuro.textSecondary,
                                                                maxLines = 2,
                                                                overflow = TextOverflow.Ellipsis
                                                            )
                                                        }
                                                    }
                                                    IconButton(
                                                        onClick = { editingPersona = persona },
                                                        modifier = Modifier.size(30.dp)
                                                    ) {
                                                        Icon(Icons.Default.Edit, contentDescription = "Editar persona", tint = kuro.textSecondary, modifier = Modifier.size(16.dp))
                                                    }
                                                    IconButton(
                                                        onClick = { aiChatViewModel.deleteUserPersona(persona.id) },
                                                        modifier = Modifier.size(30.dp)
                                                    ) {
                                                        Icon(Icons.Default.Delete, contentDescription = "Eliminar persona", tint = kuro.danger.copy(alpha = 0.85f), modifier = Modifier.size(16.dp))
                                                    }
                                                }
                                                if (idx < global.personas.lastIndex) {
                                                    HorizontalDivider(thickness = 0.75.dp, color = kuro.borderSubtle)
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            1 -> {
                                AiChatGenerationParamsEditorContent(
                                    format = defaultProvider.format,
                                    params = global.defaultGenerationParams,
                                    onChange = { next -> aiChatViewModel.updateGlobalConfig { it.copy(defaultGenerationParams = next) } },
                                    onReset = aiChatViewModel::resetGlobalGenerationParams
                                )
                            }

                            else -> {
                                AiChatSectionCard(
                                    title = "Instrucciones generales del sistema",
                                    subtitle = "Reglas aplicadas a todas las conversaciones nuevas o sin anulación."
                                ) {
                                    OutlinedTextField(
                                        value = sysDraft,
                                        onValueChange = { raw ->
                                            sysDraft = raw
                                            aiChatViewModel.updateGlobalConfig {
                                                it.copy(defaultExtraInstructions = it.defaultExtraInstructions.copy(systemInstructions = raw))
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
                                                it.copy(defaultExtraInstructions = it.defaultExtraInstructions.copy(personalityAndStyle = raw))
                                            }
                                        },
                                        label = { Text("Estilo general de respuesta") },
                                        minLines = 2,
                                        maxLines = 5,
                                        colors = kuroTextFieldColors(kuro),
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    TextButton(
                                        onClick = {
                                            sysDraft = ""
                                            styleDraft = ""
                                            aiChatViewModel.resetGlobalInstructions()
                                        },
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text("Limpiar instrucciones generales", color = kuro.textSecondary)
                                    }
                                }
                            }
                        }
                    }

                    4 -> {
                        AiChatSectionCard(
                            title = "Memoria predeterminada",
                            subtitle = "Controla cuántos mensajes recuerda la IA y cuándo genera resúmenes automáticos."
                        ) {
                            AiChatMemoryConfigFields(
                                config = global.defaultMemoryConfig,
                                onChange = { next -> aiChatViewModel.updateGlobalConfig { it.copy(defaultMemoryConfig = next) } }
                            )
                        }
                        TextButton(onClick = aiChatViewModel::resetGlobalMemoryConfig, modifier = Modifier.fillMaxWidth()) {
                            Icon(Icons.Default.Restore, contentDescription = null, tint = kuro.textSecondary, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Restaurar memoria predeterminada", color = kuro.textSecondary)
                        }
                    }

                    5 -> {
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

                    6 -> {
                        var enabled by remember(global.proxy) { mutableStateOf(global.proxy.enabled) }
                        var proxyType by remember(global.proxy) { mutableStateOf(global.proxy.type.uppercase().ifBlank { "HTTP" }) }
                        var host by remember(global.proxy) { mutableStateOf(global.proxy.host) }
                        var portText by remember(global.proxy) { mutableStateOf(global.proxy.port.toString()) }
                        var username by remember(global.proxy) { mutableStateOf(global.proxy.username) }
                        var newPassword by remember { mutableStateOf("") }
                        var clearPassword by remember { mutableStateOf(false) }

                        AiChatSectionCard(
                            title = "Proxy de red (opcional)",
                            subtitle = "Enruta Conversación IA por HTTP o SOCKS. Para proxy inverso, usa directamente la URL base del proveedor."
                        ) {
                            AiChatToggleRow(
                                title = "Activar proxy para Conversación IA",
                                checked = enabled,
                                onCheckedChange = { enabled = it }
                            )
                            AiChatSegmentedTabs(
                                options = listOf("HTTP", "SOCKS"),
                                selectedIndex = if (proxyType == "SOCKS") 1 else 0,
                                onSelect = { idx ->
                                    if (enabled) proxyType = if (idx == 1) "SOCKS" else "HTTP"
                                }
                            )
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
                        }

                        if (proxyType == "HTTP") {
                            AiChatExpandableCard(
                                title = "Autenticación HTTP (opcional)",
                                subtitle = if (state.hasProxyPassword && !clearPassword) "Contraseña cifrada guardada" else "Usuario y contraseña del proxy",
                                badge = if (username.isNotBlank() || (state.hasProxyPassword && !clearPassword)) "Configurado" else null,
                                initiallyExpanded = username.isNotBlank() || state.hasProxyPassword
                            ) {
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
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Guardar proxy", maxLines = 1, softWrap = false) }
                    }

                    7 -> {
                        AiChatSectionCard(
                            title = "Resumen de almacenamiento",
                            subtitle = "Espacio usado por personajes, charlas, fondos y modelos locales: ${formatByteSize(state.storageBytes)}"
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                AiChatStorageStatChip("Personajes", "${state.characters.size}", Modifier.weight(1f))
                                AiChatStorageStatChip("Charlas", "${state.conversationSummaries.size}", Modifier.weight(1f))
                                AiChatStorageStatChip("Modelos", "${global.localModels.size}", Modifier.weight(1f))
                            }
                            OutlinedButton(onClick = onImportCharacter, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                                Icon(Icons.Default.FileUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Importar personaje (Enlace / JSON / PNG)", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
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
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = kuro.danger),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Borrar todas las conversaciones", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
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
            containerColor = kuro.bgCard,
            shape = RoundedCornerShape(16.dp),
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
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.danger)
                ) { Text("Eliminar", maxLines = 1, softWrap = false) }
            },
            dismissButton = {
                TextButton(onClick = { deletingLocalModel = null }) {
                    Text("Cancelar", color = kuro.textSecondary, maxLines = 1, softWrap = false)
                }
            }
        )
    }

    if (confirmClearAllChats) {
        AlertDialog(
            onDismissRequest = { confirmClearAllChats = false },
            containerColor = kuro.bgCard,
            shape = RoundedCornerShape(16.dp),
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
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.danger)
                ) { Text("Borrar todo", maxLines = 1, softWrap = false) }
            },
            dismissButton = {
                TextButton(onClick = { confirmClearAllChats = false }) {
                    Text("Cancelar", color = kuro.textSecondary, maxLines = 1, softWrap = false)
                }
            }
        )
    }

    if (creatingPersona || editingPersona != null) {
        AiChatPersonaEditorDialog(
            initial = editingPersona,
            isCurrentlyDefault = editingPersona != null && global.defaultPersonaId == editingPersona?.id,
            onDismiss = {
                creatingPersona = false
                editingPersona = null
            },
            onSave = { pName, pDesc, setAsDefault ->
                aiChatViewModel.saveUserPersona(
                    personaId = editingPersona?.id,
                    name = pName,
                    description = pDesc,
                    setAsDefault = setAsDefault
                )
                creatingPersona = false
                editingPersona = null
            }
        )
    }
}

@Composable
private fun AiChatStorageStatChip(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    val kuro = LocalKuroColors.current
    Surface(
        color = kuro.bgElevated.copy(alpha = 0.78f),
        shape = RoundedCornerShape(12.dp),
        modifier = modifier.border(0.75.dp, kuro.borderSubtle, RoundedCornerShape(12.dp))
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(vertical = 10.dp, horizontal = 6.dp)
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                fontFamily = KuroMonoFont,
                fontWeight = FontWeight.Bold,
                color = kuro.accentSecondary
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = kuro.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun AiChatPersonaEditorDialog(
    initial: AiChatUserPersona?,
    isCurrentlyDefault: Boolean,
    onDismiss: () -> Unit,
    onSave: (name: String, description: String, setAsDefault: Boolean) -> Unit
) {
    val kuro = LocalKuroColors.current
    var pName by remember(initial?.id) { mutableStateOf(initial?.name.orEmpty()) }
    var pDesc by remember(initial?.id) { mutableStateOf(initial?.description.orEmpty()) }
    var makeDefault by remember(initial?.id) { mutableStateOf(isCurrentlyDefault) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = kuro.bgCard,
        shape = RoundedCornerShape(16.dp),
        title = {
            Text(
                text = if (initial == null) "Nueva persona" else "Editar persona",
                color = kuro.textPrimary,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
            ) {
                OutlinedTextField(
                    value = pName,
                    onValueChange = { pName = it },
                    label = { Text("Nombre de la persona *") },
                    placeholder = { Text("Ej.: Alex, Viajero, Detective…") },
                    singleLine = true,
                    colors = kuroTextFieldColors(kuro),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = pDesc,
                    onValueChange = { pDesc = it },
                    label = { Text("Descripción del usuario") },
                    placeholder = { Text("Apariencia, personalidad, rol, relación con el personaje…") },
                    minLines = 3,
                    maxLines = 10,
                    colors = kuroTextFieldColors(kuro),
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { makeDefault = !makeDefault }
                ) {
                    Checkbox(
                        checked = makeDefault,
                        onCheckedChange = { makeDefault = it },
                        colors = CheckboxDefaults.colors(checkedColor = kuro.accent, uncheckedColor = kuro.textMuted)
                    )
                    Text(
                        text = "Establecer como persona por defecto",
                        style = MaterialTheme.typography.bodySmall,
                        color = kuro.textPrimary
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(pName, pDesc, makeDefault) },
                enabled = pName.isNotBlank(),
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(containerColor = kuro.accent)
            ) {
                Text(if (initial == null) "Crear" else "Guardar", maxLines = 1, softWrap = false)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancelar", color = kuro.textSecondary, maxLines = 1, softWrap = false)
            }
        }
    )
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
    val hasAdvancedSettings = endpointPath.isNotBlank() ||
        extraHeadersJson.isNotBlank() ||
        (timeoutText.toIntOrNull() ?: 60) != 60

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = kuro.bgCard,
        shape = RoundedCornerShape(16.dp),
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
                                color = if (sel) kuro.accentSubtle else kuro.bgElevated,
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier
                                    .border(if (sel) 1.25.dp else 0.75.dp, if (sel) kuro.accent else kuro.borderSubtle, RoundedCornerShape(8.dp))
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
                                    maxLines = 1,
                                    softWrap = false,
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
                        color = kuro.success.copy(alpha = 0.12f),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(0.75.dp, kuro.success.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                            .padding(10.dp)
                    ) {
                        Text(
                            text = "Autenticación automática: Google Gemini usa tu clave con «x-goog-api-key» y «?key=».",
                            style = MaterialTheme.typography.bodySmall,
                            color = kuro.textPrimary
                        )
                    }
                } else {
                    Text("Método de autenticación", style = MaterialTheme.typography.labelMedium, color = kuro.textSecondary)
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
                                color = if (sel) kuro.accentSubtle else kuro.bgElevated,
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier
                                    .border(if (sel) 1.25.dp else 0.75.dp, if (sel) kuro.accent else kuro.borderSubtle, RoundedCornerShape(8.dp))
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { authMode = mode }
                            ) {
                                Text(
                                    text = short,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (sel) kuro.accentSecondary else kuro.textSecondary,
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                }

                if (authMode != TranslationAuthMode.NONE) {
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

                AiChatExpandableCard(
                    title = "Opciones avanzadas de endpoint",
                    subtitle = "Ruta personalizada, cabeceras JSON, cabecera de auth y timeout",
                    badge = if (hasAdvancedSettings) "Personalizado" else null,
                    initiallyExpanded = headerError != null
                ) {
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
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(containerColor = kuro.accent)
            ) { Text("Guardar", maxLines = 1, softWrap = false) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar", color = kuro.textSecondary, maxLines = 1, softWrap = false) }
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
        containerColor = kuro.bgCard,
        shape = RoundedCornerShape(16.dp),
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
                    listOf(1024, 1280, 2048, 4096, 8192).forEach { preset ->
                        val sel = parsedContext == preset
                        Surface(
                            color = if (sel) kuro.accentSubtle else kuro.bgElevated,
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier
                                .border(
                                    if (sel) 1.25.dp else 0.75.dp,
                                    if (sel) kuro.accent else kuro.borderSubtle,
                                    RoundedCornerShape(8.dp)
                                )
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { contextText = preset.toString() }
                        ) {
                            Text(
                                text = "$preset tokens",
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = KuroMonoFont,
                                color = if (sel) kuro.accentSecondary else kuro.textSecondary,
                                maxLines = 1,
                                softWrap = false,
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
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(containerColor = kuro.accent)
            ) { Text("Guardar", maxLines = 1, softWrap = false) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar", color = kuro.textSecondary, maxLines = 1, softWrap = false) }
        }
    )
}
