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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RemoveDone
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Translate
import com.example.data.model.ExtractedNovelChapter
import com.example.data.model.SUPPORTED_TRANSLATION_LANGUAGES
import com.example.data.model.Series
import com.example.data.model.WebNovelDraft
import com.example.data.web.TranslationProgress
import com.example.ui.theme.KuroMonoFont
import com.example.ui.theme.LocalKuroColors
import com.example.ui.theme.LocalKuroStrings

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WebNovelCaptureModal(
    draft: WebNovelDraft,
    stagedChapters: List<ExtractedNovelChapter>,
    initialTitle: String,
    initialAuthor: String,
    initialSummary: String,
    initialSeriesId: String?,
    seriesList: List<Series>,
    isCreating: Boolean,
    isTranslating: Boolean = false,
    translationProgress: TranslationProgress? = null,
    onStageAndAddMore: (
        title: String,
        author: String,
        summary: String,
        seriesId: String?,
        chapters: List<ExtractedNovelChapter>
    ) -> Unit,
    onOpenInTextEditor: (
        title: String,
        author: String,
        summary: String,
        seriesId: String?,
        chapters: List<ExtractedNovelChapter>
    ) -> Unit = { _, _, _, _, _ -> },
    onTranslateDraft: (sourceLang: String, targetLang: String) -> Unit = { _, _ -> },
    onCancelTranslate: () -> Unit = {},
    onCreateEpub: (
        title: String,
        author: String,
        summary: String,
        seriesId: String?,
        chapters: List<ExtractedNovelChapter>,
        openAfter: Boolean
    ) -> Unit,
    onDownloadAo3Official: (workId: String, title: String, seriesId: String?, openAfter: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val kuro = LocalKuroColors.current
    val s = LocalKuroStrings.current

    var title by remember(draft.pageUrl, initialTitle) {
        mutableStateOf(initialTitle.trim().ifBlank { draft.title.ifBlank { "Novela Web" } })
    }
    var author by remember(draft.pageUrl, initialAuthor) {
        mutableStateOf(initialAuthor.trim().ifBlank { draft.author.ifBlank { draft.siteName } })
    }
    var summary by remember(draft.pageUrl, initialSummary) {
        mutableStateOf(initialSummary.trim().ifBlank { draft.summary })
    }
    var selectedSeriesId by remember(initialSeriesId) { mutableStateOf(initialSeriesId) }
    var chapters by remember(draft) { mutableStateOf(draft.chapters) }
    var translateTargetLang by remember { mutableStateOf(if (s.isEnglish) "en" else "es") }
    var showTranslateMenu by remember { mutableStateOf(false) }

    val selectedCount = remember(chapters) { chapters.count { it.selected } }
    val totalWords = remember(chapters, stagedChapters) {
        stagedChapters.sumOf { it.wordCount } + chapters.filter { it.selected }.sumOf { it.wordCount }
    }
    val busy = isCreating || isTranslating
    val canBuild = !busy && (selectedCount > 0 || stagedChapters.isNotEmpty())

    Dialog(
        onDismissRequest = { if (!isCreating) onDismiss() },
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
                            enabled = !isCreating,
                            onClick = onDismiss,
                            modifier = Modifier
                                .defaultMinSize(48.dp, 48.dp)
                                .testTag("novel_close_button")
                        ) {
                            Icon(Icons.Default.Close, contentDescription = "Cerrar", tint = kuro.textPrimary)
                        }
                        Column {
                            Text(
                                text = if (s.isEnglish) "Capture Novel / Book (EPUB)" else "Capturar Novela / Libro (EPUB)",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = kuro.textPrimary
                            )
                            val totalChaptersCount = stagedChapters.size + selectedCount
                            Text(
                                text = "${draft.siteName} · $totalChaptersCount cap. ($totalWords palabras)",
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
                    if (draft.isProtectedOrLocked && !draft.protectionReason.isNullOrBlank()) {
                        item {
                            Surface(
                                color = kuro.danger.copy(alpha = 0.12f),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(1.dp, kuro.danger.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                            ) {
                                Row(
                                    verticalAlignment = Alignment.Top,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.padding(12.dp)
                                ) {
                                    Icon(Icons.Default.Lock, null, tint = kuro.danger, modifier = Modifier.size(20.dp))
                                    Column {
                                        Text(
                                            text = if (s.isEnglish) "Protected or Restricted Content" else "Contenido protegido o restringido",
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = kuro.danger
                                        )
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = draft.protectionReason,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = kuro.textPrimary
                                        )
                                    }
                                }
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
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.padding(14.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(Icons.Default.CloudDownload, null, tint = kuro.accent, modifier = Modifier.size(20.dp))
                                        Text(
                                            text = if (s.isEnglish) {
                                                "Official AO3 EPUB Available (Work #$workId)"
                                            } else {
                                                "Descarga EPUB oficial de AO3 disponible (Obra #$workId)"
                                            },
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = kuro.textPrimary
                                        )
                                    }
                                    Text(
                                        text = if (s.isEnglish) {
                                            "Downloads the complete multi-chapter EPUB directly from Archive of Our Own."
                                        } else {
                                            "Descarga la obra completa con todos sus capítulos directamente en formato EPUB oficial permitido por AO3."
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = kuro.textSecondary
                                    )
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        OutlinedButton(
                                            enabled = !isCreating,
                                            onClick = { onDownloadAo3Official(workId, title, selectedSeriesId, false) },
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .testTag("ao3_official_download_button")
                                        ) {
                                            Text(if (s.isEnglish) "Download EPUB" else "Descargar EPUB", color = kuro.textPrimary, maxLines = 1, softWrap = false)
                                        }
                                        Button(
                                            enabled = !isCreating,
                                            onClick = { onDownloadAo3Official(workId, title, selectedSeriesId, true) },
                                            colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier.heightIn(min = 48.dp)
                                        ) {
                                            Text(if (s.isEnglish) "Download & Read" else "Descargar y leer", maxLines = 1, softWrap = false)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (stagedChapters.isNotEmpty()) {
                        item {
                            Surface(
                                color = kuro.bgCard,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(1.dp, kuro.accent.copy(alpha = 0.4f), RoundedCornerShape(14.dp))
                            ) {
                                Text(
                                    text = if (s.isEnglish) {
                                        "${stagedChapters.size} previously staged chapter(s) will be combined into the final EPUB."
                                    } else {
                                        "Se incluirán ${stagedChapters.size} capítulo(s) ya confirmados anteriormente en el EPUB final."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = kuro.accent,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                        }
                    }

                    // Metadata Card
                    item {
                        Surface(
                            color = kuro.bgCard,
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, kuro.border, RoundedCornerShape(18.dp))
                        ) {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.padding(14.dp)
                            ) {
                                OutlinedTextField(
                                    value = title,
                                    onValueChange = { title = it },
                                    label = { Text(s.captureTitleLabel) },
                                    singleLine = true,
                                    enabled = !isCreating,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                OutlinedTextField(
                                    value = author,
                                    onValueChange = { author = it },
                                    label = { Text(s.captureAuthorLabel) },
                                    singleLine = true,
                                    enabled = !isCreating,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                OutlinedTextField(
                                    value = summary,
                                    onValueChange = { summary = it },
                                    label = { Text(if (s.isEnglish) "Summary / Sinopsis" else "Sinopsis") },
                                    maxLines = 3,
                                    enabled = !isCreating,
                                    modifier = Modifier.fillMaxWidth()
                                )

                                if (seriesList.isNotEmpty()) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier.horizontalScroll(rememberScrollState())
                                    ) {
                                        Text("${s.tabSeries}:", style = MaterialTheme.typography.labelSmall, color = kuro.textMuted)
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(if (selectedSeriesId == null) kuro.accentSubtle else kuro.bgElevated)
                                                .border(1.dp, if (selectedSeriesId == null) kuro.accent else kuro.border, RoundedCornerShape(10.dp))
                                                .clickable(enabled = !isCreating) { selectedSeriesId = null }
                                                .padding(horizontal = 10.dp, vertical = 5.dp)
                                        ) {
                                            Text(
                                                text = if (s.isEnglish) "Standalone" else "Individual",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = if (selectedSeriesId == null) kuro.accent else kuro.textSecondary
                                            )
                                        }
                                        seriesList.forEach { ser ->
                                            val sel = selectedSeriesId == ser.id
                                            Box(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .background(if (sel) kuro.accentSubtle else kuro.bgElevated)
                                                    .border(1.dp, if (sel) kuro.accent else kuro.border, RoundedCornerShape(10.dp))
                                                    .clickable(enabled = !isCreating) { selectedSeriesId = ser.id }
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

                    if (chapters.isNotEmpty()) {
                        item {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                OutlinedButton(
                                    enabled = !busy,
                                    onClick = { chapters = chapters.map { it.copy(selected = true) } },
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Icon(Icons.Default.DoneAll, null, tint = kuro.accent, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(s.captureSelectAll, color = kuro.textPrimary, maxLines = 1, softWrap = false)
                                }
                                OutlinedButton(
                                    enabled = !busy,
                                    onClick = { chapters = chapters.map { it.copy(selected = false) } },
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Icon(Icons.Default.RemoveDone, null, tint = kuro.textSecondary, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(s.captureSelectNone, color = kuro.textPrimary, maxLines = 1, softWrap = false)
                                }
                                Box {
                                    OutlinedButton(
                                        enabled = !busy && selectedCount > 0,
                                        onClick = { showTranslateMenu = true },
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("novel_translate_button")
                                    ) {
                                        Icon(Icons.Default.Translate, null, tint = kuro.accentSecondary, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(if (s.isEnglish) "Translate" else "Traducir", color = kuro.textPrimary, maxLines = 1, softWrap = false)
                                    }
                                    androidx.compose.material3.DropdownMenu(
                                        expanded = showTranslateMenu,
                                        onDismissRequest = { showTranslateMenu = false },
                                        containerColor = kuro.bgCard
                                    ) {
                                        SUPPORTED_TRANSLATION_LANGUAGES.filter { it.code != "auto" }.forEach { lang ->
                                            androidx.compose.material3.DropdownMenuItem(
                                                text = {
                                                    Text(
                                                        text = "Traducir a ${if (s.isEnglish) lang.labelEn else lang.labelEs}",
                                                        color = kuro.textPrimary
                                                    )
                                                },
                                                onClick = {
                                                    translateTargetLang = lang.code
                                                    showTranslateMenu = false
                                                    onTranslateDraft("auto", translateTargetLang)
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (chapters.isEmpty()) {
                        item {
                            Surface(
                                color = kuro.bgCard,
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(1.dp, kuro.border, RoundedCornerShape(16.dp))
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier.padding(20.dp)
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.MenuBook, null, tint = kuro.textMuted, modifier = Modifier.size(34.dp))
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Text(
                                        text = if (s.isEnglish) {
                                            "Open an actual story/chapter page with readable text to extract chapters."
                                        } else {
                                            "Abre una página de lectura de capítulo o la obra completa para extraer el texto."
                                        },
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = kuro.textSecondary
                                    )
                                }
                            }
                        }
                    } else {
                        itemsIndexed(chapters, key = { _, ch -> ch.id }) { idx, ch ->
                            Surface(
                                color = if (ch.selected) kuro.bgCard else kuro.bgSurface.copy(alpha = 0.65f),
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(
                                        1.dp,
                                        if (ch.selected) kuro.accent.copy(alpha = 0.45f) else kuro.border,
                                        RoundedCornerShape(16.dp)
                                    )
                                    .clip(RoundedCornerShape(16.dp))
                                    .clickable(enabled = !isCreating) {
                                        chapters = chapters.mapIndexed { i, item ->
                                            if (i == idx) item.copy(selected = !item.selected) else item
                                        }
                                    }
                            ) {
                                Row(
                                    verticalAlignment = Alignment.Top,
                                    modifier = Modifier.padding(12.dp)
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Text(
                                                text = ch.title,
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = kuro.textPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Text(
                                                text = "${ch.wordCount}w",
                                                fontFamily = KuroMonoFont,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = kuro.accent
                                            )
                                        }
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(
                                            text = ch.plainPreview,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = kuro.textSecondary,
                                            maxLines = 3,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Checkbox(
                                        checked = ch.selected,
                                        enabled = !isCreating,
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

                // Bottom Action Bar
                Surface(
                    color = kuro.bgSurface,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(0.5.dp, kuro.border)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        if (isTranslating) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 10.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.weight(1f)) {
                                    CircularProgressIndicator(color = kuro.accentSecondary, strokeWidth = 2.5.dp, modifier = Modifier.size(18.dp))
                                    Text(
                                        text = translationProgress?.let {
                                            "Traduciendo ${it.currentChapter}/${it.totalChapters} (${it.currentChunk}/${it.totalChunks})..."
                                        } ?: "Traduciendo capítulos...",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = kuro.accentSecondary
                                    )
                                }
                                OutlinedButton(
                                    onClick = onCancelTranslate,
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Text("Cancelar", style = MaterialTheme.typography.labelSmall, color = kuro.danger, maxLines = 1, softWrap = false)
                                }
                            }
                        } else if (isCreating) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.padding(bottom = 10.dp)
                            ) {
                                CircularProgressIndicator(color = kuro.accent, strokeWidth = 2.5.dp, modifier = Modifier.size(18.dp))
                                Text(
                                    text = if (s.isEnglish) "Generating offline EPUB..." else "Generando EPUB sin conexión...",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = kuro.accent
                                )
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(
                                enabled = !busy && selectedCount > 0,
                                onClick = { onStageAndAddMore(title, author, summary, selectedSeriesId, chapters) },
                                shape = RoundedCornerShape(14.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("novel_add_chapter_plus_button")
                            ) {
                                Icon(Icons.Default.Add, null, tint = kuro.accent, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = if (s.isEnglish) "+ Chapter" else "+ Capítulo",
                                    color = kuro.accent,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                            OutlinedButton(
                                enabled = canBuild,
                                onClick = { onOpenInTextEditor(title, author, summary, selectedSeriesId, chapters) },
                                shape = RoundedCornerShape(14.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("novel_open_text_editor_button")
                            ) {
                                Icon(Icons.Default.EditNote, null, tint = kuro.accentSecondary, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = if (s.isEnglish) "Edit Text" else "Editar texto",
                                    color = kuro.textPrimary,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(8.dp))

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            OutlinedButton(
                                enabled = canBuild,
                                onClick = { onCreateEpub(title, author, summary, selectedSeriesId, chapters, false) },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("novel_save_epub_button")
                            ) {
                                Icon(Icons.Default.Save, null, tint = kuro.accent, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(if (s.isEnglish) "Save EPUB" else "Guardar EPUB", color = kuro.textPrimary, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                            }
                            Button(
                                enabled = canBuild,
                                onClick = { onCreateEpub(title, author, summary, selectedSeriesId, chapters, true) },
                                colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("novel_save_and_read_button")
                            ) {
                                Icon(Icons.Default.PlayArrow, null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(s.captureCreateAndReadBtn, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }
    }
}
