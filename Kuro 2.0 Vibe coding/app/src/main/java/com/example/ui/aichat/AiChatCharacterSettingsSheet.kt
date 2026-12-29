package com.example.ui.aichat

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.aichat.AI_CHAT_PROVIDER_ON_DEVICE_ID
import com.example.data.aichat.AiChatAppearance
import com.example.data.aichat.AiChatExtraInstructions
import com.example.data.aichat.AiChatGenerationParams
import com.example.data.aichat.AiChatMemoryConfig
import com.example.data.aichat.AiChatProviderFormat
import com.example.ui.theme.KuroMonoFont
import com.example.ui.theme.LocalKuroColors
import kotlin.math.roundToInt

// Sub-page IDs:
// 0 = Hub principal de Conversación IA
// 1 = Modelos (mensajes y traducción)
// 2 = Memoria de la conversación y reglas globales
// 3 = Reglas e instrucciones extra
// 4 = Estilo de respuesta (parámetros)
// 5 = Fondo y colores del chat

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AiChatCharacterSettingsSheet(
    state: AiChatUiState,
    aiChatViewModel: AiChatViewModel,
    onDismiss: () -> Unit,
    onOpenGeneralProviders: () -> Unit,
    onOpenLocalModels: () -> Unit,
    onOpenPromptInspector: () -> Unit = {}
) {
    val kuro = LocalKuroColors.current
    val character = state.activeCharacter ?: return
    val conversation = state.activeConversation
    val global = state.globalConfig
    val effective = state.effectiveConfig
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var section by remember { mutableIntStateOf(0) }
    var modelSlot by remember { mutableIntStateOf(0) } // 0 = mensajes, 1 = traducir
    var memoryTab by remember { mutableIntStateOf(0) } // 0 = este chat, 1 = reglas globales
    var confirmClearMemory by remember { mutableStateOf(false) }

    val bgPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) aiChatViewModel.pickGlobalBackgroundImage(uri)
    }

    BackHandler(enabled = section != 0) {
        section = 0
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
                .fillMaxHeight(0.88f)
        ) {
            if (section == 0) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp)
                ) {
                    CharacterAvatarBadge(
                        name = character.name,
                        avatarPath = character.avatarPath,
                        size = 38.dp,
                        highlightBorder = true
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Ajustes de Conversación IA",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = kuro.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Se aplican a toda la app (todos los personajes)",
                            style = MaterialTheme.typography.labelSmall,
                            color = kuro.textSecondary
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Cerrar ajustes", tint = kuro.textSecondary)
                    }
                }
            } else {
                val sectionTitle = when (section) {
                    1 -> "Modelos e IAs (toda la app)"
                    2 -> "Memoria del chat y reglas"
                    3 -> "Reglas e instrucciones extra"
                    4 -> "Parámetros de respuesta"
                    5 -> "Fondo y colores del chat"
                    else -> "Ajustes"
                }
                AiChatSubPageHeader(
                    title = sectionTitle,
                    subtitle = if (section == 2) "Resumen de ${character.name} · reglas globales" else "Aplicado a toda Conversación IA",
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
                                value = state.activeChatModelDisplayLabel,
                                hint = effective.provider.name,
                                accentHighlight = true,
                                onClick = {
                                    modelSlot = 0
                                    section = 1
                                },
                                modifier = Modifier.weight(1f)
                            )
                            AiChatQuickStatusCard(
                                icon = Icons.Default.Translate,
                                label = "Para traducir",
                                value = if (effective.usesSeparateTranslationModel) {
                                    state.activeTranslationModelDisplayLabel
                                } else {
                                    "Igual que mensajes"
                                },
                                hint = if (effective.usesSeparateTranslationModel) effective.translationProvider.name else "Tocar para elegir",
                                accentHighlight = effective.usesSeparateTranslationModel,
                                onClick = {
                                    modelSlot = 1
                                    section = 1
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }

                        AiChatSectionEyebrow("Contexto y memoria")
                        val convMemory = conversation?.memory
                        val memSummaryInfo = buildString {
                            append(if (convMemory?.summary.isNullOrBlank()) "Sin resumen aún" else "Resumen guardado")
                            append(" · Ventana ${effective.memoryConfig.contextWindowMessages} msgs")
                        }
                        AiChatGroupedCard {
                            AiChatGroupedMenuRow(
                                icon = Icons.Default.Visibility,
                                title = "Qué se envía al bot y límite",
                                subtitle = if (global.promptControl.autoTrimToModelContext) {
                                    "Ajuste automático al contexto y secciones"
                                } else {
                                    "Control manual de secciones y tokens"
                                },
                                onClick = onOpenPromptInspector
                            )
                            HorizontalDivider(thickness = 0.75.dp, color = kuro.borderSubtle, modifier = Modifier.padding(start = 46.dp))
                            AiChatGroupedMenuRow(
                                icon = Icons.Default.AutoAwesome,
                                title = "Memoria del chat y reglas",
                                subtitle = memSummaryInfo,
                                onClick = { section = 2 }
                            )
                        }

                        AiChatSectionEyebrow("Comportamiento y apariencia")
                        val activeExtraCount = global.defaultExtraInstructions.let { ex ->
                            listOf(
                                ex.characterInstructions,
                                ex.systemInstructions,
                                ex.personalityAndStyle,
                                ex.messageFormat,
                                ex.additionalContext
                            ).count { it.isNotBlank() }
                        }
                        AiChatGroupedCard {
                            AiChatGroupedMenuRow(
                                icon = Icons.Default.EditNote,
                                title = "Reglas e instrucciones extra",
                                subtitle = if (activeExtraCount > 0) {
                                    "$activeExtraCount regla(s) activa(s) en toda la app"
                                } else {
                                    "Opcionales · aplicadas a todos los chats"
                                },
                                badge = if (activeExtraCount > 0) "$activeExtraCount" else null,
                                onClick = { section = 3 }
                            )
                            HorizontalDivider(thickness = 0.75.dp, color = kuro.borderSubtle, modifier = Modifier.padding(start = 46.dp))
                            AiChatGroupedMenuRow(
                                icon = Icons.Default.Tune,
                                title = "Estilo de respuesta (Parámetros)",
                                subtitle = "Creatividad ${effective.generationParams.temperature} · ${effective.generationParams.maxOutputTokens} tok",
                                onClick = { section = 4 }
                            )
                            HorizontalDivider(thickness = 0.75.dp, color = kuro.borderSubtle, modifier = Modifier.padding(start = 46.dp))
                            AiChatGroupedMenuRow(
                                icon = Icons.Default.Palette,
                                title = "Fondo y colores del chat",
                                subtitle = "Apariencia global · Texto ${effective.appearance.fontSizeSp.toInt()}sp",
                                onClick = { section = 5 }
                            )
                        }
                    }

                    1 -> {
                        AiChatSegmentedTabs(
                            options = listOf("Para mensajes", "Para traducir"),
                            selectedIndex = modelSlot,
                            onSelect = { modelSlot = it }
                        )

                        if (modelSlot == 0) {
                            val providers = global.normalizedProviders()
                            val activeProvider = effective.provider
                            val activeHint = state.keyHintsByProviderId[activeProvider.id]
                            val missingKey = activeProvider.requiresApiKey && activeHint.isNullOrBlank()
                            val missingUrl = activeProvider.requiresBaseUrl && activeProvider.baseUrl.isBlank()

                            if (missingKey || missingUrl) {
                                Surface(
                                    color = kuro.warning.copy(alpha = 0.14f),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .border(0.75.dp, kuro.warning.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
                                ) {
                                    Column(
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.padding(13.dp)
                                    ) {
                                        Text(
                                            text = if (missingUrl) {
                                                "Falta configurar la URL base de «${activeProvider.name}»."
                                            } else {
                                                "Falta la clave API de «${activeProvider.name}»."
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = kuro.textPrimary
                                        )
                                        OutlinedButton(
                                            onClick = onOpenGeneralProviders,
                                            shape = RoundedCornerShape(10.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Icon(Icons.Default.Key, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("Configurar clave API / URL ahora", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                                        }
                                    }
                                }
                            }

                            AiChatSectionCard(
                                title = "Proveedor activo (toda la app)",
                                subtitle = "Se aplica a todos los personajes y conversaciones."
                            ) {
                                AiChatGroupedListContainer {
                                    providers.forEachIndexed { idx, p ->
                                        val selected = activeProvider.id == p.id
                                        val hint = state.keyHintsByProviderId[p.id]
                                        val keyStatus = when {
                                            p.format == AiChatProviderFormat.LOCAL_PRIVATE_MODEL ->
                                                "${global.localModels.size} importado(s) · sin conexión"
                                            !p.requiresApiKey -> "Sin clave API requerida"
                                            !hint.isNullOrBlank() -> "Clave $hint"
                                            else -> "Falta clave API"
                                        }
                                        AiChatProviderChoiceRow(
                                            title = p.name,
                                            subtitle = "${p.format.shortLabelEs} · $keyStatus",
                                            selected = selected,
                                            warning = p.requiresApiKey && hint.isNullOrBlank(),
                                            hasKeyBadge = p.requiresApiKey && !hint.isNullOrBlank(),
                                            onClick = { aiChatViewModel.selectGlobalProvider(p.id) }
                                        )
                                        if (idx < providers.lastIndex) {
                                            HorizontalDivider(thickness = 0.75.dp, color = kuro.borderSubtle)
                                        }
                                    }
                                }
                                TextButton(
                                    onClick = onOpenGeneralProviders,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(Icons.Default.Settings, contentDescription = null, tint = kuro.accentSecondary, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Editar APIs, claves y proxy", color = kuro.accentSecondary, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                                }
                            }

                            if (activeProvider.format == AiChatProviderFormat.LOCAL_PRIVATE_MODEL) {
                                val localModels = global.localModels
                                AiChatSectionCard(
                                    title = "Modelo privado local",
                                    subtitle = "Elige el archivo privado sin conexión para todos los chats."
                                ) {
                                    if (localModels.isEmpty()) {
                                        Text(
                                            text = "Aún no hay modelos privados importados.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = kuro.textSecondary
                                        )
                                    } else {
                                        AiChatGroupedListContainer {
                                            localModels.forEachIndexed { idx, m ->
                                                val isSel = effective.modelId == m.id
                                                AiChatProviderChoiceRow(
                                                    title = m.displayName,
                                                    subtitle = "${formatByteSize(m.fileSizeBytes)} · ${m.contextTokens} ctx · ${if (m.preferGpu) "GPU/CPU" else "CPU"}",
                                                    selected = isSel,
                                                    onClick = { aiChatViewModel.selectDefaultLocalModel(m.id) }
                                                )
                                                if (idx < localModels.lastIndex) {
                                                    HorizontalDivider(thickness = 0.75.dp, color = kuro.borderSubtle)
                                                }
                                            }
                                        }
                                        Button(
                                            onClick = { aiChatViewModel.testProviderConnection(activeProvider, effective.modelId) },
                                            enabled = !state.isTestingConnection && effective.modelId.isNotBlank(),
                                            shape = RoundedCornerShape(10.dp),
                                            colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            if (state.isTestingConnection) {
                                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = Color.White)
                                                Spacer(Modifier.width(8.dp))
                                                Text("Cargando y probando…", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                                            } else {
                                                Text("Probar modelo privado", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                                            }
                                        }
                                    }
                                    OutlinedButton(onClick = onOpenLocalModels, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                                        Icon(Icons.Default.FileUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Importar o gestionar modelos privados", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            } else {
                                var modelDraft by remember(activeProvider.id, effective.modelId) {
                                    mutableStateOf(effective.modelId)
                                }
                                AiChatSectionCard(
                                    title = "Modelo de «${activeProvider.name}»",
                                    subtitle = "Escribe el ID exacto del modelo o elige una sugerencia."
                                ) {
                                    OutlinedTextField(
                                        value = modelDraft,
                                        onValueChange = { raw ->
                                            modelDraft = raw.take(120)
                                            aiChatViewModel.updateGlobalModelId(raw)
                                        },
                                        label = { Text("Nombre o ID del modelo") },
                                        placeholder = { Text(activeProvider.modelExamples.firstOrNull() ?: "gemini-2.5-flash") },
                                        singleLine = true,
                                        colors = kuroTextFieldColors(kuro),
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    val examples = activeProvider.modelExamples
                                    if (examples.isNotEmpty()) {
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            examples.forEach { ex ->
                                                Surface(
                                                    color = kuro.bgElevated,
                                                    shape = RoundedCornerShape(8.dp),
                                                    modifier = Modifier
                                                        .border(0.75.dp, kuro.borderSubtle, RoundedCornerShape(8.dp))
                                                        .clip(RoundedCornerShape(8.dp))
                                                        .clickable {
                                                            modelDraft = ex
                                                            aiChatViewModel.updateGlobalModelId(ex)
                                                        }
                                                ) {
                                                    Text(
                                                        text = ex,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        fontFamily = KuroMonoFont,
                                                        color = kuro.textSecondary,
                                                        maxLines = 1,
                                                        softWrap = false,
                                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    Button(
                                        onClick = { aiChatViewModel.testProviderConnection(activeProvider, modelDraft.ifBlank { effective.modelId }) },
                                        enabled = !state.isTestingConnection,
                                        shape = RoundedCornerShape(10.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        if (state.isTestingConnection) {
                                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = Color.White)
                                            Spacer(Modifier.width(8.dp))
                                            Text("Probando conexión…", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                                        } else {
                                            Text("Probar conexión con este modelo", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                                        }
                                    }
                                }
                            }
                        } else {
                            val useSeparateTx = effective.usesSeparateTranslationModel
                            val txProvider = effective.translationProvider
                            val providers = global.normalizedProviders()
                            val localModels = global.localModels

                            AiChatSectionCard(
                                title = "Modelo para traducir mensajes",
                                subtitle = "Elige una IA específica para traducir mensajes en toda la app, o usa la misma de mensajes."
                            ) {
                                AiChatToggleRow(
                                    title = "Usar modelo separado para traducir",
                                    subtitle = if (useSeparateTx) {
                                        "Activo: ${state.activeTranslationModelDisplayLabel}"
                                    } else {
                                        "Usando el mismo modelo de mensajes"
                                    },
                                    checked = useSeparateTx,
                                    onCheckedChange = { enabled ->
                                        if (enabled) {
                                            val fallback = if (txProvider.format == AiChatProviderFormat.LOCAL_PRIVATE_MODEL) {
                                                txProvider.modelId.ifBlank { localModels.firstOrNull()?.id.orEmpty() }
                                            } else {
                                                effective.translationModelId.ifBlank { txProvider.modelId }
                                            }
                                            aiChatViewModel.setGlobalTranslationModel(txProvider.id, fallback)
                                        } else {
                                            aiChatViewModel.setGlobalTranslationModel(null, null)
                                        }
                                    }
                                )
                            }

                            if (useSeparateTx) {
                                AiChatSectionCard(title = "Proveedor para traducir") {
                                    AiChatGroupedListContainer {
                                        providers.forEachIndexed { idx, p ->
                                            val selected = txProvider.id == p.id
                                            val hint = state.keyHintsByProviderId[p.id]
                                            val status = when {
                                                p.format == AiChatProviderFormat.LOCAL_PRIVATE_MODEL -> "${localModels.size} importado(s) · sin conexión"
                                                !p.requiresApiKey -> "Sin clave API requerida"
                                                !hint.isNullOrBlank() -> "Clave: $hint"
                                                else -> "Falta clave API"
                                            }
                                            AiChatProviderChoiceRow(
                                                title = p.name,
                                                subtitle = "${p.format.shortLabelEs} · $status",
                                                selected = selected,
                                                warning = p.requiresApiKey && hint.isNullOrBlank(),
                                                onClick = {
                                                    val fallbackModel = if (p.format == AiChatProviderFormat.LOCAL_PRIVATE_MODEL) {
                                                        p.modelId.ifBlank { localModels.firstOrNull()?.id.orEmpty() }
                                                    } else {
                                                        p.modelId.ifBlank { p.modelExamples.firstOrNull().orEmpty() }
                                                    }
                                                    aiChatViewModel.setGlobalTranslationModel(p.id, fallbackModel.ifBlank { null })
                                                }
                                            )
                                            if (idx < providers.lastIndex) {
                                                HorizontalDivider(thickness = 0.75.dp, color = kuro.borderSubtle)
                                            }
                                        }
                                    }
                                }

                                if (txProvider.format == AiChatProviderFormat.LOCAL_PRIVATE_MODEL) {
                                    AiChatSectionCard(title = "Modelo local para traducir") {
                                        if (localModels.isEmpty()) {
                                            Text("Aún no hay modelos privados importados.", style = MaterialTheme.typography.bodySmall, color = kuro.textSecondary)
                                        } else {
                                            AiChatGroupedListContainer {
                                                localModels.forEachIndexed { idx, m ->
                                                    val isSel = effective.translationModelId == m.id
                                                    AiChatProviderChoiceRow(
                                                        title = m.displayName,
                                                        subtitle = "${formatByteSize(m.fileSizeBytes)} · ${m.contextTokens} ctx",
                                                        selected = isSel,
                                                        onClick = {
                                                            aiChatViewModel.setGlobalTranslationModel(AI_CHAT_PROVIDER_ON_DEVICE_ID, m.id)
                                                        }
                                                    )
                                                    if (idx < localModels.lastIndex) {
                                                        HorizontalDivider(thickness = 0.75.dp, color = kuro.borderSubtle)
                                                    }
                                                }
                                            }
                                        }
                                        OutlinedButton(onClick = onOpenLocalModels, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                                            Icon(Icons.Default.FileUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("Importar o gestionar modelos privados", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                                        }
                                    }
                                } else {
                                    var txModelDraft by remember(txProvider.id, effective.translationModelId) {
                                        mutableStateOf(effective.translationModelId)
                                    }
                                    AiChatSectionCard(title = "Modelo para traducir") {
                                        OutlinedTextField(
                                            value = txModelDraft,
                                            onValueChange = { raw ->
                                                txModelDraft = raw.take(120)
                                                aiChatViewModel.setGlobalTranslationModel(txProvider.id, raw.trim())
                                            },
                                            label = { Text("Nombre o ID del modelo") },
                                            placeholder = { Text(txProvider.modelExamples.firstOrNull() ?: "gemini-2.5-flash-lite") },
                                            singleLine = true,
                                            colors = kuroTextFieldColors(kuro),
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                        val examples = txProvider.modelExamples
                                        if (examples.isNotEmpty()) {
                                            FlowRow(
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                verticalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                examples.forEach { ex ->
                                                    Surface(
                                                        color = kuro.bgElevated,
                                                        shape = RoundedCornerShape(8.dp),
                                                        modifier = Modifier
                                                            .border(0.75.dp, kuro.borderSubtle, RoundedCornerShape(8.dp))
                                                            .clip(RoundedCornerShape(8.dp))
                                                            .clickable {
                                                                txModelDraft = ex
                                                                aiChatViewModel.setGlobalTranslationModel(txProvider.id, ex)
                                                            }
                                                    ) {
                                                        Text(
                                                            text = ex,
                                                            style = MaterialTheme.typography.labelSmall,
                                                            fontFamily = KuroMonoFont,
                                                            color = kuro.textSecondary,
                                                            maxLines = 1,
                                                            softWrap = false,
                                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                        Button(
                                            onClick = { aiChatViewModel.testProviderConnection(txProvider, txModelDraft.ifBlank { txProvider.modelId }) },
                                            enabled = !state.isTestingConnection,
                                            shape = RoundedCornerShape(10.dp),
                                            colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text(if (state.isTestingConnection) "Probando…" else "Probar modelo de traducción", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    2 -> {
                        val convMemory = conversation?.memory
                        var summaryDraft by remember(conversation?.id, convMemory?.updatedAtMs) {
                            mutableStateOf(convMemory?.summary.orEmpty())
                        }
                        var notesDraft by remember(conversation?.id, convMemory?.updatedAtMs) {
                            mutableStateOf(convMemory?.persistentNotes.orEmpty())
                        }

                        AiChatSegmentedTabs(
                            options = listOf("Este chat", "Reglas globales"),
                            selectedIndex = memoryTab,
                            onSelect = { memoryTab = it }
                        )

                        if (memoryTab == 0) {
                            AiChatSectionCard(
                                title = "Memoria de «${character.name}»",
                                subtitle = "Cada conversación guarda su propio resumen sin tocar los mensajes originales."
                            ) {
                                OutlinedTextField(
                                    value = summaryDraft,
                                    onValueChange = { summaryDraft = it },
                                    label = { Text("Resumen editable de la conversación") },
                                    placeholder = { Text("Hechos importantes, eventos ocurridos, decisiones…") },
                                    minLines = 4,
                                    maxLines = 10,
                                    colors = kuroTextFieldColors(kuro),
                                    modifier = Modifier.fillMaxWidth()
                                )
                                OutlinedTextField(
                                    value = notesDraft,
                                    onValueChange = { notesDraft = it },
                                    label = { Text("Notas persistentes del personaje o contexto") },
                                    placeholder = { Text("Relaciones, datos fijos del usuario, objetos clave…") },
                                    minLines = 3,
                                    maxLines = 8,
                                    colors = kuroTextFieldColors(kuro),
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                    Button(
                                        onClick = { aiChatViewModel.updateActiveConversationMemory(summaryDraft, notesDraft) },
                                        shape = RoundedCornerShape(10.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text("Guardar memoria", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                                    }
                                    OutlinedButton(
                                        onClick = { confirmClearMemory = true },
                                        shape = RoundedCornerShape(10.dp),
                                        colors = ButtonDefaults.outlinedButtonColors(contentColor = kuro.danger)
                                    ) {
                                        Icon(Icons.Default.Delete, contentDescription = "Limpiar memoria", modifier = Modifier.size(16.dp))
                                    }
                                }
                                OutlinedButton(
                                    onClick = { aiChatViewModel.summarizeActiveConversationNow() },
                                    enabled = !state.isSummarizing && conversation != null,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    if (state.isSummarizing) {
                                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = kuro.accent)
                                        Spacer(Modifier.width(8.dp))
                                        Text("Generando resumen…", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                                    } else {
                                        Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Resumir ahora con la IA (sin borrar historial)", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                        } else {
                            AiChatSectionCard(
                                title = "Retención y ventana (toda la app)",
                                subtitle = "Controla cuántos mensajes recuerda y qué prioriza al resumir."
                            ) {
                                AiChatMemoryConfigFields(
                                    config = effective.memoryConfig,
                                    onChange = { next ->
                                        aiChatViewModel.updateGlobalConfig { cfg -> cfg.copy(defaultMemoryConfig = next) }
                                    }
                                )
                            }
                        }
                    }

                    3 -> {
                        val initial = global.defaultExtraInstructions
                        var charInstr by remember(initial) { mutableStateOf(initial.characterInstructions) }
                        var sysInstr by remember(initial) { mutableStateOf(initial.systemInstructions) }
                        var styleInstr by remember(initial) { mutableStateOf(initial.personalityAndStyle) }
                        var formatInstr by remember(initial) { mutableStateOf(initial.messageFormat) }
                        var extraCtx by remember(initial) { mutableStateOf(initial.additionalContext) }

                        fun persist(
                            ci: String = charInstr,
                            si: String = sysInstr,
                            st: String = styleInstr,
                            fm: String = formatInstr,
                            ac: String = extraCtx
                        ) {
                            val next = AiChatExtraInstructions(
                                characterInstructions = ci,
                                systemInstructions = si,
                                personalityAndStyle = st,
                                messageFormat = fm,
                                additionalContext = ac
                            )
                            aiChatViewModel.updateGlobalConfig { cfg ->
                                cfg.copy(defaultExtraInstructions = next)
                            }
                        }

                        Text(
                            text = "Toca una categoría para editarla. Se aplican a todos los personajes ({{char}} y {{user}}).",
                            style = MaterialTheme.typography.bodySmall,
                            color = kuro.textSecondary,
                            modifier = Modifier.padding(horizontal = 4.dp)
                        )

                        AiChatExpandableCard(
                            title = "Instrucciones de rol",
                            subtitle = charInstr.trim().ifBlank { "Cómo actúa o interpreta el personaje" },
                            badge = if (charInstr.isNotBlank()) "Activo" else null,
                            initiallyExpanded = charInstr.isNotBlank()
                        ) {
                            OutlinedTextField(
                                value = charInstr,
                                onValueChange = { charInstr = it; persist(ci = it) },
                                label = { Text("Instrucciones de rol") },
                                minLines = 2,
                                maxLines = 6,
                                colors = kuroTextFieldColors(kuro),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        AiChatExpandableCard(
                            title = "Instrucciones del sistema",
                            subtitle = sysInstr.trim().ifBlank { "Reglas generales del comportamiento de la IA" },
                            badge = if (sysInstr.isNotBlank()) "Activo" else null,
                            initiallyExpanded = sysInstr.isNotBlank() && charInstr.isBlank()
                        ) {
                            OutlinedTextField(
                                value = sysInstr,
                                onValueChange = { sysInstr = it; persist(si = it) },
                                label = { Text("Instrucciones del sistema") },
                                minLines = 2,
                                maxLines = 6,
                                colors = kuroTextFieldColors(kuro),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        AiChatExpandableCard(
                            title = "Estilo de respuesta",
                            subtitle = styleInstr.trim().ifBlank { "Tono, longitud o riqueza narrativa" },
                            badge = if (styleInstr.isNotBlank()) "Activo" else null
                        ) {
                            OutlinedTextField(
                                value = styleInstr,
                                onValueChange = { styleInstr = it; persist(st = it) },
                                label = { Text("Estilo de respuesta") },
                                minLines = 2,
                                maxLines = 6,
                                colors = kuroTextFieldColors(kuro),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        AiChatExpandableCard(
                            title = "Formato de mensajes",
                            subtitle = formatInstr.trim().ifBlank { "Uso de cursivas, comillas, párrafos, etc." },
                            badge = if (formatInstr.isNotBlank()) "Activo" else null
                        ) {
                            OutlinedTextField(
                                value = formatInstr,
                                onValueChange = { formatInstr = it; persist(fm = it) },
                                label = { Text("Formato de mensajes") },
                                placeholder = { Text("Ej.: Usa *cursivas* para acciones y \"comillas\" para diálogos.") },
                                minLines = 2,
                                maxLines = 5,
                                colors = kuroTextFieldColors(kuro),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        AiChatExpandableCard(
                            title = "Contexto adicional",
                            subtitle = extraCtx.trim().ifBlank { "Ambientación global, universo o detalles fijos" },
                            badge = if (extraCtx.isNotBlank()) "Activo" else null
                        ) {
                            OutlinedTextField(
                                value = extraCtx,
                                onValueChange = { extraCtx = it; persist(ac = it) },
                                label = { Text("Contexto adicional") },
                                minLines = 2,
                                maxLines = 6,
                                colors = kuroTextFieldColors(kuro),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }

                    4 -> {
                        AiChatGenerationParamsEditorContent(
                            format = effective.provider.format,
                            params = global.defaultGenerationParams,
                            onChange = { next ->
                                aiChatViewModel.updateGlobalConfig { cfg -> cfg.copy(defaultGenerationParams = next) }
                            },
                            onReset = {
                                aiChatViewModel.updateGlobalConfig { cfg -> cfg.copy(defaultGenerationParams = AiChatGenerationParams.DEFAULT) }
                            }
                        )
                    }

                    5 -> {
                        AiChatAppearanceEditorContent(
                            appearance = effective.appearance,
                            onChange = { next ->
                                aiChatViewModel.updateGlobalConfig { cfg -> cfg.copy(defaultAppearance = next) }
                            },
                            onPickBackground = {
                                bgPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            },
                            onClearBackground = {
                                aiChatViewModel.updateGlobalConfig { cfg ->
                                    cfg.copy(defaultAppearance = cfg.defaultAppearance.copy(backgroundImagePath = null))
                                }
                            },
                            onResetDefaults = {
                                aiChatViewModel.updateGlobalConfig { cfg -> cfg.copy(defaultAppearance = AiChatAppearance.DEFAULT) }
                            }
                        )
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }

    if (confirmClearMemory) {
        AlertDialog(
            onDismissRequest = { confirmClearMemory = false },
            containerColor = kuro.bgCard,
            shape = RoundedCornerShape(16.dp),
            title = { Text("Limpiar memoria", color = kuro.textPrimary) },
            text = {
                Text(
                    "Se borrarán el resumen y las notas persistentes de esta conversación. Los mensajes del historial permanecerán intactos.",
                    color = kuro.textSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        confirmClearMemory = false
                        aiChatViewModel.clearActiveConversationMemory()
                    },
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.danger)
                ) { Text("Limpiar", maxLines = 1, softWrap = false) }
            },
            dismissButton = {
                TextButton(onClick = { confirmClearMemory = false }) {
                    Text("Cancelar", color = kuro.textSecondary, maxLines = 1, softWrap = false)
                }
            }
        )
    }
}

@Composable
internal fun AiChatGroupedCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    val kuro = LocalKuroColors.current
    Surface(
        color = kuro.bgCard.copy(alpha = 0.88f),
        shape = RoundedCornerShape(14.dp),
        modifier = modifier
            .fillMaxWidth()
            .border(0.75.dp, kuro.borderSubtle, RoundedCornerShape(14.dp))
    ) {
        Column(modifier = Modifier.fillMaxWidth(), content = content)
    }
}

@Composable
internal fun AiChatGroupedListContainer(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    val kuro = LocalKuroColors.current
    Surface(
        color = kuro.bgElevated.copy(alpha = 0.72f),
        shape = RoundedCornerShape(12.dp),
        modifier = modifier
            .fillMaxWidth()
            .border(0.75.dp, kuro.borderSubtle, RoundedCornerShape(12.dp))
    ) {
        Column(modifier = Modifier.fillMaxWidth(), content = content)
    }
}

@Composable
internal fun AiChatProviderChoiceRow(
    title: String,
    subtitle: String,
    selected: Boolean,
    warning: Boolean = false,
    hasKeyBadge: Boolean = false,
    onClick: () -> Unit
) {
    val kuro = LocalKuroColors.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .background(if (selected) kuro.accentSubtle.copy(alpha = 0.65f) else Color.Transparent)
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(20.dp)
                .clip(CircleShape)
                .background(if (selected) kuro.accent else kuro.bgInput)
                .border(if (selected) 1.25.dp else 0.75.dp, if (selected) kuro.accent else kuro.borderSubtle, CircleShape)
        ) {
            if (selected) {
                Icon(Icons.Default.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(13.dp))
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = kuro.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = if (warning) kuro.warning else kuro.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (hasKeyBadge) {
            Icon(Icons.Default.Key, contentDescription = null, tint = kuro.success, modifier = Modifier.size(15.dp))
        }
    }
}

@Composable
internal fun AiChatGroupedMenuRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    badge: String? = null,
    onClick: () -> Unit
) {
    val kuro = LocalKuroColors.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = kuro.accentSecondary,
            modifier = Modifier.size(20.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = kuro.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (!badge.isNullOrBlank()) {
                    Text(
                        text = "· $badge",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = KuroMonoFont,
                        fontWeight = FontWeight.SemiBold,
                        color = kuro.accentSecondary,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = kuro.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = kuro.textMuted,
            modifier = Modifier.size(19.dp)
        )
    }
}

@Composable
internal fun AiChatSubPageHeader(
    title: String,
    subtitle: String? = null,
    onBack: () -> Unit,
    onClose: () -> Unit
) {
    val kuro = LocalKuroColors.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 10.dp)
    ) {
        IconButton(onClick = onBack) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "Volver",
                tint = kuro.textPrimary
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = kuro.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = kuro.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        IconButton(onClick = onClose) {
            Icon(Icons.Default.Close, contentDescription = "Cerrar", tint = kuro.textSecondary)
        }
    }
}

@Composable
internal fun AiChatQuickStatusCard(
    icon: ImageVector,
    label: String,
    value: String,
    hint: String,
    accentHighlight: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val kuro = LocalKuroColors.current
    Surface(
        color = if (accentHighlight) kuro.accentSubtle.copy(alpha = 0.85f) else kuro.bgCard.copy(alpha = 0.88f),
        shape = RoundedCornerShape(14.dp),
        modifier = modifier
            .border(
                width = if (accentHighlight) 1.25.dp else 0.75.dp,
                color = if (accentHighlight) kuro.accent else kuro.borderSubtle,
                shape = RoundedCornerShape(14.dp)
            )
            .clip(RoundedCornerShape(14.dp))
            .clickable { onClick() }
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(3.dp),
            modifier = Modifier.padding(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (accentHighlight) kuro.accentSecondary else kuro.textSecondary,
                    modifier = Modifier.size(15.dp)
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = if (accentHighlight) kuro.accentSecondary else kuro.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Bold,
                color = kuro.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = hint,
                style = MaterialTheme.typography.labelSmall,
                color = kuro.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
internal fun AiChatSettingsMenuRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    AiChatGroupedCard {
        AiChatGroupedMenuRow(
            icon = icon,
            title = title,
            subtitle = subtitle,
            onClick = onClick
        )
    }
}

@Composable
fun AiChatMemoryConfigFields(
    config: AiChatMemoryConfig,
    onChange: (AiChatMemoryConfig) -> Unit
) {
    val kuro = LocalKuroColors.current
    AiChatToggleRow(
        title = "Activar memoria en el contexto",
        subtitle = "Inyecta el resumen y las notas persistentes en cada solicitud.",
        checked = config.enabled,
        onCheckedChange = { onChange(config.copy(enabled = it)) }
    )
    AiChatSliderRow(
        label = "Mensajes enviados en la ventana",
        valueLabel = "${config.contextWindowMessages} msgs",
        value = config.contextWindowMessages.toFloat(),
        valueRange = 1f..120f,
        onValueChange = { onChange(config.copy(contextWindowMessages = it.roundToInt())) },
        helper = "Los mensajes anteriores no se borran; solo se omiten de la solicitud y pueden conservarse en el resumen."
    )
    HorizontalDivider(thickness = 0.75.dp, color = kuro.borderSubtle)
    AiChatToggleRow(
        title = "Resumen automático",
        subtitle = "Actualiza el resumen cuando se acumulan nuevos mensajes.",
        checked = config.autoSummarizeEnabled,
        onCheckedChange = { onChange(config.copy(autoSummarizeEnabled = it)) }
    )
    if (config.autoSummarizeEnabled) {
        AiChatSliderRow(
            label = "Resumir cada",
            valueLabel = "${config.autoSummarizeAfterMessages} msgs",
            value = config.autoSummarizeAfterMessages.toFloat(),
            valueRange = 8f..120f,
            onValueChange = { onChange(config.copy(autoSummarizeAfterMessages = it.roundToInt())) }
        )
    }
    AiChatExpandableCard(
        title = "Información prioritaria al resumir",
        subtitle = listOfNotNull(
            "Eventos".takeIf { config.preserveEvents },
            "Relaciones".takeIf { config.preserveRelationships },
            "Personalidad".takeIf { config.preserveTraits },
            "Hechos".takeIf { config.preserveFacts }
        ).joinToString(" · ").ifBlank { "Ninguna marcada" },
        initiallyExpanded = false
    ) {
        AiChatMemoryCheckRow("Eventos relevantes y decisiones", config.preserveEvents) { onChange(config.copy(preserveEvents = it)) }
        AiChatMemoryCheckRow("Relaciones y cambios emocionales", config.preserveRelationships) { onChange(config.copy(preserveRelationships = it)) }
        AiChatMemoryCheckRow("Rasgos de personalidad y hábitos", config.preserveTraits) { onChange(config.copy(preserveTraits = it)) }
        AiChatMemoryCheckRow("Hechos concretos, lugares y nombres", config.preserveFacts) { onChange(config.copy(preserveFacts = it)) }
    }
}

@Composable
private fun AiChatMemoryCheckRow(
    label: String,
    checked: Boolean,
    onToggle: (Boolean) -> Unit
) {
    val kuro = LocalKuroColors.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onToggle(!checked) }
    ) {
        Checkbox(
            checked = checked,
            onCheckedChange = onToggle,
            colors = CheckboxDefaults.colors(checkedColor = kuro.accent, uncheckedColor = kuro.textMuted)
        )
        Text(label, style = MaterialTheme.typography.bodySmall, color = kuro.textPrimary)
    }
}
