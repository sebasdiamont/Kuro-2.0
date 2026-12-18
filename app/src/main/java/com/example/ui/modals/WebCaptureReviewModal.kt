package com.example.ui.modals

import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.DragIndicator
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FilterAlt
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RemoveDone
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.zIndex
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Precision
import com.example.data.web.WebSeriesCrawler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.example.data.model.CrawlFailedChapter
import com.example.data.model.ExtractedWebImage
import com.example.data.model.ReadingDirection
import com.example.data.model.Series
import com.example.data.model.StagedWebChapter
import com.example.data.model.WebCaptureDraft
import com.example.ui.theme.KuroMonoFont
import com.example.ui.theme.LocalKuroColors
import com.example.ui.theme.LocalKuroStrings
import com.example.ui.theme.localizedLabel
import kotlinx.coroutines.launch
import java.net.URL

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WebCaptureReviewModal(
    draft: WebCaptureDraft,
    stagedChapters: List<StagedWebChapter>,
    initialMangaTitle: String,
    initialMangaAuthor: String,
    initialDirection: ReadingDirection?,
    initialSeriesId: String?,
    seriesList: List<Series>,
    defaultDirection: ReadingDirection,
    isCreating: Boolean,
    progress: Pair<Int, Int>?,
    onConfirmAndAddChapter: (
        title: String,
        author: String,
        direction: ReadingDirection,
        seriesId: String?,
        chapterTitle: String,
        images: List<ExtractedWebImage>
    ) -> Unit,
    onRemoveStagedChapter: (String) -> Unit,
    onCreate: (
        title: String,
        author: String,
        direction: ReadingDirection,
        seriesId: String?,
        chapterTitle: String,
        images: List<ExtractedWebImage>,
        openAfter: Boolean
    ) -> Unit,
    onCancelCreate: () -> Unit = {},
    onDismiss: () -> Unit
) {
    val kuro = LocalKuroColors.current
    val s = LocalKuroStrings.current
    val context = LocalContext.current

    val nextChapterNumber = stagedChapters.size + 1
    var title by remember(draft.pageUrl, initialMangaTitle) {
        mutableStateOf(
            initialMangaTitle.trim().ifBlank { draft.pageTitle.trim().ifBlank { "Manga Web" } }
        )
    }
    var author by remember(draft.pageUrl, initialMangaAuthor) {
        mutableStateOf(
            initialMangaAuthor.trim().ifBlank {
                runCatching { URL(draft.pageUrl).host.removePrefix("www.") }.getOrDefault("Web")
            }
        )
    }
    var chapterTitle by remember(draft.pageUrl, nextChapterNumber) {
        mutableStateOf(
            if (s.isEnglish) "Chapter $nextChapterNumber" else "Capítulo $nextChapterNumber"
        )
    }
    var direction by remember(initialDirection) { mutableStateOf(initialDirection ?: defaultDirection) }
    var selectedSeriesId by remember(initialSeriesId) { mutableStateOf(initialSeriesId) }
    var images by remember(draft) { mutableStateOf(draft.images) }
    var zoomedImage by remember { mutableStateOf<ExtractedWebImage?>(null) }

    val selectedCount = remember(images) { images.count { it.selected } }
    val canCreate = !isCreating && (selectedCount > 0 || stagedChapters.isNotEmpty())

    Dialog(
        onDismissRequest = { onDismiss() },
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
                            onClick = {
                                if (isCreating) {
                                    onCancelCreate()
                                }
                                onDismiss()
                            },
                            modifier = Modifier
                                .defaultMinSize(48.dp, 48.dp)
                                .testTag("capture_close_button")
                        ) {
                            Icon(Icons.Default.Close, contentDescription = if (isCreating) "Cancelar descarga" else "Cerrar", tint = kuro.textPrimary)
                        }
                        if (isCreating) {
                            OutlinedButton(
                                onClick = { onDismiss() },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                modifier = Modifier
                                    .padding(end = 6.dp)
                                    .heightIn(min = 34.dp)
                                    .testTag("capture_top_background_btn")
                            ) {
                                Text("Segundo plano", color = kuro.accent, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                            }
                        }
                        Column {
                            Text(
                                text = "${s.captureReviewTitle} · ${if (s.isEnglish) "Ch. $nextChapterNumber" else "Cap. $nextChapterNumber"}",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = kuro.textPrimary
                            )
                            Text(
                                text = "$selectedCount / ${images.size} ${if (s.isEnglish) "selected" else "seleccionadas"}" +
                                    if (stagedChapters.isNotEmpty()) " · ${stagedChapters.size} cap. guardados" else "",
                                fontFamily = KuroMonoFont,
                                style = MaterialTheme.typography.labelSmall,
                                color = kuro.accent
                            )
                        }
                    }
                }

                LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    if (stagedChapters.isNotEmpty()) {
                        item {
                            Surface(
                                color = kuro.accentSubtle.copy(alpha = 0.45f),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(1.dp, kuro.accent.copy(alpha = 0.4f), RoundedCornerShape(14.dp))
                            ) {
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.padding(10.dp)
                                ) {
                                    Text(
                                        text = if (s.isEnglish) {
                                            "Confirmed chapters (${stagedChapters.size}):"
                                        } else {
                                            "Capítulos confirmados (${stagedChapters.size}):"
                                        },
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = kuro.accent
                                    )
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier.horizontalScroll(rememberScrollState())
                                    ) {
                                        stagedChapters.forEach { ch ->
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .background(kuro.bgCard)
                                                    .border(1.dp, kuro.border, RoundedCornerShape(10.dp))
                                                    .padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 4.dp)
                                            ) {
                                                Text(
                                                    text = "${ch.title} (${ch.images.count { it.selected }}p)",
                                                    fontFamily = KuroMonoFont,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = kuro.textPrimary
                                                )
                                                IconButton(
                                                    enabled = !isCreating,
                                                    onClick = { onRemoveStagedChapter(ch.id) },
                                                    modifier = Modifier.size(22.dp)
                                                ) {
                                                    Icon(Icons.Default.Close, contentDescription = "Quitar", tint = kuro.textMuted, modifier = Modifier.size(13.dp))
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Metadata Editor Card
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
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("capture_title_input")
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedTextField(
                                        value = author,
                                        onValueChange = { author = it },
                                        label = { Text(s.captureAuthorLabel) },
                                        singleLine = true,
                                        enabled = !isCreating,
                                        modifier = Modifier.weight(1f)
                                    )
                                    OutlinedTextField(
                                        value = chapterTitle,
                                        onValueChange = { chapterTitle = it },
                                        label = {
                                            Text(if (s.isEnglish) "Ch. $nextChapterNumber name" else "Nombre Cap. $nextChapterNumber")
                                        },
                                        singleLine = true,
                                        enabled = !isCreating,
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("capture_chapter_title_input")
                                    )
                                }

                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.horizontalScroll(rememberScrollState())
                                ) {
                                    ReadingDirection.entries.forEach { dir ->
                                        val sel = direction == dir
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(if (sel) kuro.accentSubtle else kuro.bgElevated)
                                                .border(1.dp, if (sel) kuro.accent else kuro.border, RoundedCornerShape(10.dp))
                                                .clickable(enabled = !isCreating) { direction = dir }
                                                .padding(horizontal = 10.dp, vertical = 6.dp)
                                        ) {
                                            Text(
                                                text = dir.localizedLabel(s),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = if (sel) kuro.accent else kuro.textSecondary
                                            )
                                        }
                                    }
                                }

                                if (seriesList.isNotEmpty()) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier.horizontalScroll(rememberScrollState())
                                    ) {
                                        Text(
                                            text = "${s.tabSeries}:",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = kuro.textMuted
                                        )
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
                                                Text(
                                                    text = ser.title,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = if (sel) kuro.accent else kuro.textSecondary,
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

                    // Quick Selection & Order Tools
                    item {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            QuickToolChip(
                                label = s.captureSelectAll,
                                icon = Icons.Default.DoneAll,
                                enabled = !isCreating,
                                onClick = { images = images.map { it.copy(selected = true) } }
                            )
                            QuickToolChip(
                                label = s.captureSelectNone,
                                icon = Icons.Default.RemoveDone,
                                enabled = !isCreating,
                                onClick = { images = images.map { it.copy(selected = false) } }
                            )
                            QuickToolChip(
                                label = s.captureLargeOnly,
                                icon = Icons.Default.FilterAlt,
                                enabled = !isCreating,
                                onClick = {
                                    images = images.map { img ->
                                        val isLarge = !img.isLowQuality && (
                                            img.isCanvasDataUri ||
                                                img.width >= 460 ||
                                                img.height >= 560 ||
                                                (img.width == 0 && img.height == 0)
                                            )
                                        img.copy(selected = isLarge)
                                    }
                                }
                            )
                            QuickToolChip(
                                label = s.captureReverseOrder,
                                icon = Icons.Default.SwapVert,
                                enabled = !isCreating,
                                onClick = { images = images.reversed() },
                                testTag = "capture_reverse_button"
                            )
                        }
                    }

                    // Extracted Images List
                    itemsIndexed(images, key = { _, item -> item.id }) { idx, img ->
                        Surface(
                            color = if (img.selected) kuro.bgCard else kuro.bgSurface.copy(alpha = 0.6f),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .animateItem()
                                .border(
                                    1.dp,
                                    if (img.selected) kuro.accent.copy(alpha = 0.45f) else kuro.border,
                                    RoundedCornerShape(16.dp)
                                )
                                .clip(RoundedCornerShape(16.dp))
                                .clickable(enabled = !isCreating) {
                                    images = images.mapIndexed { i, it ->
                                        if (i == idx) it.copy(selected = !it.selected) else it
                                    }
                                }
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(10.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .width(66.dp)
                                        .height(92.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(kuro.bgElevated)
                                        .clickable { zoomedImage = img }
                                ) {
                                    WebImageThumbnail(
                                        image = img,
                                        referer = draft.pageUrl,
                                        userAgent = draft.userAgent,
                                        cookies = draft.cookies,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.TopStart)
                                            .padding(4.dp)
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(Color.Black.copy(alpha = 0.72f))
                                            .padding(horizontal = 5.dp, vertical = 2.dp)
                                    ) {
                                        Text(
                                            text = "#${idx + 1}",
                                            fontFamily = KuroMonoFont,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color.White
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.BottomEnd)
                                            .padding(4.dp)
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(Color.Black.copy(alpha = 0.65f))
                                            .padding(2.dp)
                                    ) {
                                        Icon(Icons.Default.ZoomIn, null, tint = Color.White, modifier = Modifier.size(12.dp))
                                    }
                                }

                                Spacer(modifier = Modifier.width(12.dp))

                                Column(modifier = Modifier.weight(1f)) {
                                    val dimLabel = if (img.width > 0 && img.height > 0) {
                                        "${img.width} × ${img.height} px"
                                    } else if (img.isCanvasDataUri) {
                                        "Canvas Render"
                                    } else {
                                        "Imagen Web"
                                    }
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = dimLabel,
                                            fontFamily = KuroMonoFont,
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (img.selected) kuro.accent else kuro.textMuted
                                        )
                                        if (img.isLowQuality) {
                                            Box(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(6.dp))
                                                    .background(kuro.warning.copy(alpha = 0.18f))
                                                    .padding(horizontal = 5.dp, vertical = 1.dp)
                                            ) {
                                                Text(
                                                    text = if (img.selected) "Baja calidad" else "Baja calidad · Omitida",
                                                    fontFamily = KuroMonoFont,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = kuro.warning
                                                )
                                            }
                                        } else if (!img.highResUrl.isNullOrBlank() || !img.viewerPageUrl.isNullOrBlank()) {
                                            Box(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(6.dp))
                                                    .background(kuro.accentSubtle)
                                                    .padding(horizontal = 5.dp, vertical = 1.dp)
                                            ) {
                                                Text(
                                                    text = if (!img.highResUrl.isNullOrBlank()) "HD" else "Original",
                                                    fontFamily = KuroMonoFont,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = kuro.accent
                                                )
                                            }
                                        }
                                    }
                                    if (img.isLowQuality && img.qualityReason.isNotBlank()) {
                                        Text(
                                            text = img.qualityReason,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = kuro.warning,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    if (img.alt.isNotBlank()) {
                                        Text(
                                            text = img.alt,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = kuro.textPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    val subtitleUrl = img.highResUrl ?: img.url
                                    val displaySubtitle = when {
                                        img.isCanvasDataUri || subtitleUrl.startsWith("data:image/", ignoreCase = true) -> "Extraída del visor"
                                        subtitleUrl.startsWith("file:", ignoreCase = true) -> "Extraída directamente (${subtitleUrl.substringAfterLast('/')})"
                                        else -> subtitleUrl
                                    }
                                    Text(
                                        text = displaySubtitle,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = kuro.textMuted,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (!img.lastError.isNullOrBlank()) {
                                        Text(
                                            text = img.lastError,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = kuro.danger,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }

                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    IconButton(
                                        enabled = !isCreating && idx > 0,
                                        onClick = {
                                            val mutable = images.toMutableList()
                                            val tmp = mutable[idx - 1]
                                            mutable[idx - 1] = mutable[idx]
                                            mutable[idx] = tmp
                                            images = mutable
                                        },
                                        modifier = Modifier
                                            .defaultMinSize(48.dp, 48.dp)
                                            .testTag("capture_img_up_$idx")
                                    ) {
                                        Icon(
                                            Icons.Default.ArrowUpward,
                                            contentDescription = "Subir",
                                            tint = if (idx > 0) kuro.textPrimary else kuro.textMuted.copy(alpha = 0.3f),
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    IconButton(
                                        enabled = !isCreating && idx < images.lastIndex,
                                        onClick = {
                                            val mutable = images.toMutableList()
                                            val tmp = mutable[idx + 1]
                                            mutable[idx + 1] = mutable[idx]
                                            mutable[idx] = tmp
                                            images = mutable
                                        },
                                        modifier = Modifier
                                            .defaultMinSize(48.dp, 48.dp)
                                            .testTag("capture_img_down_$idx")
                                    ) {
                                        Icon(
                                            Icons.Default.ArrowDownward,
                                            contentDescription = "Bajar",
                                            tint = if (idx < images.lastIndex) kuro.textPrimary else kuro.textMuted.copy(alpha = 0.3f),
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }

                                Checkbox(
                                    checked = img.selected,
                                    enabled = !isCreating,
                                    onCheckedChange = { checked ->
                                        images = images.mapIndexed { i, it ->
                                            if (i == idx) it.copy(selected = checked) else it
                                        }
                                    },
                                    colors = CheckboxDefaults.colors(
                                        checkedColor = kuro.accent,
                                        uncheckedColor = kuro.textMuted
                                    ),
                                    modifier = Modifier.testTag("capture_img_toggle_$idx")
                                )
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
                        if (isCreating && progress != null) {
                            val fraction = if (progress.second > 0) progress.first.toFloat() / progress.second else 0f
                            LinearProgressIndicator(
                                progress = { fraction },
                                color = kuro.accent,
                                trackColor = kuro.bgElevated,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(99.dp))
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = if (s.isEnglish) {
                                    "Downloading pages: ${progress.first} / ${progress.second}"
                                } else {
                                    "Descargando páginas: ${progress.first} / ${progress.second}"
                                },
                                fontFamily = KuroMonoFont,
                                style = MaterialTheme.typography.labelSmall,
                                color = kuro.accent
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                        }

                        if (isCreating) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                OutlinedButton(
                                    onClick = onDismiss,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("capture_background_btn")
                                ) {
                                    Text("Segundo plano", color = kuro.accent, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                                }
                                OutlinedButton(
                                    onClick = {
                                        onCancelCreate()
                                        onDismiss()
                                    },
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("capture_cancel_download_button")
                                    ) {
                                    Icon(Icons.Default.Close, null, tint = kuro.danger, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = if (s.isEnglish) "Cancel" else "Cancelar",
                                        color = kuro.danger,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                        } else {
                            OutlinedButton(
                                enabled = selectedCount > 0,
                                onClick = {
                                    onConfirmAndAddChapter(
                                        title,
                                        author,
                                        direction,
                                        selectedSeriesId,
                                        chapterTitle,
                                        images
                                    )
                                },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("capture_add_chapter_plus_button")
                            ) {
                                Icon(Icons.Default.Add, null, tint = kuro.accent, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (s.isEnglish) {
                                        "Confirm Ch. $nextChapterNumber ($selectedCount) & + Add chapter"
                                    } else {
                                        "Confirmar Cap. $nextChapterNumber ($selectedCount) y + Añadir capítulo"
                                    },
                                    color = kuro.accent,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            Spacer(modifier = Modifier.height(8.dp))

                            val totalPagesToBuild = stagedChapters.sumOf { ch -> ch.images.count { it.selected } } + selectedCount
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                OutlinedButton(
                                    enabled = canCreate,
                                    onClick = {
                                        onCreate(title, author, direction, selectedSeriesId, chapterTitle, images, false)
                                    },
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("capture_create_only_button")
                                ) {
                                    Icon(Icons.Default.Save, null, tint = kuro.accent, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("${s.captureCreateBtn} ($totalPagesToBuild)", color = kuro.textPrimary, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                                }

                                Button(
                                    enabled = canCreate,
                                    onClick = {
                                        onCreate(title, author, direction, selectedSeriesId, chapterTitle, images, true)
                                    },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = kuro.accent,
                                        contentColor = MaterialTheme.colorScheme.onPrimary
                                    ),
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("capture_create_and_read_button")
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

    // Full-size image preview dialog
    zoomedImage?.let { img ->
        Dialog(onDismissRequest = { zoomedImage = null }) {
            Surface(
                color = kuro.bgCard,
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, kuro.border, RoundedCornerShape(20.dp))
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = buildString {
                                append(if (img.width > 0) "${img.width} × ${img.height}" else "Vista previa")
                                if (!img.highResUrl.isNullOrBlank()) append(" · HD / Original")
                            },
                            fontFamily = KuroMonoFont,
                            style = MaterialTheme.typography.labelMedium,
                            color = kuro.accent
                        )
                        IconButton(onClick = { zoomedImage = null }) {
                            Icon(Icons.Default.Close, "Cerrar", tint = kuro.textPrimary)
                        }
                    }
                    WebImageThumbnail(
                        image = img,
                        referer = draft.pageUrl,
                        userAgent = draft.userAgent,
                        cookies = draft.cookies,
                        contentScale = ContentScale.Fit,
                        isZoomed = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(420.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(kuro.bgElevated)
                    )
                }
            }
        }
    }
}

@Composable
private fun QuickToolChip(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    enabled: Boolean,
    onClick: () -> Unit,
    testTag: String? = null
) {
    val kuro = LocalKuroColors.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        modifier = Modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(kuro.bgCard)
            .border(1.dp, kuro.border, RoundedCornerShape(12.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .let { if (testTag != null) it.testTag(testTag) else it }
    ) {
        Icon(icon, null, tint = kuro.accent, modifier = Modifier.size(16.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = kuro.textPrimary, maxLines = 1, softWrap = false)
    }
}

private fun decodeSafePreviewBitmap(bytes: ByteArray, maxSidePx: Int): android.graphics.Bitmap? {
    if (bytes.isEmpty()) return null
    return runCatching {
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, boundsOpts)
        val w = boundsOpts.outWidth
        val h = boundsOpts.outHeight
        if (w <= 0 || h <= 0) {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                val src = android.graphics.ImageDecoder.createSource(java.nio.ByteBuffer.wrap(bytes))
                return@runCatching android.graphics.ImageDecoder.decodeBitmap(src) { decoder, info, _ ->
                    val iw = info.size.width
                    val ih = info.size.height
                    val longest = maxOf(iw, ih)
                    if (longest > maxSidePx && maxSidePx > 0) {
                        val scale = maxSidePx.toFloat() / longest.toFloat()
                        decoder.setTargetSize(
                            (iw * scale).toInt().coerceAtLeast(1),
                            (ih * scale).toInt().coerceAtLeast(1)
                        )
                    }
                    decoder.allocator = android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE
                }
            }
            return@runCatching null
        }
        var sample = 1
        while ((w / sample) > maxSidePx || (h / sample) > maxSidePx) {
            sample *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = android.graphics.Bitmap.Config.ARGB_8888
        }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts)
    }.getOrNull()
}

@Composable
private fun WebImageThumbnail(
    image: ExtractedWebImage,
    referer: String,
    userAgent: String,
    cookies: String,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    isZoomed: Boolean = false
) {
    val context = LocalContext.current
    val kuro = LocalKuroColors.current
    var retryNonce by remember(image.id) { mutableStateOf(0) }

    val candidates = remember(image.id, image.url, image.highResUrl, image.candidateUrls, retryNonce) {
        buildList {
            image.highResUrl?.trim()?.takeIf { it.isNotBlank() && !it.startsWith("blob:", true) }?.let { add(it) }
            image.url.trim().takeIf { it.isNotBlank() }?.let { add(it) }
            image.candidateUrls.forEach { c ->
                val clean = c.trim()
                if (clean.isNotBlank() && !clean.startsWith("blob:", true)) add(clean)
            }
        }.distinct()
    }

    // Attempt strategies per candidate: 0 = full page referer, 1 = no referer fallback (for strict CDNs)
    val attempts = remember(candidates, referer) {
        buildList {
            candidates.forEach { url ->
                add(url to referer)
            }
            if (referer.isNotBlank()) {
                candidates.firstOrNull { it.startsWith("http", true) }?.let { primary ->
                    add(primary to "")
                }
            }
        }
    }

    var attemptIndex by remember(image.id, attempts, retryNonce) { mutableStateOf(0) }
    var allCandidatesFailed by remember(image.id, attempts, retryNonce) { mutableStateOf(false) }
    val activeAttempt = attempts.getOrNull(attemptIndex) ?: (image.url to referer)
    val activeUrl = activeAttempt.first
    val activeReferer = activeAttempt.second
    val isDataUri = activeUrl.startsWith("data:image/", ignoreCase = true)

    var isLoading by remember(image.id, attemptIndex, retryNonce) { mutableStateOf(!isDataUri) }
    var lastErrorMsg by remember(image.id, retryNonce) { mutableStateOf<String?>(null) }
    var webViewFallbackBitmap by remember(image.id, retryNonce) { mutableStateOf<android.graphics.Bitmap?>(null) }
    var isTryingWebViewFallback by remember(image.id, retryNonce) { mutableStateOf(false) }

    val maxDecodeSide = if (isZoomed) 3072 else 640

    androidx.compose.runtime.LaunchedEffect(allCandidatesFailed, retryNonce, image.id) {
        if (!allCandidatesFailed || webViewFallbackBitmap != null) return@LaunchedEffect
        val httpCandidates = candidates.filter { it.startsWith("http://", true) || it.startsWith("https://", true) }
        val pageRef = referer.trim().takeIf { it.startsWith("http://", true) || it.startsWith("https://", true) }
        if (httpCandidates.isEmpty() || pageRef == null) return@LaunchedEffect
        isTryingWebViewFallback = true
        try {
            val fetched = withContext(Dispatchers.IO) {
                runCatching {
                    WebSeriesCrawler.fetchFirstValidImageViaWebViewCoalesced(
                        context = context.applicationContext,
                        candidateUrls = httpCandidates.take(3),
                        pageReferer = pageRef,
                        adGuardEnabled = false
                    )
                }.getOrNull()
            }
            if (fetched != null && fetched.bytes.isNotEmpty()) {
                val bmp = withContext(Dispatchers.Default) {
                    decodeSafePreviewBitmap(fetched.bytes, maxDecodeSide)
                }
                if (bmp != null) {
                    webViewFallbackBitmap = bmp
                    allCandidatesFailed = false
                    lastErrorMsg = null
                } else {
                    lastErrorMsg = lastErrorMsg ?: "No se pudo decodificar imagen desde sesión WebView"
                }
            }
        } finally {
            isTryingWebViewFallback = false
        }
    }

    Box(contentAlignment = Alignment.Center, modifier = modifier.background(kuro.bgElevated)) {
        if (webViewFallbackBitmap != null) {
            Image(
                bitmap = webViewFallbackBitmap!!.asImageBitmap(),
                contentDescription = image.alt.ifBlank { "Web page image" },
                contentScale = contentScale,
                modifier = Modifier.fillMaxSize()
            )
        } else if (isDataUri) {
            val bitmap = remember(activeUrl, maxDecodeSide) {
                runCatching {
                    val payload = activeUrl.substringAfter(',')
                    val bytes = Base64.decode(payload, Base64.DEFAULT)
                    decodeSafePreviewBitmap(bytes, maxDecodeSide)
                }.getOrNull()
            }
            if (bitmap != null) {
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = image.alt.ifBlank { "Web page image" },
                    contentScale = contentScale,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(8.dp)
                ) {
                    Icon(Icons.AutoMirrored.Filled.MenuBook, null, tint = kuro.danger, modifier = Modifier.size(22.dp))
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Error de decodificación",
                        style = MaterialTheme.typography.labelSmall,
                        color = kuro.danger
                    )
                }
            }
        } else {
            val request = remember(activeUrl, activeReferer, userAgent, cookies, isZoomed, retryNonce) {
                ImageRequest.Builder(context)
                    .data(activeUrl)
                    .apply {
                        if (activeReferer.isNotBlank()) addHeader("Referer", activeReferer)
                        if (userAgent.isNotBlank()) addHeader("User-Agent", userAgent)
                        if (cookies.isNotBlank()) addHeader("Cookie", cookies)
                    }
                    .crossfade(false)
                    .allowHardware(!isZoomed)
                    .precision(Precision.INEXACT)
                    .size(if (isZoomed) coil.size.Size(3072, 3072) else coil.size.Size(420, 640))
                    .build()
            }
            AsyncImage(
                model = request,
                contentDescription = image.alt.ifBlank { "Web page image" },
                contentScale = contentScale,
                onLoading = {
                    isLoading = true
                    lastErrorMsg = null
                },
                onSuccess = {
                    isLoading = false
                    allCandidatesFailed = false
                    lastErrorMsg = null
                },
                onError = { state ->
                    isLoading = false
                    val errText = state.result.throwable.message?.takeIf { it.isNotBlank() }
                        ?: state.result.throwable.javaClass.simpleName
                    lastErrorMsg = errText
                    if (attemptIndex + 1 < attempts.size) {
                        attemptIndex++
                    } else {
                        allCandidatesFailed = true
                    }
                },
                modifier = Modifier.fillMaxSize()
            )
        }

        if ((isLoading || isTryingWebViewFallback) && webViewFallbackBitmap == null) {
            androidx.compose.material3.CircularProgressIndicator(
                color = kuro.accent,
                strokeWidth = 2.dp,
                modifier = Modifier.size(24.dp)
            )
        }

        if (allCandidatesFailed && !isTryingWebViewFallback && webViewFallbackBitmap == null) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .background(kuro.bgCard.copy(alpha = 0.94f))
                    .padding(if (isZoomed) 16.dp else 6.dp)
                    .clickable {
                        webViewFallbackBitmap = null
                        attemptIndex = 0
                        allCandidatesFailed = false
                        lastErrorMsg = null
                        retryNonce++
                    }
            ) {
                Icon(Icons.Default.Refresh, null, tint = kuro.accent, modifier = Modifier.size(if (isZoomed) 28.dp else 20.dp))
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Reintentar",
                    style = MaterialTheme.typography.labelSmall,
                    color = kuro.accent,
                    fontWeight = FontWeight.Bold
                )
                if (!lastErrorMsg.isNullOrBlank()) {
                    Text(
                        text = lastErrorMsg!!,
                        style = MaterialTheme.typography.labelSmall,
                        color = kuro.danger,
                        maxLines = if (isZoomed) 3 else 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WebCaptureFinalizeDialog(
    stagedChapters: List<StagedWebChapter>,
    initialTitle: String,
    initialAuthor: String,
    initialDirection: ReadingDirection?,
    initialSeriesId: String?,
    seriesList: List<Series>,
    defaultDirection: ReadingDirection,
    isCreating: Boolean,
    progress: Pair<Int, Int>?,
    failedChapters: List<CrawlFailedChapter> = emptyList(),
    onRetryFailedChapters: () -> Unit = {},
    onMoveChapter: (fromIdx: Int, toIdx: Int) -> Unit,
    onRemoveChapter: (String) -> Unit,
    onUpdateChapter: (StagedWebChapter) -> Unit = {},
    onBuildNow: (
        title: String,
        author: String,
        direction: ReadingDirection,
        seriesId: String?,
        openAfter: Boolean
    ) -> Unit,
    onCancelCreate: () -> Unit = {},
    onDiscardAll: () -> Unit,
    onDismiss: () -> Unit
) {
    val kuro = LocalKuroColors.current
    val s = LocalKuroStrings.current

    var title by remember(initialTitle) { mutableStateOf(initialTitle.trim().ifBlank { "Manga Web" }) }
    var author by remember(initialAuthor) { mutableStateOf(initialAuthor.trim().ifBlank { "Web" }) }
    var direction by remember(initialDirection) { mutableStateOf(initialDirection ?: defaultDirection) }
    var selectedSeriesId by remember(initialSeriesId) { mutableStateOf(initialSeriesId) }
    var confirmDiscard by remember { mutableStateOf(false) }
    var editingChapterId by remember { mutableStateOf<String?>(null) }

    val totalPages = stagedChapters.sumOf { ch -> ch.images.count { it.selected } }
    val totalOmittedLowQuality = stagedChapters.sumOf { ch -> ch.images.count { !it.selected && it.isLowQuality } }
    val totalDisabled = stagedChapters.sumOf { ch -> ch.images.count { !it.selected } }
    val canBuild = !isCreating && stagedChapters.isNotEmpty() && totalPages > 0

    Dialog(
        onDismissRequest = { onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = kuro.bgBase,
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .testTag("web_finalize_review_dialog")
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(kuro.bgSurface)
                        .border(0.5.dp, kuro.border)
                        .padding(horizontal = 8.dp, vertical = 10.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        IconButton(
                            onClick = {
                                if (isCreating) {
                                    onCancelCreate()
                                }
                                onDismiss()
                            },
                            modifier = Modifier.defaultMinSize(48.dp, 48.dp)
                        ) {
                            Icon(Icons.Default.Close, contentDescription = if (isCreating) "Cancelar descarga" else "Cerrar", tint = kuro.textPrimary)
                        }
                        if (isCreating) {
                            OutlinedButton(
                                onClick = { onDismiss() },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                modifier = Modifier
                                    .padding(end = 6.dp)
                                    .heightIn(min = 34.dp)
                                    .testTag("finalize_top_background_btn")
                            ) {
                                Text("Segundo plano", color = kuro.accent, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                            }
                        }
                        Column {
                            Text(
                                text = "Revisar y finalizar manga",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = kuro.textPrimary
                            )
                            Text(
                                text = "${stagedChapters.size} capítulo(s) · $totalPages página(s) válidas",
                                fontFamily = KuroMonoFont,
                                style = MaterialTheme.typography.labelSmall,
                                color = kuro.accent
                            )
                        }
                    }
                    if (stagedChapters.isNotEmpty() && !isCreating) {
                        OutlinedButton(
                            onClick = {
                                if (confirmDiscard) {
                                    onDiscardAll()
                                } else {
                                    confirmDiscard = true
                                }
                            },
                            modifier = Modifier
                                .heightIn(min = 40.dp)
                                .testTag("finalize_cancel_discard_btn")
                        ) {
                            Text(
                                text = if (confirmDiscard) "¿Confirmar descarte?" else "Cancelar sin guardar",
                                style = MaterialTheme.typography.labelSmall,
                                color = kuro.danger
                            )
                        }
                    }
                }

                LazyColumn(
                    contentPadding = PaddingValues(16.dp),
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
                                modifier = Modifier.padding(14.dp)
                            ) {
                                OutlinedTextField(
                                    value = title,
                                    onValueChange = { title = it },
                                    label = { Text(s.captureTitleLabel) },
                                    singleLine = true,
                                    enabled = !isCreating,
                                    modifier = Modifier.fillMaxWidth().testTag("finalize_title_input")
                                )
                                OutlinedTextField(
                                    value = author,
                                    onValueChange = { author = it },
                                    label = { Text(s.captureAuthorLabel) },
                                    singleLine = true,
                                    enabled = !isCreating,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Text("Dirección de lectura", style = MaterialTheme.typography.labelSmall, color = kuro.textMuted)
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    ReadingDirection.entries.forEach { dir ->
                                        val sel = direction == dir
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(if (sel) kuro.accentSubtle else kuro.bgElevated)
                                                .border(1.dp, if (sel) kuro.accent else kuro.border, RoundedCornerShape(10.dp))
                                                .clickable(enabled = !isCreating) { direction = dir }
                                                .padding(horizontal = 10.dp, vertical = 6.dp)
                                        ) {
                                            Text(
                                                text = dir.localizedLabel(s),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = if (sel) kuro.accent else kuro.textSecondary
                                            )
                                        }
                                    }
                                }
                                if (seriesList.isNotEmpty()) {
                                    Text("${s.tabSeries}:", style = MaterialTheme.typography.labelSmall, color = kuro.textMuted)
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier.horizontalScroll(rememberScrollState())
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(if (selectedSeriesId == null) kuro.accentSubtle else kuro.bgElevated)
                                                .border(1.dp, if (selectedSeriesId == null) kuro.accent else kuro.border, RoundedCornerShape(10.dp))
                                                .clickable(enabled = !isCreating) { selectedSeriesId = null }
                                                .padding(horizontal = 10.dp, vertical = 5.dp)
                                        ) {
                                            Text(
                                                text = "Individual",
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
                                                Text(
                                                    text = ser.title,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = if (sel) kuro.accent else kuro.textSecondary,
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

                    if (totalDisabled > 0) {
                        item {
                            Surface(
                                color = kuro.warning.copy(alpha = 0.12f),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(1.dp, kuro.warning.copy(alpha = 0.4f), RoundedCornerShape(14.dp))
                            ) {
                                Text(
                                    text = if (totalOmittedLowQuality > 0) {
                                        "$totalOmittedLowQuality imagen(es) de baja calidad o miniatura se omitieron (desactivadas). Usa el botón Editar de cada capítulo si quieres revisarlas, reordenarlas o activarlas."
                                    } else {
                                        "$totalDisabled imagen(es) desactivadas se conservaron en su capítulo. Usa Editar para reordenarlas o reactivarlas."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = kuro.textPrimary,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                        }
                    }

                    if (failedChapters.isNotEmpty()) {
                        item {
                            Surface(
                                color = kuro.danger.copy(alpha = 0.12f),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(1.dp, kuro.danger.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                            ) {
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.padding(12.dp)
                                ) {
                                    Text(
                                        text = "${failedChapters.size} capítulo(s) con error o sin imágenes",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = kuro.danger
                                    )
                                    failedChapters.take(4).forEach { fc ->
                                        Text(
                                            text = "• ${fc.link.title}: ${fc.reason}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = kuro.textPrimary,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    OutlinedButton(
                                        enabled = !isCreating,
                                        onClick = onRetryFailedChapters,
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp)
                                    ) {
                                        Icon(Icons.Default.Refresh, null, tint = kuro.accent, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Reintentar capítulos fallidos (${failedChapters.size})", color = kuro.accent)
                                    }
                                }
                            }
                        }
                    }

                    item {
                        Text(
                            text = "Capítulos preparados (${stagedChapters.size})",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = kuro.textPrimary
                        )
                    }

                    itemsIndexed(stagedChapters, key = { _, ch -> ch.id }) { idx, ch ->
                        val pageCount = ch.images.count { it.selected }
                        val omittedCount = ch.images.count { !it.selected }
                        val lowQualityCount = ch.images.count { !it.selected && it.isLowQuality }
                        Surface(
                            color = kuro.bgCard,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, kuro.border, RoundedCornerShape(14.dp))
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${idx + 1}. ${ch.title}",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = kuro.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val omittedSuffix = when {
                                        lowQualityCount > 0 -> " · $lowQualityCount baja calidad omitida(s)"
                                        omittedCount > 0 -> " · $omittedCount desactivada(s)"
                                        else -> ""
                                    }
                                    Text(
                                        text = "$pageCount pág(s). activas$omittedSuffix",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (lowQualityCount > 0) kuro.warning else kuro.textSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = ch.pageUrl,
                                        fontFamily = KuroMonoFont,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = kuro.textMuted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                IconButton(
                                    enabled = !isCreating,
                                    onClick = { editingChapterId = ch.id },
                                    modifier = Modifier
                                        .defaultMinSize(48.dp, 48.dp)
                                        .testTag("finalize_edit_chapter_$idx")
                                ) {
                                    Icon(Icons.Default.Edit, "Editar páginas del capítulo", tint = kuro.accent)
                                }
                                IconButton(
                                    enabled = !isCreating && idx > 0,
                                    onClick = { onMoveChapter(idx, idx - 1) },
                                    modifier = Modifier.defaultMinSize(48.dp, 48.dp)
                                ) {
                                    Icon(Icons.Default.ArrowUpward, "Subir capítulo", tint = if (idx > 0) kuro.textPrimary else kuro.textMuted)
                                }
                                IconButton(
                                    enabled = !isCreating && idx < stagedChapters.lastIndex,
                                    onClick = { onMoveChapter(idx, idx + 1) },
                                    modifier = Modifier.defaultMinSize(48.dp, 48.dp)
                                ) {
                                    Icon(Icons.Default.ArrowDownward, "Bajar capítulo", tint = if (idx < stagedChapters.lastIndex) kuro.textPrimary else kuro.textMuted)
                                }
                                IconButton(
                                    enabled = !isCreating,
                                    onClick = { onRemoveChapter(ch.id) },
                                    modifier = Modifier.defaultMinSize(48.dp, 48.dp)
                                ) {
                                    Icon(Icons.Default.Close, "Quitar capítulo", tint = kuro.danger)
                                }
                            }
                        }
                    }
                }

                Surface(
                    color = kuro.bgSurface,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(0.5.dp, kuro.border)
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(16.dp)
                    ) {
                        if (isCreating) {
                            val fraction = if (progress != null && progress.second > 0) {
                                (progress.first.toFloat() / progress.second).coerceIn(0f, 1f)
                            } else 0f
                            LinearProgressIndicator(
                                progress = { fraction },
                                color = kuro.accent,
                                trackColor = kuro.bgElevated,
                                modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(99.dp))
                            )
                            Text(
                                text = if (progress != null) "Empaquetando CBZ (${progress.first}/${progress.second} imágenes)..." else "Generando manga CBZ...",
                                fontFamily = KuroMonoFont,
                                style = MaterialTheme.typography.labelSmall,
                                color = kuro.accent
                            )
                        }

                        if (isCreating) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                OutlinedButton(
                                    onClick = onDismiss,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("finalize_background_btn")
                                ) {
                                    Text("Segundo plano", color = kuro.accent, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                                }
                                OutlinedButton(
                                    onClick = {
                                        onCancelCreate()
                                        onDismiss()
                                    },
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("finalize_cancel_download_btn")
                                ) {
                                    Icon(Icons.Default.Close, null, tint = kuro.danger, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Cancelar", color = kuro.danger, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                                }
                            }
                        } else {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                OutlinedButton(
                                    enabled = canBuild,
                                    onClick = { onBuildNow(title, author, direction, selectedSeriesId, false) },
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .weight(1.1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("finalize_build_save_btn")
                                ) {
                                    Icon(Icons.Default.Save, null, tint = kuro.textPrimary, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(5.dp))
                                    Text(
                                        text = "Guardar ($totalPages)",
                                        color = kuro.textPrimary,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Button(
                                    enabled = canBuild,
                                    onClick = { onBuildNow(title, author, direction, selectedSeriesId, true) },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = kuro.accent,
                                        contentColor = MaterialTheme.colorScheme.onPrimary
                                    ),
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .weight(1.25f)
                                        .heightIn(min = 48.dp)
                                        .testTag("finalize_build_and_read_btn")
                                ) {
                                    Icon(Icons.Default.PlayArrow, null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Guardar y leer", maxLines = 1, softWrap = false)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    val editingChapter = stagedChapters.firstOrNull { it.id == editingChapterId }
    if (editingChapter != null && !isCreating) {
        StagedChapterPagesEditorDialog(
            chapter = editingChapter,
            onSave = { updated ->
                onUpdateChapter(updated)
                editingChapterId = null
            },
            onDismiss = { editingChapterId = null }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StagedChapterPagesEditorDialog(
    chapter: StagedWebChapter,
    onSave: (StagedWebChapter) -> Unit,
    onDismiss: () -> Unit
) {
    val kuro = LocalKuroColors.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    var chapterTitle by remember(chapter.id) { mutableStateOf(chapter.title) }
    var images by remember(chapter.id, chapter.images) { mutableStateOf(chapter.images) }
    var zoomedImage by remember { mutableStateOf<ExtractedWebImage?>(null) }
    var draggedItemId by remember { mutableStateOf<String?>(null) }
    var draggedOffsetY by remember { mutableFloatStateOf(0f) }
    val currentImages by rememberUpdatedState(images)

    val selectedCount = remember(images) { images.count { it.selected } }
    val lowQualityDisabledCount = remember(images) { images.count { !it.selected && it.isLowQuality } }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = kuro.bgBase,
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .testTag("staged_chapter_pages_editor")
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(kuro.bgSurface)
                        .border(0.5.dp, kuro.border)
                        .padding(horizontal = 8.dp, vertical = 10.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.defaultMinSize(48.dp, 48.dp)
                        ) {
                            Icon(Icons.Default.Close, contentDescription = "Cerrar", tint = kuro.textPrimary)
                        }
                        Column {
                            Text(
                                text = "Editar páginas · Cap. ${chapter.chapterNumber}",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = kuro.textPrimary
                            )
                            Text(
                                text = "$selectedCount / ${images.size} activas" +
                                    if (lowQualityDisabledCount > 0) " · $lowQualityDisabledCount baja calidad omitida(s)" else "",
                                fontFamily = KuroMonoFont,
                                style = MaterialTheme.typography.labelSmall,
                                color = kuro.accent
                            )
                        }
                    }
                    Button(
                        onClick = {
                            onSave(
                                chapter.copy(
                                    title = chapterTitle.trim().ifBlank { chapter.title },
                                    images = images
                                )
                            )
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = kuro.accent,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("staged_chapter_editor_save")
                    ) {
                        Text("Guardar cambios", maxLines = 1, softWrap = false)
                    }
                }

                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    item(key = "header_title") {
                        OutlinedTextField(
                            value = chapterTitle,
                            onValueChange = { chapterTitle = it },
                            label = { Text("Título del capítulo") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    item(key = "header_tools") {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                QuickToolChip(
                                    label = "Activar todas",
                                    icon = Icons.Default.DoneAll,
                                    enabled = true,
                                    onClick = { images = images.map { it.copy(selected = true) } }
                                )
                                QuickToolChip(
                                    label = "Desactivar todas",
                                    icon = Icons.Default.RemoveDone,
                                    enabled = true,
                                    onClick = { images = images.map { it.copy(selected = false) } }
                                )
                                QuickToolChip(
                                    label = "Solo buena calidad",
                                    icon = Icons.Default.FilterAlt,
                                    enabled = true,
                                    onClick = {
                                        images = images.map { img ->
                                            img.copy(selected = !img.isLowQuality)
                                        }
                                    }
                                )
                                QuickToolChip(
                                    label = "Invertir orden",
                                    icon = Icons.Default.SwapVert,
                                    enabled = true,
                                    onClick = { images = images.reversed() }
                                )
                            }
                            Text(
                                text = "Mantén pulsada cualquier imagen para arrastrarla y reordenarla.",
                                style = MaterialTheme.typography.labelSmall,
                                color = kuro.textMuted
                            )
                        }
                    }

                    itemsIndexed(images, key = { _, item -> item.id }) { idx, img ->
                        val isDragged = draggedItemId == img.id
                        Surface(
                            color = when {
                                isDragged -> kuro.bgElevated
                                img.selected -> kuro.bgCard
                                else -> kuro.bgSurface.copy(alpha = 0.65f)
                            },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(
                                    if (isDragged) {
                                        Modifier
                                            .zIndex(1f)
                                            .graphicsLayer {
                                                translationY = draggedOffsetY
                                                scaleX = 1.02f
                                                scaleY = 1.02f
                                                shadowElevation = 14f
                                            }
                                    } else {
                                        Modifier.animateItem()
                                    }
                                )
                                .border(
                                    if (isDragged) 1.5.dp else 1.dp,
                                    when {
                                        isDragged -> kuro.accent
                                        img.selected -> kuro.accent.copy(alpha = 0.45f)
                                        img.isLowQuality -> kuro.warning.copy(alpha = 0.4f)
                                        else -> kuro.border
                                    },
                                    RoundedCornerShape(14.dp)
                                )
                                .clip(RoundedCornerShape(14.dp))
                                .pointerInput(img.id) {
                                    detectDragGesturesAfterLongPress(
                                        onDragStart = {
                                            draggedItemId = img.id
                                            draggedOffsetY = 0f
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        },
                                        onDragEnd = {
                                            draggedItemId = null
                                            draggedOffsetY = 0f
                                        },
                                        onDragCancel = {
                                            draggedItemId = null
                                            draggedOffsetY = 0f
                                        },
                                        onDrag = { change, dragAmount ->
                                            change.consume()
                                            draggedOffsetY += dragAmount.y
                                            val list = currentImages
                                            val curIdx = list.indexOfFirst { it.id == img.id }
                                            if (curIdx >= 0) {
                                                val visibleItems = listState.layoutInfo.visibleItemsInfo
                                                val curInfo = visibleItems.firstOrNull { it.key == img.id }
                                                if (curInfo != null) {
                                                    val curCenter = curInfo.offset + curInfo.size / 2f + draggedOffsetY
                                                    val targetInfo = visibleItems.firstOrNull { info ->
                                                        info.key != img.id &&
                                                            list.any { it.id == info.key } &&
                                                            curCenter >= info.offset.toFloat() &&
                                                            curCenter <= (info.offset + info.size).toFloat()
                                                    }
                                                    if (targetInfo != null) {
                                                        val targetIdx = list.indexOfFirst { it.id == targetInfo.key }
                                                        if (targetIdx >= 0 && targetIdx != curIdx) {
                                                            val mutable = list.toMutableList()
                                                            val moved = mutable.removeAt(curIdx)
                                                            mutable.add(targetIdx, moved)
                                                            images = mutable
                                                            draggedOffsetY -= (targetInfo.offset - curInfo.offset).toFloat()
                                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                        }
                                                    }
                                                    val viewportEnd = listState.layoutInfo.viewportEndOffset
                                                    val viewportStart = listState.layoutInfo.viewportStartOffset
                                                    val draggedBottom = curInfo.offset + curInfo.size + draggedOffsetY
                                                    val draggedTop = curInfo.offset + draggedOffsetY
                                                    if (draggedBottom > viewportEnd - 60f) {
                                                        scope.launch { listState.scrollBy(18f) }
                                                    } else if (draggedTop < viewportStart + 60f) {
                                                        scope.launch { listState.scrollBy(-18f) }
                                                    }
                                                }
                                            }
                                        }
                                    )
                                }
                                .clickable {
                                    images = images.mapIndexed { i, it ->
                                        if (i == idx) it.copy(selected = !it.selected) else it
                                    }
                                }
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.DragIndicator,
                                    contentDescription = "Mantén pulsado para arrastrar",
                                    tint = if (isDragged) kuro.accent else kuro.textMuted,
                                    modifier = Modifier
                                        .padding(end = 6.dp)
                                        .size(20.dp)
                                )
                                Box(
                                    modifier = Modifier
                                        .width(62.dp)
                                        .height(86.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(kuro.bgElevated)
                                        .clickable { zoomedImage = img }
                                ) {
                                    WebImageThumbnail(
                                        image = img,
                                        referer = chapter.pageUrl,
                                        userAgent = chapter.userAgent,
                                        cookies = chapter.cookies,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.TopStart)
                                            .padding(4.dp)
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(Color.Black.copy(alpha = 0.72f))
                                            .padding(horizontal = 5.dp, vertical = 2.dp)
                                    ) {
                                        Text(
                                            text = "#${idx + 1}",
                                            fontFamily = KuroMonoFont,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color.White
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.BottomEnd)
                                            .padding(4.dp)
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(Color.Black.copy(alpha = 0.65f))
                                            .padding(2.dp)
                                    ) {
                                        Icon(Icons.Default.ZoomIn, null, tint = Color.White, modifier = Modifier.size(12.dp))
                                    }
                                }

                                Spacer(modifier = Modifier.width(10.dp))

                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = if (img.width > 0 && img.height > 0) "${img.width} × ${img.height}" else "Imagen Web",
                                            fontFamily = KuroMonoFont,
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (img.selected) kuro.accent else kuro.textMuted
                                        )
                                        if (img.isLowQuality) {
                                            Box(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(6.dp))
                                                    .background(kuro.warning.copy(alpha = 0.18f))
                                                    .padding(horizontal = 5.dp, vertical = 1.dp)
                                            ) {
                                                Text(
                                                    text = if (img.selected) "Baja calidad" else "Baja calidad · Omitida",
                                                    fontFamily = KuroMonoFont,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = kuro.warning
                                                )
                                            }
                                        }
                                    }
                                    if (img.isLowQuality && img.qualityReason.isNotBlank()) {
                                        Text(
                                            text = img.qualityReason,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = kuro.warning,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Text(
                                        text = if (img.isCanvasDataUri) "data:image/..." else (img.highResUrl ?: img.url),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = kuro.textMuted,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    IconButton(
                                        enabled = idx > 0,
                                        onClick = {
                                            val mutable = images.toMutableList()
                                            val tmp = mutable[idx - 1]
                                            mutable[idx - 1] = mutable[idx]
                                            mutable[idx] = tmp
                                            images = mutable
                                        },
                                        modifier = Modifier.defaultMinSize(48.dp, 48.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.ArrowUpward,
                                            contentDescription = "Subir página",
                                            tint = if (idx > 0) kuro.textPrimary else kuro.textMuted.copy(alpha = 0.3f),
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    IconButton(
                                        enabled = idx < images.lastIndex,
                                        onClick = {
                                            val mutable = images.toMutableList()
                                            val tmp = mutable[idx + 1]
                                            mutable[idx + 1] = mutable[idx]
                                            mutable[idx] = tmp
                                            images = mutable
                                        },
                                        modifier = Modifier.defaultMinSize(48.dp, 48.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.ArrowDownward,
                                            contentDescription = "Bajar página",
                                            tint = if (idx < images.lastIndex) kuro.textPrimary else kuro.textMuted.copy(alpha = 0.3f),
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }

                                IconButton(
                                    onClick = {
                                        images = images.filterIndexed { i, _ -> i != idx }
                                    },
                                    modifier = Modifier.defaultMinSize(48.dp, 48.dp)
                                ) {
                                    Icon(Icons.Default.DeleteOutline, "Eliminar página", tint = kuro.danger, modifier = Modifier.size(18.dp))
                                }

                                Checkbox(
                                    checked = img.selected,
                                    onCheckedChange = { checked ->
                                        images = images.mapIndexed { i, it ->
                                            if (i == idx) it.copy(selected = checked) else it
                                        }
                                    },
                                    colors = CheckboxDefaults.colors(checkedColor = kuro.accent, uncheckedColor = kuro.textMuted),
                                    modifier = Modifier.testTag("chapter_editor_toggle_$idx")
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    zoomedImage?.let { img ->
        Dialog(onDismissRequest = { zoomedImage = null }) {
            Surface(
                color = kuro.bgCard,
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, kuro.border, RoundedCornerShape(20.dp))
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = buildString {
                                append(if (img.width > 0) "${img.width} × ${img.height}" else "Vista previa")
                                if (!img.highResUrl.isNullOrBlank()) append(" · HD / Original")
                            },
                            fontFamily = KuroMonoFont,
                            style = MaterialTheme.typography.labelMedium,
                            color = kuro.accent
                        )
                        IconButton(onClick = { zoomedImage = null }) {
                            Icon(Icons.Default.Close, "Cerrar", tint = kuro.textPrimary)
                        }
                    }
                    WebImageThumbnail(
                        image = img,
                        referer = chapter.pageUrl,
                        userAgent = chapter.userAgent,
                        cookies = chapter.cookies,
                        contentScale = ContentScale.Fit,
                        isZoomed = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(420.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(kuro.bgElevated)
                    )
                }
            }
        }
    }
}

