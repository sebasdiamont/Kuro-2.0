package com.example.ui.modals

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
import androidx.compose.foundation.layout.height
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BookmarkAdded
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.NavigateNext
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RemoveDone
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.CrawlTargetType
import com.example.data.model.DiscoveredChapterLink
import com.example.data.model.DiscoveredChapterStatus
import com.example.data.model.ReadingDirection
import com.example.data.model.SUPPORTED_TRANSLATION_LANGUAGES
import com.example.data.model.SavedCrawlBatch
import com.example.data.model.Series
import com.example.data.model.WebSeriesCrawlDraft
import com.example.ui.theme.KuroMonoFont
import com.example.ui.theme.LocalKuroColors
import com.example.ui.theme.LocalKuroStrings
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import com.example.data.web.WebSeriesCrawler

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AutoChapterCrawlerModal(
    draft: WebSeriesCrawlDraft,
    seriesList: List<Series>,
    defaultDirection: ReadingDirection,
    isRunning: Boolean,
    progressText: String?,
    batchQueue: List<DiscoveredChapterLink> = emptyList(),
    savedBatches: List<SavedCrawlBatch> = emptyList(),
    isLoadingNextPage: Boolean = false,
    onAddSelectionToBatch: (List<DiscoveredChapterLink>) -> Unit = {},
    onRemoveFromBatch: (String) -> Unit = {},
    onClearBatch: () -> Unit = {},
    onSaveNamedBatch: (batchName: String, targetType: CrawlTargetType, chapters: List<DiscoveredChapterLink>) -> Unit = { _, _, _ -> },
    onLoadSavedBatch: (SavedCrawlBatch) -> Unit = {},
    onRenameSavedBatch: (String, String) -> Unit = { _, _ -> },
    onDeleteSavedBatch: (String) -> Unit = {},
    onLoadNextPage: (String) -> Unit = {},
    onDownloadAo3Official: (workId: String, title: String, seriesId: String?, openAfter: Boolean) -> Unit,
    onStartCrawl: (
        title: String,
        author: String,
        selectedLinks: List<DiscoveredChapterLink>,
        targetType: CrawlTargetType,
        readingDirection: ReadingDirection,
        seriesId: String?,
        translateTargetLang: String?,
        openEditorBeforeSave: Boolean,
        openReaderAfter: Boolean,
        useLiveBrowserPilot: Boolean
    ) -> Unit,
    onCancelCrawl: () -> Unit,
    onDismiss: () -> Unit
) {
    val kuro = LocalKuroColors.current
    val s = LocalKuroStrings.current

    var title by remember { mutableStateOf(draft.seriesTitle) }
    var author by remember { mutableStateOf(draft.author) }
    var targetType by remember(draft.sourceUrl) { mutableStateOf(draft.suggestedType) }
    var direction by remember(draft.sourceUrl) { mutableStateOf(defaultDirection) }
    var selectedSeriesId by remember { mutableStateOf<String?>(null) }

    // Canonical-URL keyed selection set for the active TOC page; prevents positional index swaps
    var selectedKeys by remember(draft.sourceUrl, draft.chapters) {
        mutableStateOf(
            draft.chapters
                .filter { !it.isLocked && it.selected }
                .map { it.canonicalUrl }
                .toSet()
        )
    }
    var mutableOrderedChapters by remember(draft.sourceUrl, draft.chapters) {
        mutableStateOf(draft.chapters)
    }
    var editingUrlTarget by remember { mutableStateOf<DiscoveredChapterLink?>(null) }
    var editingUrlText by remember { mutableStateOf("") }
    var reverseDisplayOrder by remember(draft.sourceUrl) { mutableStateOf(false) }
    var statusFilter by remember { mutableStateOf("all") }

    var translateEnabled by remember { mutableStateOf(false) }
    var translateTargetLang by remember { mutableStateOf(if (s.isEnglish) "en" else "es") }
    var showLangMenu by remember { mutableStateOf(false) }
    var openEditorBeforeSave by remember { mutableStateOf(false) }
    var novelLiveBrowserPilot by remember { mutableStateOf(false) }
    var showTranslationConsent by remember { mutableStateOf(false) }
    var showSaveBatchDialog by remember { mutableStateOf(false) }
    var saveBatchName by remember { mutableStateOf("") }
    var renameBatchTarget by remember { mutableStateOf<SavedCrawlBatch?>(null) }
    var showClearBatchConfirm by remember { mutableStateOf(false) }
    var deleteBatchTarget by remember { mutableStateOf<SavedCrawlBatch?>(null) }
    var renameBatchText by remember { mutableStateOf("") }

    val batchKeySet = remember(batchQueue) { batchQueue.map { it.canonicalUrl }.toSet() }
    val orderedBaseChapters = mutableOrderedChapters
    val filteredChapters = remember(orderedBaseChapters, selectedKeys, batchKeySet, statusFilter) {
        orderedBaseChapters.filter { ch ->
            val inBatch = ch.canonicalUrl in batchKeySet
            val isSel = ch.canonicalUrl in selectedKeys
            when (statusFilter) {
                "batch" -> inBatch
                "selected" -> isSel && !ch.isLocked
                "unselected" -> !isSel && !inBatch && !ch.isLocked
                "locked" -> ch.isLocked
                else -> true
            }
        }
    }

    val currentSelectedLinks = remember(orderedBaseChapters, selectedKeys) {
        WebSeriesCrawler.buildOrderedDownloadQueue(orderedBaseChapters, selectedKeys)
    }
    val pendingNewToBatchCount = remember(currentSelectedLinks, batchKeySet) {
        currentSelectedLinks.count { it.canonicalUrl !in batchKeySet }
    }
    val lockedCount = remember(draft.chapters) { draft.chapters.count { it.isLocked } }
    val combinedCount = remember(batchQueue, currentSelectedLinks) {
        (batchQueue + currentSelectedLinks).distinctBy { it.canonicalUrl }.size
    }

    fun launchDownloadPipeline() {
        onStartCrawl(
            title,
            author,
            currentSelectedLinks,
            targetType,
            direction,
            selectedSeriesId,
            if (translateEnabled) translateTargetLang else null,
            openEditorBeforeSave,
            !openEditorBeforeSave,
            (targetType == CrawlTargetType.MANGA) || (targetType == CrawlTargetType.NOVEL && novelLiveBrowserPilot)
        )
    }

    Dialog(
        onDismissRequest = { if (!isRunning) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = kuro.bgBase,
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Header
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(kuro.bgSurface)
                        .border(0.5.dp, kuro.border)
                        .padding(horizontal = 8.dp, vertical = 8.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.testTag("crawler_close_button")
                        ) {
                            Icon(Icons.Default.Close, "Cerrar", tint = kuro.textPrimary)
                        }
                        Column {
                            Text(
                                text = if (s.isEnglish) "Auto Chapter Selector (URL)" else "Selector de Capítulos (URL)",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = kuro.textPrimary
                            )
                            Text(
                                text = "${draft.siteName} · ${draft.chapters.size} detectados · ${currentSelectedLinks.size} selecc." +
                                    if (batchQueue.isNotEmpty()) " · ${batchQueue.size} en lote" else "",
                                fontFamily = KuroMonoFont,
                                style = MaterialTheme.typography.labelSmall,
                                color = kuro.accent
                            )
                        }
                    }
                }

                LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    if (batchQueue.isNotEmpty()) {
                        item {
                            Surface(
                                color = kuro.accentSubtle.copy(alpha = 0.45f),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(1.dp, kuro.accent.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(10.dp)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            text = "Cola acumulada en orden (${batchQueue.size} cap.)",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = kuro.accent
                                        )
                                        TextButton(
                                            enabled = !isRunning && !isLoadingNextPage,
                                            onClick = { showClearBatchConfirm = true },
                                            modifier = Modifier.testTag("crawler_clear_batch_button")
                                        ) {
                                            Text("Vaciar cola", color = kuro.danger)
                                        }
                                    }
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier.horizontalScroll(rememberScrollState())
                                    ) {
                                        batchQueue.forEachIndexed { pos, item ->
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .background(kuro.bgCard)
                                                    .border(1.dp, kuro.border, RoundedCornerShape(10.dp))
                                                    .padding(start = 8.dp, end = 4.dp, top = 4.dp, bottom = 4.dp)
                                            ) {
                                                Text(
                                                    text = "${pos + 1}. ${item.title}",
                                                    fontFamily = KuroMonoFont,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = kuro.textPrimary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                IconButton(
                                                    enabled = !isRunning,
                                                    onClick = { onRemoveFromBatch(item.canonicalUrl) },
                                                    modifier = Modifier
                                                        .size(24.dp)
                                                        .testTag("crawler_remove_batch_${pos}")
                                                ) {
                                                    Icon(Icons.Default.Close, "Quitar del lote", tint = kuro.textMuted, modifier = Modifier.size(13.dp))
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Persistent Saved Batches Card (save / restore / rename / delete)
                    item {
                        val seriesBatches = remember(savedBatches, draft.sourceUrl) {
                            val normSource = com.example.data.web.CrawlBatchStore.normalizeSourceKey(draft.sourceUrl)
                            val matching = savedBatches.filter {
                                com.example.data.web.CrawlBatchStore.normalizeSourceKey(it.sourceUrl) == normSource
                            }
                            if (matching.isNotEmpty()) matching else savedBatches.take(6)
                        }
                        Surface(
                            color = kuro.bgCard,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, kuro.border, RoundedCornerShape(14.dp))
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(12.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Icon(Icons.Default.Bookmark, null, tint = kuro.accentSecondary, modifier = Modifier.size(16.dp))
                                        Text(
                                            text = "Lotes guardados (${seriesBatches.size})",
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = kuro.textPrimary
                                        )
                                    }
                                    OutlinedButton(
                                        enabled = combinedCount > 0 && !isRunning,
                                        onClick = {
                                            saveBatchName = "Lote ${seriesBatches.size + 1} ($combinedCount cap.)"
                                            showSaveBatchDialog = true
                                        },
                                        shape = RoundedCornerShape(10.dp),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                        modifier = Modifier.testTag("crawler_save_named_batch_btn")
                                    ) {
                                        Icon(Icons.Default.Add, null, tint = kuro.accent, modifier = Modifier.size(14.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Guardar lote", style = MaterialTheme.typography.labelSmall, color = kuro.accent)
                                    }
                                }
                                if (seriesBatches.isEmpty()) {
                                    Text(
                                        text = "Guarda lotes seleccionados en disco para reanudarlos más tarde sin límite de capítulos.",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = kuro.textMuted
                                    )
                                } else {
                                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        seriesBatches.forEach { batch ->
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .background(kuro.bgElevated)
                                                    .border(1.dp, kuro.border, RoundedCornerShape(10.dp))
                                                    .clickable(enabled = !isRunning) { onLoadSavedBatch(batch) }
                                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(batch.name, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = kuro.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                    Text("${batch.seriesTitle} · ${batch.chapters.size} cap.", style = MaterialTheme.typography.labelSmall, color = kuro.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                }
                                                IconButton(
                                                    onClick = {
                                                        renameBatchTarget = batch
                                                        renameBatchText = batch.name
                                                    },
                                                    modifier = Modifier.size(30.dp)
                                                ) {
                                                    Icon(Icons.Default.Edit, "Renombrar lote", tint = kuro.textMuted, modifier = Modifier.size(15.dp))
                                                }
                                                IconButton(
                                                    onClick = { deleteBatchTarget = batch },
                                                    modifier = Modifier.size(48.dp)
                                                ) {
                                                    Icon(Icons.Default.DeleteOutline, "Eliminar lote", tint = kuro.danger, modifier = Modifier.size(16.dp))
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (!draft.warningMessage.isNullOrBlank()) {
                        item {
                            Surface(
                                color = kuro.bgCard,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(1.dp, kuro.accent.copy(alpha = 0.4f), RoundedCornerShape(14.dp))
                            ) {
                                Text(
                                    text = draft.warningMessage,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = kuro.textSecondary,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                        }
                    }

                    if (!draft.ao3WorkId.isNullOrBlank()) {
                        val workId = draft.ao3WorkId
                        item {
                            Surface(
                                color = kuro.accentSubtle.copy(alpha = 0.55f),
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(1.dp, kuro.accent.copy(alpha = 0.5f), RoundedCornerShape(16.dp))
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(12.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Icon(Icons.Default.CloudDownload, null, tint = kuro.accent, modifier = Modifier.size(18.dp))
                                        Text(
                                            text = "AO3 EPUB oficial directo (Obra #$workId)",
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = kuro.textPrimary
                                        )
                                    }
                                    Text(
                                        text = if (translateEnabled) {
                                            "Como activaste la traducción, se procesará capítulo a capítulo para traducir antes de generar el EPUB."
                                        } else {
                                            "Sin traducción activa puedes bajar el EPUB oficial de AO3 completo al instante."
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = kuro.textSecondary
                                    )
                                    if (!translateEnabled) {
                                        Button(
                                            enabled = !isRunning,
                                            onClick = { onDownloadAo3Official(workId, title, selectedSeriesId, true) },
                                            colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                                            shape = RoundedCornerShape(10.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("crawler_ao3_official_button")
                                        ) {
                                            Text("Descargar EPUB oficial AO3 y leer")
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Work Config Card
                    item {
                        Surface(
                            color = kuro.bgCard,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, kuro.border, RoundedCornerShape(16.dp))
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(14.dp)) {
                                OutlinedTextField(
                                    value = title,
                                    onValueChange = { title = it },
                                    label = { Text(s.captureTitleLabel) },
                                    singleLine = true,
                                    enabled = !isRunning,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                OutlinedTextField(
                                    value = author,
                                    onValueChange = { author = it },
                                    label = { Text(s.captureAuthorLabel) },
                                    singleLine = true,
                                    enabled = !isRunning,
                                    modifier = Modifier.fillMaxWidth()
                                )

                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    listOf(
                                        CrawlTargetType.MANGA to "Manga (Imágenes)",
                                        CrawlTargetType.NOVEL to "Novela (EPUB)"
                                    ).forEach { (typeOpt, label) ->
                                        val active = targetType == typeOpt
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = 48.dp)
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(if (active) kuro.accentSubtle else kuro.bgElevated)
                                                .border(1.dp, if (active) kuro.accent else kuro.border, RoundedCornerShape(12.dp))
                                                .clickable(enabled = !isRunning) {
                                                    targetType = typeOpt
                                                    if (typeOpt == CrawlTargetType.MANGA) {
                                                        translateEnabled = false
                                                        openEditorBeforeSave = false
                                                    }
                                                }
                                                .padding(horizontal = 10.dp, vertical = 8.dp)
                                        ) {
                                            Text(
                                                text = label,
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                                color = if (active) kuro.accent else kuro.textSecondary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }

                                if (targetType == CrawlTargetType.MANGA) {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.horizontalScroll(rememberScrollState())
                                    ) {
                                        Text("Lectura:", style = MaterialTheme.typography.labelSmall, color = kuro.textMuted)
                                        ReadingDirection.entries.forEach { dir ->
                                            val active = direction == dir
                                            Box(
                                                contentAlignment = Alignment.Center,
                                                modifier = Modifier
                                                    .heightIn(min = 48.dp)
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .background(if (active) kuro.accentSubtle else kuro.bgElevated)
                                                    .border(1.dp, if (active) kuro.accent else kuro.border, RoundedCornerShape(10.dp))
                                                    .clickable(enabled = !isRunning) { direction = dir }
                                                    .padding(horizontal = 12.dp, vertical = 8.dp)
                                            ) {
                                                Text(
                                                    text = dir.label,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = if (active) kuro.accent else kuro.textSecondary,
                                                    maxLines = 1
                                                )
                                            }
                                        }
                                    }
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
                                        Text(
                                            text = "Modo automático en Web: entra en orden a cada capítulo, captura imágenes y avanza al siguiente.",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = kuro.textMuted
                                        )
                                    }
                                }

                                if (targetType == CrawlTargetType.NOVEL) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                            Icon(Icons.Default.Translate, null, tint = kuro.accent, modifier = Modifier.size(18.dp))
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text("Traducir capítulos al descargar", style = MaterialTheme.typography.bodySmall, color = kuro.textPrimary)
                                        }
                                        Switch(
                                            checked = translateEnabled,
                                            enabled = !isRunning,
                                            onCheckedChange = { translateEnabled = it },
                                            colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = kuro.accent)
                                        )
                                    }
                                }
                                if (translateEnabled) {
                                    Box {
                                        val dstLabel = SUPPORTED_TRANSLATION_LANGUAGES.firstOrNull { it.code == translateTargetLang }?.labelEs ?: translateTargetLang
                                        OutlinedButton(
                                            enabled = !isRunning,
                                            onClick = { showLangMenu = true },
                                            shape = RoundedCornerShape(10.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text("Idioma destino: $dstLabel", color = kuro.accent)
                                        }
                                        DropdownMenu(
                                            expanded = showLangMenu,
                                            onDismissRequest = { showLangMenu = false },
                                            containerColor = kuro.bgCard
                                        ) {
                                            SUPPORTED_TRANSLATION_LANGUAGES.filter { it.code != "auto" }.forEach { lang ->
                                                DropdownMenuItem(
                                                    text = { Text(lang.labelEs, color = kuro.textPrimary) },
                                                    onClick = {
                                                        translateTargetLang = lang.code
                                                        showLangMenu = false
                                                    }
                                                )
                                            }
                                        }
                                    }
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(kuro.infoAccent.copy(alpha = 0.10f))
                                            .border(1.dp, kuro.infoAccent.copy(alpha = 0.28f), RoundedCornerShape(8.dp))
                                            .padding(horizontal = 10.dp, vertical = 6.dp)
                                    ) {
                                        Icon(Icons.Default.Translate, null, tint = kuro.infoAccent, modifier = Modifier.size(14.dp))
                                        Text(
                                            "Traducción agrupada por lotes · extracción paralela y reanudable",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = kuro.textSecondary
                                        )
                                    }
                                }
                                if (targetType == CrawlTargetType.NOVEL) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                            Icon(Icons.Default.EditNote, null, tint = kuro.accentSecondary, modifier = Modifier.size(18.dp))
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text("Abrir en Editor largo antes de guardar", style = MaterialTheme.typography.bodySmall, color = kuro.textPrimary)
                                        }
                                        Switch(
                                            checked = openEditorBeforeSave,
                                            enabled = !isRunning,
                                            onCheckedChange = { openEditorBeforeSave = it },
                                            colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = kuro.accentSecondary)
                                        )
                                    }
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                            Text("Piloto automático en Navegador Web", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium, color = kuro.textPrimary)
                                            Text(
                                                "Entra capítulo a capítulo en pantalla si el sitio bloquea la descarga directa.",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = kuro.textMuted
                                            )
                                        }
                                        Switch(
                                            checked = novelLiveBrowserPilot,
                                            enabled = !isRunning,
                                            onCheckedChange = { novelLiveBrowserPilot = it },
                                            colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = kuro.accent),
                                            modifier = Modifier.testTag("crawler_novel_live_pilot_switch")
                                        )
                                    }
                                }

                                if (seriesList.isNotEmpty()) {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.horizontalScroll(rememberScrollState())
                                    ) {
                                        Text("${s.tabSeries}:", style = MaterialTheme.typography.labelSmall, color = kuro.textMuted)
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(if (selectedSeriesId == null) kuro.accentSubtle else kuro.bgElevated)
                                                .border(1.dp, if (selectedSeriesId == null) kuro.accent else kuro.border, RoundedCornerShape(8.dp))
                                                .clickable(enabled = !isRunning) { selectedSeriesId = null }
                                                .padding(horizontal = 10.dp, vertical = 5.dp)
                                        ) {
                                            Text("Individual", style = MaterialTheme.typography.labelSmall, color = if (selectedSeriesId == null) kuro.accent else kuro.textSecondary)
                                        }
                                        seriesList.forEach { ser ->
                                            val sel = selectedSeriesId == ser.id
                                            Box(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .background(if (sel) kuro.accentSubtle else kuro.bgElevated)
                                                    .border(1.dp, if (sel) kuro.accent else kuro.border, RoundedCornerShape(8.dp))
                                                    .clickable(enabled = !isRunning) { selectedSeriesId = ser.id }
                                                    .padding(horizontal = 10.dp, vertical = 5.dp)
                                            ) {
                                                Text(ser.title, style = MaterialTheme.typography.labelSmall, color = if (sel) kuro.accent else kuro.textSecondary, maxLines = 1)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (lockedCount > 0) {
                        item {
                            Surface(
                                color = kuro.danger.copy(alpha = 0.1f),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(1.dp, kuro.danger.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                            ) {
                                Text(
                                    text = "$lockedCount capítulo(s) VIP/Bloqueados se omitirán automáticamente.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = kuro.textPrimary,
                                    modifier = Modifier.padding(10.dp)
                                )
                            }
                        }
                    }

                    if (draft.chapters.isNotEmpty()) {
                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                // Selection tools row
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    OutlinedButton(
                                        enabled = !isRunning && !isLoadingNextPage,
                                        onClick = {
                                            selectedKeys = orderedBaseChapters
                                                .filter { !it.isLocked }
                                                .map { it.canonicalUrl }
                                                .toSet()
                                        },
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    ) {
                                        Icon(Icons.Default.DoneAll, null, tint = kuro.accent, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Todos", color = kuro.textPrimary, maxLines = 1, softWrap = false)
                                    }
                                    OutlinedButton(
                                        enabled = !isRunning && !isLoadingNextPage,
                                        onClick = { selectedKeys = emptySet() },
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    ) {
                                        Icon(Icons.Default.RemoveDone, null, tint = kuro.textSecondary, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Ninguno", color = kuro.textPrimary, maxLines = 1, softWrap = false)
                                    }
                                    OutlinedButton(
                                        enabled = !isRunning && !isLoadingNextPage,
                                        onClick = {
                                            reverseDisplayOrder = !reverseDisplayOrder
                                            mutableOrderedChapters = mutableOrderedChapters.reversed()
                                        },
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    ) {
                                        Icon(Icons.Default.SwapVert, null, tint = kuro.accentSecondary, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = if (reverseDisplayOrder) "Orden invertido" else "Invertir orden",
                                            color = kuro.textPrimary,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                }

                                // Status filter pills
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    listOf(
                                        "all" to "Todos (${draft.chapters.size})",
                                        "selected" to "Seleccionados (${currentSelectedLinks.size})",
                                        "batch" to "En lote (${draft.chapters.count { it.canonicalUrl in batchKeySet }})",
                                        "unselected" to "Sin marcar",
                                        "locked" to "Bloqueados ($lockedCount)"
                                    ).forEach { (key, label) ->
                                        val active = statusFilter == key
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(if (active) kuro.accentSubtle else kuro.bgElevated)
                                                .border(1.dp, if (active) kuro.accent else kuro.border, RoundedCornerShape(10.dp))
                                                .clickable { statusFilter = key }
                                                .padding(horizontal = 12.dp, vertical = 8.dp)
                                        ) {
                                            Text(
                                                text = label,
                                                style = MaterialTheme.typography.labelMedium,
                                                color = if (active) kuro.accent else kuro.textSecondary,
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                        }
                                    }
                                }

                                // Explicit "Guardar seleccionados y continuar" vs "Siguiente pág."
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    OutlinedButton(
                                        enabled = !isRunning && !isLoadingNextPage && currentSelectedLinks.isNotEmpty(),
                                        onClick = {
                                            onAddSelectionToBatch(currentSelectedLinks)
                                        },
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("crawler_add_to_batch_button")
                                    ) {
                                        Icon(Icons.Default.Add, null, tint = kuro.accent, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            text = if (pendingNewToBatchCount > 0) {
                                                "Guardar selec. (+$pendingNewToBatchCount)"
                                            } else {
                                                "Seleccionados ya en lote"
                                            },
                                            color = kuro.accent,
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    val nextTocUrl = draft.nextPageUrl
                                    if (!nextTocUrl.isNullOrBlank()) {
                                        OutlinedButton(
                                            enabled = !isRunning && !isLoadingNextPage,
                                            onClick = {
                                                if (pendingNewToBatchCount > 0) {
                                                    onAddSelectionToBatch(currentSelectedLinks)
                                                }
                                                onLoadNextPage(nextTocUrl)
                                            },
                                            shape = RoundedCornerShape(10.dp),
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .testTag("crawler_next_page_button")
                                        ) {
                                            if (isLoadingNextPage) {
                                                CircularProgressIndicator(
                                                    color = kuro.accent,
                                                    strokeWidth = 2.dp,
                                                    modifier = Modifier.size(15.dp)
                                                )
                                            } else {
                                                Icon(Icons.Default.NavigateNext, null, tint = kuro.accentSecondary, modifier = Modifier.size(16.dp))
                                            }
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(
                                                text = if (isLoadingNextPage) "Cargando..." else "Siguiente pág.",
                                                color = kuro.textPrimary,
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

                    // Key strictly by canonicalUrl so checkboxes & order NEVER swap on filter/reverse/page switch
                    items(filteredChapters, key = { it.canonicalUrl }) { ch ->
                        val isSelected = !ch.isLocked && ch.canonicalUrl in selectedKeys
                        val isInBatch = ch.canonicalUrl in batchKeySet
                        val orderPosition = remember(orderedBaseChapters, ch.canonicalUrl) {
                            orderedBaseChapters.indexOfFirst { it.canonicalUrl == ch.canonicalUrl }
                        }
                        val badgeLabel = when {
                            ch.isLocked -> "Bloqueado"
                            isInBatch -> "En lote"
                            isSelected -> "Seleccionado"
                            ch.status == DiscoveredChapterStatus.DOWNLOADED -> "Descargado"
                            ch.status == DiscoveredChapterStatus.FAILED -> "Fallido"
                            else -> "Detectado"
                        }
                        val badgeColor = when {
                            ch.isLocked -> kuro.danger
                            isInBatch -> kuro.success
                            isSelected -> kuro.accent
                            ch.status == DiscoveredChapterStatus.FAILED -> kuro.danger
                            else -> kuro.textMuted
                        }

                        Surface(
                            color = when {
                                ch.isLocked -> kuro.bgSurface.copy(alpha = 0.55f)
                                isSelected || isInBatch -> kuro.bgCard
                                else -> kuro.bgSurface
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(
                                    1.dp,
                                    when {
                                        isInBatch -> kuro.success.copy(alpha = 0.45f)
                                        isSelected -> kuro.accent.copy(alpha = 0.45f)
                                        else -> kuro.border
                                    },
                                    RoundedCornerShape(12.dp)
                                )
                                .clip(RoundedCornerShape(12.dp))
                                .clickable(enabled = !isRunning && !ch.isLocked) {
                                    selectedKeys = if (isSelected) {
                                        selectedKeys - ch.canonicalUrl
                                    } else {
                                        selectedKeys + ch.canonicalUrl
                                    }
                                }
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                            ) {
                                Text(
                                    text = "#${if (orderPosition >= 0) orderPosition + 1 else ch.discoveryOrder}",
                                    fontFamily = KuroMonoFont,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = badgeColor,
                                    modifier = Modifier.width(36.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = ch.title,
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.Medium,
                                            color = if (ch.isLocked) kuro.textMuted else kuro.textPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(badgeColor.copy(alpha = 0.14f))
                                                .padding(horizontal = 6.dp, vertical = 2.dp)
                                        ) {
                                            Text(
                                                text = badgeLabel,
                                                fontFamily = KuroMonoFont,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = badgeColor
                                            )
                                        }
                                    }
                                    Text(
                                        text = if (ch.isLocked) ch.lockReason.ifBlank { "VIP / Bloqueado" } else ch.url,
                                        fontFamily = KuroMonoFont,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (ch.isLocked) kuro.danger else kuro.textMuted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (ch.isLocked) {
                                    Icon(Icons.Default.Lock, "Bloqueado", tint = kuro.danger, modifier = Modifier.size(18.dp))
                                } else {
                                    IconButton(
                                        enabled = !isRunning && orderPosition > 0,
                                        onClick = {
                                            mutableOrderedChapters = WebSeriesCrawler.moveChapterOrderUp(
                                                mutableOrderedChapters,
                                                ch.canonicalUrl
                                            )
                                        },
                                        modifier = Modifier.size(34.dp).testTag("crawler_move_up_${orderPosition}")
                                    ) {
                                        Icon(
                                            Icons.Default.KeyboardArrowUp,
                                            "Subir orden",
                                            tint = if (orderPosition > 0) kuro.textSecondary else kuro.border,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    IconButton(
                                        enabled = !isRunning && orderPosition in 0 until orderedBaseChapters.lastIndex,
                                        onClick = {
                                            mutableOrderedChapters = WebSeriesCrawler.moveChapterOrderDown(
                                                mutableOrderedChapters,
                                                ch.canonicalUrl
                                            )
                                        },
                                        modifier = Modifier.size(34.dp).testTag("crawler_move_down_${orderPosition}")
                                    ) {
                                        Icon(
                                            Icons.Default.KeyboardArrowDown,
                                            "Bajar orden",
                                            tint = if (orderPosition in 0 until orderedBaseChapters.lastIndex) kuro.textSecondary else kuro.border,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    IconButton(
                                        enabled = !isRunning,
                                        onClick = {
                                            editingUrlTarget = ch
                                            editingUrlText = ch.url
                                        },
                                        modifier = Modifier.size(34.dp).testTag("crawler_edit_url_${orderPosition}")
                                    ) {
                                        Icon(
                                            Icons.Default.Edit,
                                            "Editar enlace del capítulo",
                                            tint = kuro.accentSecondary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                    if (isInBatch) {
                                        Icon(
                                            imageVector = Icons.Default.BookmarkAdded,
                                            contentDescription = "Guardado en lote",
                                            tint = kuro.success,
                                            modifier = Modifier.size(18.dp).padding(end = 2.dp)
                                        )
                                    }
                                    Checkbox(
                                        checked = isSelected,
                                        enabled = !isRunning,
                                        onCheckedChange = { checked ->
                                            selectedKeys = if (checked) {
                                                selectedKeys + ch.canonicalUrl
                                            } else {
                                                selectedKeys - ch.canonicalUrl
                                            }
                                        },
                                        colors = CheckboxDefaults.colors(checkedColor = kuro.accent),
                                        modifier = Modifier.testTag("chapter_check_${ch.discoveryOrder}")
                                    )
                                }
                            }
                        }
                    }
                }

                // Bottom Bar
                Surface(
                    color = kuro.bgSurface,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(0.5.dp, kuro.border)
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (isRunning) {
                            Text(
                                text = progressText ?: "Procesando capítulos en segundo plano...",
                                style = MaterialTheme.typography.labelMedium,
                                color = kuro.accent,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            LinearProgressIndicator(
                                color = kuro.accent,
                                trackColor = kuro.bgElevated,
                                modifier = Modifier.fillMaxWidth()
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                OutlinedButton(
                                    onClick = onDismiss,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Text("Seguir usando la app", color = kuro.textPrimary, maxLines = 1, softWrap = false)
                                }
                                OutlinedButton(
                                    onClick = onCancelCrawl,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Text("Cancelar tarea", color = kuro.danger, maxLines = 1, softWrap = false)
                                }
                            }
                        } else {
                            Button(
                                enabled = combinedCount > 0 && !isLoadingNextPage,
                                onClick = {
                                    if (translateEnabled) {
                                        showTranslationConsent = true
                                    } else {
                                        launchDownloadPipeline()
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 50.dp)
                                    .testTag("crawler_start_download_button")
                            ) {
                                Icon(Icons.Default.PlayArrow, null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (openEditorBeforeSave) {
                                        "Finalizar selección ($combinedCount) y editar"
                                    } else {
                                        "Finalizar selección y descargar ($combinedCount)"
                                    },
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

    if (showTranslationConsent) {
        val dstLabel = SUPPORTED_TRANSLATION_LANGUAGES.firstOrNull { it.code == translateTargetLang }?.labelEs ?: translateTargetLang
        AlertDialog(
            onDismissRequest = { showTranslationConsent = false },
            containerColor = kuro.bgCard,
            title = {
                Text(
                    text = "Confirmar envío a traducción externa",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = kuro.textPrimary
                )
            },
            text = {
                Text(
                    text = "Para traducir los $combinedCount capítulo(s) a $dstLabel antes de crear el libro EPUB, Kuro Library enviará fragmentos del texto a servicios externos de traducción (Google Translate / MyMemory).\n\n¿Deseas continuar en segundo plano?",
                    style = MaterialTheme.typography.bodySmall,
                    color = kuro.textSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showTranslationConsent = false
                        launchDownloadPipeline()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.accent)
                ) {
                    Text("Aceptar e iniciar")
                }
            },
            dismissButton = {
                TextButton(onClick = { showTranslationConsent = false }) {
                    Text("Cancelar", color = kuro.textMuted)
                }
            }
        )
    }

    if (showSaveBatchDialog) {
        val combinedToSave = remember(batchQueue, currentSelectedLinks) {
            (batchQueue + currentSelectedLinks).distinctBy { it.canonicalUrl }
        }
        AlertDialog(
            onDismissRequest = { showSaveBatchDialog = false },
            containerColor = kuro.bgCard,
            title = { Text("Guardar lote de capítulos", color = kuro.textPrimary, fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = saveBatchName,
                    onValueChange = { saveBatchName = it },
                    label = { Text("Nombre del lote") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onSaveNamedBatch(saveBatchName, targetType, combinedToSave)
                        showSaveBatchDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.accent)
                ) { Text("Guardar") }
            },
            dismissButton = {
                TextButton(onClick = { showSaveBatchDialog = false }) { Text("Cancelar", color = kuro.textMuted) }
            }
        )
    }

    renameBatchTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { renameBatchTarget = null },
            containerColor = kuro.bgCard,
            title = { Text("Renombrar lote", color = kuro.textPrimary) },
            text = {
                OutlinedTextField(
                    value = renameBatchText,
                    onValueChange = { renameBatchText = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onRenameSavedBatch(target.id, renameBatchText)
                        renameBatchTarget = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.accent)
                ) { Text("Guardar") }
            },
            dismissButton = {
                TextButton(onClick = { renameBatchTarget = null }) { Text("Cancelar", color = kuro.textMuted) }
            }
        )
    }

    if (showClearBatchConfirm) {
        AlertDialog(
            onDismissRequest = { showClearBatchConfirm = false },
            containerColor = kuro.bgCard,
            title = { Text("¿Vaciar cola acumulada?", color = kuro.textPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "Se quitarán los ${batchQueue.size} capítulos acumulados de la cola actual.",
                    style = MaterialTheme.typography.bodySmall,
                    color = kuro.textSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showClearBatchConfirm = false
                        onClearBatch()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.danger)
                ) { Text("Vaciar cola") }
            },
            dismissButton = {
                TextButton(onClick = { showClearBatchConfirm = false }) { Text("Cancelar", color = kuro.textMuted) }
            }
        )
    }

    deleteBatchTarget?.let { batch ->
        AlertDialog(
            onDismissRequest = { deleteBatchTarget = null },
            containerColor = kuro.bgCard,
            title = { Text("¿Eliminar lote guardado?", color = kuro.textPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "Se eliminará el lote «${batch.name}» (${batch.chapters.size} capítulos) guardado en disco.",
                    style = MaterialTheme.typography.bodySmall,
                    color = kuro.textSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteSavedBatch(batch.id)
                        deleteBatchTarget = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.danger)
                ) { Text("Eliminar") }
            },
            dismissButton = {
                TextButton(onClick = { deleteBatchTarget = null }) { Text("Cancelar", color = kuro.textMuted) }
            }
        )
    }

    editingUrlTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { editingUrlTarget = null },
            containerColor = kuro.bgCard,
            title = {
                Text(
                    "Enlace de ${target.title}",
                    color = kuro.textPrimary,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Edita la URL que se abrirá automáticamente para extraer las imágenes de este capítulo:",
                        style = MaterialTheme.typography.bodySmall,
                        color = kuro.textSecondary
                    )
                    OutlinedTextField(
                        value = editingUrlText,
                        onValueChange = { editingUrlText = it },
                        label = { Text("URL del capítulo") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("crawler_edit_url_field")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val (updatedChapters, updatedKeys) = WebSeriesCrawler.updateChapterUrlInOrder(
                            chapters = mutableOrderedChapters,
                            selectedKeys = selectedKeys,
                            oldCanonicalUrl = target.canonicalUrl,
                            newRawUrl = editingUrlText
                        )
                        mutableOrderedChapters = updatedChapters
                        selectedKeys = updatedKeys
                        editingUrlTarget = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                    modifier = Modifier.testTag("crawler_edit_url_save")
                ) {
                    Text("Guardar URL")
                }
            },
            dismissButton = {
                TextButton(onClick = { editingUrlTarget = null }) {
                    Text("Cancelar", color = kuro.textMuted)
                }
            }
        )
    }
}


