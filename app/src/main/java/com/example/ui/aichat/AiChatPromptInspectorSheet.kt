package com.example.ui.aichat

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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.aichat.AiChatLocalModelValidator
import com.example.data.aichat.AiChatPromptControlConfig
import com.example.data.aichat.AiChatPromptInspection
import com.example.data.aichat.AiChatPromptSectionKey
import com.example.ui.theme.KuroMonoFont
import com.example.ui.theme.LocalKuroColors
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AiChatPromptInspectorSheet(
    state: AiChatUiState,
    draftMessage: String,
    aiChatViewModel: AiChatViewModel,
    onDismiss: () -> Unit
) {
    val kuro = LocalKuroColors.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current

    val global = state.globalConfig
    val control = global.promptControl
    val effective = state.effectiveConfig
    val localModel = state.activeLocalModel

    val inspection: AiChatPromptInspection = remember(
        state.activeCharacter,
        state.activeConversation,
        global,
        draftMessage
    ) {
        state.inspectPrompt(draftMessage.takeIf { it.isNotBlank() })
            ?: error("Se requiere un personaje y conversación activos.")
    }

    var activeTab by remember { mutableIntStateOf(0) } // 0 = Control y desglose, 1 = Texto exacto

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = kuro.bgSurface,
        dragHandle = null
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.92f)
        ) {
            // Header
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Visibility,
                    contentDescription = null,
                    tint = kuro.accentSecondary,
                    modifier = Modifier.size(22.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Qué se envía al bot",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = kuro.textPrimary
                    )
                    Text(
                        text = "${inspection.modelLabel} · ${if (inspection.isLocalModel) "Modelo local" else effective.provider.name}",
                        style = MaterialTheme.typography.labelSmall,
                        color = kuro.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, contentDescription = "Cerrar", tint = kuro.textSecondary)
                }
            }

            // Tab switcher
            Surface(
                color = kuro.bgInput,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 10.dp)
                    .border(0.75.dp, kuro.borderSubtle, RoundedCornerShape(10.dp))
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(4.dp)
                ) {
                    listOf("Control y desglose", "Texto exacto enviado").forEachIndexed { idx, label ->
                        val selected = activeTab == idx
                        Surface(
                            color = if (selected) kuro.bgElevated else Color.Transparent,
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier
                                .weight(1f)
                                .then(
                                    if (selected) {
                                        Modifier.border(1.25.dp, kuro.accent, RoundedCornerShape(8.dp))
                                    } else {
                                        Modifier
                                    }
                                )
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { activeTab = idx }
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 8.dp)) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (selected) kuro.accentSecondary else kuro.textSecondary,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }

            HorizontalDivider(thickness = 0.75.dp, color = kuro.borderSubtle)

            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp)
            ) {
                if (activeTab == 0) {
                    // Token Budget Visual Card
                    val limit = inspection.totalContextLimitTokens
                    val statusColor = when {
                        inspection.exceedsLimit -> kuro.danger
                        inspection.wasAutoTrimmed -> kuro.warning
                        else -> kuro.success
                    }
                    AiChatSectionCard(
                        title = "Uso de contexto y tokens (estimado)",
                        subtitle = if (limit != null) {
                            "Límite total del modelo local: $limit tokens (entrada + reserva de respuesta)"
                        } else {
                            "Proveedores en la nube: controla qué envías para ahorrar tokens y mejorar memoria"
                        }
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            BudgetMetricBox(
                                label = "Entrada enviada",
                                value = "~${inspection.totalInputTokens}",
                                accent = kuro.accentSecondary,
                                modifier = Modifier.weight(1f)
                            )
                            BudgetMetricBox(
                                label = "Reserva respuesta",
                                value = "${inspection.reservedOutputTokens}",
                                accent = kuro.textSecondary,
                                modifier = Modifier.weight(1f)
                            )
                            BudgetMetricBox(
                                label = if (limit != null) "Límite modelo" else "Total aprox.",
                                value = if (limit != null) "$limit" else "~${inspection.totalEstimatedTokens}",
                                accent = statusColor,
                                modifier = Modifier.weight(1f)
                            )
                        }

                        if (limit != null) {
                            val inputFrac = (inspection.totalInputTokens.toFloat() / limit.toFloat()).coerceIn(0f, 1f)
                            val outFrac = ((inspection.reservedOutputTokens.toFloat() / limit.toFloat()))
                                .coerceIn(0f, (1f - inputFrac).coerceAtLeast(0f))
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(8.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(kuro.bgInput)
                                    .border(0.75.dp, kuro.borderSubtle, RoundedCornerShape(4.dp))
                            ) {
                                Row(modifier = Modifier.fillMaxWidth()) {
                                    if (inputFrac > 0f) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth(inputFrac)
                                                .height(8.dp)
                                                .background(if (inspection.exceedsLimit) kuro.danger else kuro.accent)
                                        )
                                    }
                                    if (outFrac > 0f && !inspection.exceedsLimit) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth((outFrac / (1f - inputFrac).coerceAtLeast(0.01f)).coerceIn(0f, 1f))
                                                .height(8.dp)
                                                .background(kuro.accentSecondary.copy(alpha = 0.45f))
                                        )
                                    }
                                }
                            }
                            Text(
                                text = "Presupuesto disponible para entrada: ${inspection.availableInputBudgetTokens ?: 0} tokens · Historial activo: ${inspection.sentHistoryCount} msg(s)",
                                style = MaterialTheme.typography.labelSmall,
                                color = kuro.textSecondary
                            )
                        }

                        if (inspection.exceedsLimit) {
                            Surface(
                                color = kuro.danger.copy(alpha = 0.14f),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(0.75.dp, kuro.danger.copy(alpha = 0.55f), RoundedCornerShape(10.dp))
                            ) {
                                Row(
                                    verticalAlignment = Alignment.Top,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.padding(10.dp)
                                ) {
                                    Icon(Icons.Default.Warning, contentDescription = null, tint = kuro.danger, modifier = Modifier.size(18.dp))
                                    Text(
                                        text = "Supera el límite del modelo local (${inspection.totalInputTokens} > ${inspection.availableInputBudgetTokens ?: limit} disponibles). Activa «Ajuste automático» o desactiva secciones abajo.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = kuro.textPrimary
                                    )
                                }
                            }
                        } else if (inspection.wasAutoTrimmed) {
                            Surface(
                                color = kuro.warning.copy(alpha = 0.12f),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(0.75.dp, kuro.warning.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
                            ) {
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                    modifier = Modifier.padding(10.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(Icons.Default.AutoFixHigh, contentDescription = null, tint = kuro.warning, modifier = Modifier.size(16.dp))
                                        Text(
                                            text = "Ajustado automáticamente para no fallar",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = kuro.textPrimary
                                        )
                                    }
                                    inspection.trimNotes.forEach { note ->
                                        Text("• $note", style = MaterialTheme.typography.labelSmall, color = kuro.textSecondary)
                                    }
                                }
                            }
                        } else if (limit != null) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(Icons.Default.CheckCircle, contentDescription = null, tint = kuro.success, modifier = Modifier.size(16.dp))
                                Text(
                                    text = "Cabe sin recortes dentro del límite del modelo local.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = kuro.success
                                )
                            }
                        }
                    }

                    // Budget & Window Controls
                    AiChatSectionCard(
                        title = "Control de límite y ventana",
                        subtitle = "Decide cómo adaptar el envío al tamaño del modelo"
                    ) {
                        AiChatToggleRow(
                            title = "Ajuste automático al límite del modelo",
                            subtitle = "Recorta mensajes antiguos y ejemplos largos si superan el contexto local, sin borrar tu chat.",
                            checked = control.autoTrimToModelContext,
                            onCheckedChange = { enabled ->
                                aiChatViewModel.updatePromptControl { it.copy(autoTrimToModelContext = enabled) }
                            }
                        )

                        AiChatSliderRow(
                            label = "Mensajes recientes enviados",
                            valueLabel = "${global.defaultMemoryConfig.contextWindowMessages} msgs",
                            value = global.defaultMemoryConfig.contextWindowMessages.toFloat(),
                            valueRange = 1f..60f,
                            onValueChange = { v ->
                                aiChatViewModel.updateGlobalConfig { cfg ->
                                    cfg.copy(
                                        defaultMemoryConfig = cfg.defaultMemoryConfig.copy(
                                            contextWindowMessages = v.roundToInt().coerceIn(1, 120)
                                        )
                                    )
                                }
                            },
                            helper = "Bajar a 4–10 mensajes ahorra muchos tokens en modelos locales."
                        )

                        val caps = effective.provider.format.capabilities
                        val sliderMaxOut = caps.maxOutputTokensLimit.coerceAtMost(4096).toFloat()
                        AiChatSliderRow(
                            label = "Máximo de tokens de respuesta",
                            valueLabel = "${global.defaultGenerationParams.maxOutputTokens} tok",
                            value = global.defaultGenerationParams.maxOutputTokens.toFloat(),
                            valueRange = 64f..sliderMaxOut,
                            onValueChange = { v ->
                                val rounded = (v / 32f).roundToInt() * 32
                                aiChatViewModel.updateGlobalConfig { cfg ->
                                    cfg.copy(
                                        defaultGenerationParams = cfg.defaultGenerationParams.copy(
                                            maxOutputTokens = rounded.coerceIn(64, caps.maxOutputTokensLimit)
                                        )
                                    )
                                }
                            },
                            helper = if (localModel != null) {
                                "En este modelo local se reservan automáticamente ${inspection.reservedOutputTokens} tok para respuesta según su límite de ${localModel.contextTokens} tok."
                            } else {
                                "Controla cuánto puede extenderse la respuesta del bot."
                            }
                        )

                        if (localModel != null) {
                            Spacer(Modifier.height(2.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(Icons.Default.Memory, contentDescription = null, tint = kuro.accentSecondary, modifier = Modifier.size(16.dp))
                                Text(
                                    text = "Ventana del modelo local (${localModel.contextTokens} tok)",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = kuro.textPrimary
                                )
                            }
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                listOf(1024, 1280, 2048, 4096, 8192).forEach { preset ->
                                    val isSel = localModel.contextTokens == preset
                                    Surface(
                                        color = if (isSel) kuro.accentSubtle else kuro.bgElevated,
                                        shape = RoundedCornerShape(8.dp),
                                        modifier = Modifier
                                            .border(
                                                width = if (isSel) 1.25.dp else 0.75.dp,
                                                color = if (isSel) kuro.accent else kuro.borderSubtle,
                                                shape = RoundedCornerShape(8.dp)
                                            )
                                            .clip(RoundedCornerShape(8.dp))
                                            .clickable {
                                                aiChatViewModel.setQuickLocalContextTokens(localModel.id, preset)
                                            }
                                    ) {
                                        Text(
                                            text = "$preset tok",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontFamily = KuroMonoFont,
                                            fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                                            color = if (isSel) kuro.accentSecondary else kuro.textSecondary,
                                            maxLines = 1,
                                            softWrap = false,
                                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                                        )
                                    }
                                }
                            }
                            Text(
                                text = "Nota: algunos modelos locales de 1B–2B tienen un máximo interno fijo (ej. 1280 o 4096). Subirlo usa más RAM.",
                                style = MaterialTheme.typography.labelSmall,
                                color = kuro.textMuted
                            )
                        }
                    }

                    // Per-section toggles + exact token cost
                    AiChatSectionCard(
                        title = "Secciones incluidas en el envío",
                        subtitle = "Activa o desactiva exactamente qué partes de la ficha e historial recibe el bot"
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            OutlinedButton(
                                onClick = {
                                    aiChatViewModel.updatePromptControl { AiChatPromptControlConfig.DEFAULT }
                                },
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.RestartAlt, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(5.dp))
                                Text("Incluir todo", style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                            }
                            OutlinedButton(
                                onClick = {
                                    aiChatViewModel.updatePromptControl {
                                        it.copy(
                                            includeExampleDialogues = false,
                                            includeExtraModelInstructions = false,
                                            includeGreetingInHistory = false,
                                            includeGlobalInstructions = false,
                                            autoTrimToModelContext = true
                                        )
                                    }
                                },
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.AutoFixHigh, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(5.dp))
                                Text("Modo ligero", style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                            }
                        }

                        HorizontalDivider(thickness = 0.75.dp, color = kuro.borderSubtle)

                        inspection.sections.forEach { sec ->
                            val isMemorySection = sec.key == AiChatPromptSectionKey.MEMORY
                            val checked = if (isMemorySection) global.defaultMemoryConfig.enabled else sec.enabled
                            val canToggle = sec.key.toggleable || isMemorySection

                            Surface(
                                color = if (checked) kuro.bgElevated else kuro.bgBase.copy(alpha = 0.6f),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(0.75.dp, kuro.borderSubtle.copy(alpha = if (checked) 1f else 0.55f), RoundedCornerShape(10.dp))
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable(enabled = canToggle) {
                                            toggleSection(aiChatViewModel, sec.key, !checked)
                                        }
                                        .padding(horizontal = 10.dp, vertical = 8.dp)
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text(
                                                text = sec.label,
                                                style = MaterialTheme.typography.bodySmall,
                                                fontWeight = FontWeight.SemiBold,
                                                color = if (checked) kuro.textPrimary else kuro.textMuted,
                                                modifier = Modifier.weight(1f, fill = false)
                                            )
                                            val tokText = when {
                                                !checked -> "0 tok (raw ~${sec.rawTokens})"
                                                sec.wasTrimmed -> "~${sec.sentTokens}/${sec.rawTokens} tok"
                                                else -> "~${sec.sentTokens} tok"
                                            }
                                            Text(
                                                text = "· $tokText",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontFamily = KuroMonoFont,
                                                color = when {
                                                    !checked -> kuro.textMuted
                                                    sec.wasTrimmed -> kuro.warning
                                                    else -> kuro.accentSecondary
                                                },
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                        }
                                        if (sec.preview.isNotBlank()) {
                                            Text(
                                                text = sec.preview,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = kuro.textSecondary,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.padding(top = 2.dp)
                                            )
                                        }
                                    }

                                    if (canToggle) {
                                        Switch(
                                            checked = checked,
                                            onCheckedChange = { next ->
                                                toggleSection(aiChatViewModel, sec.key, next)
                                            },
                                            colors = SwitchDefaults.colors(
                                                checkedThumbColor = Color.White,
                                                checkedTrackColor = kuro.accent,
                                                uncheckedThumbColor = kuro.textMuted,
                                                uncheckedTrackColor = kuro.bgInput,
                                                uncheckedBorderColor = kuro.border
                                            )
                                        )
                                    }
                                }
                            }
                        }
                    }
                } else {
                    // Tab 1: Exact raw text sent to the bot
                    val fullPayloadText = buildString {
                        appendLine("=== INSTRUCCIONES DEL SISTEMA (${inspection.systemPromptTokens} tok aprox.) ===")
                        appendLine(inspection.builtPrompt.systemPrompt.ifBlank { "(vacío)" })
                        appendLine()
                        if (inspection.localTranscriptPreview != null) {
                            appendLine("=== PROMPT ENVIADO AL MODELO LOCAL (${inspection.historyTokens} tok aprox.) ===")
                            appendLine(inspection.localTranscriptPreview)
                        } else {
                            appendLine("=== MENSAJES ENVIADOS (${inspection.builtPrompt.messages.size}, ${inspection.historyTokens} tok aprox.) ===")
                            inspection.builtPrompt.messages.forEachIndexed { i, m ->
                                appendLine("[${i + 1}] ${m.role}: ${m.content}")
                                appendLine()
                            }
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Total enviado: ~${inspection.totalInputTokens} tokens",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = kuro.accentSecondary
                        )
                        TextButton(
                            onClick = { clipboard.setText(AnnotatedString(fullPayloadText)) }
                        ) {
                            Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("Copiar todo")
                        }
                    }

                    AiChatSectionCard(
                        title = "System Prompt (~${inspection.systemPromptTokens} tok)",
                        subtitle = "Ficha del personaje, persona activa, instrucciones y memoria"
                    ) {
                        Text(
                            text = inspection.builtPrompt.systemPrompt.ifBlank { "(Sin instrucciones de sistema)" },
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = KuroMonoFont,
                            color = kuro.textPrimary
                        )
                    }

                    if (inspection.localTranscriptPreview != null) {
                        AiChatSectionCard(
                            title = "Prompt de conversación local (~${inspection.historyTokens} tok)",
                            subtitle = "Formato exacto recibido por LiteRT-LM en el dispositivo"
                        ) {
                            Text(
                                text = inspection.localTranscriptPreview,
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = KuroMonoFont,
                                color = kuro.textPrimary
                            )
                        }
                    } else {
                        AiChatSectionCard(
                            title = "Mensajes del historial (${inspection.builtPrompt.messages.size})",
                            subtitle = if (inspection.builtPrompt.omittedEarlierCount > 0) {
                                "${inspection.builtPrompt.omittedEarlierCount} mensajes anteriores omitidos de la ventana"
                            } else {
                                "Todos los mensajes activos se envían en este orden"
                            }
                        ) {
                            if (inspection.builtPrompt.messages.isEmpty()) {
                                Text("Sin mensajes.", style = MaterialTheme.typography.bodySmall, color = kuro.textMuted)
                            } else {
                                inspection.builtPrompt.messages.forEachIndexed { idx, msg ->
                                    val msgTok = AiChatLocalModelValidator.estimateTokens(msg.content)
                                    Surface(
                                        color = kuro.bgElevated,
                                        shape = RoundedCornerShape(8.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .border(0.75.dp, kuro.borderSubtle, RoundedCornerShape(8.dp))
                                    ) {
                                        Column(
                                            verticalArrangement = Arrangement.spacedBy(3.dp),
                                            modifier = Modifier.padding(10.dp)
                                        ) {
                                            Text(
                                                text = "#${idx + 1} · ${if (msg.role == "user") "Usuario" else "Bot"} (~$msgTok tok)",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = if (msg.role == "user") kuro.accentSecondary else kuro.textSecondary
                                            )
                                            Text(
                                                text = msg.content,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = kuro.textPrimary
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
        }
    }
}

@Composable
private fun BudgetMetricBox(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    val kuro = LocalKuroColors.current
    Surface(
        color = kuro.bgElevated,
        shape = RoundedCornerShape(10.dp),
        modifier = modifier.border(0.75.dp, kuro.borderSubtle, RoundedCornerShape(10.dp))
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(2.dp),
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = kuro.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleSmall,
                fontFamily = KuroMonoFont,
                fontWeight = FontWeight.Bold,
                color = accent,
                maxLines = 1
            )
        }
    }
}

private fun toggleSection(
    aiChatViewModel: AiChatViewModel,
    key: AiChatPromptSectionKey,
    enabled: Boolean
) {
    when (key) {
        AiChatPromptSectionKey.DESCRIPTION -> aiChatViewModel.updatePromptControl { it.copy(includeDescription = enabled) }
        AiChatPromptSectionKey.PERSONALITY -> aiChatViewModel.updatePromptControl { it.copy(includePersonality = enabled) }
        AiChatPromptSectionKey.BEHAVIOR -> aiChatViewModel.updatePromptControl { it.copy(includeBehaviorInstructions = enabled) }
        AiChatPromptSectionKey.SCENARIO -> aiChatViewModel.updatePromptControl { it.copy(includeScenario = enabled) }
        AiChatPromptSectionKey.EXAMPLES -> aiChatViewModel.updatePromptControl { it.copy(includeExampleDialogues = enabled) }
        AiChatPromptSectionKey.EXTRA_CHARACTER -> aiChatViewModel.updatePromptControl { it.copy(includeExtraModelInstructions = enabled) }
        AiChatPromptSectionKey.PERSONA -> aiChatViewModel.updatePromptControl { it.copy(includePersonaDescription = enabled) }
        AiChatPromptSectionKey.GLOBAL_INSTRUCTIONS -> aiChatViewModel.updatePromptControl { it.copy(includeGlobalInstructions = enabled) }
        AiChatPromptSectionKey.GREETING -> aiChatViewModel.updatePromptControl { it.copy(includeGreetingInHistory = enabled) }
        AiChatPromptSectionKey.MEMORY -> aiChatViewModel.updateGlobalConfig { cfg ->
            cfg.copy(defaultMemoryConfig = cfg.defaultMemoryConfig.copy(enabled = enabled))
        }
        AiChatPromptSectionKey.IDENTITY,
        AiChatPromptSectionKey.HISTORY,
        AiChatPromptSectionKey.CURRENT_INPUT -> Unit
    }
}
