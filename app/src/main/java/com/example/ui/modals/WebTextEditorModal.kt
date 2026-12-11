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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import com.example.data.model.EditableTextChapter
import com.example.data.model.EditableWebBookPayload
import com.example.data.model.SUPPORTED_TRANSLATION_LANGUAGES
import com.example.data.model.Series
import com.example.data.web.TranslationProgress
import com.example.ui.theme.KuroMonoFont
import com.example.ui.theme.LocalKuroColors
import com.example.ui.theme.LocalKuroStrings

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WebTextEditorModal(
    payload: EditableWebBookPayload,
    seriesList: List<Series>,
    isSaving: Boolean,
    isTranslating: Boolean,
    translationProgress: TranslationProgress?,
    onTranslateAll: (EditableWebBookPayload, sourceLang: String, targetLang: String) -> Unit,
    onCancelTranslate: () -> Unit,
    onSave: (EditableWebBookPayload, openAfter: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val kuro = LocalKuroColors.current
    val s = LocalKuroStrings.current

    var title by remember(payload.mangaId, payload.sourceUrl) { mutableStateOf(payload.title) }
    var author by remember(payload.mangaId, payload.sourceUrl) { mutableStateOf(payload.author) }
    var summary by remember(payload.mangaId, payload.sourceUrl) { mutableStateOf(payload.summary) }
    var selectedSeriesId by remember(payload.mangaId, payload.seriesId) { mutableStateOf(payload.seriesId) }
    var chapters by remember(payload.updatedAt, payload.mangaId) {
        mutableStateOf(
            if (payload.chapters.isNotEmpty()) payload.chapters
            else listOf(EditableTextChapter("ch_${System.currentTimeMillis()}", 1, "Capítulo 1", ""))
        )
    }

    LaunchedEffect(payload.updatedAt) {
        title = payload.title
        author = payload.author
        summary = payload.summary
        chapters = payload.chapters
    }

    var activeIndex by remember { mutableIntStateOf(0) }
    val safeIndex = activeIndex.coerceIn(0, (chapters.size - 1).coerceAtLeast(0))
    val activeChapter = chapters.getOrNull(safeIndex)

    var showMetadataSection by remember { mutableStateOf(payload.mangaId == null) }
    var showTranslatePanel by remember { mutableStateOf(false) }
    var sourceLang by remember { mutableStateOf("auto") }
    var targetLang by remember { mutableStateOf(if (s.isEnglish) "en" else "es") }
    var showSrcMenu by remember { mutableStateOf(false) }
    var showDstMenu by remember { mutableStateOf(false) }
    var confirmDeleteChapterIdx by remember { mutableStateOf<Int?>(null) }

    val busy = isSaving || isTranslating

    fun buildCurrentPayload(): EditableWebBookPayload = payload.copy(
        title = title.trim().ifBlank { "Libro Kuro" },
        author = author.trim().ifBlank { "Autor desconocido" },
        summary = summary.trim(),
        seriesId = selectedSeriesId,
        chapters = chapters.mapIndexed { i, c -> c.copy(chapterNumber = i + 1) }
    )

    val totalWords = remember(chapters) {
        chapters.sumOf { ch -> ch.bodyText.trim().split(Regex("\\s+")).count { it.isNotBlank() } }
    }

    Dialog(
        onDismissRequest = { if (!busy) onDismiss() },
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
                // Top Bar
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
                            enabled = !busy,
                            onClick = onDismiss,
                            modifier = Modifier
                                .defaultMinSize(48.dp, 48.dp)
                                .testTag("text_editor_close_button")
                        ) {
                            Icon(Icons.Default.Close, contentDescription = "Cerrar", tint = kuro.textPrimary)
                        }
                        Column {
                            Text(
                                text = if (payload.mangaId != null) {
                                    if (s.isEnglish) "Edit Saved Book / Text" else "Editar Texto y Capítulos"
                                } else {
                                    if (s.isEnglish) "Web Text Editor" else "Editor de Texto Largo"
                                },
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = kuro.textPrimary
                            )
                            Text(
                                text = "${chapters.size} cap. · $totalWords palabras",
                                fontFamily = KuroMonoFont,
                                style = MaterialTheme.typography.labelSmall,
                                color = kuro.accent
                            )
                        }
                    }

                    OutlinedButton(
                        enabled = !busy,
                        onClick = { showTranslatePanel = !showTranslatePanel },
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("editor_toggle_translate_button")
                    ) {
                        Icon(Icons.Default.Translate, null, tint = kuro.accent, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (s.isEnglish) "Translate" else "Traducir", color = kuro.textPrimary, style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
                    }
                }

                // Translation Progress / Panel
                if (isTranslating) {
                    Surface(
                        color = kuro.accentSubtle,
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(0.5.dp, kuro.accent.copy(alpha = 0.45f))
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = translationProgress?.let {
                                        "Traduciendo cap. ${it.currentChapter}/${it.totalChapters} (bloque ${it.currentChunk}/${it.totalChunks})..."
                                    } ?: "Iniciando traducción...",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = kuro.accent,
                                    modifier = Modifier.weight(1f)
                                )
                                OutlinedButton(
                                    onClick = onCancelTranslate,
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Text("Cancelar", style = MaterialTheme.typography.labelSmall, color = kuro.danger, maxLines = 1, softWrap = false)
                                }
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            LinearProgressIndicator(
                                color = kuro.accent,
                                trackColor = kuro.bgCard,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                } else if (showTranslatePanel) {
                    Surface(
                        color = kuro.bgCard,
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(0.5.dp, kuro.border)
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(12.dp)
                        ) {
                            Text(
                                text = "Traducir obra completa por bloques antes de guardar",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = kuro.textPrimary
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Box(modifier = Modifier.weight(1f)) {
                                    val srcLabel = SUPPORTED_TRANSLATION_LANGUAGES.firstOrNull { it.code == sourceLang }
                                        ?.let { if (s.isEnglish) it.labelEn else it.labelEs } ?: sourceLang
                                    OutlinedButton(
                                        onClick = { showSrcMenu = true },
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text("De: $srcLabel", maxLines = 1, overflow = TextOverflow.Ellipsis, color = kuro.textPrimary)
                                    }
                                    DropdownMenu(
                                        expanded = showSrcMenu,
                                        onDismissRequest = { showSrcMenu = false },
                                        containerColor = kuro.bgCard
                                    ) {
                                        SUPPORTED_TRANSLATION_LANGUAGES.forEach { lang ->
                                            DropdownMenuItem(
                                                text = { Text(if (s.isEnglish) lang.labelEn else lang.labelEs, color = kuro.textPrimary) },
                                                onClick = {
                                                    sourceLang = lang.code
                                                    showSrcMenu = false
                                                }
                                            )
                                        }
                                    }
                                }
                                Box(modifier = Modifier.weight(1f)) {
                                    val dstLabel = SUPPORTED_TRANSLATION_LANGUAGES.firstOrNull { it.code == targetLang }
                                        ?.let { if (s.isEnglish) it.labelEn else it.labelEs } ?: targetLang
                                    OutlinedButton(
                                        onClick = { showDstMenu = true },
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text("A: $dstLabel", maxLines = 1, overflow = TextOverflow.Ellipsis, color = kuro.accent)
                                    }
                                    DropdownMenu(
                                        expanded = showDstMenu,
                                        onDismissRequest = { showDstMenu = false },
                                        containerColor = kuro.bgCard
                                    ) {
                                        SUPPORTED_TRANSLATION_LANGUAGES.filter { it.code != "auto" }.forEach { lang ->
                                            DropdownMenuItem(
                                                text = { Text(if (s.isEnglish) lang.labelEn else lang.labelEs, color = kuro.textPrimary) },
                                                onClick = {
                                                    targetLang = lang.code
                                                    showDstMenu = false
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                            Button(
                                onClick = {
                                    showTranslatePanel = false
                                    onTranslateAll(buildCurrentPayload(), sourceLang, targetLang)
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("editor_run_translation_button")
                            ) {
                                Icon(Icons.Default.Translate, null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Traducir ${chapters.size} capítulo(s) ahora", maxLines = 1, softWrap = false)
                            }
                        }
                    }
                }

                // Scrollable Body: Collapsible Metadata + Chapter Strip + Long Text Editor
                Column(
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(14.dp)
                ) {
                    // Collapsible Metadata Accordion
                    Surface(
                        color = kuro.bgCard,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, kuro.border, RoundedCornerShape(16.dp))
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { showMetadataSection = !showMetadataSection }
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = title.ifBlank { "Sin título" },
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = kuro.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${author.ifBlank { "Autor desconocido" }} · Metadatos",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = kuro.textSecondary
                                    )
                                }
                                Icon(
                                    imageVector = if (showMetadataSection) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                    contentDescription = "Metadatos",
                                    tint = kuro.textMuted
                                )
                            }

                            if (showMetadataSection) {
                                Spacer(modifier = Modifier.height(10.dp))
                                OutlinedTextField(
                                    value = title,
                                    onValueChange = { title = it },
                                    label = { Text(s.captureTitleLabel) },
                                    singleLine = true,
                                    enabled = !busy,
                                    modifier = Modifier.fillMaxWidth().testTag("editor_book_title_input")
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                OutlinedTextField(
                                    value = author,
                                    onValueChange = { author = it },
                                    label = { Text(s.captureAuthorLabel) },
                                    singleLine = true,
                                    enabled = !busy,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                OutlinedTextField(
                                    value = summary,
                                    onValueChange = { summary = it },
                                    label = { Text("Sinopsis / Notas") },
                                    maxLines = 3,
                                    enabled = !busy,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                if (seriesList.isNotEmpty()) {
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.horizontalScroll(rememberScrollState())
                                    ) {
                                        Text("Serie:", style = MaterialTheme.typography.labelSmall, color = kuro.textMuted)
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(if (selectedSeriesId == null) kuro.accentSubtle else kuro.bgElevated)
                                                .border(1.dp, if (selectedSeriesId == null) kuro.accent else kuro.border, RoundedCornerShape(8.dp))
                                                .clickable(enabled = !busy) { selectedSeriesId = null }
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
                                                    .clickable(enabled = !busy) { selectedSeriesId = ser.id }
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

                    // Chapters Selector Bar
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.horizontalScroll(rememberScrollState())
                    ) {
                        chapters.forEachIndexed { idx, ch ->
                            val selected = idx == safeIndex
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (selected) kuro.accent else kuro.bgCard)
                                    .border(1.dp, if (selected) kuro.accent else kuro.border, RoundedCornerShape(10.dp))
                                    .clickable(enabled = !busy) { activeIndex = idx }
                                    .padding(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                Text(
                                    text = "${idx + 1}. ${ch.title.ifBlank { "Cap. ${idx + 1}" }}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (selected) androidx.compose.ui.graphics.Color.White else kuro.textPrimary,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        OutlinedButton(
                            enabled = !busy,
                            onClick = {
                                val nextNum = chapters.size + 1
                                val newCh = EditableTextChapter(
                                    id = "ed_ch_${System.currentTimeMillis()}_$nextNum",
                                    chapterNumber = nextNum,
                                    title = "Capítulo $nextNum",
                                    bodyText = ""
                                )
                                chapters = chapters + newCh
                                activeIndex = chapters.lastIndex
                            },
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            modifier = Modifier.heightIn(min = 48.dp).testTag("editor_add_chapter_button")
                        ) {
                            Icon(Icons.Default.Add, null, tint = kuro.accent, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Capítulo", color = kuro.accent, style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
                        }
                    }

                    // Active Chapter Editor Card
                    if (activeChapter != null) {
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
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    OutlinedTextField(
                                        value = activeChapter.title,
                                        onValueChange = { newTitle ->
                                            chapters = chapters.mapIndexed { i, c ->
                                                if (i == safeIndex) c.copy(title = newTitle) else c
                                            }
                                        },
                                        label = { Text("Título del capítulo ${safeIndex + 1}") },
                                        singleLine = true,
                                        enabled = !busy,
                                        modifier = Modifier.weight(1f)
                                    )

                                    IconButton(
                                        enabled = !busy && safeIndex > 0,
                                        onClick = {
                                            val list = chapters.toMutableList()
                                            val item = list.removeAt(safeIndex)
                                            list.add(safeIndex - 1, item)
                                            chapters = list
                                            activeIndex = safeIndex - 1
                                        },
                                        modifier = Modifier.defaultMinSize(48.dp, 48.dp)
                                    ) {
                                        Icon(Icons.Default.ArrowUpward, "Subir capítulo", tint = kuro.textSecondary)
                                    }

                                    IconButton(
                                        enabled = !busy && safeIndex < chapters.lastIndex,
                                        onClick = {
                                            val list = chapters.toMutableList()
                                            val item = list.removeAt(safeIndex)
                                            list.add(safeIndex + 1, item)
                                            chapters = list
                                            activeIndex = safeIndex + 1
                                        },
                                        modifier = Modifier.defaultMinSize(48.dp, 48.dp)
                                    ) {
                                        Icon(Icons.Default.ArrowDownward, "Bajar capítulo", tint = kuro.textSecondary)
                                    }

                                    IconButton(
                                        enabled = !busy && chapters.size > 1,
                                        onClick = { confirmDeleteChapterIdx = safeIndex },
                                        modifier = Modifier.defaultMinSize(48.dp, 48.dp)
                                    ) {
                                        Icon(Icons.Default.Delete, "Eliminar capítulo", tint = kuro.danger)
                                    }
                                }

                                // Quick Text Tools (clean clutter / split by marker)
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    OutlinedButton(
                                        enabled = !busy,
                                        onClick = {
                                            val cleaned = activeChapter.bodyText
                                                .lines()
                                                .map { it.trim() }
                                                .filterNot { line ->
                                                    line.equals("advertisement", true) ||
                                                        line.equals("sponsored", true) ||
                                                        line.equals("next chapter", true) ||
                                                        line.equals("previous chapter", true)
                                                }
                                                .joinToString("\n")
                                                .replace(Regex("\\n{3,}"), "\n\n")
                                                .trim()
                                            chapters = chapters.mapIndexed { i, c ->
                                                if (i == safeIndex) c.copy(bodyText = cleaned) else c
                                            }
                                        },
                                        shape = RoundedCornerShape(10.dp),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    ) {
                                        Icon(Icons.Default.CleaningServices, null, tint = kuro.accent, modifier = Modifier.size(14.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Limpiar líneas/anuncios", style = MaterialTheme.typography.labelSmall, color = kuro.textPrimary, maxLines = 1, softWrap = false)
                                    }

                                    OutlinedButton(
                                        enabled = !busy && activeChapter.bodyText.length > 200,
                                        onClick = {
                                            val text = activeChapter.bodyText
                                            val mid = text.length / 2
                                            val splitPos = text.indexOf("\n\n", mid).takeIf { it > 0 }
                                                ?: text.lastIndexOf("\n\n", mid).takeIf { it > 0 }
                                                ?: text.indexOf('\n', mid).takeIf { it > 0 }
                                                ?: mid
                                            val firstPart = text.substring(0, splitPos).trim()
                                            val secondPart = text.substring(splitPos).trim()
                                            if (secondPart.isNotBlank()) {
                                                val list = chapters.toMutableList()
                                                list[safeIndex] = activeChapter.copy(bodyText = firstPart)
                                                list.add(
                                                    safeIndex + 1,
                                                    EditableTextChapter(
                                                        id = "ed_split_${System.currentTimeMillis()}",
                                                        chapterNumber = safeIndex + 2,
                                                        title = "Capítulo ${safeIndex + 2}",
                                                        bodyText = secondPart
                                                    )
                                                )
                                                chapters = list
                                                activeIndex = safeIndex + 1
                                            }
                                        },
                                        shape = RoundedCornerShape(10.dp),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    ) {
                                        Icon(Icons.Default.ContentCut, null, tint = kuro.accentSecondary, modifier = Modifier.size(14.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Dividir a la mitad", style = MaterialTheme.typography.labelSmall, color = kuro.textPrimary, maxLines = 1, softWrap = false)
                                    }
                                }

                                val chWords = remember(activeChapter.bodyText) {
                                    activeChapter.bodyText.trim().split(Regex("\\s+")).count { it.isNotBlank() }
                                }
                                Text(
                                    text = "Texto del capítulo ($chWords palabras · ${activeChapter.bodyText.length} caracteres)",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = kuro.textSecondary
                                )

                                OutlinedTextField(
                                    value = activeChapter.bodyText,
                                    onValueChange = { newBody ->
                                        chapters = chapters.mapIndexed { i, c ->
                                            if (i == safeIndex) c.copy(bodyText = newBody) else c
                                        }
                                    },
                                    enabled = !busy,
                                    placeholder = { Text("Escribe o edita el contenido completo del capítulo aquí...") },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 320.dp)
                                        .testTag("editor_chapter_body_input")
                                )
                            }
                        }
                    }
                }

                // Bottom Save Bar
                Surface(
                    color = kuro.bgSurface,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(0.5.dp, kuro.border)
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        if (isSaving) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.padding(bottom = 8.dp)
                            ) {
                                CircularProgressIndicator(color = kuro.accent, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                                Text("Guardando EPUB y copia editable...", style = MaterialTheme.typography.labelMedium, color = kuro.accent)
                            }
                        }
                        val hasContent = chapters.any { it.bodyText.isNotBlank() }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(
                                enabled = !busy && hasContent,
                                onClick = { onSave(buildCurrentPayload(), false) },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("editor_save_epub_button")
                            ) {
                                Icon(Icons.Default.Save, null, tint = kuro.accent, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Guardar EPUB", color = kuro.textPrimary, maxLines = 1, softWrap = false)
                            }
                            Button(
                                enabled = !busy && hasContent,
                                onClick = { onSave(buildCurrentPayload(), true) },
                                colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("editor_save_and_read_button")
                            ) {
                                Icon(Icons.Default.PlayArrow, null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Guardar y leer", maxLines = 1, softWrap = false)
                            }
                        }
                    }
                }
            }
        }

        confirmDeleteChapterIdx?.let { targetIdx ->
            val targetTitle = chapters.getOrNull(targetIdx)?.title ?: "Capítulo ${targetIdx + 1}"
            AlertDialog(
                onDismissRequest = { confirmDeleteChapterIdx = null },
                containerColor = kuro.bgCard,
                title = { Text("¿Eliminar capítulo?", color = kuro.textPrimary, fontWeight = FontWeight.Bold) },
                text = {
                    Text(
                        "Se eliminará «$targetTitle» del borrador del libro.",
                        style = MaterialTheme.typography.bodySmall,
                        color = kuro.textSecondary
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            if (chapters.size > 1) {
                                chapters = chapters.filterIndexed { i, _ -> i != targetIdx }
                                activeIndex = (targetIdx - 1).coerceAtLeast(0)
                            }
                            confirmDeleteChapterIdx = null
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = kuro.danger)
                    ) { Text("Eliminar") }
                },
                dismissButton = {
                    TextButton(onClick = { confirmDeleteChapterIdx = null }) {
                        Text("Cancelar", color = kuro.textSecondary)
                    }
                }
            )
        }
    }
}
