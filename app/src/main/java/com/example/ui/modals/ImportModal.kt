package com.example.ui.modals

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.FolderCopy
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.AlertDialog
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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.documentfile.provider.DocumentFile
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.data.model.ImportItemStatus
import com.example.data.model.ImportQueueItem
import com.example.data.model.LocalBookChapterDraft
import com.example.data.model.LocalMangaChapterDraft
import com.example.data.model.ReadingDirection
import com.example.data.model.Series
import com.example.data.model.StorageType
import com.example.data.web.WebTextStorage
import com.example.ui.theme.KuroMonoFont
import com.example.ui.theme.LocalKuroColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class StudioTab(val label: String) {
    IMPORT("Importar"),
    CREATE_MANGA("Crear Manga"),
    CREATE_EPUB("Crear Libro")
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ImportModal(
    defaultStrategy: String,
    isImporting: Boolean,
    queue: List<ImportQueueItem>,
    targetSeriesTitle: String?,
    seriesList: List<Series> = emptyList(),
    defaultDirection: ReadingDirection = ReadingDirection.WEBTOON,
    isCreating: Boolean = false,
    createProgress: Pair<Int, Int>? = null,
    onPickFiles: (StorageType) -> Unit,
    onPickFolder: (StorageType) -> Unit,
    onCreateLocalManga: (
        title: String,
        author: String,
        readingDirection: ReadingDirection,
        seriesId: String?,
        chapters: List<LocalMangaChapterDraft>,
        openAfter: Boolean
    ) -> Unit = { _, _, _, _, _, _ -> },
    onCreateLocalEpub: (
        title: String,
        author: String,
        summary: String,
        seriesId: String?,
        chapters: List<LocalBookChapterDraft>,
        openAfter: Boolean
    ) -> Unit = { _, _, _, _, _, _ -> },
    onDismiss: () -> Unit
) {
    val kuro = LocalKuroColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var activeTab by remember { mutableStateOf(StudioTab.IMPORT) }
    var strategy by remember(defaultStrategy) {
        mutableStateOf(if (defaultStrategy == "reference") StorageType.REFERENCE else StorageType.INTERNAL)
    }

    // --- State for Create Manga ---
    var mangaTitle by remember { mutableStateOf("") }
    var mangaAuthor by remember { mutableStateOf("") }
    var mangaDirection by remember(defaultDirection) { mutableStateOf(defaultDirection) }
    var mangaSeriesId by remember { mutableStateOf<String?>(null) }
    var mangaChapters by remember {
        mutableStateOf(
            listOf(
                LocalMangaChapterDraft(
                    id = "lmc_${System.currentTimeMillis()}_1",
                    chapterNumber = 1,
                    title = "Capítulo 1",
                    imageUris = emptyList()
                )
            )
        )
    }
    var targetChapterIdForPicker by remember { mutableStateOf<String?>(null) }

    val pickChapterImagesLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris: List<Uri> ->
        val chId = targetChapterIdForPicker
        if (chId != null && uris.isNotEmpty()) {
            uris.forEach { u ->
                runCatching {
                    context.contentResolver.takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
            }
            val uriStrings = uris.map { it.toString() }
            mangaChapters = mangaChapters.map { ch ->
                if (ch.id == chId) ch.copy(imageUris = (ch.imageUris + uriStrings).distinct()) else ch
            }
        }
        targetChapterIdForPicker = null
    }

    val pickChapterFolderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri: Uri? ->
        val chId = targetChapterIdForPicker
        targetChapterIdForPicker = null
        if (chId != null && treeUri != null) {
            scope.launch {
                val foundUris = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.takePersistableUriPermission(treeUri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    collectImagesFromTree(context, treeUri)
                }
                if (foundUris.isNotEmpty()) {
                    mangaChapters = mangaChapters.map { ch ->
                        if (ch.id == chId) ch.copy(imageUris = (ch.imageUris + foundUris).distinct()) else ch
                    }
                }
            }
        }
    }

    // --- State for Create Book / EPUB ---
    var bookTitle by remember { mutableStateOf("") }
    var bookAuthor by remember { mutableStateOf("") }
    var bookSummary by remember { mutableStateOf("") }
    var bookSeriesId by remember { mutableStateOf<String?>(null) }
    var bookChapters by remember {
        mutableStateOf(
            listOf(
                LocalBookChapterDraft(
                    id = "lbc_${System.currentTimeMillis()}_1",
                    chapterNumber = 1,
                    title = "Capítulo 1",
                    bodyText = ""
                )
            )
        )
    }
    var activeBookChapterIdx by remember { mutableIntStateOf(0) }
    var confirmDeleteMangaChapterIdx by remember { mutableStateOf<Int?>(null) }
    var confirmDeleteBookChapterIdx by remember { mutableStateOf<Int?>(null) }

    val importBookTextFilesLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris: List<Uri> ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        scope.launch {
            val loaded = withContext(Dispatchers.IO) {
                uris.mapNotNull { uri -> readTextDocumentAsChapter(context, uri) }
            }
            if (loaded.isNotEmpty()) {
                val existingNonEmpty = bookChapters.filter { it.bodyText.isNotBlank() }
                val merged = (existingNonEmpty + loaded).mapIndexed { idx, ch ->
                    ch.copy(chapterNumber = idx + 1)
                }
                bookChapters = merged
                activeBookChapterIdx = (existingNonEmpty.size).coerceIn(0, (merged.size - 1).coerceAtLeast(0))
                if (bookTitle.isBlank()) {
                    bookTitle = loaded.first().title
                }
            }
        }
    }

    val busy = isImporting || isCreating

    Dialog(
        onDismissRequest = { if (!busy) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(kuro.bgBase)
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            // Header
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(kuro.bgSurface)
                    .padding(horizontal = 16.dp, vertical = 10.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Estudio Kuro: Importar y Crear",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = kuro.textPrimary
                    )
                    Text(
                        text = if (targetSeriesTitle != null) {
                            "Serie vinculada: $targetSeriesTitle"
                        } else {
                            "Importa archivos o arma tu propio Manga (.cbz) y Libro (.epub)"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = kuro.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(
                    enabled = !busy,
                    onClick = onDismiss,
                    modifier = Modifier
                        .defaultMinSize(48.dp, 48.dp)
                        .testTag("import_close_button")
                ) {
                    Icon(Icons.Default.Close, "Cerrar", tint = kuro.textMuted)
                }
            }
            HorizontalDivider(thickness = 0.75.dp, color = kuro.borderSubtle)

            // 3-Tab Switcher (Architectural Underline Strip)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(kuro.bgSurface)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp)
                ) {
                    StudioTab.entries.forEach { tab ->
                        val selected = activeTab == tab
                        val icon = when (tab) {
                            StudioTab.IMPORT -> Icons.Default.UploadFile
                            StudioTab.CREATE_MANGA -> Icons.Default.Collections
                            StudioTab.CREATE_EPUB -> Icons.AutoMirrored.Filled.MenuBook
                        }
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .clickable(enabled = !busy) { activeTab = tab }
                                .testTag("studio_tab_${tab.name.lowercase()}")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 6.dp, vertical = 12.dp)
                            ) {
                                Icon(
                                    imageVector = icon,
                                    contentDescription = null,
                                    tint = if (selected) kuro.accent else kuro.textMuted,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                                Text(
                                    text = tab.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (selected) kuro.textPrimary else kuro.textSecondary,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(0.78f)
                                    .height(2.5.dp)
                                    .background(if (selected) kuro.accent else Color.Transparent)
                            )
                        }
                    }
                }
                HorizontalDivider(thickness = 0.75.dp, color = kuro.borderSubtle)
            }

            if (isCreating) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(kuro.bgElevated)
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                ) {
                    val prog = createProgress
                    Text(
                        text = if (prog != null && prog.second > 0) {
                            "Empaquetando ${prog.first} de ${prog.second} páginas..."
                        } else {
                            "Generando archivo en Kuro Library..."
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = kuro.accent
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    if (prog != null && prog.second > 0) {
                        LinearProgressIndicator(
                            progress = { (prog.first.toFloat() / prog.second.toFloat()).coerceIn(0f, 1f) },
                            color = kuro.accent,
                            trackColor = kuro.border,
                            modifier = Modifier.fillMaxWidth()
                        )
                    } else {
                        LinearProgressIndicator(
                            color = kuro.accent,
                            trackColor = kuro.border,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            when (activeTab) {
                StudioTab.IMPORT -> {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .verticalScroll(rememberScrollState())
                            .padding(16.dp)
                    ) {
                        Text("Estrategia de almacenamiento", style = MaterialTheme.typography.labelLarge, color = kuro.textPrimary)
                        Spacer(modifier = Modifier.height(8.dp))

                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                            StrategyOptionCard(
                                title = "Copia Interna",
                                subtitle = "Duplica el archivo en Kuro. Nunca se pierde si mueves el original.",
                                icon = Icons.Default.FolderCopy,
                                selected = strategy == StorageType.INTERNAL,
                                onClick = { strategy = StorageType.INTERNAL },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("strategy_internal")
                            )
                            StrategyOptionCard(
                                title = "Referencia",
                                subtitle = "Usa el archivo en su carpeta actual. Ocupa casi 0 MB extra.",
                                icon = Icons.Default.Link,
                                selected = strategy == StorageType.REFERENCE,
                                onClick = { strategy = StorageType.REFERENCE },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("strategy_reference")
                            )
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                            Button(
                                enabled = !busy,
                                onClick = { onPickFiles(strategy) },
                                colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("import_pick_files_button")
                            ) {
                                Icon(Icons.Default.UploadFile, null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Elegir Archivos", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                            }
                            OutlinedButton(
                                enabled = !busy,
                                onClick = { onPickFolder(strategy) },
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("import_pick_folder_button")
                            ) {
                                Icon(Icons.Default.CreateNewFolder, null, tint = kuro.accent, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Carpeta", color = kuro.textPrimary, maxLines = 1, softWrap = false)
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = "Formatos soportados — Libros: EPUB, PDF, DOCX, DOC, ODT, FB2, HTML, TXT, MD, RTF · Manga: CBZ, CBR, CB7, ZIP, RAR, 7Z, imágenes (JPG, PNG, WEBP, AVIF, HEIC, GIF, BMP) o carpetas.",
                            style = MaterialTheme.typography.bodySmall,
                            color = kuro.textMuted
                        )

                        if (queue.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(16.dp))
                            Text(
                                text = "Cola de importación (${queue.size})",
                                style = MaterialTheme.typography.labelLarge,
                                fontFamily = KuroMonoFont,
                                color = kuro.textPrimary
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Surface(
                                color = kuro.bgCard,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(0.75.dp, kuro.border, RoundedCornerShape(12.dp))
                            ) {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    queue.forEachIndexed { qIdx, item ->
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                                        ) {
                                            when (item.status) {
                                                ImportItemStatus.PENDING, ImportItemStatus.PROCESSING ->
                                                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = kuro.accent)
                                                ImportItemStatus.SUCCESS ->
                                                    Icon(Icons.Default.CheckCircle, null, tint = kuro.success, modifier = Modifier.size(18.dp))
                                                ImportItemStatus.ERROR ->
                                                    Icon(Icons.Default.Error, null, tint = kuro.danger, modifier = Modifier.size(18.dp))
                                            }
                                            Spacer(modifier = Modifier.width(10.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(item.fileName, style = MaterialTheme.typography.labelMedium, color = kuro.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                if (!item.error.isNullOrBlank()) {
                                                    Text(item.error, style = MaterialTheme.typography.bodySmall, color = kuro.danger)
                                                } else {
                                                    Text(
                                                        text = if (item.status == ImportItemStatus.SUCCESS) "Importado (${item.format.ext.uppercase()})" else "Procesando...",
                                                        fontFamily = KuroMonoFont,
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = kuro.textMuted
                                                    )
                                                }
                                            }
                                        }
                                        if (qIdx < queue.lastIndex) {
                                            HorizontalDivider(thickness = 0.75.dp, color = kuro.borderSubtle)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                StudioTab.CREATE_MANGA -> {
                    val totalPages = remember(mangaChapters) { mangaChapters.sumOf { it.imageUris.size } }
                    val validChapters = remember(mangaChapters) { mangaChapters.filter { it.imageUris.isNotEmpty() } }

                    LazyColumn(
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        item {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(kuro.bgCard)
                                    .border(1.dp, kuro.border, RoundedCornerShape(14.dp))
                                    .padding(12.dp)
                            ) {
                                Text("Información del Manga (.CBZ)", style = MaterialTheme.typography.labelLarge, color = kuro.textPrimary)
                                OutlinedTextField(
                                    value = mangaTitle,
                                    onValueChange = { mangaTitle = it },
                                    label = { Text("Título del Manga / Cómic") },
                                    placeholder = { Text("Ej. Mi Manga Local") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                OutlinedTextField(
                                    value = mangaAuthor,
                                    onValueChange = { mangaAuthor = it },
                                    label = { Text("Autor / Mangaka (opcional)") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Text("Dirección de lectura", style = MaterialTheme.typography.labelMedium, color = kuro.textSecondary)
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    listOf(
                                        ReadingDirection.WEBTOON to "Cascada",
                                        ReadingDirection.RTL to "Manga (RTL)",
                                        ReadingDirection.LTR to "Cómic (LTR)"
                                    ).forEach { (dir, label) ->
                                        val selected = mangaDirection == dir
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier
                                                .heightIn(min = 44.dp)
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(if (selected) kuro.accentSubtle else kuro.bgElevated)
                                                .border(0.75.dp, if (selected) kuro.accent else kuro.border, RoundedCornerShape(8.dp))
                                                .clickable { mangaDirection = dir }
                                                .padding(horizontal = 14.dp, vertical = 10.dp)
                                        ) {
                                            Text(
                                                text = label,
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                                color = if (selected) kuro.accent else kuro.textPrimary,
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                        }
                                    }
                                }
                                if (seriesList.isNotEmpty() && targetSeriesTitle == null) {
                                    Text("Serie (opcional)", style = MaterialTheme.typography.labelMedium, color = kuro.textSecondary)
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.horizontalScroll(rememberScrollState())
                                    ) {
                                        FilterPillChip("Sin serie", mangaSeriesId == null) { mangaSeriesId = null }
                                        seriesList.forEach { ser ->
                                            FilterPillChip(ser.title, mangaSeriesId == ser.id) { mangaSeriesId = ser.id }
                                        }
                                    }
                                }
                            }
                        }

                        item {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "Capítulos (${mangaChapters.size}) · $totalPages págs.",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = kuro.textPrimary,
                                    modifier = Modifier.weight(1f)
                                )
                                OutlinedButton(
                                    enabled = !busy,
                                    onClick = {
                                        val next = mangaChapters.size + 1
                                        mangaChapters = mangaChapters + LocalMangaChapterDraft(
                                            id = "lmc_${System.currentTimeMillis()}_$next",
                                            chapterNumber = next,
                                            title = "Capítulo $next",
                                            imageUris = emptyList()
                                        )
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("studio_add_manga_chapter")
                                ) {
                                    Icon(Icons.Default.Add, null, tint = kuro.accent, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Capítulo", color = kuro.accent, maxLines = 1, softWrap = false)
                                }
                            }
                        }

                        items(mangaChapters.size, key = { idx -> mangaChapters[idx].id }) { idx ->
                            val ch = mangaChapters[idx]
                            Column(
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(kuro.bgCard)
                                    .border(1.dp, kuro.border, RoundedCornerShape(14.dp))
                                    .padding(12.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    OutlinedTextField(
                                        value = ch.title,
                                        onValueChange = { newTitle ->
                                            mangaChapters = mangaChapters.mapIndexed { i, item ->
                                                if (i == idx) item.copy(title = newTitle) else item
                                            }
                                        },
                                        label = { Text("Capítulo ${idx + 1}") },
                                        singleLine = true,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (idx > 0) {
                                        IconButton(
                                            onClick = {
                                                val list = mangaChapters.toMutableList()
                                                val moved = list.removeAt(idx)
                                                list.add(idx - 1, moved)
                                                mangaChapters = list.mapIndexed { n, it -> it.copy(chapterNumber = n + 1) }
                                            },
                                            modifier = Modifier.defaultMinSize(48.dp, 48.dp)
                                        ) {
                                            Icon(Icons.Default.ArrowUpward, "Subir", tint = kuro.textSecondary)
                                        }
                                    }
                                    if (idx < mangaChapters.lastIndex) {
                                        IconButton(
                                            onClick = {
                                                val list = mangaChapters.toMutableList()
                                                val moved = list.removeAt(idx)
                                                list.add(idx + 1, moved)
                                                mangaChapters = list.mapIndexed { n, it -> it.copy(chapterNumber = n + 1) }
                                            },
                                            modifier = Modifier.defaultMinSize(48.dp, 48.dp)
                                        ) {
                                            Icon(Icons.Default.ArrowDownward, "Bajar", tint = kuro.textSecondary)
                                        }
                                    }
                                    if (mangaChapters.size > 1) {
                                        IconButton(
                                            onClick = { confirmDeleteMangaChapterIdx = idx },
                                            modifier = Modifier.defaultMinSize(48.dp, 48.dp)
                                        ) {
                                            Icon(Icons.Default.Delete, "Eliminar capítulo", tint = kuro.danger)
                                        }
                                    }
                                }

                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                    Button(
                                        enabled = !busy,
                                        onClick = {
                                            targetChapterIdForPicker = ch.id
                                            pickChapterImagesLauncher.launch(arrayOf("image/*"))
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                                    ) {
                                        Icon(Icons.Default.AddPhotoAlternate, null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("+ Imágenes", maxLines = 1, softWrap = false)
                                    }
                                    OutlinedButton(
                                        enabled = !busy,
                                        onClick = {
                                            targetChapterIdForPicker = ch.id
                                            pickChapterFolderLauncher.launch(null)
                                        },
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                                    ) {
                                        Icon(Icons.Default.CreateNewFolder, null, tint = kuro.accent, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Carpeta", color = kuro.textPrimary, maxLines = 1, softWrap = false)
                                    }
                                }

                                if (ch.imageUris.isEmpty()) {
                                    Text(
                                        text = "Sin páginas aún. Añade imágenes desde tu galería o carpeta.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = kuro.textMuted
                                    )
                                } else {
                                    Text(
                                        text = "${ch.imageUris.size} páginas (usa ←/→ para reordenar)",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = kuro.textSecondary
                                    )
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .horizontalScroll(rememberScrollState())
                                    ) {
                                        ch.imageUris.forEachIndexed { imgIdx, uriStr ->
                                            Column(
                                                horizontalAlignment = Alignment.CenterHorizontally,
                                                modifier = Modifier
                                                    .width(86.dp)
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .background(kuro.bgElevated)
                                                    .border(1.dp, kuro.border, RoundedCornerShape(10.dp))
                                                    .padding(4.dp)
                                            ) {
                                                Box(modifier = Modifier.fillMaxWidth().height(104.dp)) {
                                                    AsyncImage(
                                                        model = ImageRequest.Builder(context)
                                                            .data(Uri.parse(uriStr))
                                                            .crossfade(true)
                                                            .build(),
                                                        contentDescription = "Página ${imgIdx + 1}",
                                                        contentScale = ContentScale.Crop,
                                                        modifier = Modifier
                                                            .fillMaxSize()
                                                            .clip(RoundedCornerShape(7.dp))
                                                    )
                                                    Box(
                                                        contentAlignment = Alignment.Center,
                                                        modifier = Modifier
                                                            .align(Alignment.TopStart)
                                                            .padding(3.dp)
                                                            .clip(RoundedCornerShape(5.dp))
                                                            .background(kuro.bgBase.copy(alpha = 0.8f))
                                                            .padding(horizontal = 4.dp, vertical = 1.dp)
                                                    ) {
                                                        Text(
                                                            text = "${imgIdx + 1}",
                                                            fontFamily = KuroMonoFont,
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = kuro.textPrimary
                                                        )
                                                    }
                                                    Box(
                                                        contentAlignment = Alignment.Center,
                                                        modifier = Modifier
                                                            .align(Alignment.TopEnd)
                                                            .padding(2.dp)
                                                            .size(20.dp)
                                                            .clip(CircleShape)
                                                            .background(kuro.danger.copy(alpha = 0.9f))
                                                            .clickable {
                                                                val updatedImgs = ch.imageUris.filterIndexed { p, _ -> p != imgIdx }
                                                                mangaChapters = mangaChapters.mapIndexed { ci, item ->
                                                                    if (ci == idx) item.copy(imageUris = updatedImgs) else item
                                                                }
                                                            }
                                                    ) {
                                                        Icon(Icons.Default.Close, "Quitar", tint = kuro.bgBase, modifier = Modifier.size(12.dp))
                                                    }
                                                }
                                                Row(
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    modifier = Modifier.fillMaxWidth().padding(top = 2.dp)
                                                ) {
                                                    Icon(
                                                        Icons.AutoMirrored.Filled.ArrowBack,
                                                        contentDescription = "Mover izquierda",
                                                        tint = if (imgIdx > 0) kuro.textPrimary else kuro.textMuted.copy(alpha = 0.3f),
                                                        modifier = Modifier
                                                            .size(20.dp)
                                                            .clickable(enabled = imgIdx > 0) {
                                                                val mutable = ch.imageUris.toMutableList()
                                                                val item = mutable.removeAt(imgIdx)
                                                                mutable.add(imgIdx - 1, item)
                                                                mangaChapters = mangaChapters.mapIndexed { ci, cItem ->
                                                                    if (ci == idx) cItem.copy(imageUris = mutable) else cItem
                                                                }
                                                            }
                                                    )
                                                    Icon(
                                                        Icons.AutoMirrored.Filled.ArrowForward,
                                                        contentDescription = "Mover derecha",
                                                        tint = if (imgIdx < ch.imageUris.lastIndex) kuro.textPrimary else kuro.textMuted.copy(alpha = 0.3f),
                                                        modifier = Modifier
                                                            .size(20.dp)
                                                            .clickable(enabled = imgIdx < ch.imageUris.lastIndex) {
                                                                val mutable = ch.imageUris.toMutableList()
                                                                val item = mutable.removeAt(imgIdx)
                                                                mutable.add(imgIdx + 1, item)
                                                                mangaChapters = mangaChapters.mapIndexed { ci, cItem ->
                                                                    if (ci == idx) cItem.copy(imageUris = mutable) else cItem
                                                                }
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

                    // Sticky Create Manga Footer
                    HorizontalDivider(thickness = 0.75.dp, color = kuro.borderSubtle)
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(kuro.bgSurface)
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        OutlinedButton(
                            enabled = !busy && validChapters.isNotEmpty(),
                            onClick = {
                                onCreateLocalManga(
                                    mangaTitle.ifBlank { "Manga Personal" },
                                    mangaAuthor,
                                    mangaDirection,
                                    mangaSeriesId,
                                    validChapters,
                                    false
                                )
                            },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f).height(48.dp)
                        ) {
                            Icon(Icons.Default.Save, null, tint = kuro.accent, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Crear Manga", color = kuro.textPrimary)
                        }
                        Button(
                            enabled = !busy && validChapters.isNotEmpty(),
                            onClick = {
                                onCreateLocalManga(
                                    mangaTitle.ifBlank { "Manga Personal" },
                                    mangaAuthor,
                                    mangaDirection,
                                    mangaSeriesId,
                                    validChapters,
                                    true
                                )
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f).height(48.dp)
                        ) {
                            Icon(Icons.Default.PlayArrow, null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Crear y leer")
                        }
                    }
                }

                StudioTab.CREATE_EPUB -> {
                    val safeIdx = activeBookChapterIdx.coerceIn(0, (bookChapters.size - 1).coerceAtLeast(0))
                    val activeBookChapter = bookChapters.getOrNull(safeIdx)
                    val nonEmptyBookChapters = remember(bookChapters) { bookChapters.filter { it.bodyText.isNotBlank() } }

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .verticalScroll(rememberScrollState())
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(kuro.bgCard)
                                .border(1.dp, kuro.border, RoundedCornerShape(14.dp))
                                .padding(12.dp)
                        ) {
                            Text("Metadatos del Libro / EPUB", style = MaterialTheme.typography.labelLarge, color = kuro.textPrimary)
                            OutlinedTextField(
                                value = bookTitle,
                                onValueChange = { bookTitle = it },
                                label = { Text("Título del libro / novela") },
                                placeholder = { Text("Ej. Crónicas de Kuro") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = bookAuthor,
                                onValueChange = { bookAuthor = it },
                                label = { Text("Autor (opcional)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = bookSummary,
                                onValueChange = { bookSummary = it },
                                label = { Text("Sinopsis / Descripción (opcional)") },
                                minLines = 2,
                                maxLines = 4,
                                modifier = Modifier.fillMaxWidth()
                            )
                            if (seriesList.isNotEmpty() && targetSeriesTitle == null) {
                                Text("Serie (opcional)", style = MaterialTheme.typography.labelMedium, color = kuro.textSecondary)
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.horizontalScroll(rememberScrollState())
                                ) {
                                    FilterPillChip("Sin serie", bookSeriesId == null) { bookSeriesId = null }
                                    seriesList.forEach { ser ->
                                        FilterPillChip(ser.title, bookSeriesId == ser.id) { bookSeriesId = ser.id }
                                    }
                                }
                            }
                        }

                        // Chapter switcher + .TXT/.HTML import
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Capítulos (${bookChapters.size})",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = kuro.textPrimary,
                                modifier = Modifier.align(Alignment.CenterVertically)
                            )
                            OutlinedButton(
                                enabled = !busy,
                                onClick = { importBookTextFilesLauncher.launch(arrayOf("text/*", "*/*")) },
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Icon(Icons.Default.Description, null, tint = kuro.accent, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Importar .TXT/.HTML", color = kuro.textPrimary, maxLines = 1, softWrap = false)
                            }
                            OutlinedButton(
                                enabled = !busy,
                                onClick = {
                                    val next = bookChapters.size + 1
                                    bookChapters = bookChapters + LocalBookChapterDraft(
                                        id = "lbc_${System.currentTimeMillis()}_$next",
                                        chapterNumber = next,
                                        title = "Capítulo $next",
                                        bodyText = ""
                                    )
                                    activeBookChapterIdx = bookChapters.lastIndex
                                },
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Icon(Icons.Default.Add, null, tint = kuro.accent, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(3.dp))
                                Text("Cap.", color = kuro.accent, maxLines = 1, softWrap = false)
                            }
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                        ) {
                            bookChapters.forEachIndexed { idx, ch ->
                                val selected = idx == safeIdx
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(if (selected) kuro.accent else kuro.bgCard)
                                        .border(1.dp, if (selected) kuro.accent else kuro.border, RoundedCornerShape(10.dp))
                                        .clickable { activeBookChapterIdx = idx }
                                        .padding(horizontal = 12.dp, vertical = 8.dp)
                                ) {
                                    Text(
                                        text = "${idx + 1}. ${ch.title.take(18)}",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                        color = if (selected) kuro.bgBase else kuro.textPrimary,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                        }

                        if (activeBookChapter != null) {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(kuro.bgCard)
                                    .border(1.dp, kuro.border, RoundedCornerShape(14.dp))
                                    .padding(12.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    OutlinedTextField(
                                        value = activeBookChapter.title,
                                        onValueChange = { newTitle ->
                                            bookChapters = bookChapters.mapIndexed { idx, c ->
                                                if (idx == safeIdx) c.copy(title = newTitle) else c
                                            }
                                        },
                                        label = { Text("Título del capítulo") },
                                        singleLine = true,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (safeIdx > 0) {
                                        IconButton(
                                            onClick = {
                                                val list = bookChapters.toMutableList()
                                                val item = list.removeAt(safeIdx)
                                                list.add(safeIdx - 1, item)
                                                bookChapters = list.mapIndexed { i, c -> c.copy(chapterNumber = i + 1) }
                                                activeBookChapterIdx = safeIdx - 1
                                            },
                                            modifier = Modifier.defaultMinSize(48.dp, 48.dp)
                                        ) {
                                            Icon(Icons.Default.ArrowUpward, "Mover antes", tint = kuro.textSecondary)
                                        }
                                    }
                                    if (safeIdx < bookChapters.lastIndex) {
                                        IconButton(
                                            onClick = {
                                                val list = bookChapters.toMutableList()
                                                val item = list.removeAt(safeIdx)
                                                list.add(safeIdx + 1, item)
                                                bookChapters = list.mapIndexed { i, c -> c.copy(chapterNumber = i + 1) }
                                                activeBookChapterIdx = safeIdx + 1
                                            },
                                            modifier = Modifier.defaultMinSize(48.dp, 48.dp)
                                        ) {
                                            Icon(Icons.Default.ArrowDownward, "Mover después", tint = kuro.textSecondary)
                                        }
                                    }
                                    if (bookChapters.size > 1) {
                                        IconButton(
                                            onClick = { confirmDeleteBookChapterIdx = safeIdx },
                                            modifier = Modifier.defaultMinSize(48.dp, 48.dp)
                                        ) {
                                            Icon(Icons.Default.Delete, "Eliminar capítulo", tint = kuro.danger)
                                        }
                                    }
                                }

                                val wordCount = remember(activeBookChapter.bodyText) {
                                    activeBookChapter.bodyText.trim().split(Regex("\\s+")).count { it.isNotBlank() }
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = "$wordCount palabras · ${activeBookChapter.bodyText.length} caract.",
                                        fontFamily = KuroMonoFont,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = kuro.textMuted,
                                        modifier = Modifier.weight(1f)
                                    )
                                    OutlinedButton(
                                        onClick = {
                                            val cleaned = activeBookChapter.bodyText
                                                .lines()
                                                .joinToString("\n") { it.trimEnd() }
                                                .replace(Regex("\n{3,}"), "\n\n")
                                                .trim()
                                            bookChapters = bookChapters.mapIndexed { idx, c ->
                                                if (idx == safeIdx) c.copy(bodyText = cleaned) else c
                                            }
                                        },
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                        shape = RoundedCornerShape(8.dp),
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    ) {
                                        Icon(Icons.Default.CleaningServices, null, tint = kuro.accent, modifier = Modifier.size(14.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Limpiar saltos", style = MaterialTheme.typography.labelSmall, color = kuro.textPrimary, maxLines = 1, softWrap = false)
                                    }
                                }

                                OutlinedTextField(
                                    value = activeBookChapter.bodyText,
                                    onValueChange = { newText ->
                                        bookChapters = bookChapters.mapIndexed { idx, c ->
                                            if (idx == safeIdx) c.copy(bodyText = newText) else c
                                        }
                                    },
                                    label = { Text("Contenido del capítulo") },
                                    placeholder = { Text("Escribe o pega aquí el texto completo del capítulo...") },
                                    minLines = 10,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 240.dp)
                                )
                            }
                        }
                    }

                    // Sticky Create EPUB Footer
                    HorizontalDivider(thickness = 0.75.dp, color = kuro.borderSubtle)
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(kuro.bgSurface)
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        OutlinedButton(
                            enabled = !busy && nonEmptyBookChapters.isNotEmpty(),
                            onClick = {
                                onCreateLocalEpub(
                                    bookTitle.ifBlank { "Libro Personal" },
                                    bookAuthor,
                                    bookSummary,
                                    bookSeriesId,
                                    nonEmptyBookChapters,
                                    false
                                )
                            },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                        ) {
                            Icon(Icons.Default.Save, null, tint = kuro.accent, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Crear EPUB", color = kuro.textPrimary, maxLines = 1, softWrap = false)
                        }
                        Button(
                            enabled = !busy && nonEmptyBookChapters.isNotEmpty(),
                            onClick = {
                                onCreateLocalEpub(
                                    bookTitle.ifBlank { "Libro Personal" },
                                    bookAuthor,
                                    bookSummary,
                                    bookSeriesId,
                                    nonEmptyBookChapters,
                                    true
                                )
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                        ) {
                            Icon(Icons.Default.PlayArrow, null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Crear y leer", maxLines = 1, softWrap = false)
                        }
                    }
                }
            }
        }

        confirmDeleteMangaChapterIdx?.let { targetIdx ->
            val targetTitle = mangaChapters.getOrNull(targetIdx)?.title ?: "Capítulo ${targetIdx + 1}"
            AlertDialog(
                onDismissRequest = { confirmDeleteMangaChapterIdx = null },
                containerColor = kuro.bgCard,
                title = { Text("¿Eliminar capítulo de manga?", color = kuro.textPrimary, fontWeight = FontWeight.Bold) },
                text = {
                    Text(
                        "Se quitará «$targetTitle» de la creación actual.",
                        style = MaterialTheme.typography.bodySmall,
                        color = kuro.textSecondary
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            if (mangaChapters.size > 1) {
                                mangaChapters = mangaChapters
                                    .filterIndexed { i, _ -> i != targetIdx }
                                    .mapIndexed { n, it -> it.copy(chapterNumber = n + 1) }
                            }
                            confirmDeleteMangaChapterIdx = null
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = kuro.danger)
                    ) { Text("Eliminar") }
                },
                dismissButton = {
                    TextButton(onClick = { confirmDeleteMangaChapterIdx = null }) {
                        Text("Cancelar", color = kuro.textSecondary)
                    }
                }
            )
        }

        confirmDeleteBookChapterIdx?.let { targetIdx ->
            val targetTitle = bookChapters.getOrNull(targetIdx)?.title ?: "Capítulo ${targetIdx + 1}"
            AlertDialog(
                onDismissRequest = { confirmDeleteBookChapterIdx = null },
                containerColor = kuro.bgCard,
                title = { Text("¿Eliminar capítulo del libro?", color = kuro.textPrimary, fontWeight = FontWeight.Bold) },
                text = {
                    Text(
                        "Se eliminará «$targetTitle» del borrador actual.",
                        style = MaterialTheme.typography.bodySmall,
                        color = kuro.textSecondary
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            if (bookChapters.size > 1) {
                                bookChapters = bookChapters
                                    .filterIndexed { idx, _ -> idx != targetIdx }
                                    .mapIndexed { i, c -> c.copy(chapterNumber = i + 1) }
                                activeBookChapterIdx = targetIdx.coerceIn(0, (bookChapters.size - 1).coerceAtLeast(0))
                            }
                            confirmDeleteBookChapterIdx = null
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = kuro.danger)
                    ) { Text("Eliminar") }
                },
                dismissButton = {
                    TextButton(onClick = { confirmDeleteBookChapterIdx = null }) {
                        Text("Cancelar", color = kuro.textSecondary)
                    }
                }
            )
        }
    }
}

@Composable
private fun FilterPillChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val kuro = LocalKuroColors.current
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .heightIn(min = 44.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) kuro.accentSubtle else kuro.bgElevated)
            .border(0.75.dp, if (selected) kuro.accent else kuro.border, RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) kuro.accent else kuro.textPrimary,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun StrategyOptionCard(
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val kuro = LocalKuroColors.current
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) kuro.accentSubtle else kuro.bgElevated)
            .border(0.75.dp, if (selected) kuro.accent else kuro.border, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(12.dp)
    ) {
        Icon(icon, null, tint = if (selected) kuro.accent else kuro.textMuted, modifier = Modifier.size(20.dp))
        Spacer(modifier = Modifier.height(6.dp))
        Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = kuro.textPrimary)
        Spacer(modifier = Modifier.height(2.dp))
        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = kuro.textSecondary)
    }
}

private fun collectImagesFromTree(context: Context, treeUri: Uri): List<String> {
    val root = DocumentFile.fromTreeUri(context, treeUri) ?: return emptyList()
    val validExts = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "avif")
    return root.listFiles()
        .filter { file ->
            if (!file.isFile) return@filter false
            val name = file.name?.lowercase().orEmpty()
            val mime = file.type?.lowercase().orEmpty()
            mime.startsWith("image/") || validExts.any { ext -> name.endsWith(".$ext") }
        }
        .sortedWith { a, b -> compareNatural(a.name.orEmpty(), b.name.orEmpty()) }
        .map { it.uri.toString() }
}

private fun readTextDocumentAsChapter(context: Context, uri: Uri): LocalBookChapterDraft? {
    val displayName = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull() ?: uri.lastPathSegment ?: "Capítulo importado"

    val detected = com.example.data.parser.UniversalFormatHelper.detectFormatFromFilenameAndMime(
        displayName,
        context.contentResolver.getType(uri)
    )
    if (detected.isBookFormat && detected != com.example.data.model.SupportedFormat.EPUB) {
        val tempFile = java.io.File(context.cacheDir, "studio_imp_${System.currentTimeMillis()}_${displayName.replace('/', '_')}")
        try {
            context.contentResolver.openInputStream(uri)?.use { inp ->
                tempFile.outputStream().use { out -> inp.copyTo(out) }
            } ?: return null
            val extracted = com.example.data.parser.UniversalFormatHelper.extractBookDocument(tempFile, displayName, detected)
            val body = extracted.chapters.joinToString("\n\n") { ch ->
                WebTextStorage.htmlToEditablePlainText(ch.htmlBody)
            }.trim()
            if (body.isNotBlank()) {
                return LocalBookChapterDraft(
                    id = "lbc_${System.currentTimeMillis()}_${displayName.hashCode()}",
                    chapterNumber = 1,
                    title = extracted.title.ifBlank { displayName.substringBeforeLast('.').replace('_', ' ') },
                    bodyText = body
                )
            }
        } catch (_: Throwable) {
        } finally {
            runCatching { tempFile.delete() }
        }
    }

    val raw = runCatching {
        context.contentResolver.openInputStream(uri)?.use { stream ->
            stream.readBytes().toString(Charsets.UTF_8)
        }
    }.getOrNull() ?: return null

    val lower = displayName.lowercase()
    val body = if (lower.endsWith(".html") || lower.endsWith(".htm") || lower.endsWith(".xhtml") || raw.trimStart().startsWith("<")) {
        WebTextStorage.htmlToEditablePlainText(raw)
    } else {
        raw.replace("\r\n", "\n").trim()
    }
    if (body.isBlank()) return null

    val title = displayName.substringBeforeLast(".").replace('_', ' ').ifBlank { "Capítulo" }
    return LocalBookChapterDraft(
        id = "lbc_${System.currentTimeMillis()}_${displayName.hashCode()}",
        chapterNumber = 1,
        title = title,
        bodyText = body
    )
}

private fun compareNatural(a: String, b: String): Int {
    val re = Regex("\\d+|\\D+")
    val ta = re.findAll(a.lowercase()).map { it.value }.toList()
    val tb = re.findAll(b.lowercase()).map { it.value }.toList()
    val len = minOf(ta.size, tb.size)
    for (i in 0 until len) {
        val sa = ta[i]
        val sb = tb[i]
        val na = sa.toLongOrNull()
        val nb = sb.toLongOrNull()
        val cmp = if (na != null && nb != null) na.compareTo(nb) else sa.compareTo(sb)
        if (cmp != 0) return cmp
    }
    return ta.size.compareTo(tb.size)
}
