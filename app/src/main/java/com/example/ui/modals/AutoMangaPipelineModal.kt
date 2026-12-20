package com.example.ui.modals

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
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Flip
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.NavigateNext
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RemoveDone
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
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
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.DiscoveredChapterLink
import com.example.data.model.ReadingDirection
import com.example.data.model.Series
import com.example.data.model.WebSeriesCrawlDraft
import com.example.data.web.WebSeriesCrawler
import com.example.ui.theme.KuroMonoFont
import com.example.ui.theme.LocalKuroColors

enum class AutoMangaPhase {
    INPUT,
    ANALYZING,
    SELECTING,
    FAILED
}

data class AutoMangaDownloaderUiState(
    val isOpen: Boolean = false,
    val inputUrl: String = "",
    val manualMangaPageUrl: String = "",
    val phase: AutoMangaPhase = AutoMangaPhase.INPUT,
    val statusText: String = "",
    val errorText: String? = null,
    val discoveredDraft: WebSeriesCrawlDraft? = null,
    val orderedChapters: List<DiscoveredChapterLink> = emptyList(),
    val title: String = "",
    val author: String = "",
    val direction: ReadingDirection = ReadingDirection.RTL,
    val selectedSeriesId: String? = null,
    val selectedKeys: Set<String> = emptySet(),
    val chapterFilterQuery: String = "",
    val reverseOrder: Boolean = false,
    val rangeFrom: String = "",
    val rangeTo: String = "",
    val isLoadingMorePages: Boolean = false,
    val liveBrowserPilot: Boolean = false,
    val openedFromCurrentPageUrl: String = "",
    val currentChapterMatchedCanonicalUrl: String? = null
) {
    val isAnalyzing: Boolean
        get() = phase == AutoMangaPhase.ANALYZING || isLoadingMorePages
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AutoMangaPipelineModal(
    state: AutoMangaDownloaderUiState,
    seriesList: List<Series>,
    onUrlChange: (String) -> Unit,
    onManualPageUrlChange: (String) -> Unit,
    onDirectionChange: (ReadingDirection) -> Unit,
    onAnalyzeUrl: (String) -> Unit,
    onResolveWithManualPage: (String, String) -> Unit,
    onSearchGoogle: (String) -> Unit,
    onCancelAnalysis: () -> Unit,
    onResetToInput: () -> Unit,
    onTitleChange: (String) -> Unit,
    onAuthorChange: (String) -> Unit,
    onSelectSeries: (String?) -> Unit,
    onChapterFilterChange: (String) -> Unit,
    onToggleChapter: (String) -> Unit,
    onMoveChapterUp: (String) -> Unit = {},
    onMoveChapterDown: (String) -> Unit = {},
    onEditChapterUrl: (oldCanonicalUrl: String, newUrl: String) -> Unit = { _, _ -> },
    onSelectAll: () -> Unit,
    onSelectNone: () -> Unit,
    onInvertSelection: () -> Unit,
    onToggleReverseOrder: () -> Unit,
    onSelectFromCurrentChapterOnly: () -> Unit = {},
    onSelectCurrentChapterSingle: () -> Unit = {},
    onRangeFromChange: (String) -> Unit,
    onRangeToChange: (String) -> Unit,
    onApplyRange: () -> Unit,
    onLoadNextPage: (String) -> Unit,
    onToggleLiveBrowserPilot: (Boolean) -> Unit = {},
    onStartAutoMangaCrawl: (
        draft: WebSeriesCrawlDraft,
        title: String,
        author: String,
        selectedLinks: List<DiscoveredChapterLink>,
        readingDirection: ReadingDirection,
        seriesId: String?,
        useLiveBrowserPilot: Boolean
    ) -> Unit,
    onOpenInBrowser: (String) -> Unit,
    onSwitchToVideoUrl: (() -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val kuro = LocalKuroColors.current
    val clipboard = LocalClipboardManager.current
    var editingChapterTarget by remember { mutableStateOf<DiscoveredChapterLink?>(null) }
    var editingChapterUrlText by remember { mutableStateOf("") }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = kuro.bgSurface,
            shape = RoundedCornerShape(22.dp),
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(10.dp)
                .border(1.dp, kuro.border, RoundedCornerShape(22.dp))
                .testTag("auto_manga_pipeline_dialog")
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(kuro.accentSubtle)
                    ) {
                        Icon(Icons.Default.Collections, contentDescription = null, tint = kuro.accent)
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Descargar manga por enlace",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = kuro.textPrimary
                        )
                        Text(
                            text = "Detección directa y descarga automática en Web",
                            style = MaterialTheme.typography.labelSmall,
                            color = kuro.accent,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .defaultMinSize(48.dp, 48.dp)
                            .testTag("auto_manga_close_btn")
                    ) {
                        Icon(
                            Icons.Default.Close,
                            contentDescription = "Cerrar",
                            tint = kuro.textMuted
                        )
                    }
                }
                HorizontalDivider(color = kuro.border)

                if (onSwitchToVideoUrl != null) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(kuro.bgElevated)
                            .border(1.dp, kuro.border, RoundedCornerShape(14.dp))
                            .padding(4.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 40.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onSwitchToVideoUrl.invoke() }
                                .padding(horizontal = 8.dp, vertical = 6.dp)
                                .testTag("downloader_hub_tab_videos")
                        ) {
                            Icon(Icons.Default.VideoLibrary, null, tint = kuro.textMuted, modifier = Modifier.size(16.dp))
                            Text(
                                text = "Vídeos y más",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Medium,
                                color = kuro.textSecondary,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 40.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(kuro.accentSubtle)
                                .border(1.dp, kuro.accent.copy(alpha = 0.65f), RoundedCornerShape(10.dp))
                                .padding(horizontal = 8.dp, vertical = 6.dp)
                                .testTag("downloader_hub_tab_manga")
                        ) {
                            Icon(Icons.Default.Collections, null, tint = kuro.accent, modifier = Modifier.size(16.dp))
                            Text(
                                text = "Manga por URL",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = kuro.accent,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    HorizontalDivider(color = kuro.border)
                }

                when (state.phase) {
                    AutoMangaPhase.INPUT -> {
                        var showManualOverride by remember {
                            mutableStateOf(state.errorText != null || state.manualMangaPageUrl.isNotBlank())
                        }
                        LaunchedEffect(state.errorText) {
                            if (state.errorText != null) showManualOverride = true
                        }

                        Column(
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .verticalScroll(rememberScrollState())
                                .padding(16.dp)
                        ) {
                            OutlinedTextField(
                                value = state.inputUrl,
                                onValueChange = onUrlChange,
                                label = { Text("Enlace de la serie o capítulo de manga") },
                                placeholder = { Text("https://mangadex.org/title/...") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                keyboardActions = KeyboardActions(
                                    onSearch = {
                                        if (state.inputUrl.isNotBlank()) onAnalyzeUrl(state.inputUrl)
                                    }
                                ),
                                trailingIcon = {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        if (state.inputUrl.isNotEmpty()) {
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
                                            modifier = Modifier
                                                .size(48.dp)
                                                .testTag("auto_manga_paste_btn")
                                        ) {
                                            Icon(Icons.Default.ContentPaste, "Pegar enlace", tint = kuro.accent)
                                        }
                                    }
                                },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("auto_manga_url_input")
                            )

                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                listOf("MangaDex", "Webtoon", "TMO / Olympus", "Asura / Bato", "Capítulo directo").forEach { tag ->
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(kuro.bgElevated)
                                            .border(1.dp, kuro.border, RoundedCornerShape(8.dp))
                                            .padding(horizontal = 8.dp, vertical = 4.dp)
                                    ) {
                                        Text(
                                            text = tag,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = kuro.textSecondary,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                }
                            }

                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                ReadingDirection.entries.forEach { dir ->
                                    val active = state.direction == dir
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(if (active) kuro.accentSubtle else kuro.bgElevated)
                                            .border(
                                                1.dp,
                                                if (active) kuro.accent else kuro.border,
                                                RoundedCornerShape(12.dp)
                                            )
                                            .clickable { onDirectionChange(dir) }
                                            .padding(horizontal = 8.dp, vertical = 8.dp)
                                    ) {
                                        Text(
                                            text = dir.label,
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                            color = if (active) kuro.accent else kuro.textSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }

                            Button(
                                enabled = state.inputUrl.isNotBlank(),
                                onClick = { onAnalyzeUrl(state.inputUrl) },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = kuro.accent,
                                    contentColor = MaterialTheme.colorScheme.onPrimary
                                ),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("auto_manga_analyze_btn")
                            ) {
                                Icon(Icons.Default.Search, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "Analizar enlace en línea",
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            if (!showManualOverride) {
                                TextButton(
                                    onClick = { showManualOverride = true },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("toggle_manual_manga_page_btn")
                                ) {
                                    Icon(Icons.Default.OpenInNew, null, modifier = Modifier.size(16.dp), tint = kuro.textSecondary)
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = "¿Prefieres poner el link de otra página de manga manualmente?",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = kuro.textSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            AnimatedVisibility(visible = showManualOverride) {
                                Surface(
                                    color = kuro.bgElevated,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .border(
                                            1.dp,
                                            if (state.errorText != null) kuro.accent.copy(alpha = 0.55f) else kuro.border,
                                            RoundedCornerShape(14.dp)
                                        )
                                ) {
                                    Column(
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.padding(12.dp)
                                    ) {
                                        Text(
                                            text = "Usar página alternativa de manga",
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = kuro.textPrimary
                                        )
                                        OutlinedTextField(
                                            value = state.manualMangaPageUrl,
                                            onValueChange = onManualPageUrlChange,
                                            label = { Text("Link de página o mirror alternativo") },
                                            placeholder = { Text("https://...") },
                                            singleLine = true,
                                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                                            keyboardActions = KeyboardActions(
                                                onGo = {
                                                    if (state.manualMangaPageUrl.isNotBlank()) {
                                                        onResolveWithManualPage(state.inputUrl, state.manualMangaPageUrl)
                                                    }
                                                }
                                            ),
                                            trailingIcon = {
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    if (state.manualMangaPageUrl.isNotBlank()) {
                                                        IconButton(
                                                            onClick = { onManualPageUrlChange("") },
                                                            modifier = Modifier.size(48.dp)
                                                        ) {
                                                            Icon(Icons.Default.Close, "Limpiar página", tint = kuro.textMuted)
                                                        }
                                                    }
                                                    IconButton(
                                                        onClick = {
                                                            val pasted = runCatching { clipboard.getText()?.text?.trim().orEmpty() }.getOrDefault("")
                                                            if (pasted.isNotBlank()) onManualPageUrlChange(pasted)
                                                        },
                                                        modifier = Modifier
                                                            .size(48.dp)
                                                            .testTag("manual_manga_page_paste_btn")
                                                    ) {
                                                        Icon(Icons.Default.ContentPaste, "Pegar página", tint = kuro.accent)
                                                    }
                                                }
                                            },
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("manual_manga_page_input")
                                        )
                                        Button(
                                            enabled = state.manualMangaPageUrl.isNotBlank(),
                                            onClick = {
                                                onResolveWithManualPage(state.inputUrl, state.manualMangaPageUrl)
                                            },
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = kuro.bgCard,
                                                contentColor = kuro.accent
                                            ),
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(min = 48.dp)
                                                .border(1.dp, kuro.accent.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
                                                .testTag("manual_manga_page_resolve_btn")
                                        ) {
                                            Icon(Icons.Default.CloudDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.width(8.dp))
                                            Text("Usar esta página para descargar", fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                            }

                            val previewGoogleQuery = remember(state.inputUrl) {
                                WebSeriesCrawler.buildWebSearchQueryForMangaUrl(state.inputUrl)
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                OutlinedButton(
                                    onClick = {
                                        val candidateInput = state.inputUrl.ifBlank {
                                            runCatching { clipboard.getText()?.text?.trim().orEmpty() }
                                                .getOrDefault("")
                                                .takeIf { WebSeriesCrawler.normalizeMangaInputUrl(it).isNotBlank() }
                                                .orEmpty()
                                        }
                                        val cleanTarget = WebSeriesCrawler.normalizeMangaInputUrl(candidateInput)
                                        if (cleanTarget.isNotBlank()) {
                                            runCatching { clipboard.setText(AnnotatedString(cleanTarget)) }
                                        }
                                        onSearchGoogle(candidateInput)
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("auto_manga_google_search_btn")
                                ) {
                                    Icon(Icons.Default.Language, contentDescription = null, tint = kuro.accent)
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = "Buscar en Google para descargar",
                                        fontWeight = FontWeight.Bold,
                                        color = kuro.textPrimary
                                    )
                                }
                                Text(
                                    text = "Busca en Google: «$previewGoogleQuery»",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = kuro.textMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 4.dp)
                                )
                            }

                            if (!state.errorText.isNullOrBlank()) {
                                Text(
                                    text = state.errorText,
                                    color = kuro.danger,
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp)
                        ) {
                            OutlinedButton(
                                onClick = onDismiss,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                            ) {
                                Text("Cerrar", maxLines = 1, softWrap = false)
                            }
                        }
                    }

                    AutoMangaPhase.ANALYZING -> {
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
                                    text = state.statusText.ifBlank { "Analizando enlace..." },
                                    style = MaterialTheme.typography.titleSmall,
                                    color = kuro.textPrimary
                                )
                                LinearProgressIndicator(
                                    color = kuro.accent,
                                    trackColor = kuro.bgElevated,
                                    modifier = Modifier.fillMaxWidth(0.8f)
                                )
                            }
                        }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp)
                        ) {
                            OutlinedButton(
                                onClick = onCancelAnalysis,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                            ) {
                                Text("Cancelar", color = kuro.danger, maxLines = 1, softWrap = false)
                            }
                        }
                    }

                    AutoMangaPhase.FAILED -> {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState())
                                .padding(20.dp)
                        ) {
                            Icon(
                                Icons.Default.ErrorOutline,
                                contentDescription = null,
                                tint = kuro.danger,
                                modifier = Modifier.size(48.dp)
                            )
                            Text(
                                text = "No se pudo leer el manga",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = kuro.textPrimary
                            )
                            Text(
                                text = state.errorText ?: "Prueba otra página o ábrelo en el navegador.",
                                style = MaterialTheme.typography.bodySmall,
                                color = kuro.textSecondary
                            )

                            OutlinedTextField(
                                value = state.manualMangaPageUrl,
                                onValueChange = onManualPageUrlChange,
                                label = { Text("Link de otra página de manga") },
                                placeholder = { Text("https://...") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Button(
                                enabled = state.manualMangaPageUrl.isNotBlank(),
                                onClick = { onResolveWithManualPage(state.inputUrl, state.manualMangaPageUrl) },
                                colors = ButtonDefaults.buttonColors(containerColor = kuro.bgElevated, contentColor = kuro.accent),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .border(1.dp, kuro.accent.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                            ) {
                                Text("Usar página alternativa", fontWeight = FontWeight.Bold)
                            }

                            OutlinedButton(
                                onClick = {
                                    val cleanTarget = WebSeriesCrawler.normalizeMangaInputUrl(state.inputUrl)
                                    if (cleanTarget.isNotBlank()) {
                                        runCatching { clipboard.setText(AnnotatedString(cleanTarget)) }
                                    }
                                    onSearchGoogle(state.inputUrl)
                                },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("auto_manga_failed_google_btn")
                            ) {
                                Icon(Icons.Default.Language, contentDescription = null, tint = kuro.accent)
                                Spacer(Modifier.width(8.dp))
                                Text("Buscar en Google para descargar")
                            }

                            OutlinedButton(
                                onClick = {
                                    val target = WebSeriesCrawler.normalizeMangaInputUrl(state.inputUrl)
                                    onDismiss()
                                    onOpenInBrowser(target)
                                },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("auto_manga_open_browser_btn")
                            ) {
                                Icon(Icons.Default.OpenInNew, contentDescription = null, tint = kuro.accent)
                                Spacer(Modifier.width(8.dp))
                                Text("Abrir enlace en Navegador Web")
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                                OutlinedButton(
                                    onClick = onResetToInput,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                                ) {
                                    Text("Cambiar URL", maxLines = 1, softWrap = false)
                                }
                                Button(
                                    onClick = { onAnalyzeUrl(state.inputUrl) },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = kuro.accent,
                                        contentColor = MaterialTheme.colorScheme.onPrimary
                                    ),
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                                ) {
                                    Icon(Icons.Default.Refresh, contentDescription = null)
                                    Spacer(Modifier.width(6.dp))
                                    Text("Reintentar", maxLines = 1, softWrap = false)
                                }
                            }
                        }
                    }

                    AutoMangaPhase.SELECTING -> {
                        val draft = state.discoveredDraft ?: return@Surface
                        val orderedChapters = remember(state.orderedChapters, draft.chapters) {
                            state.orderedChapters.ifEmpty { draft.chapters }
                        }
                        val filteredChapters = remember(orderedChapters, state.chapterFilterQuery) {
                            val q = state.chapterFilterQuery.trim().lowercase()
                            if (q.isEmpty()) orderedChapters
                            else orderedChapters.filter {
                                it.title.lowercase().contains(q) ||
                                    it.url.lowercase().contains(q) ||
                                    it.canonicalUrl.lowercase().contains(q) ||
                                    it.discoveryOrder.toString() == q
                            }
                        }
                        val selectedOrdered = remember(orderedChapters, state.selectedKeys) {
                            WebSeriesCrawler.buildOrderedDownloadQueue(orderedChapters, state.selectedKeys)
                        }
                        val queueOrderMap = remember(selectedOrdered) {
                            selectedOrdered.withIndex().associate { (pos, item) -> item.canonicalUrl to (pos + 1) }
                        }
                        val lockedCount = remember(orderedChapters) { orderedChapters.count { it.isLocked } }

                        LazyColumn(
                            contentPadding = PaddingValues(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            item {
                                Surface(
                                    color = kuro.bgCard,
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .border(1.dp, kuro.border, RoundedCornerShape(16.dp))
                                ) {
                                    Column(
                                        verticalArrangement = Arrangement.spacedBy(10.dp),
                                        modifier = Modifier.padding(12.dp)
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text(
                                                text = "${draft.siteName} · ${draft.chapters.size} cap.",
                                                fontFamily = KuroMonoFont,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = kuro.accent
                                            )
                                            TextButton(onClick = onResetToInput) {
                                                Text("Otra URL", color = kuro.accentSecondary)
                                            }
                                        }
                                        OutlinedTextField(
                                            value = state.title,
                                            onValueChange = onTitleChange,
                                            label = { Text("Título del manga") },
                                            singleLine = true,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("auto_manga_title_input")
                                        )
                                        OutlinedTextField(
                                            value = state.author,
                                            onValueChange = onAuthorChange,
                                            label = { Text("Autor / Sitio") },
                                            singleLine = true,
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            modifier = Modifier.horizontalScroll(rememberScrollState())
                                        ) {
                                            ReadingDirection.entries.forEach { dir ->
                                                val active = state.direction == dir
                                                Box(
                                                    contentAlignment = Alignment.Center,
                                                    modifier = Modifier
                                                        .heightIn(min = 48.dp)
                                                        .clip(RoundedCornerShape(10.dp))
                                                        .background(if (active) kuro.accentSubtle else kuro.bgElevated)
                                                        .border(1.dp, if (active) kuro.accent else kuro.border, RoundedCornerShape(10.dp))
                                                        .clickable { onDirectionChange(dir) }
                                                        .padding(horizontal = 12.dp, vertical = 8.dp)
                                                ) {
                                                    Text(
                                                        text = dir.label,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = if (active) kuro.accent else kuro.textSecondary
                                                    )
                                                }
                                            }
                                        }
                                        if (seriesList.isNotEmpty()) {
                                            Row(
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                modifier = Modifier.horizontalScroll(rememberScrollState())
                                            ) {
                                                Text("Serie:", style = MaterialTheme.typography.labelSmall, color = kuro.textMuted)
                                                val indivActive = state.selectedSeriesId == null
                                                Box(
                                                    contentAlignment = Alignment.Center,
                                                    modifier = Modifier
                                                        .heightIn(min = 40.dp)
                                                        .clip(RoundedCornerShape(8.dp))
                                                        .background(if (indivActive) kuro.accentSubtle else kuro.bgElevated)
                                                        .border(1.dp, if (indivActive) kuro.accent else kuro.border, RoundedCornerShape(8.dp))
                                                        .clickable { onSelectSeries(null) }
                                                        .padding(horizontal = 10.dp, vertical = 6.dp)
                                                ) {
                                                    Text("Individual", style = MaterialTheme.typography.labelSmall, color = if (indivActive) kuro.accent else kuro.textSecondary)
                                                }
                                                seriesList.forEach { ser ->
                                                    val serActive = state.selectedSeriesId == ser.id
                                                    Box(
                                                        contentAlignment = Alignment.Center,
                                                        modifier = Modifier
                                                            .heightIn(min = 40.dp)
                                                            .clip(RoundedCornerShape(8.dp))
                                                            .background(if (serActive) kuro.accentSubtle else kuro.bgElevated)
                                                            .border(1.dp, if (serActive) kuro.accent else kuro.border, RoundedCornerShape(8.dp))
                                                            .clickable { onSelectSeries(ser.id) }
                                                            .padding(horizontal = 10.dp, vertical = 6.dp)
                                                    ) {
                                                        Text(ser.title, style = MaterialTheme.typography.labelSmall, color = if (serActive) kuro.accent else kuro.textSecondary, maxLines = 1)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            item {
                                Surface(
                                    color = kuro.bgCard,
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .border(1.dp, kuro.border, RoundedCornerShape(16.dp))
                                ) {
                                    Column(
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.padding(12.dp)
                                    ) {
                                        OutlinedTextField(
                                            value = state.chapterFilterQuery,
                                            onValueChange = onChapterFilterChange,
                                            placeholder = { Text("Buscar capítulo...") },
                                            leadingIcon = { Icon(Icons.Default.Search, null, tint = kuro.textMuted) },
                                            singleLine = true,
                                            modifier = Modifier.fillMaxWidth()
                                        )

                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            OutlinedButton(
                                                onClick = onSelectAll,
                                                shape = RoundedCornerShape(10.dp),
                                                modifier = Modifier.heightIn(min = 48.dp)
                                            ) {
                                                Icon(Icons.Default.DoneAll, null, tint = kuro.accent, modifier = Modifier.size(16.dp))
                                                Spacer(Modifier.width(4.dp))
                                                Text("Todos", color = kuro.textPrimary)
                                            }
                                            OutlinedButton(
                                                onClick = onSelectNone,
                                                shape = RoundedCornerShape(10.dp),
                                                modifier = Modifier.heightIn(min = 48.dp)
                                            ) {
                                                Icon(Icons.Default.RemoveDone, null, tint = kuro.textSecondary, modifier = Modifier.size(16.dp))
                                                Spacer(Modifier.width(4.dp))
                                                Text("Ninguno", color = kuro.textPrimary)
                                            }
                                            OutlinedButton(
                                                onClick = onInvertSelection,
                                                shape = RoundedCornerShape(10.dp),
                                                modifier = Modifier.heightIn(min = 48.dp)
                                            ) {
                                                Icon(Icons.Default.Flip, null, tint = kuro.infoAccent, modifier = Modifier.size(16.dp))
                                                Spacer(Modifier.width(4.dp))
                                                Text("Invertir", color = kuro.textPrimary)
                                            }
                                            OutlinedButton(
                                                onClick = onToggleReverseOrder,
                                                shape = RoundedCornerShape(10.dp),
                                                modifier = Modifier.heightIn(min = 48.dp)
                                            ) {
                                                Icon(Icons.Default.SwapVert, null, tint = kuro.accentSecondary, modifier = Modifier.size(16.dp))
                                                Spacer(Modifier.width(4.dp))
                                                Text(if (state.reverseOrder) "1 → N" else "N → 1", color = kuro.textPrimary)
                                            }
                                        }

                                        if (state.currentChapterMatchedCanonicalUrl != null) {
                                            Surface(
                                                color = kuro.accentSubtle.copy(alpha = 0.6f),
                                                shape = RoundedCornerShape(12.dp),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .border(1.dp, kuro.accent.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
                                            ) {
                                                Column(
                                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                                    modifier = Modifier.padding(10.dp)
                                                ) {
                                                    Text(
                                                        text = "Detectado desde tu capítulo abierto · Iniciará aquí y seguirá los siguientes.",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = kuro.textPrimary
                                                    )
                                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                        OutlinedButton(
                                                            onClick = onSelectFromCurrentChapterOnly,
                                                            shape = RoundedCornerShape(10.dp),
                                                            modifier = Modifier.weight(1f).heightIn(min = 40.dp)
                                                        ) {
                                                            Text("Desde este cap. →", style = MaterialTheme.typography.labelSmall, color = kuro.accent)
                                                        }
                                                        OutlinedButton(
                                                            onClick = onSelectCurrentChapterSingle,
                                                            shape = RoundedCornerShape(10.dp),
                                                            modifier = Modifier.weight(1f).heightIn(min = 40.dp)
                                                        ) {
                                                            Text("Solo este capítulo", style = MaterialTheme.typography.labelSmall, color = kuro.textPrimary)
                                                        }
                                                    }
                                                }
                                            }
                                        }

                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            OutlinedTextField(
                                                value = state.rangeFrom,
                                                onValueChange = { v -> onRangeFromChange(v.filter { it.isDigit() }) },
                                                label = { Text("Desde #") },
                                                singleLine = true,
                                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                                modifier = Modifier.weight(1f)
                                            )
                                            OutlinedTextField(
                                                value = state.rangeTo,
                                                onValueChange = { v -> onRangeToChange(v.filter { it.isDigit() }) },
                                                label = { Text("Hasta #") },
                                                singleLine = true,
                                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                                modifier = Modifier.weight(1f)
                                            )
                                            Button(
                                                onClick = onApplyRange,
                                                colors = ButtonDefaults.buttonColors(containerColor = kuro.bgElevated),
                                                shape = RoundedCornerShape(10.dp),
                                                modifier = Modifier.heightIn(min = 48.dp)
                                            ) {
                                                Icon(Icons.Default.CheckBox, null, tint = kuro.accent, modifier = Modifier.size(16.dp))
                                                Spacer(Modifier.width(4.dp))
                                                Text("Rango", color = kuro.accent)
                                            }
                                        }

                                         Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(kuro.accentSubtle.copy(alpha = 0.45f))
                                                .border(1.dp, kuro.accent.copy(alpha = 0.25f), RoundedCornerShape(10.dp))
                                                .padding(horizontal = 10.dp, vertical = 8.dp)
                                        ) {
                                            Icon(Icons.Default.SwapVert, null, tint = kuro.accent, modifier = Modifier.size(16.dp))
                                            Text(
                                                text = "Define el orden (↑ / ↓) y qué capítulos incluir. Kuro entrará capítulo a capítulo, reconocerá las imágenes automáticamente y al terminar abrirá la revisión final antes de guardar.",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = kuro.textSecondary
                                            )
                                        }

                                        if (lockedCount > 0) {
                                            Text(
                                                text = "$lockedCount capítulo(s) bloqueado(s)/VIP omitidos.",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = kuro.warning
                                            )
                                        }
                                    }
                                }
                            }

                            items(filteredChapters, key = { it.canonicalUrl }) { ch ->
                                val isSelected = !ch.isLocked && ch.canonicalUrl in state.selectedKeys
                                val queuePos = queueOrderMap[ch.canonicalUrl]
                                val fullIndex = orderedChapters.indexOfFirst { it.canonicalUrl == ch.canonicalUrl }
                                val canMoveUp = fullIndex > 0
                                val canMoveDown = fullIndex >= 0 && fullIndex < orderedChapters.lastIndex
                                Surface(
                                    color = when {
                                        ch.isLocked -> kuro.bgBase.copy(alpha = 0.6f)
                                        isSelected -> kuro.bgCard
                                        else -> kuro.bgSurface
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .border(
                                            1.dp,
                                            if (isSelected) kuro.accent.copy(alpha = 0.55f) else kuro.border,
                                            RoundedCornerShape(12.dp)
                                        )
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable(enabled = !ch.isLocked) {
                                            onToggleChapter(ch.canonicalUrl)
                                        }
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 60.dp)
                                            .padding(start = 10.dp, end = 6.dp, top = 8.dp, bottom = 8.dp)
                                    ) {
                                        Column(
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            modifier = Modifier.width(42.dp)
                                        ) {
                                            Text(
                                                text = if (queuePos != null) "#$queuePos" else "--",
                                                fontFamily = KuroMonoFont,
                                                fontWeight = FontWeight.Bold,
                                                style = MaterialTheme.typography.labelMedium,
                                                color = if (isSelected) kuro.accent else kuro.textMuted
                                            )
                                            if (queuePos != null && queuePos != ch.discoveryOrder) {
                                                Text(
                                                    text = "orig ${ch.discoveryOrder}",
                                                    fontFamily = KuroMonoFont,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = kuro.textMuted
                                                )
                                            }
                                        }
                                        val isCurrentOpenChapter = state.currentChapterMatchedCanonicalUrl == ch.canonicalUrl
                                        Column(
                                            verticalArrangement = Arrangement.spacedBy(2.dp),
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Text(
                                                    text = ch.title,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = if (ch.isLocked) kuro.textMuted else kuro.textPrimary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f, fill = false)
                                                )
                                                if (isCurrentOpenChapter) {
                                                    Text(
                                                        text = "Actual",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        fontWeight = FontWeight.Bold,
                                                        color = kuro.accent
                                                    )
                                                }
                                            }
                                            Text(
                                                text = if (ch.isLocked) ch.lockReason.ifBlank { "VIP / Bloqueado" } else ch.url,
                                                fontFamily = KuroMonoFont,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = if (ch.isLocked) kuro.danger else kuro.infoAccent,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        if (ch.isLocked) {
                                            Icon(Icons.Default.Lock, "Bloqueado", tint = kuro.danger, modifier = Modifier.size(18.dp).padding(end = 8.dp))
                                        } else {
                                            IconButton(
                                                onClick = { onMoveChapterUp(ch.canonicalUrl) },
                                                enabled = canMoveUp,
                                                modifier = Modifier
                                                    .size(40.dp)
                                                    .testTag("auto_manga_ch_up_${ch.discoveryOrder}")
                                            ) {
                                                Icon(
                                                    Icons.Default.KeyboardArrowUp,
                                                    contentDescription = "Subir orden",
                                                    tint = if (canMoveUp) kuro.textPrimary else kuro.textMuted.copy(alpha = 0.35f)
                                                )
                                            }
                                            IconButton(
                                                onClick = { onMoveChapterDown(ch.canonicalUrl) },
                                                enabled = canMoveDown,
                                                modifier = Modifier
                                                    .size(40.dp)
                                                    .testTag("auto_manga_ch_down_${ch.discoveryOrder}")
                                            ) {
                                                Icon(
                                                    Icons.Default.KeyboardArrowDown,
                                                    contentDescription = "Bajar orden",
                                                    tint = if (canMoveDown) kuro.textPrimary else kuro.textMuted.copy(alpha = 0.35f)
                                                )
                                            }
                                            IconButton(
                                                onClick = {
                                                    editingChapterTarget = ch
                                                    editingChapterUrlText = ch.url
                                                },
                                                modifier = Modifier
                                                    .size(40.dp)
                                                    .testTag("auto_manga_ch_edit_url_${ch.discoveryOrder}")
                                            ) {
                                                Icon(
                                                    Icons.Default.Edit,
                                                    contentDescription = "Editar URL",
                                                    tint = kuro.accentSecondary,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                            Checkbox(
                                                checked = isSelected,
                                                onCheckedChange = { onToggleChapter(ch.canonicalUrl) },
                                                colors = CheckboxDefaults.colors(checkedColor = kuro.accent),
                                                modifier = Modifier.testTag("auto_manga_ch_check_${ch.discoveryOrder}")
                                            )
                                        }
                                    }
                                }
                            }

                            if (!draft.nextPageUrl.isNullOrBlank()) {
                                item {
                                    OutlinedButton(
                                        enabled = !state.isLoadingMorePages,
                                        onClick = { onLoadNextPage(draft.nextPageUrl) },
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                    ) {
                                        if (state.isLoadingMorePages) {
                                            CircularProgressIndicator(color = kuro.accent, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                                        } else {
                                            Icon(Icons.Default.NavigateNext, null, tint = kuro.accent)
                                        }
                                        Spacer(Modifier.width(6.dp))
                                        Text(if (state.isLoadingMorePages) "Cargando más capítulos..." else "Cargar página siguiente")
                                    }
                                }
                            }
                        }

                        Surface(
                            color = kuro.bgCard,
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(0.5.dp, kuro.border)
                        ) {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.padding(14.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = "${selectedOrdered.size} de ${orderedChapters.size} en orden",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = if (selectedOrdered.isNotEmpty()) kuro.accent else kuro.textMuted
                                    )
                                    Text(
                                        text = "1 archivo completo (.CBZ)",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = kuro.textSecondary
                                    )
                                }
                                Button(
                                    enabled = selectedOrdered.isNotEmpty() && !state.isLoadingMorePages,
                                    onClick = {
                                        onStartAutoMangaCrawl(
                                            draft,
                                            state.title.trim().ifBlank { draft.seriesTitle },
                                            state.author.trim().ifBlank { draft.author },
                                            selectedOrdered,
                                            state.direction,
                                            state.selectedSeriesId,
                                            state.liveBrowserPilot
                                        )
                                    },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = kuro.accent,
                                        contentColor = MaterialTheme.colorScheme.onPrimary
                                    ),
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 50.dp)
                                        .testTag("auto_manga_start_download_btn")
                                ) {
                                    Icon(Icons.Default.PlayArrow, contentDescription = null)
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = "Iniciar descarga automática (${selectedOrdered.size} cap.)",
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    editingChapterTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { editingChapterTarget = null },
            containerColor = kuro.bgCard,
            title = {
                Text(
                    text = "URL de ${target.title}",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = kuro.textPrimary
                )
            },
            text = {
                OutlinedTextField(
                    value = editingChapterUrlText,
                    onValueChange = { editingChapterUrlText = it },
                    label = { Text("Enlace del capítulo") },
                    placeholder = { Text("https://...") },
                    singleLine = false,
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    enabled = editingChapterUrlText.isNotBlank(),
                    onClick = {
                        onEditChapterUrl(target.canonicalUrl, editingChapterUrlText)
                        editingChapterTarget = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = kuro.accent,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    )
                ) {
                    Text("Guardar URL")
                }
            },
            dismissButton = {
                TextButton(onClick = { editingChapterTarget = null }) {
                    Text("Cancelar", color = kuro.textMuted)
                }
            }
        )
    }
}
