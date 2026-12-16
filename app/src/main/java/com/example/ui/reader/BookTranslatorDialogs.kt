package com.example.ui.reader

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.HelpOutline
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.data.model.FREE_BUILTIN_PROVIDER_ID
import com.example.data.model.TranslationApiFormat
import com.example.data.model.TranslationProviderProfile
import com.example.data.reader.BookChapterTranslationRun
import com.example.data.reader.ChapterTranslationProgressInfo
import com.example.data.reader.MangaTranslationCatalog
import com.example.data.reader.ProviderAvailabilityState
import com.example.data.reader.SecureTranslationCredentialStore
import com.example.ui.theme.KuroMonoFont
import com.example.ui.theme.LocalKuroColors

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BookChapterTranslationDialog(
    chapterTitle: String,
    chapterNumber: Int,
    totalChapters: Int,
    sourceLang: String,
    targetLang: String,
    providers: List<TranslationProviderProfile>,
    selectedProviderId: String,
    modelOverride: String,
    advancedUi: Boolean,
    credentialStore: SecureTranslationCredentialStore,
    availability: ProviderAvailabilityState,
    isTranslating: Boolean,
    progressInfo: ChapterTranslationProgressInfo?,
    errorMessage: String?,
    partialFailure: BookChapterTranslationRun.PartialFailure?,
    hasSavedReplacement: Boolean,
    isViewingOriginalOfReplaced: Boolean,
    hasTemporarySessionTranslation: Boolean,
    onSourceLangChange: (String) -> Unit,
    onTargetLangChange: (String) -> Unit,
    onSelectProvider: (String) -> Unit,
    onModelOverrideChange: (String) -> Unit,
    onToggleAdvancedUi: (Boolean) -> Unit,
    onSaveProvider: (TranslationProviderProfile, String?) -> Unit,
    onDeleteProvider: (String) -> Unit,
    onStartTranslation: () -> Unit,
    onRetryFailedChunks: () -> Unit,
    onAcceptPartialTranslation: () -> Unit,
    onCancelTranslation: () -> Unit,
    onToggleViewOriginalReplaced: () -> Unit,
    onRestoreOriginalChapter: () -> Unit,
    onDiscardTemporaryTranslation: () -> Unit,
    onDismiss: () -> Unit
) {
    val kuro = LocalKuroColors.current
    val targetLanguages = remember { MangaTranslationCatalog.getAllAvailableLanguages().take(12) }
    val mergedProviders = remember(providers) {
        SecureTranslationCredentialStore.ensureBuiltInProviders(providers)
            .filter { it.format != TranslationApiFormat.MLKIT_OFFLINE }
    }
    val activeProvider = remember(mergedProviders, selectedProviderId) {
        SecureTranslationCredentialStore.resolveProvider(mergedProviders, selectedProviderId)
    }

    var showProviderManager by remember { mutableStateOf(false) }
    var showApiExplainer by remember { mutableStateOf(false) }
    var modelOverrideDraft by remember(modelOverride) { mutableStateOf(modelOverride) }

    Dialog(onDismissRequest = { if (!isTranslating) onDismiss() }) {
        Surface(
            color = kuro.bgCard,
            shape = RoundedCornerShape(22.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, kuro.border, RoundedCornerShape(22.dp))
                .testTag("book_translation_dialog")
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.Translate, null, tint = kuro.accent)
                        Column {
                            Text(
                                text = "Traductor de libros",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = kuro.textPrimary
                            )
                            Text(
                                text = "Cap. $chapterNumber/$totalChapters · $chapterTitle",
                                style = MaterialTheme.typography.labelSmall,
                                color = kuro.textMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    val statusColor = when (availability) {
                        ProviderAvailabilityState.READY_FREE,
                        ProviderAvailabilityState.READY_EXTERNAL,
                        ProviderAvailabilityState.READY_OFFLINE -> Color(0xFF10B981)
                        ProviderAvailabilityState.MISSING_KEY,
                        ProviderAvailabilityState.MISSING_MODEL,
                        ProviderAvailabilityState.BAD_URL -> kuro.warning
                        ProviderAvailabilityState.NO_INTERNET -> kuro.danger
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(statusColor.copy(alpha = 0.14f))
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Icon(
                            if (availability == ProviderAvailabilityState.NO_INTERNET) Icons.Default.WifiOff else Icons.Default.Wifi,
                            null,
                            tint = statusColor,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = when (availability) {
                                ProviderAvailabilityState.READY_FREE -> "Gratis listo"
                                ProviderAvailabilityState.READY_EXTERNAL -> "Listo"
                                ProviderAvailabilityState.READY_OFFLINE -> "Local"
                                ProviderAvailabilityState.MISSING_KEY -> "Sin clave"
                                ProviderAvailabilityState.MISSING_MODEL -> "Falta modelo"
                                ProviderAvailabilityState.BAD_URL -> "URL inválida"
                                ProviderAvailabilityState.NO_INTERNET -> "Sin red"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = statusColor,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                if (hasSavedReplacement) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(kuro.accentSubtle)
                            .border(1.dp, kuro.accent.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                            .padding(10.dp)
                    ) {
                        Text(
                            text = "Este capítulo tiene una traducción guardada.",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = kuro.textPrimary
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(
                                onClick = onToggleViewOriginalReplaced,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.SwapHoriz, null, tint = kuro.accent, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = if (isViewingOriginalOfReplaced) "Ver traducción" else "Ver original",
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                            OutlinedButton(
                                onClick = onRestoreOriginalChapter,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.Restore, null, tint = kuro.danger, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Restaurar", color = kuro.danger, maxLines = 1, softWrap = false)
                            }
                        }
                    }
                } else if (hasTemporarySessionTranslation) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(kuro.bgElevated)
                            .border(1.dp, kuro.accent.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = "Leyendo traducción temporal",
                            style = MaterialTheme.typography.labelMedium,
                            color = kuro.accent,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = onDiscardTemporaryTranslation) {
                            Text("Volver al original", color = kuro.textSecondary)
                        }
                    }
                }

                // Active Motor Card (Simple by default: Built-in Free ready with 0 keys)
                Column(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(kuro.bgElevated)
                        .border(1.dp, kuro.border, RoundedCornerShape(12.dp))
                        .padding(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Motor: ${activeProvider.name}",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = kuro.textPrimary
                            )
                            Text(
                                text = if (activeProvider.id == FREE_BUILTIN_PROVIDER_ID) {
                                    "Funciona sin API Key ni cuentas. En capítulos largos divide en fragmentos con pausas si hay límite de frecuencia."
                                } else {
                                    "Proveedor externo configurado opcionalmente."
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = kuro.textMuted
                            )
                        }
                        if (activeProvider.id != FREE_BUILTIN_PROVIDER_ID) {
                            TextButton(
                                enabled = !isTranslating,
                                onClick = { onSelectProvider(FREE_BUILTIN_PROVIDER_ID) }
                            ) {
                                Text("Usar gratuito", color = kuro.accent, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = !isTranslating) { onToggleAdvancedUi(!advancedUi) }
                            .padding(top = 2.dp)
                    ) {
                        Text(
                            text = "Modo avanzado (APIs externas y modelos)",
                            style = MaterialTheme.typography.labelMedium,
                            color = kuro.textSecondary,
                            modifier = Modifier.weight(1f)
                        )
                        Switch(
                            checked = advancedUi,
                            enabled = !isTranslating,
                            onCheckedChange = onToggleAdvancedUi,
                            colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = kuro.accent)
                        )
                    }
                }

                AnimatedVisibility(visible = advancedUi) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(kuro.bgElevated)
                            .border(1.dp, kuro.accent.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                            .padding(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Opciones avanzadas (opcional)",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = kuro.textPrimary
                            )
                            TextButton(onClick = { showApiExplainer = !showApiExplainer }) {
                                Icon(Icons.Default.HelpOutline, null, tint = kuro.accent, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("¿Qué es?", color = kuro.accent, style = MaterialTheme.typography.labelSmall)
                            }
                        }

                        AnimatedVisibility(visible = showApiExplainer) {
                            Text(
                                text = "Si quieres traducir con tu propia cuenta de OpenAI, Gemini o servidor propio, configúralo aquí. El traductor gratuito no necesita clave.",
                                style = MaterialTheme.typography.labelSmall,
                                color = kuro.textSecondary
                            )
                        }

                        if (activeProvider.format != TranslationApiFormat.FREE_BUILTIN) {
                            OutlinedTextField(
                                value = modelOverrideDraft,
                                onValueChange = { raw ->
                                    modelOverrideDraft = raw
                                    onModelOverrideChange(raw.trim())
                                },
                                enabled = !isTranslating,
                                label = { Text("Nombre o ID del modelo (opcional)") },
                                placeholder = { Text(activeProvider.modelId.ifBlank { "Ej. modelo configurado" }) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth().testTag("book_manual_model_input")
                            )
                        }

                        OutlinedButton(
                            enabled = !isTranslating,
                            onClick = { showProviderManager = true },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth().testTag("book_open_provider_manager_button")
                        ) {
                            Icon(Icons.Default.Tune, null, tint = kuro.accent, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Gestionar proveedores y APIs (${mergedProviders.size})", color = kuro.accent)
                        }
                    }
                }

                Text("Idioma de origen", style = MaterialTheme.typography.labelMedium, color = kuro.textSecondary)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    listOf("auto" to "Auto", "en" to "Inglés", "ja" to "Japonés", "fr" to "Francés", "de" to "Alemán", "pt" to "Portugués").forEach { (code, lbl) ->
                        val sel = sourceLang == code
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (sel) kuro.accentSubtle else kuro.bgElevated)
                                .border(1.dp, if (sel) kuro.accent else kuro.border, RoundedCornerShape(10.dp))
                                .clickable(enabled = !isTranslating) { onSourceLangChange(code) }
                                .padding(horizontal = 10.dp, vertical = 7.dp)
                        ) {
                            Text(
                                text = lbl,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal,
                                color = if (sel) kuro.accent else kuro.textPrimary
                            )
                        }
                    }
                }

                Text("Idioma de destino", style = MaterialTheme.typography.labelMedium, color = kuro.textSecondary)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    targetLanguages.forEach { lang ->
                        val sel = targetLang == lang.code
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (sel) kuro.accentSubtle else kuro.bgElevated)
                                .border(1.dp, if (sel) kuro.accent else kuro.border, RoundedCornerShape(10.dp))
                                .clickable(enabled = !isTranslating) { onTargetLangChange(lang.code) }
                                .padding(horizontal = 10.dp, vertical = 7.dp)
                        ) {
                            Text(
                                text = lang.labelEs,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal,
                                color = if (sel) kuro.accent else kuro.textPrimary
                            )
                        }
                    }
                }

                if (isTranslating && progressInfo != null) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(kuro.bgElevated)
                            .border(1.dp, kuro.accent.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                            .padding(12.dp)
                    ) {
                        val frac = if (progressInfo.totalSegments > 0) {
                            (progressInfo.completedSegments.toFloat() / progressInfo.totalSegments.toFloat()).coerceIn(0.03f, 1f)
                        } else 0.05f
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = progressInfo.stageLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = kuro.textPrimary,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = "${(frac * 100).toInt()}%",
                                fontFamily = KuroMonoFont,
                                style = MaterialTheme.typography.labelSmall,
                                color = kuro.accent,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        LinearProgressIndicator(
                            progress = { frac },
                            color = kuro.accent,
                            trackColor = kuro.border,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp))
                        )
                    }
                }

                if (partialFailure != null && !isTranslating) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(kuro.danger.copy(alpha = 0.10f))
                            .border(1.dp, kuro.danger.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                            .padding(12.dp)
                    ) {
                        Text(
                            text = "Traducción parcial: ${partialFailure.completedChunks}/${partialFailure.totalChunks} bloques completados",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = kuro.danger
                        )
                        Text(
                            text = partialFailure.summaryError,
                            style = MaterialTheme.typography.bodySmall,
                            color = kuro.textPrimary
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            Button(
                                onClick = onRetryFailedChunks,
                                colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.weight(1f).testTag("book_retry_failed_chunks_button")
                            ) {
                                Icon(Icons.Default.Refresh, null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Reintentar (${partialFailure.failedChunks})", maxLines = 1, softWrap = false)
                            }
                            if (partialFailure.completedChunks > 0) {
                                OutlinedButton(
                                    onClick = onAcceptPartialTranslation,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("Aplicar parcial", color = kuro.textPrimary, maxLines = 1, softWrap = false)
                                }
                            }
                        }
                    }
                } else if (!errorMessage.isNullOrBlank()) {
                    Text(
                        text = errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = kuro.danger
                    )
                }

                val isReadyToTranslate = availability == ProviderAvailabilityState.READY_FREE ||
                    availability == ProviderAvailabilityState.READY_EXTERNAL

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (isTranslating) {
                        OutlinedButton(
                            onClick = onCancelTranslation,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        ) {
                            Text("Cancelar traducción", color = kuro.danger)
                        }
                    } else {
                        TextButton(
                            onClick = onDismiss,
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text("Cerrar", color = kuro.textSecondary)
                        }
                        Button(
                            onClick = onStartTranslation,
                            enabled = isReadyToTranslate,
                            colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("book_translate_start_button")
                        ) {
                            Icon(Icons.Default.AutoAwesome, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Traducir capítulo", maxLines = 1, softWrap = false)
                        }
                    }
                }
            }
        }
    }

    if (showProviderManager) {
        TranslationProviderManagerSheet(
            providers = providers,
            mangaProviderId = activeProvider.id,
            bookProviderId = activeProvider.id,
            moduleScope = ProviderModuleTarget.BOOKS,
            credentialStore = credentialStore,
            onSelectMangaProvider = {},
            onSelectBookProvider = onSelectProvider,
            onSaveProvider = onSaveProvider,
            onDeleteProvider = onDeleteProvider,
            onDismiss = { showProviderManager = false }
        )
    }
}

@Composable
fun BookPostTranslationDecisionDialog(
    chapterTitle: String,
    translatedSegments: Int,
    totalSegments: Int,
    onChooseReplaceOriginal: () -> Unit,
    onChooseReadOnceOnly: () -> Unit,
    onDismiss: () -> Unit
) {
    val kuro = LocalKuroColors.current
    var pendingConfirmReplace by remember { mutableStateOf(false) }

    if (pendingConfirmReplace) {
        AlertDialog(
            onDismissRequest = { pendingConfirmReplace = false },
            containerColor = kuro.bgCard,
            title = {
                Text(
                    "Confirmar reemplazo de capítulo",
                    color = kuro.textPrimary,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    "Se guardará una copia de seguridad recuperable del capítulo original y se aplicará la traducción sobre «$chapterTitle» sin cambiar el formato del libro ni modificar otros capítulos.",
                    color = kuro.textSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        pendingConfirmReplace = false
                        onChooseReplaceOriginal()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                    modifier = Modifier.testTag("book_confirm_replace_button")
                ) {
                    Text("Confirmar reemplazo")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingConfirmReplace = false }) {
                    Text("Volver", color = kuro.textSecondary)
                }
            }
        )
        return
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = kuro.bgCard,
        icon = { Icon(Icons.Default.CheckCircle, null, tint = Color(0xFF10B981)) },
        title = {
            Text(
                "Traducción completada",
                color = kuro.textPrimary,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Se tradujeron $translatedSegments de $totalSegments bloques en «$chapterTitle». Elige cómo aplicar esta traducción:",
                    style = MaterialTheme.typography.bodyMedium,
                    color = kuro.textSecondary
                )

                Surface(
                    color = kuro.bgElevated,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, kuro.accent.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
                        .clickable { pendingConfirmReplace = true }
                        .padding(12.dp)
                        .testTag("book_choice_replace_original")
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            text = "Reemplazar texto original",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = kuro.accent
                        )
                        Text(
                            text = "Conserva respaldo recuperable del capítulo original y permite alternar o restaurar después.",
                            style = MaterialTheme.typography.bodySmall,
                            color = kuro.textSecondary
                        )
                    }
                }

                Surface(
                    color = kuro.bgElevated,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, kuro.border, RoundedCornerShape(12.dp))
                        .clickable(onClick = onChooseReadOnceOnly)
                        .padding(12.dp)
                        .testTag("book_choice_read_once")
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            text = "Leer solo esta vez",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = kuro.textPrimary
                        )
                        Text(
                            text = "Traducción temporal en memoria para esta sesión. Se descarta al cambiar de capítulo o cerrar el libro.",
                            style = MaterialTheme.typography.bodySmall,
                            color = kuro.textSecondary
                        )
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Descartar", color = kuro.textMuted)
            }
        }
    )
}
