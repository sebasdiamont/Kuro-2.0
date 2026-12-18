package com.example.ui.modals

import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.compose.rememberLauncherForActivityResult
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
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.DocumentTranslationProvider
import com.example.data.model.MangaItem
import com.example.data.model.SUPPORTED_TRANSLATION_LANGUAGES
import com.example.data.web.DeviceDownloadExporter
import com.example.data.web.KuroBrowserEye
import com.example.data.web.NovelAcquisitionSource
import com.example.data.web.NovelEpubAcquisitionResult
import com.example.ui.theme.LocalKuroColors
import kotlinx.coroutines.launch
import java.io.File

enum class AutoNovelPhase {
    INPUT,
    ACQUIRING_EPUB,
    TRANSLATING_INTERNAL,
    REBUILDING_EPUB,
    COMPLETED,
    FAILED;

    val isRunning: Boolean
        get() = this == ACQUIRING_EPUB || this == TRANSLATING_INTERNAL || this == REBUILDING_EPUB
}

data class AutoNovelDownloaderUiState(
    val isOpen: Boolean = false,
    val novelUrl: String = "",
    val targetLang: String = "es",
    val preferredSource: NovelAcquisitionSource = NovelAcquisitionSource.KURO_UNIVERSAL,
    val translateEnabled: Boolean = false,
    val selectedProvider: DocumentTranslationProvider = DocumentTranslationProvider.GOOGLE_DOCS,
    val phase: AutoNovelPhase = AutoNovelPhase.INPUT,
    val statusText: String = "",
    val progressRatio: Float = 0f,
    val errorText: String? = null,
    val acquired: NovelEpubAcquisitionResult? = null,
    val savedOriginalItem: MangaItem? = null,
    val builtTranslatedItem: MangaItem? = null
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AutoNovelPipelineModal(
    state: AutoNovelDownloaderUiState,
    eyeChallenge: KuroBrowserEye.InteractiveEyeChallenge? = null,
    onUrlChange: (String) -> Unit,
    onSourceChange: (NovelAcquisitionSource) -> Unit,
    onTranslateEnabledChange: (Boolean) -> Unit,
    onProviderChange: (DocumentTranslationProvider) -> Unit,
    onTargetLangChange: (String) -> Unit,
    onStartPipeline: () -> Unit,
    onRetryTranslation: (DocumentTranslationProvider) -> Unit,
    onCancelPipeline: () -> Unit,
    onResetToInput: () -> Unit,
    onReadCreated: (MangaItem) -> Unit,
    onOpenInBrowser: ((String) -> Unit)? = null,
    onStartLiveWebPilot: ((String, String?) -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val kuro = LocalKuroColors.current
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    var exportNotice by remember { mutableStateOf<String?>(null) }

    val safCreateLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/epub+zip")
    ) { destUri ->
        val srcPath = (state.builtTranslatedItem ?: state.savedOriginalItem)?.internalFilePath
        if (destUri != null && !srcPath.isNullOrBlank()) {
            scope.launch {
                runCatching {
                    DeviceDownloadExporter.saveFileToSafUri(context, File(srcPath), destUri)
                }.onSuccess {
                    exportNotice = "EPUB guardado en la carpeta elegida del dispositivo."
                }.onFailure { err ->
                    exportNotice = "No se pudo exportar: ${err.message}"
                }
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = kuro.bgSurface,
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(12.dp)
                .border(1.dp, kuro.border, RoundedCornerShape(20.dp))
                .testTag("auto_novel_pipeline_dialog")
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    Icon(Icons.Default.AutoFixHigh, contentDescription = null, tint = kuro.accent)
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "Motor Universal de Libros y Novelas",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = kuro.textPrimary
                        )
                        Text(
                            "WebNovel, AO3, Wattpad, RoyalRoad, FanFiction y más",
                            style = MaterialTheme.typography.labelSmall,
                            color = kuro.accent
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .defaultMinSize(48.dp, 48.dp)
                            .testTag("auto_novel_close_btn")
                    ) {
                        Icon(
                            Icons.Default.Close,
                            contentDescription = if (state.phase.isRunning) "Minimizar en segundo plano" else "Cerrar",
                            tint = kuro.textMuted
                        )
                    }
                }
                HorizontalDivider(color = kuro.border)

                when (state.phase) {
                    AutoNovelPhase.INPUT -> {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .verticalScroll(rememberScrollState())
                                .padding(16.dp)
                        ) {
                            OutlinedTextField(
                                value = state.novelUrl,
                                onValueChange = onUrlChange,
                                label = { Text("Enlace del libro, novela o capítulo") },
                                placeholder = { Text("https://www.webnovel.com/book/...") },
                                singleLine = true,
                                trailingIcon = {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        if (state.novelUrl.isNotEmpty()) {
                                            IconButton(
                                                onClick = { onUrlChange("") },
                                                modifier = Modifier.size(48.dp)
                                            ) {
                                                Icon(Icons.Default.Close, "Limpiar", tint = kuro.textMuted)
                                            }
                                        }
                                        IconButton(
                                            onClick = {
                                                val clip = runCatching { clipboard.getText()?.text?.trim().orEmpty() }.getOrDefault("")
                                                if (clip.isNotBlank()) onUrlChange(clip)
                                            },
                                            modifier = Modifier.size(48.dp)
                                        ) {
                                            Icon(Icons.Default.ContentPaste, "Pegar enlace", tint = kuro.accent)
                                        }
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("auto_novel_url_input")
                            )

                            Text("Motor de extracción", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = kuro.textPrimary)
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                NovelAcquisitionSource.entries.forEach { src ->
                                    val selected = state.preferredSource == src
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .heightIn(min = 42.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(if (selected) kuro.accentSubtle else kuro.bgElevated)
                                            .border(1.dp, if (selected) kuro.accent else kuro.border, RoundedCornerShape(10.dp))
                                            .clickable { onSourceChange(src) }
                                            .padding(horizontal = 12.dp, vertical = 6.dp)
                                            .testTag("auto_novel_src_${src.id}")
                                    ) {
                                        Text(
                                            text = src.label,
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                            color = if (selected) kuro.accent else kuro.textPrimary,
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(kuro.bgCard)
                                    .border(1.dp, kuro.border, RoundedCornerShape(14.dp))
                                    .padding(horizontal = 14.dp, vertical = 10.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Traducir novela al terminar", fontWeight = FontWeight.SemiBold, color = kuro.textPrimary)
                                    Text(
                                        "Primero descarga el EPUB y luego abre el traductor en pantalla con el archivo ya listo.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = kuro.textSecondary
                                    )
                                }
                                Switch(
                                    checked = state.translateEnabled,
                                    onCheckedChange = onTranslateEnabledChange,
                                    modifier = Modifier.testTag("auto_novel_translate_switch")
                                )
                            }

                            if (state.translateEnabled) {
                                Text("Motor de traducción", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = kuro.textPrimary)
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    DocumentTranslationProvider.entries.forEach { prov ->
                                        val selected = state.selectedProvider == prov
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier
                                                .heightIn(min = 42.dp)
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(if (selected) kuro.accentSubtle else kuro.bgElevated)
                                                .border(1.dp, if (selected) kuro.accent else kuro.border, RoundedCornerShape(10.dp))
                                                .clickable { onProviderChange(prov) }
                                                .padding(horizontal = 12.dp, vertical = 6.dp)
                                        ) {
                                            Text(
                                                text = prov.labelEs,
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                                color = if (selected) kuro.accent else kuro.textPrimary,
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                        }
                                    }
                                }

                                Text("Idioma de destino", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = kuro.textPrimary)
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    SUPPORTED_TRANSLATION_LANGUAGES.filter { it.code != "auto" }.forEach { opt ->
                                        val selected = state.targetLang == opt.code
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier
                                                .heightIn(min = 40.dp)
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(if (selected) kuro.accentSubtle else kuro.bgElevated)
                                                .border(1.dp, if (selected) kuro.accent else kuro.border, RoundedCornerShape(10.dp))
                                                .clickable { onTargetLangChange(opt.code) }
                                                .padding(horizontal = 12.dp, vertical = 6.dp)
                                                .testTag("auto_novel_lang_${opt.code}")
                                        ) {
                                            Text(
                                                text = opt.labelEs,
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                                color = if (selected) kuro.accent else kuro.textPrimary,
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                        }
                                    }
                                }
                            }

                            if (!state.errorText.isNullOrBlank()) {
                                Text(state.errorText, color = kuro.danger, style = MaterialTheme.typography.bodySmall)
                            }
                            if (onStartLiveWebPilot != null && state.novelUrl.isNotBlank()) {
                                OutlinedButton(
                                    onClick = {
                                        onStartLiveWebPilot(
                                            state.novelUrl,
                                            if (state.translateEnabled) state.targetLang else null
                                        )
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("auto_novel_input_live_pilot_btn")
                                ) {
                                    Icon(Icons.Default.Language, contentDescription = null, tint = kuro.accent)
                                    Spacer(Modifier.width(6.dp))
                                    Text("Descargar capítulo a capítulo en Navegador", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp)
                        ) {
                            OutlinedButton(
                                onClick = onDismiss,
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                            ) {
                                Text("Cancelar", maxLines = 1, softWrap = false)
                            }
                            Button(
                                onClick = onStartPipeline,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = kuro.accent,
                                    contentColor = MaterialTheme.colorScheme.onPrimary
                                ),
                                modifier = Modifier
                                    .weight(1.6f)
                                    .heightIn(min = 48.dp)
                                    .testTag("auto_novel_start_btn")
                            ) {
                                Icon(Icons.Default.CloudDownload, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    if (state.translateEnabled) "Descargar y abrir traductor" else "Descargar libro (.epub)",
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    AutoNovelPhase.ACQUIRING_EPUB,
                    AutoNovelPhase.TRANSLATING_INTERNAL,
                    AutoNovelPhase.REBUILDING_EPUB -> {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .padding(24.dp)
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(16.dp)
                            ) {
                                CircularProgressIndicator(color = kuro.accent, modifier = Modifier.size(48.dp))
                                Text(
                                    text = state.statusText.ifBlank { "Procesando..." },
                                    style = MaterialTheme.typography.titleSmall,
                                    color = kuro.textPrimary
                                )
                                if ((state.phase == AutoNovelPhase.ACQUIRING_EPUB || state.phase == AutoNovelPhase.TRANSLATING_INTERNAL) && state.progressRatio > 0f) {
                                    LinearProgressIndicator(
                                        progress = { state.progressRatio },
                                        modifier = Modifier.fillMaxWidth(0.8f),
                                        color = kuro.accent
                                    )
                                    Text(
                                        text = "${(state.progressRatio * 100).toInt().coerceIn(0, 100)}%",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = kuro.accent,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                } else {
                                    LinearProgressIndicator(
                                        modifier = Modifier.fillMaxWidth(0.8f),
                                        color = kuro.accent
                                    )
                                }
                            }
                        }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp)
                        ) {
                            OutlinedButton(
                                onClick = onCancelPipeline,
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                            ) {
                                Text("Cancelar", color = kuro.danger, maxLines = 1, softWrap = false)
                            }
                            Button(
                                onClick = onDismiss,
                                modifier = Modifier
                                    .weight(1.4f)
                                    .heightIn(min = 48.dp)
                                    .testTag("auto_novel_background_btn")
                            ) {
                                Text("Seguir en segundo plano", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }

                    AutoNovelPhase.COMPLETED -> {
                        val finalItem = state.builtTranslatedItem
                        val orig = state.savedOriginalItem
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .padding(20.dp)
                        ) {
                            Icon(Icons.Default.CheckCircle, contentDescription = null, tint = kuro.success, modifier = Modifier.size(56.dp))
                            Text("Proceso completado", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = kuro.textPrimary)
                            Text(state.statusText, style = MaterialTheme.typography.bodyMedium, color = kuro.textSecondary)
                            if (orig != null && finalItem != null && orig.id != finalItem.id) {
                                Text(
                                    "Original conservado: ${orig.title} (${orig.chapters.size} cap.)",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = kuro.accent
                                )
                            }
                            if (state.acquired?.warningMessage != null) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(kuro.warning.copy(alpha = 0.14f))
                                        .padding(10.dp)
                                ) {
                                    Icon(Icons.Default.Warning, contentDescription = null, tint = kuro.warning)
                                    Text(state.acquired.warningMessage, style = MaterialTheme.typography.bodySmall, color = kuro.warning)
                                }
                            }
                            if (!exportNotice.isNullOrBlank()) {
                                Text(exportNotice!!, style = MaterialTheme.typography.bodySmall, color = kuro.success)
                            }
                            Spacer(Modifier.weight(1f))
                            if (finalItem != null && !finalItem.internalFilePath.isNullOrBlank()) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                    OutlinedButton(
                                        onClick = {
                                            val src = File(finalItem.internalFilePath)
                                            val fname = finalItem.originalFilename.ifBlank { "${finalItem.title}.epub" }
                                            scope.launch {
                                                runCatching {
                                                    DeviceDownloadExporter.saveFileToDeviceDownloads(context, src, fname, "application/epub+zip")
                                                }.onSuccess { res ->
                                                    exportNotice = "Guardado en dispositivo: ${res.displayLocation}"
                                                }.onFailure { err ->
                                                    exportNotice = "Error al guardar: ${err.message}"
                                                }
                                            }
                                        },
                                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("auto_novel_export_device_btn")
                                    ) {
                                        Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("En dispositivo (.epub)", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            val fname = finalItem.originalFilename.ifBlank { "${finalItem.title}.epub" }
                                            safCreateLauncher.launch(DeviceDownloadExporter.sanitizeFilename(fname, "novela.epub"))
                                        },
                                        modifier = Modifier.heightIn(min = 48.dp).testTag("auto_novel_export_saf_btn")
                                    ) {
                                        Text("Elegir carpeta", maxLines = 1, softWrap = false)
                                    }
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                                OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                                    Text("Cerrar", maxLines = 1, softWrap = false)
                                }
                                if (finalItem != null) {
                                    Button(
                                        onClick = { onReadCreated(finalItem) },
                                        modifier = Modifier.weight(1.4f).heightIn(min = 48.dp).testTag("auto_novel_read_result_btn")
                                    ) {
                                        Text("Leer ahora", maxLines = 1, softWrap = false)
                                    }
                                }
                            }
                        }
                    }

                    AutoNovelPhase.FAILED -> {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .padding(20.dp)
                        ) {
                            Icon(Icons.Default.ErrorOutline, contentDescription = null, tint = kuro.danger, modifier = Modifier.size(52.dp))
                            Text("El proceso se detuvo", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = kuro.textPrimary)
                            Text(state.errorText ?: "Error inesperado", style = MaterialTheme.typography.bodySmall, color = kuro.danger)
                            if (state.savedOriginalItem != null) {
                                Text(
                                    "Tu EPUB original se guardó en la biblioteca.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = kuro.textSecondary
                                )
                            }
                            Spacer(Modifier.weight(1f))
                            if (state.savedOriginalItem != null) {
                                Button(
                                    onClick = { onRetryTranslation(com.example.data.model.DocumentTranslationProvider.GOOGLE_DOCS) },
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("auto_novel_retry_google_btn")
                                ) {
                                    Icon(Icons.Default.Translate, contentDescription = null)
                                    Spacer(Modifier.width(6.dp))
                                    Text("Reintentar solo traducción", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                                }
                            }
                            if (onStartLiveWebPilot != null && state.novelUrl.isNotBlank()) {
                                Button(
                                    onClick = {
                                        onStartLiveWebPilot(
                                            state.novelUrl,
                                            if (state.translateEnabled) state.targetLang else null
                                        )
                                    },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = kuro.accent,
                                        contentColor = MaterialTheme.colorScheme.onPrimary
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("auto_novel_live_pilot_btn")
                                ) {
                                    Icon(Icons.Default.Language, contentDescription = null)
                                    Spacer(Modifier.width(6.dp))
                                    Text("Descargar capítulo a capítulo en Navegador", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                                }
                            }
                            if (onOpenInBrowser != null && state.novelUrl.isNotBlank()) {
                                OutlinedButton(
                                    onClick = {
                                        val clean = state.novelUrl.trim().let {
                                            if (it.startsWith("http://", true) || it.startsWith("https://", true)) it else "https://$it"
                                        }
                                        onDismiss()
                                        onOpenInBrowser(clean)
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("auto_novel_open_browser_btn")
                                ) {
                                    Icon(Icons.Default.Language, contentDescription = null, tint = kuro.accent)
                                    Spacer(Modifier.width(6.dp))
                                    Text("Abrir enlace en Navegador Web", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                                OutlinedButton(onClick = onResetToInput, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                                    Text("Cambiar URL", maxLines = 1, softWrap = false)
                                }
                                Button(onClick = onStartPipeline, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                                    Icon(Icons.Default.Refresh, contentDescription = null)
                                    Spacer(Modifier.width(6.dp))
                                    Text("Reintentar", maxLines = 1, softWrap = false)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (eyeChallenge != null) {
        KuroBrowserEyeChallengeDialog(challenge = eyeChallenge)
    }
}

@Composable
fun KuroBrowserEyeChallengeDialog(
    challenge: KuroBrowserEye.InteractiveEyeChallenge
) {
    val kuro = LocalKuroColors.current
    var confirming by remember(challenge.id) { mutableStateOf(false) }

    LaunchedEffect(challenge.id) {
        confirming = false
    }

    Dialog(
        onDismissRequest = challenge.onCancel,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = true,
            dismissOnClickOutside = false
        )
    ) {
        Surface(
            color = kuro.bgSurface,
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(8.dp)
                .border(1.dp, kuro.accent.copy(alpha = 0.5f), RoundedCornerShape(20.dp))
                .testTag("kuro_browser_eye_challenge_dialog")
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(kuro.bgCard)
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Visibility,
                        contentDescription = null,
                        tint = kuro.accent
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Vista Directa • ${challenge.siteName}",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = kuro.textPrimary
                        )
                        Text(
                            text = if (challenge.detectedChaptersCount >= 2) {
                                "¡Se detectaron ${challenge.detectedChaptersCount} capítulos! Extrayendo..."
                            } else {
                                challenge.reason
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (challenge.detectedChaptersCount >= 2) kuro.success else kuro.textSecondary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(
                        onClick = { runCatching { challenge.webView.reload() } },
                        modifier = Modifier
                            .defaultMinSize(48.dp, 48.dp)
                            .testTag("kuro_eye_reload_btn")
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = "Recargar página", tint = kuro.textPrimary)
                    }
                    IconButton(
                        onClick = challenge.onCancel,
                        modifier = Modifier
                            .defaultMinSize(48.dp, 48.dp)
                            .testTag("kuro_eye_close_btn")
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "Cancelar verificación", tint = kuro.textMuted)
                    }
                }
                HorizontalDivider(color = kuro.border)

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .background(kuro.bgSurface)
                ) {
                    AndroidView(
                        factory = { ctx ->
                            FrameLayout(ctx).apply {
                                val wv = challenge.webView
                                (wv.parent as? ViewGroup)?.removeView(wv)
                                wv.alpha = 1f
                                wv.visibility = View.VISIBLE
                                wv.translationX = 0f
                                wv.isClickable = true
                                wv.isFocusable = true
                                wv.isFocusableInTouchMode = true
                                wv.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
                                wv.layoutParams = FrameLayout.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.MATCH_PARENT
                                )
                                addView(wv)
                            }
                        },
                        update = { container ->
                            val wv = challenge.webView
                            if (wv.parent !== container) {
                                (wv.parent as? ViewGroup)?.removeView(wv)
                                wv.alpha = 1f
                                wv.visibility = View.VISIBLE
                                wv.isClickable = true
                                wv.isFocusable = true
                                wv.isFocusableInTouchMode = true
                                wv.layoutParams = FrameLayout.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.MATCH_PARENT
                                )
                                container.addView(wv)
                            }
                        },
                        onRelease = { container ->
                            val wv = challenge.webView
                            if (wv.parent === container) {
                                container.removeView(wv)
                            }
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                }

                HorizontalDivider(color = kuro.border)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp)
                ) {
                    OutlinedButton(
                        onClick = challenge.onCancel,
                        enabled = !confirming,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("kuro_eye_cancel_btn")
                    ) {
                        Text("Cancelar", maxLines = 1, softWrap = false)
                    }
                    Button(
                        onClick = {
                            confirming = true
                            challenge.onConfirmSolved()
                        },
                        enabled = !confirming,
                        modifier = Modifier
                            .weight(1.7f)
                            .heightIn(min = 48.dp)
                            .testTag("kuro_eye_confirm_btn")
                    ) {
                        if (confirming) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("Leyendo índice...", maxLines = 1, softWrap = false)
                        } else {
                            Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                if (challenge.detectedChaptersCount >= 2) {
                                    "Extraer (${challenge.detectedChaptersCount} cap.)"
                                } else {
                                    "Ya veo los capítulos — Extraer"
                                },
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
}
