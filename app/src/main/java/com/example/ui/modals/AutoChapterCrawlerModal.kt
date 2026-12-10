package com.example.ui.modals

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Add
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
import com.example.data.model.ReadingDirection
import com.example.data.model.SUPPORTED_TRANSLATION_LANGUAGES
import com.example.data.model.Series
import com.example.data.model.WebSeriesCrawlDraft
import com.example.ui.theme.KuroMonoFont
import com.example.ui.theme.LocalKuroColors
import com.example.ui.theme.LocalKuroStrings

@Composable
fun AutoChapterCrawlerModal(
    draft: WebSeriesCrawlDraft,
    seriesList: List<Series>,
    defaultDirection: ReadingDirection,
    isRunning: Boolean,
    progressText: String?,
    batchQueue: List<DiscoveredChapterLink> = emptyList(),
    isLoadingNextPage: Boolean = false,
    onAddSelectionToBatch: (List<DiscoveredChapterLink>) -> Unit = {},
    onRemoveFromBatch: (String) -> Unit = {},
    onClearBatch: () -> Unit = {},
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
        openReaderAfter: Boolean
    ) -> Unit,
    onCancelCrawl: () -> Unit,
    onDismiss: () -> Unit
) {
    val kuro = LocalKuroColors.current
    val s = LocalKuroStrings.current

    var title by remember { mutableStateOf(draft.seriesTitle) }
    var author by remember { mutableStateOf(draft.author) }
    var targetType by remember { mutableStateOf(draft.suggestedType) }
    var direction by remember { mutableStateOf(defaultDirection) }
    var selectedSeriesId by remember { mutableStateOf<String?>(null) }
    var chapters by remember(draft.sourceUrl, draft.chapters) { mutableStateOf(draft.chapters) }

    var translateEnabled by remember { mutableStateOf(false) }
    var translateTargetLang by remember { mutableStateOf(if (s.isEnglish) "en" else "es") }
    var showLangMenu by remember { mutableStateOf(false) }
    var openEditorBeforeSave by remember { mutableStateOf(false) }

    val selectedCount = remember(chapters) { chapters.count { it.selected && !it.isLocked } }
    val lockedCount = remember(chapters) { chapters.count { it.isLocked } }
    val combinedCount = remember(batchQueue, chapters) {
        (batchQueue + chapters.filter { it.selected && !it.isLocked }).distinctBy { it.url }.size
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
                            enabled = !isRunning,
                            onClick = onDismiss,
                            modifier = Modifier.testTag("crawler_close_button")
                        ) {
                            Icon(Icons.Default.Close, "Cerrar", tint = kuro.textPrimary)
                        }
                        Column {
                            Text(
                                text = if (s.isEnglish) "Auto Chapter Detector (URL)" else "Detección Automática de Capítulos",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = kuro.textPrimary
                            )
                            Text(
                                text = "${draft.siteName} · ${chapters.size} detectados · $selectedCount selecc." +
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
                                            text = "Lote acumulado (${batchQueue.size} cap.)",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = kuro.accent
                                        )
                                        TextButton(
                                            enabled = !isRunning && !isLoadingNextPage,
                                            onClick = onClearBatch,
                                            modifier = Modifier.testTag("crawler_clear_batch_button")
                                        ) {
                                            Text("Vaciar lote", color = kuro.danger)
                                        }
                                    }
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier.horizontalScroll(rememberScrollState())
                                    ) {
                                        batchQueue.forEach { item ->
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
                                                    text = "#${item.index} ${item.title}",
                                                    fontFamily = KuroMonoFont,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = kuro.textPrimary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                IconButton(
                                                    enabled = !isRunning,
                                                    onClick = { onRemoveFromBatch(item.url) },
                                                    modifier = Modifier.size(22.dp)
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
                                        text = "Si no necesitas traducir capítulo por capítulo, puedes bajar el EPUB oficial completo de AO3 al instante.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = kuro.textSecondary
                                    )
                                    Button(
                                        enabled = !isRunning,
                                        onClick = { onDownloadAo3Official(workId, title, selectedSeriesId, true) },
                                        colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text("Descargar EPUB oficial AO3 y leer")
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

                                Text("Modo de extracción", style = MaterialTheme.typography.labelSmall, color = kuro.textSecondary)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                    listOf(
                                        CrawlTargetType.NOVEL to Pair("Novela / Texto (EPUB)", Icons.AutoMirrored.Filled.MenuBook),
                                        CrawlTargetType.MANGA to Pair("Manga / Imágenes (CBZ)", Icons.Default.Collections)
                                    ).forEach { (type, pair) ->
                                        val sel = targetType == type
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.Center,
                                            modifier = Modifier
                                                .weight(1f)
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(if (sel) kuro.accentSubtle else kuro.bgElevated)
                                                .border(1.dp, if (sel) kuro.accent else kuro.border, RoundedCornerShape(12.dp))
                                                .clickable(enabled = !isRunning) { targetType = type }
                                                .padding(vertical = 10.dp, horizontal = 8.dp)
                                        ) {
                                            Icon(pair.second, null, tint = if (sel) kuro.accent else kuro.textMuted, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(pair.first, style = MaterialTheme.typography.labelSmall, color = if (sel) kuro.accent else kuro.textPrimary, maxLines = 1)
                                        }
                                    }
                                }

                                if (targetType == CrawlTargetType.MANGA) {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier.horizontalScroll(rememberScrollState())
                                    ) {
                                        ReadingDirection.entries.forEach { dir ->
                                            val sel = direction == dir
                                            Box(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .background(if (sel) kuro.accentSubtle else kuro.bgElevated)
                                                    .border(1.dp, if (sel) kuro.accent else kuro.border, RoundedCornerShape(8.dp))
                                                    .clickable(enabled = !isRunning) { direction = dir }
                                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                                            ) {
                                                Text(dir.label, style = MaterialTheme.typography.labelSmall, color = if (sel) kuro.accent else kuro.textSecondary)
                                            }
                                        }
                                    }
                                } else {
                                    // Translate & Review options for Novel crawl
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
                                    }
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
                                    text = "$lockedCount capítulo(s) marcados como VIP/Pago o restringidos se omitirán automáticamente para respetar la plataforma.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = kuro.textPrimary,
                                    modifier = Modifier.padding(10.dp)
                                )
                            }
                        }
                    }

                    if (chapters.isNotEmpty()) {
                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.horizontalScroll(rememberScrollState())
                                ) {
                                    OutlinedButton(
                                        enabled = !isRunning && !isLoadingNextPage,
                                        onClick = { chapters = chapters.map { if (it.isLocked) it else it.copy(selected = true) } },
                                        shape = RoundedCornerShape(10.dp)
                                    ) {
                                        Icon(Icons.Default.DoneAll, null, tint = kuro.accent, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Todos", color = kuro.textPrimary)
                                    }
                                    OutlinedButton(
                                        enabled = !isRunning && !isLoadingNextPage,
                                        onClick = { chapters = chapters.map { it.copy(selected = false) } },
                                        shape = RoundedCornerShape(10.dp)
                                    ) {
                                        Icon(Icons.Default.RemoveDone, null, tint = kuro.textSecondary, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Ninguno", color = kuro.textPrimary)
                                    }
                                    OutlinedButton(
                                        enabled = !isRunning && !isLoadingNextPage,
                                        onClick = {
                                            chapters = chapters.reversed().mapIndexed { idx, c -> c.copy(index = idx + 1) }
                                        },
                                        shape = RoundedCornerShape(10.dp)
                                    ) {
                                        Icon(Icons.Default.SwapVert, null, tint = kuro.accentSecondary, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Invertir orden", color = kuro.textPrimary)
                                    }
                                }
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    OutlinedButton(
                                        enabled = !isRunning && !isLoadingNextPage && selectedCount > 0,
                                        onClick = {
                                            val curSel = chapters.filter { it.selected && !it.isLocked }
                                            onAddSelectionToBatch(curSel)
                                        },
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("crawler_add_to_batch_button")
                                    ) {
                                        Icon(Icons.Default.Add, null, tint = kuro.accent, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            text = "Añadir al lote (+$selectedCount)",
                                            color = kuro.accent,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    val nextTocUrl = draft.nextPageUrl
                                    if (!nextTocUrl.isNullOrBlank()) {
                                        OutlinedButton(
                                            enabled = !isRunning && !isLoadingNextPage,
                                            onClick = { onLoadNextPage(nextTocUrl) },
                                            shape = RoundedCornerShape(10.dp),
                                            modifier = Modifier
                                                .weight(1f)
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
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    itemsIndexed(chapters, key = { _, c -> c.id }) { idx, ch ->
                        Surface(
                            color = when {
                                ch.isLocked -> kuro.bgSurface.copy(alpha = 0.55f)
                                ch.selected -> kuro.bgCard
                                else -> kuro.bgSurface
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(
                                    1.dp,
                                    if (ch.selected && !ch.isLocked) kuro.accent.copy(alpha = 0.45f) else kuro.border,
                                    RoundedCornerShape(12.dp)
                                )
                                .clip(RoundedCornerShape(12.dp))
                                .clickable(enabled = !isRunning && !ch.isLocked) {
                                    chapters = chapters.mapIndexed { i, item ->
                                        if (i == idx) item.copy(selected = !item.selected) else item
                                    }
                                }
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                Text(
                                    text = "#${idx + 1}",
                                    fontFamily = KuroMonoFont,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (ch.selected) kuro.accent else kuro.textMuted,
                                    modifier = Modifier.width(36.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = ch.title,
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.Medium,
                                        color = if (ch.isLocked) kuro.textMuted else kuro.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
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
                                    Checkbox(
                                        checked = ch.selected,
                                        enabled = !isRunning,
                                        onCheckedChange = { checked ->
                                            chapters = chapters.mapIndexed { i, item ->
                                                if (i == idx) item.copy(selected = checked) else item
                                            }
                                        },
                                        colors = CheckboxDefaults.colors(checkedColor = kuro.accent)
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
                    Column(modifier = Modifier.padding(14.dp)) {
                        if (isRunning) {
                            Text(
                                text = progressText ?: "Procesando capítulos...",
                                style = MaterialTheme.typography.labelMedium,
                                color = kuro.accent,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            LinearProgressIndicator(
                                color = kuro.accent,
                                trackColor = kuro.bgElevated,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            OutlinedButton(
                                onClick = onCancelCrawl,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Cancelar descarga automática", color = kuro.danger)
                            }
                        } else {
                            val selectedLinks = chapters.filter { it.selected && !it.isLocked }
                            Button(
                                enabled = combinedCount > 0 && !isLoadingNextPage,
                                onClick = {
                                    onStartCrawl(
                                        title,
                                        author,
                                        selectedLinks,
                                        targetType,
                                        direction,
                                        selectedSeriesId,
                                        if (targetType == CrawlTargetType.NOVEL && translateEnabled) translateTargetLang else null,
                                        targetType == CrawlTargetType.NOVEL && openEditorBeforeSave,
                                        !(targetType == CrawlTargetType.NOVEL && openEditorBeforeSave)
                                    )
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("crawler_start_download_button")
                            ) {
                                Icon(Icons.Default.PlayArrow, null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (targetType == CrawlTargetType.NOVEL && openEditorBeforeSave) {
                                        "Extraer $combinedCount cap. al Editor"
                                    } else {
                                        "Descargar $combinedCount cap. y abrir"
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
