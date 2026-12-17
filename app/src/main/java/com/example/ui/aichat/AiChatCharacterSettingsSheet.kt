package com.example.ui.aichat

import android.net.Uri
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Settings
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.aichat.AiChatAppearance
import com.example.data.aichat.AiChatExtraInstructions
import com.example.data.aichat.AiChatGenerationParams
import com.example.data.aichat.AiChatMemoryConfig
import com.example.data.aichat.AiChatProviderFormat
import com.example.ui.theme.KuroMonoFont
import com.example.ui.theme.LocalKuroColors
import kotlin.math.roundToInt

private val CHAR_SETTINGS_TABS = listOf(
    "Proveedor",
    "Memoria",
    "Apariencia",
    "Parámetros",
    "Instrucciones"
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AiChatCharacterSettingsSheet(
    state: AiChatUiState,
    aiChatViewModel: AiChatViewModel,
    onDismiss: () -> Unit,
    onOpenGeneralProviders: () -> Unit,
    onOpenLocalModels: () -> Unit
) {
    val kuro = LocalKuroColors.current
    val character = state.activeCharacter ?: return
    val conversation = state.activeConversation
    val effective = state.effectiveConfig
    val overrides = character.overrides
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var selectedTab by remember { mutableIntStateOf(0) }
    var confirmClearMemory by remember { mutableStateOf(false) }

    val bgPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) aiChatViewModel.pickCharacterBackgroundImage(uri)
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
            // Pinned header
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
                        text = "Ajustes · ${character.name}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = kuro.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Solo afectan a este personaje y conversación",
                        style = MaterialTheme.typography.labelSmall,
                        color = kuro.textSecondary
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, contentDescription = "Cerrar ajustes", tint = kuro.textSecondary)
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
                CHAR_SETTINGS_TABS.forEachIndexed { idx, label ->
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

            // Scrollable tab content (no nested LazyColumn)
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
                        // 4.1 Provider & Model
                        val useCustomProvider = overrides.providerId != null
                        AiChatSectionCard(
                            title = "Proveedor y modelo",
                            subtitle = "Puedes asignar un proveedor y modelo distintos solo para ${character.name}, o heredar los generales."
                        ) {
                            AiChatToggleRow(
                                title = "Usar proveedor propio para este personaje",
                                subtitle = if (useCustomProvider) "Anulación activa" else "Heredando: ${effective.provider.name}",
                                checked = useCustomProvider,
                                onCheckedChange = { enabled ->
                                    aiChatViewModel.updateActiveCharacterOverrides { ov ->
                                        if (enabled) {
                                            ov.copy(providerId = effective.provider.id)
                                        } else {
                                            ov.copy(providerId = null, modelId = null)
                                        }
                                    }
                                }
                            )
                        }

                        AiChatSectionCard(title = "Seleccionar proveedor guardado") {
                            val providers = state.globalConfig.normalizedProviders()
                            providers.forEach { p ->
                                val selected = effective.provider.id == p.id
                                val hint = state.keyHintsByProviderId[p.id]
                                Surface(
                                    color = if (selected) kuro.accentSubtle else kuro.bgElevated,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .border(1.dp, if (selected) kuro.accent else kuro.border, RoundedCornerShape(10.dp))
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable {
                                            aiChatViewModel.updateActiveCharacterOverrides { ov ->
                                                ov.copy(providerId = p.id, modelId = p.modelId.takeIf { it.isNotBlank() })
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
                                                    "${state.globalConfig.localModels.size} importado(s) · sin conexión"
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
                                Text("Administrar proveedores, claves y proxy")
                            }
                        }

                        if (effective.provider.format == AiChatProviderFormat.LOCAL_PRIVATE_MODEL) {
                            val localModels = state.globalConfig.localModels
                            AiChatSectionCard(
                                title = "Modelo privado local",
                                subtitle = "Elige qué archivo privado importado usará ${character.name} sin conexión."
                            ) {
                                if (localModels.isEmpty()) {
                                    Text(
                                        text = "Aún no hay modelos privados importados (.litertlm / .task).",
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
                                                    aiChatViewModel.updateActiveCharacterOverrides { ov ->
                                                        ov.copy(providerId = effective.provider.id, modelId = m.id)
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
                                        onClick = { aiChatViewModel.testProviderConnection(effective.provider, effective.modelId) },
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
                            // Manual model ID input
                            var modelDraft by remember(character.id, effective.provider.id, effective.modelId) {
                                mutableStateOf(effective.modelId)
                            }
                            AiChatSectionCard(
                                title = "Modelo (ID manual)",
                                subtitle = "Escribe el identificador exacto que acepta tu proveedor sin depender de una lista cerrada."
                            ) {
                                OutlinedTextField(
                                    value = modelDraft,
                                    onValueChange = { raw ->
                                        modelDraft = raw.take(120)
                                        aiChatViewModel.updateActiveCharacterOverrides { ov ->
                                            ov.copy(modelId = raw.trim().takeIf { it.isNotEmpty() })
                                        }
                                    },
                                    label = { Text("Nombre o ID del modelo") },
                                    placeholder = { Text(effective.provider.modelExamples.firstOrNull() ?: "gemini-2.5-flash") },
                                    singleLine = true,
                                    colors = kuroTextFieldColors(kuro),
                                    modifier = Modifier.fillMaxWidth()
                                )
                                val examples = effective.provider.modelExamples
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
                                                        aiChatViewModel.updateActiveCharacterOverrides { ov -> ov.copy(modelId = ex) }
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
                                    onClick = { aiChatViewModel.testProviderConnection(effective.provider, modelDraft.ifBlank { effective.modelId }) },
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
                    }

                    1 -> {
                        // 4.2 Memory (independent per conversation)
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
                                onValueChange = { summaryDraft = it.take(8000) },
                                label = { Text("Resumen editable de la conversación") },
                                placeholder = { Text("Hechos importantes, eventos ocurridos, decisiones…") },
                                minLines = 4,
                                maxLines = 10,
                                colors = kuroTextFieldColors(kuro),
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = notesDraft,
                                onValueChange = { notesDraft = it.take(8000) },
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

                        val customMem = overrides.memoryConfig != null
                        val memCfg = effective.memoryConfig
                        AiChatSectionCard(title = "Reglas de retención y ventana") {
                            AiChatToggleRow(
                                title = "Personalizar reglas para este personaje",
                                checked = customMem,
                                onCheckedChange = { on ->
                                    aiChatViewModel.updateActiveCharacterOverrides { ov ->
                                        ov.copy(memoryConfig = if (on) memCfg else null)
                                    }
                                }
                            )
                            if (customMem) {
                                HorizontalDivider(color = kuro.border)
                                AiChatMemoryConfigFields(
                                    config = memCfg,
                                    onChange = { next ->
                                        aiChatViewModel.updateActiveCharacterOverrides { ov -> ov.copy(memoryConfig = next) }
                                    }
                                )
                            } else {
                                Text(
                                    text = "Heredando reglas generales: ventana de ${memCfg.contextWindowMessages} mensajes, resumen automático ${if (memCfg.autoSummarizeEnabled) "activado" else "desactivado"}.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = kuro.textSecondary
                                )
                            }
                        }
                    }

                    2 -> {
                        // 4.3 Visual customization
                        val customApp = overrides.appearance != null
                        AiChatSectionCard(title = "Alcance de apariencia") {
                            AiChatToggleRow(
                                title = "Personalizar apariencia solo para ${character.name}",
                                subtitle = if (customApp) "Usando estilo propio" else "Heredando apariencia general",
                                checked = customApp,
                                onCheckedChange = { on ->
                                    aiChatViewModel.updateActiveCharacterOverrides { ov ->
                                        ov.copy(appearance = if (on) effective.appearance else null)
                                    }
                                }
                            )
                        }
                        AiChatAppearanceEditorContent(
                            appearance = effective.appearance,
                            onChange = { next ->
                                aiChatViewModel.updateActiveCharacterOverrides { ov -> ov.copy(appearance = next) }
                            },
                            onPickBackground = {
                                bgPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            },
                            onClearBackground = {
                                aiChatViewModel.updateActiveCharacterOverrides { ov ->
                                    ov.copy(appearance = (ov.appearance ?: effective.appearance).copy(backgroundImagePath = null))
                                }
                            },
                            onResetDefaults = {
                                aiChatViewModel.updateActiveCharacterOverrides { ov -> ov.copy(appearance = AiChatAppearance.DEFAULT) }
                            }
                        )
                    }

                    3 -> {
                        // 4.4 Generation parameters
                        val customParams = overrides.generationParams != null
                        AiChatSectionCard(title = "Alcance de parámetros") {
                            AiChatToggleRow(
                                title = "Usar parámetros propios para ${character.name}",
                                subtitle = if (customParams) "Anulación activa" else "Heredando parámetros generales",
                                checked = customParams,
                                onCheckedChange = { on ->
                                    aiChatViewModel.updateActiveCharacterOverrides { ov ->
                                        ov.copy(generationParams = if (on) effective.generationParams else null)
                                    }
                                }
                            )
                        }
                        AiChatGenerationParamsEditorContent(
                            format = effective.provider.format,
                            params = overrides.generationParams ?: state.globalConfig.defaultGenerationParams,
                            onChange = { next ->
                                aiChatViewModel.updateActiveCharacterOverrides { ov -> ov.copy(generationParams = next) }
                            },
                            onReset = {
                                aiChatViewModel.updateActiveCharacterOverrides { ov -> ov.copy(generationParams = AiChatGenerationParams.DEFAULT) }
                            }
                        )
                    }

                    4 -> {
                        // 4.5 Additional instructions
                        val initial = overrides.extraInstructions ?: AiChatExtraInstructions.EMPTY
                        var charInstr by remember(character.id) { mutableStateOf(initial.characterInstructions) }
                        var sysInstr by remember(character.id) { mutableStateOf(initial.systemInstructions) }
                        var styleInstr by remember(character.id) { mutableStateOf(initial.personalityAndStyle) }
                        var formatInstr by remember(character.id) { mutableStateOf(initial.messageFormat) }
                        var extraCtx by remember(character.id) { mutableStateOf(initial.additionalContext) }

                        fun persist(
                            ci: String = charInstr,
                            si: String = sysInstr,
                            st: String = styleInstr,
                            fm: String = formatInstr,
                            ac: String = extraCtx
                        ) {
                            val next = AiChatExtraInstructions(
                                characterInstructions = ci.take(4000),
                                systemInstructions = si.take(4000),
                                personalityAndStyle = st.take(4000),
                                messageFormat = fm.take(3000),
                                additionalContext = ac.take(4000)
                            )
                            aiChatViewModel.updateActiveCharacterOverrides { ov ->
                                ov.copy(extraInstructions = if (next.isBlank) null else next)
                            }
                        }

                        AiChatSectionCard(
                            title = "Instrucciones adicionales",
                            subtitle = "Se combinan con la ficha del personaje, las instrucciones generales y la memoria sin duplicar mensajes ni alterar el historial. Admite {{char}} y {{user}}."
                        ) {
                            OutlinedTextField(
                                value = charInstr,
                                onValueChange = { charInstr = it; persist(ci = it) },
                                label = { Text("Instrucciones del personaje") },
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
                                label = { Text("Personalidad y estilo de respuesta") },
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
        valueRange = 4f..120f,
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
