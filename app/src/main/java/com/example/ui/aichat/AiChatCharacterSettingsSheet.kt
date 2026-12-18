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
// 0 = Hub principal de este chat
// 1 = Modelos (mensajes y traducción)
// 2 = Memoria de la conversación
// 3 = Reglas e instrucciones extra
// 4 = Estilo de respuesta (parámetros)
// 5 = Fondo y colores de este chat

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
            // Clean single header (Hub vs Sub-page)
            if (section == 0) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp)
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
            HorizontalDivider(color = kuro.border)

            // Scrollable content
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp)
            ) {
                when (section) {
                    0 -> {
                        // Quick dual model status cards at top (no hunting in tabs)
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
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
                                hint = if (effective.usesSeparateTranslationModel) effective.translationProvider.name else "Tocar para elegir otro",
                                accentHighlight = effective.usesSeparateTranslationModel,
                                onClick = {
                                    modelSlot = 1
                                    section = 1
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }

                        AiChatSettingsMenuRow(
                            icon = Icons.Default.Visibility,
                            title = "Qué se envía al bot y límite",
                            subtitle = if (global.promptControl.autoTrimToModelContext) {
                                "Controla secciones, tokens y ajuste automático"
                            } else {
                                "Control manual de secciones y contexto"
                            },
                            onClick = onOpenPromptInspector
                        )

                        // Clean menu rows covering 100% of app-wide options + current chat memory
                        val convMemory = conversation?.memory
                        val memSummaryInfo = buildString {
                            append(if (convMemory?.summary.isNullOrBlank()) "Sin resumen aún" else "Resumen guardado")
                            append(" · Ventana ${effective.memoryConfig.contextWindowMessages} msgs")
                        }
                        AiChatSettingsMenuRow(
                            icon = Icons.Default.AutoAwesome,
                            title = "Memoria del chat y reglas",
                            subtitle = memSummaryInfo,
                            onClick = { section = 2 }
                        )

                        val activeExtraCount = global.defaultExtraInstructions.let { ex ->
                            listOf(
                                ex.characterInstructions,
                                ex.systemInstructions,
                                ex.personalityAndStyle,
                                ex.messageFormat,
                                ex.additionalContext
                            ).count { it.isNotBlank() }
                        }
                        AiChatSettingsMenuRow(
                            icon = Icons.Default.EditNote,
                            title = "Reglas e instrucciones extra",
                            subtitle = if (activeExtraCount > 0) {
                                "$activeExtraCount apartado(s) activos en toda la app"
                            } else {
                                "Se aplican a todos los personajes"
                            },
                            onClick = { section = 3 }
                        )

                        AiChatSettingsMenuRow(
                            icon = Icons.Default.Tune,
                            title = "Estilo de respuesta (Parámetros)",
                            subtitle = "Creatividad ${effective.generationParams.temperature} · ${effective.generationParams.maxOutputTokens} tokens",
                            onClick = { section = 4 }
                        )

                        AiChatSettingsMenuRow(
                            icon = Icons.Default.Palette,
                            title = "Fondo y colores del chat",
                            subtitle = "Apariencia global · Texto ${effective.appearance.fontSizeSp.toInt()}sp",
                            onClick = { section = 5 }
                        )
                    }

                    1 -> {
                        // Models sub-page: simple 2-tab switcher (Mensajes vs Traducción) -> edits globalConfig
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            listOf(0 to "Para mensajes", 1 to "Para traducir").forEach { (idx, title) ->
                                val active = modelSlot == idx
                                Surface(
                                    color = if (active) kuro.accentSubtle else kuro.bgCard,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .border(1.dp, if (active) kuro.accent else kuro.border, RoundedCornerShape(10.dp))
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable { modelSlot = idx }
                                ) {
                                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 10.dp)) {
                                        Text(
                                            text = title,
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                            color = if (active) kuro.accentSecondary else kuro.textSecondary
                                        )
                                    }
                                }
                            }
                        }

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
                                        .border(1.dp, kuro.warning.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                                ) {
                                    Column(
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier.padding(12.dp)
                                    ) {
                                        Text(
                                            text = when {
                                                missingUrl -> "Falta configurar la URL base de «${activeProvider.name}»."
                                                else -> "Falta la clave API de «${activeProvider.name}»."
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = kuro.textPrimary
                                        )
                                        OutlinedButton(
                                            onClick = onOpenGeneralProviders,
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Icon(Icons.Default.Key, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("Configurar clave API / URL ahora")
                                        }
                                    }
                                }
                            }

                            AiChatSectionCard(
                                title = "Proveedor activo para toda la app",
                                subtitle = "Cualquier proveedor o modelo que elijas aquí se aplicará a todos los personajes y chats."
                            ) {
                                providers.forEach { p ->
                                    val selected = activeProvider.id == p.id
                                    val hint = state.keyHintsByProviderId[p.id]
                                    Surface(
                                        color = if (selected) kuro.accentSubtle else kuro.bgElevated,
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .border(1.dp, if (selected) kuro.accent else kuro.border, RoundedCornerShape(10.dp))
                                            .clip(RoundedCornerShape(10.dp))
                                            .clickable {
                                                aiChatViewModel.selectGlobalProvider(p.id)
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
                                                    .background(if (selected) kuro.accent else kuro.bgInput)
                                                    .border(1.dp, if (selected) kuro.accent else kuro.borderSubtle, CircleShape)
                                            ) {
                                                if (selected) {
                                                    Icon(Icons.Default.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                                                }
                                            }
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(p.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = kuro.textPrimary)
                                                val keyStatus = when {
                                                    p.format == AiChatProviderFormat.LOCAL_PRIVATE_MODEL ->
                                                        "${global.localModels.size} importado(s) · sin conexión"
                                                    !p.requiresApiKey -> "Sin clave API requerida"
                                                    !hint.isNullOrBlank() -> "Clave: $hint"
                                                    else -> "Falta clave API"
                                                }
                                                Text(
                                                    text = "${p.format.shortLabelEs} · $keyStatus",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = if (p.requiresApiKey && hint.isNullOrBlank()) kuro.warning else kuro.textSecondary
                                                )
                                            }
                                            if (p.requiresApiKey && !hint.isNullOrBlank()) {
                                                Icon(Icons.Default.Key, contentDescription = null, tint = kuro.success, modifier = Modifier.size(16.dp))
                                            }
                                        }
                                    }
                                }
                                OutlinedButton(
                                    onClick = onOpenGeneralProviders,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(Icons.Default.Settings, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Editar APIs, claves y proxy")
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
                                        localModels.forEach { m ->
                                            val isSel = effective.modelId == m.id
                                            Surface(
                                                color = if (isSel) kuro.accentSubtle else kuro.bgElevated,
                                                shape = RoundedCornerShape(10.dp),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .border(1.dp, if (isSel) kuro.accent else kuro.border, RoundedCornerShape(10.dp))
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .clickable {
                                                        aiChatViewModel.selectDefaultLocalModel(m.id)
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
                                                            .size(20.dp)
                                                            .clip(CircleShape)
                                                            .background(if (isSel) kuro.accent else kuro.bgInput)
                                                            .border(1.dp, if (isSel) kuro.accent else kuro.borderSubtle, CircleShape)
                                                    ) {
                                                        if (isSel) {
                                                            Icon(Icons.Default.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(13.dp))
                                                        }
                                                    }
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Text(m.displayName, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = kuro.textPrimary)
                                                        Text(
                                                            text = "${formatByteSize(m.fileSizeBytes)} · ${m.contextTokens} ctx · ${if (m.preferGpu) "GPU/CPU" else "CPU"}",
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = kuro.textSecondary
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                        Button(
                                            onClick = { aiChatViewModel.testProviderConnection(activeProvider, effective.modelId) },
                                            enabled = !state.isTestingConnection && effective.modelId.isNotBlank(),
                                            colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            if (state.isTestingConnection) {
                                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = Color.White)
                                                Spacer(Modifier.width(8.dp))
                                                Text("Cargando y probando…")
                                            } else {
                                                Text("Probar modelo privado")
                                            }
                                        }
                                    }
                                    OutlinedButton(onClick = onOpenLocalModels, modifier = Modifier.fillMaxWidth()) {
                                        Icon(Icons.Default.FileUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Importar o gestionar modelos privados")
                                    }
                                }
                            } else {
                                var modelDraft by remember(activeProvider.id, effective.modelId) {
                                    mutableStateOf(effective.modelId)
                                }
                                AiChatSectionCard(
                                    title = "Modelo (ID manual)",
                                    subtitle = "Escribe el identificador exacto que acepta «${activeProvider.name}»."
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
                                                        .border(1.dp, kuro.border, RoundedCornerShape(8.dp))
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
                                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    Button(
                                        onClick = { aiChatViewModel.testProviderConnection(activeProvider, modelDraft.ifBlank { effective.modelId }) },
                                        enabled = !state.isTestingConnection,
                                        colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        if (state.isTestingConnection) {
                                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = Color.White)
                                            Spacer(Modifier.width(8.dp))
                                            Text("Probando conexión…")
                                        } else {
                                            Text("Probar conexión con este modelo")
                                        }
                                    }
                                }
                            }
                        } else {
                            // Global translation model selector (app-wide)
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
                                    providers.forEach { p ->
                                        val selected = txProvider.id == p.id
                                        val hint = state.keyHintsByProviderId[p.id]
                                        Surface(
                                            color = if (selected) kuro.accentSubtle else kuro.bgElevated,
                                            shape = RoundedCornerShape(10.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .border(1.dp, if (selected) kuro.accent else kuro.border, RoundedCornerShape(10.dp))
                                                .clip(RoundedCornerShape(10.dp))
                                                .clickable {
                                                    val fallbackModel = if (p.format == AiChatProviderFormat.LOCAL_PRIVATE_MODEL) {
                                                        p.modelId.ifBlank { localModels.firstOrNull()?.id.orEmpty() }
                                                    } else {
                                                        p.modelId.ifBlank { p.modelExamples.firstOrNull().orEmpty() }
                                                    }
                                                    aiChatViewModel.setGlobalTranslationModel(p.id, fallbackModel.ifBlank { null })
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
                                                        .background(if (selected) kuro.accent else kuro.bgInput)
                                                        .border(1.dp, if (selected) kuro.accent else kuro.borderSubtle, CircleShape)
                                                ) {
                                                    if (selected) {
                                                        Icon(Icons.Default.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                                                    }
                                                }
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(p.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = kuro.textPrimary)
                                                    val status = when {
                                                        p.format == AiChatProviderFormat.LOCAL_PRIVATE_MODEL -> "${localModels.size} importado(s) · sin conexión"
                                                        !p.requiresApiKey -> "Sin clave API requerida"
                                                        !hint.isNullOrBlank() -> "Clave: $hint"
                                                        else -> "Falta clave API"
                                                    }
                                                    Text(
                                                        text = "${p.format.shortLabelEs} · $status",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = if (p.requiresApiKey && hint.isNullOrBlank()) kuro.warning else kuro.textSecondary
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }

                                if (txProvider.format == AiChatProviderFormat.LOCAL_PRIVATE_MODEL) {
                                    AiChatSectionCard(title = "Modelo local para traducir") {
                                        if (localModels.isEmpty()) {
                                            Text("Aún no hay modelos privados importados.", style = MaterialTheme.typography.bodySmall, color = kuro.textSecondary)
                                        } else {
                                            localModels.forEach { m ->
                                                val isSel = effective.translationModelId == m.id
                                                Surface(
                                                    color = if (isSel) kuro.accentSubtle else kuro.bgElevated,
                                                    shape = RoundedCornerShape(10.dp),
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .border(1.dp, if (isSel) kuro.accent else kuro.border, RoundedCornerShape(10.dp))
                                                        .clip(RoundedCornerShape(10.dp))
                                                        .clickable {
                                                            aiChatViewModel.setGlobalTranslationModel(AI_CHAT_PROVIDER_ON_DEVICE_ID, m.id)
                                                        }
                                                ) {
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                                        modifier = Modifier.padding(10.dp)
                                                    ) {
                                                        if (isSel) {
                                                            Icon(Icons.Default.Check, contentDescription = null, tint = kuro.accentSecondary, modifier = Modifier.size(16.dp))
                                                        }
                                                        Column(modifier = Modifier.weight(1f)) {
                                                            Text(m.displayName, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = kuro.textPrimary)
                                                            Text("${formatByteSize(m.fileSizeBytes)} · ${m.contextTokens} ctx", style = MaterialTheme.typography.labelSmall, color = kuro.textSecondary)
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                        OutlinedButton(onClick = onOpenLocalModels, modifier = Modifier.fillMaxWidth()) {
                                            Icon(Icons.Default.FileUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("Importar o gestionar modelos privados")
                                        }
                                    }
                                } else {
                                    var txModelDraft by remember(txProvider.id, effective.translationModelId) {
                                        mutableStateOf(effective.translationModelId)
                                    }
                                    AiChatSectionCard(title = "Modelo para traducir (ID manual)") {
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
                                                            .border(1.dp, kuro.border, RoundedCornerShape(8.dp))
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
                                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                        Button(
                                            onClick = { aiChatViewModel.testProviderConnection(txProvider, txModelDraft.ifBlank { txProvider.modelId }) },
                                            enabled = !state.isTestingConnection,
                                            colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text(if (state.isTestingConnection) "Probando…" else "Probar modelo de traducción")
                                        }
                                    }
                                }
                            }
                        }
                    }

                    2 -> {
                        // Memory (independent per conversation)
                        val convMemory = conversation?.memory
                        var summaryDraft by remember(conversation?.id, convMemory?.updatedAtMs) {
                            mutableStateOf(convMemory?.summary.orEmpty())
                        }
                        var notesDraft by remember(conversation?.id, convMemory?.updatedAtMs) {
                            mutableStateOf(convMemory?.persistentNotes.orEmpty())
                        }

                        AiChatSectionCard(
                            title = "Memoria de la conversación actual",
                            subtitle = "Cada chat conserva su propia memoria. Actualizar o resumir nunca borra los mensajes originales."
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
                                    colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("Guardar memoria")
                                }
                                OutlinedButton(
                                    onClick = { confirmClearMemory = true },
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = kuro.danger)
                                ) {
                                    Icon(Icons.Default.Delete, contentDescription = "Limpiar memoria", modifier = Modifier.size(16.dp))
                                }
                            }
                            OutlinedButton(
                                onClick = { aiChatViewModel.summarizeActiveConversationNow() },
                                enabled = !state.isSummarizing && conversation != null,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                if (state.isSummarizing) {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = kuro.accent)
                                    Spacer(Modifier.width(8.dp))
                                    Text("Generando resumen…")
                                } else {
                                    Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Resumir ahora con la IA (sin borrar historial)")
                                }
                            }
                        }

                        AiChatSectionCard(
                            title = "Reglas globales de retención y ventana",
                            subtitle = "Se aplican a todas las conversaciones de la app."
                        ) {
                            AiChatMemoryConfigFields(
                                config = effective.memoryConfig,
                                onChange = { next ->
                                    aiChatViewModel.updateGlobalConfig { cfg -> cfg.copy(defaultMemoryConfig = next) }
                                }
                            )
                        }
                    }

                    3 -> {
                        // Global additional instructions (applied across the whole app)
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

                        AiChatSectionCard(
                            title = "Instrucciones adicionales (toda la app)",
                            subtitle = "Se aplican a todos los personajes y se combinan con su ficha sin alterar el historial. Admite {{char}} y {{user}}."
                        ) {
                            OutlinedTextField(
                                value = charInstr,
                                onValueChange = { charInstr = it; persist(ci = it) },
                                label = { Text("Instrucciones de rol") },
                                minLines = 2,
                                maxLines = 5,
                                colors = kuroTextFieldColors(kuro),
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = sysInstr,
                                onValueChange = { sysInstr = it; persist(si = it) },
                                label = { Text("Instrucciones del sistema") },
                                minLines = 2,
                                maxLines = 5,
                                colors = kuroTextFieldColors(kuro),
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = styleInstr,
                                onValueChange = { styleInstr = it; persist(st = it) },
                                label = { Text("Estilo de respuesta") },
                                minLines = 2,
                                maxLines = 5,
                                colors = kuroTextFieldColors(kuro),
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = formatInstr,
                                onValueChange = { formatInstr = it; persist(fm = it) },
                                label = { Text("Formato de mensajes") },
                                placeholder = { Text("Ej.: Usa *cursivas* para acciones y \"comillas\" para diálogos.") },
                                minLines = 2,
                                maxLines = 4,
                                colors = kuroTextFieldColors(kuro),
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = extraCtx,
                                onValueChange = { extraCtx = it; persist(ac = it) },
                                label = { Text("Contexto adicional") },
                                minLines = 2,
                                maxLines = 5,
                                colors = kuroTextFieldColors(kuro),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }

                    4 -> {
                        // App-wide generation parameters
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
                        // App-wide visual customization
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
            containerColor = kuro.bgElevated,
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
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.danger)
                ) { Text("Limpiar") }
            },
            dismissButton = {
                TextButton(onClick = { confirmClearMemory = false }) {
                    Text("Cancelar", color = kuro.textSecondary)
                }
            }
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
            .padding(horizontal = 8.dp, vertical = 8.dp)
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
        color = if (accentHighlight) kuro.accentSubtle else kuro.bgCard,
        shape = RoundedCornerShape(14.dp),
        modifier = modifier
            .border(
                1.dp,
                if (accentHighlight) kuro.accent else kuro.border,
                RoundedCornerShape(14.dp)
            )
            .clip(RoundedCornerShape(14.dp))
            .clickable { onClick() }
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(4.dp),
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
                    modifier = Modifier.size(16.dp)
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
    val kuro = LocalKuroColors.current
    Surface(
        color = kuro.bgCard,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, kuro.border, RoundedCornerShape(14.dp))
            .clip(RoundedCornerShape(14.dp))
            .clickable { onClick() }
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 13.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(kuro.bgElevated)
                    .border(1.dp, kuro.borderSubtle, RoundedCornerShape(10.dp))
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = kuro.accentSecondary,
                    modifier = Modifier.size(19.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = kuro.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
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
                modifier = Modifier.size(20.dp)
            )
        }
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
    Text(
        text = "Información prioritaria al resumir",
        style = MaterialTheme.typography.labelMedium,
        color = kuro.textSecondary,
        fontWeight = FontWeight.SemiBold
    )
    AiChatMemoryCheckRow("Eventos relevantes y decisiones", config.preserveEvents) { onChange(config.copy(preserveEvents = it)) }
    AiChatMemoryCheckRow("Relaciones y cambios emocionales", config.preserveRelationships) { onChange(config.copy(preserveRelationships = it)) }
    AiChatMemoryCheckRow("Rasgos de personalidad y hábitos", config.preserveTraits) { onChange(config.copy(preserveTraits = it)) }
    AiChatMemoryCheckRow("Hechos concretos, lugares y nombres", config.preserveFacts) { onChange(config.copy(preserveFacts = it)) }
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
