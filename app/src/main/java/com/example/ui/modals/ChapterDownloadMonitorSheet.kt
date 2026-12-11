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
import androidx.compose.material.icons.filled.BrokenImage
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.example.data.model.ChapterDownloadStatus
import com.example.data.model.ChapterTaskState
import com.example.data.model.MangaItem
import com.example.data.web.BackgroundBookTask
import com.example.data.web.BackgroundTaskStatus
import com.example.data.web.KuroDownloadWorker
import com.example.ui.theme.KuroMonoFont
import com.example.ui.theme.LocalKuroColors
import kotlinx.coroutines.delay
import java.io.File
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChapterDownloadMonitorSheet(
    task: BackgroundBookTask,
    manga: MangaItem?,
    onPauseTask: (String) -> Unit,
    onResumeTask: (String) -> Unit,
    onCancelTask: (String) -> Unit,
    onPauseChapter: (String, Int) -> Unit,
    onResumeChapter: (String, Int) -> Unit,
    onRetryChapter: (String, Int) -> Unit,
    onCancelChapter: (String, Int) -> Unit,
    onOpenMangaChapter: (mangaId: String, startPage: Int) -> Unit,
    onDismiss: () -> Unit
) {
    val kuro = LocalKuroColors.current
    var filterTab by remember { mutableIntStateOf(0) } // 0=Todos, 1=Activos, 2=Completos, 3=Pausados, 4=Error
    var detailsChapterIndex by remember { mutableStateOf<Int?>(null) }

    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(task.id, task.status) {
        while (task.status == BackgroundTaskStatus.RUNNING || task.status == BackgroundTaskStatus.QUEUED) {
            nowMs = System.currentTimeMillis()
            delay(800L)
        }
    }

    val isTaskActive = task.status == BackgroundTaskStatus.RUNNING || task.status == BackgroundTaskStatus.QUEUED
    val chapters = task.chapterStates
    val completedCount = chapters.count { it.status == ChapterDownloadStatus.COMPLETED }
    val activeCount = chapters.count {
        it.status == ChapterDownloadStatus.DETECTING_IMAGES ||
            it.status == ChapterDownloadStatus.DOWNLOADING ||
            it.status == ChapterDownloadStatus.QUEUED
    }
    val pausedCount = chapters.count { it.status == ChapterDownloadStatus.PAUSED }
    val failedCount = chapters.count { it.status == ChapterDownloadStatus.FAILED || it.status == ChapterDownloadStatus.CANCELLED }

    val filteredChapters = remember(chapters, filterTab) {
        when (filterTab) {
            1 -> chapters.filter {
                it.status == ChapterDownloadStatus.DETECTING_IMAGES ||
                    it.status == ChapterDownloadStatus.DOWNLOADING ||
                    it.status == ChapterDownloadStatus.QUEUED
            }
            2 -> chapters.filter { it.status == ChapterDownloadStatus.COMPLETED }
            3 -> chapters.filter { it.status == ChapterDownloadStatus.PAUSED }
            4 -> chapters.filter { it.status == ChapterDownloadStatus.FAILED || it.status == ChapterDownloadStatus.CANCELLED }
            else -> chapters
        }
    }

    fun resolveStartPageForChapter(chState: ChapterTaskState): Int {
        val list = manga?.chapters.orEmpty()
        val match = list.firstOrNull { ch ->
            ch.chapterNumber == chState.chapterNumber ||
                (!chState.folderPath.isNullOrBlank() && ch.folderPath == chState.folderPath)
        }
        return match?.startPage?.takeIf { it > 0 } ?: 1
    }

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
                .testTag("chapter_monitor_dialog")
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Header
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(kuro.bgSurface)
                        .border(0.5.dp, kuro.border)
                        .padding(horizontal = 8.dp, vertical = 8.dp)
                ) {
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("chapter_monitor_close_btn")
                    ) {
                        Icon(Icons.Default.Close, "Cerrar monitor de capítulos", tint = kuro.textPrimary)
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = task.title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = kuro.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${completedCount}/${chapters.size} cap. listos · ${(task.progressFraction * 100).toInt()}% global",
                            fontFamily = KuroMonoFont,
                            style = MaterialTheme.typography.labelSmall,
                            color = kuro.accent
                        )
                    }
                    if (manga != null && manga.pageCount > 0) {
                        Button(
                            onClick = { onOpenMangaChapter(manga.id, 1) },
                            colors = ButtonDefaults.buttonColors(containerColor = kuro.success),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("chapter_monitor_open_manga_btn")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.MenuBook, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Abrir", maxLines = 1, softWrap = false)
                        }
                    }
                }

                // Overall Manga Progress Card + Global Controls
                Surface(
                    color = kuro.bgCard,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                        .border(1.dp, kuro.border, RoundedCornerShape(16.dp))
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(12.dp)
                    ) {
                        val globalSpeed = KuroDownloadWorker.formatSpeedBytesPerSec(task.currentSpeedBytesPerSec)
                        val globalElapsed = if (isTaskActive) {
                            (nowMs - task.startedAtMs).coerceAtLeast(task.elapsedMs)
                        } else task.elapsedMs

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Progreso general: ${(task.progressFraction * 100).toInt()}%",
                                fontFamily = KuroMonoFont,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = kuro.textPrimary
                            )
                            Text(
                                text = buildString {
                                    if (globalSpeed.isNotBlank()) {
                                        append(globalSpeed)
                                        append(" · ")
                                    }
                                    append("Transc. ${formatDurationShort(globalElapsed)}")
                                },
                                fontFamily = KuroMonoFont,
                                style = MaterialTheme.typography.labelSmall,
                                color = kuro.textSecondary
                            )
                        }
                        LinearProgressIndicator(
                            progress = { task.progressFraction },
                            color = when (task.status) {
                                BackgroundTaskStatus.COMPLETED -> kuro.success
                                BackgroundTaskStatus.FAILED -> kuro.danger
                                BackgroundTaskStatus.PAUSED -> kuro.warning
                                else -> kuro.accent
                            },
                            trackColor = kuro.bgBase,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(99.dp))
                        )
                        if (task.statusDetail.isNotBlank()) {
                            Text(
                                text = task.statusDetail,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (task.status == BackgroundTaskStatus.FAILED) kuro.danger else kuro.textSecondary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (task.status == BackgroundTaskStatus.FAILED && !task.errorMessage.isNullOrBlank()) {
                            Text(
                                text = task.errorMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = kuro.danger
                            )
                        }
                        if (!task.mangaOutputRootPath.isNullOrBlank()) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(Icons.Default.FolderOpen, null, tint = kuro.textMuted, modifier = Modifier.size(14.dp))
                                Text(
                                    text = "Carpeta: Manga/${File(task.mangaOutputRootPath).name}/Capítulo 00X/",
                                    fontFamily = KuroMonoFont,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = kuro.textMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            if (isTaskActive) {
                                OutlinedButton(
                                    onClick = { onPauseTask(task.id) },
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("chapter_monitor_pause_all_btn")
                                ) {
                                    Icon(Icons.Default.Pause, null, tint = kuro.warning, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Pausar todo", color = kuro.warning, maxLines = 1, softWrap = false)
                                }
                                OutlinedButton(
                                    onClick = { onCancelTask(task.id) },
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("chapter_monitor_cancel_all_btn")
                                ) {
                                    Icon(Icons.Default.Cancel, null, tint = kuro.danger, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Cancelar todo", color = kuro.danger, maxLines = 1, softWrap = false)
                                }
                            } else if (task.status == BackgroundTaskStatus.PAUSED || task.status == BackgroundTaskStatus.FAILED) {
                                Button(
                                    onClick = { onResumeTask(task.id) },
                                    colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("chapter_monitor_resume_all_btn")
                                ) {
                                    Icon(Icons.Default.PlayArrow, null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Reanudar todo", maxLines = 1, softWrap = false)
                                }
                            }
                        }
                    }
                }

                // Filter Strip
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 14.dp)
                ) {
                    listOf(
                        0 to "Todos (${chapters.size})",
                        1 to "En curso ($activeCount)",
                        2 to "Completos ($completedCount)",
                        3 to "Pausados ($pausedCount)",
                        4 to "Error/Canc. ($failedCount)"
                    ).forEach { (idx, label) ->
                        FilterChip(
                            selected = filterTab == idx,
                            onClick = { filterTab = idx },
                            label = { Text(label, maxLines = 1, softWrap = false) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = kuro.accentSubtle,
                                selectedLabelColor = kuro.accent
                            ),
                            modifier = Modifier.testTag("chapter_filter_$idx")
                        )
                    }
                }

                HorizontalDivider(color = kuro.border, thickness = 0.5.dp, modifier = Modifier.padding(top = 6.dp))

                LazyColumn(
                    contentPadding = PaddingValues(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    items(filteredChapters, key = { it.chapterIndex }) { ch ->
                        ChapterProgressCard(
                            taskId = task.id,
                            chapter = ch,
                            nowMs = nowMs,
                            canOpenChapter = manga != null && ch.downloadedCount > 0,
                            onPause = { onPauseChapter(task.id, ch.chapterIndex) },
                            onResume = { onResumeChapter(task.id, ch.chapterIndex) },
                            onRetry = { onRetryChapter(task.id, ch.chapterIndex) },
                            onCancel = { onCancelChapter(task.id, ch.chapterIndex) },
                            onOpenDetails = { detailsChapterIndex = ch.chapterIndex },
                            onOpenReader = {
                                if (manga != null) {
                                    onOpenMangaChapter(manga.id, resolveStartPageForChapter(ch))
                                }
                            }
                        )
                    }
                }
            }
        }
    }

    val selectedDetailChapter = detailsChapterIndex?.let { idx ->
        chapters.firstOrNull { it.chapterIndex == idx }
    }
    if (selectedDetailChapter != null) {
        ChapterDetailsDialog(
            chapter = selectedDetailChapter,
            canOpenReader = manga != null && selectedDetailChapter.downloadedCount > 0,
            onRetryChapter = {
                onRetryChapter(task.id, selectedDetailChapter.chapterIndex)
                detailsChapterIndex = null
            },
            onOpenReader = {
                if (manga != null) {
                    detailsChapterIndex = null
                    onOpenMangaChapter(manga.id, resolveStartPageForChapter(selectedDetailChapter))
                }
            },
            onDismiss = { detailsChapterIndex = null }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChapterProgressCard(
    taskId: String,
    chapter: ChapterTaskState,
    nowMs: Long,
    canOpenChapter: Boolean,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onRetry: () -> Unit,
    onCancel: () -> Unit,
    onOpenDetails: () -> Unit,
    onOpenReader: () -> Unit
) {
    val kuro = LocalKuroColors.current
    val isActive = chapter.status == ChapterDownloadStatus.DETECTING_IMAGES ||
        chapter.status == ChapterDownloadStatus.DOWNLOADING
    val liveElapsed = if (isActive && chapter.startedAtMs != null) {
        (nowMs - chapter.startedAtMs).coerceAtLeast(chapter.elapsedMs)
    } else chapter.elapsedMs
    val eta = chapter.observedEtaMs()
    val speed = KuroDownloadWorker.formatSpeedBytesPerSec(chapter.speedBytesPerSec)

    val chapterPrefix = String.format(Locale.US, "Capítulo %03d", chapter.chapterNumber)
    val headline = when {
        chapter.status == ChapterDownloadStatus.COMPLETED && chapter.detectedCount > 0 ->
            "$chapterPrefix — ${chapter.downloadedCount}/${chapter.detectedCount} imágenes — Completado"
        chapter.status == ChapterDownloadStatus.DOWNLOADING && chapter.detectedCount > 0 ->
            "$chapterPrefix — ${chapter.downloadedCount}/${chapter.detectedCount} imágenes — ${chapter.progressPercent} %"
        chapter.detectedCount > 0 ->
            "$chapterPrefix — ${chapter.downloadedCount}/${chapter.detectedCount} imágenes — ${chapter.status.labelEs}"
        else ->
            "$chapterPrefix — ${chapter.status.labelEs}"
    }

    val statusColor = when (chapter.status) {
        ChapterDownloadStatus.COMPLETED -> kuro.success
        ChapterDownloadStatus.FAILED -> kuro.danger
        ChapterDownloadStatus.PAUSED -> kuro.warning
        ChapterDownloadStatus.CANCELLED -> kuro.textMuted
        else -> kuro.accent
    }

    Surface(
        color = kuro.bgCard,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, statusColor.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onOpenDetails)
            .testTag("chapter_card_${taskId}_${chapter.chapterIndex}")
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                when (chapter.status) {
                    ChapterDownloadStatus.COMPLETED -> Icon(Icons.Default.CheckCircle, null, tint = kuro.success, modifier = Modifier.size(18.dp))
                    ChapterDownloadStatus.FAILED -> Icon(Icons.Default.ErrorOutline, null, tint = kuro.danger, modifier = Modifier.size(18.dp))
                    ChapterDownloadStatus.PAUSED -> Icon(Icons.Default.Pause, null, tint = kuro.warning, modifier = Modifier.size(18.dp))
                    ChapterDownloadStatus.CANCELLED -> Icon(Icons.Default.Cancel, null, tint = kuro.textMuted, modifier = Modifier.size(18.dp))
                    ChapterDownloadStatus.QUEUED -> Icon(Icons.Default.Schedule, null, tint = kuro.textMuted, modifier = Modifier.size(18.dp))
                    else -> CircularProgressIndicator(color = kuro.accent, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = headline,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = kuro.textPrimary
                    )
                    if (chapter.title.isNotBlank() && !chapter.title.equals(chapterPrefix, ignoreCase = true)) {
                        Text(
                            text = chapter.title,
                            style = MaterialTheme.typography.bodySmall,
                            color = kuro.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(statusColor.copy(alpha = 0.14f))
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = chapter.status.labelEs,
                        fontFamily = KuroMonoFont,
                        style = MaterialTheme.typography.labelSmall,
                        color = statusColor
                    )
                }
            }

            if (chapter.detectedCount > 0 || isActive) {
                LinearProgressIndicator(
                    progress = { chapter.progressFraction },
                    color = statusColor,
                    trackColor = kuro.bgBase,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(99.dp))
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = buildString {
                        append("Detect.: ${chapter.detectedCount} · Desc.: ${chapter.downloadedCount}")
                        val pending = (chapter.detectedCount - chapter.downloadedCount - chapter.failedCount).coerceAtLeast(0)
                        if (pending > 0 && chapter.status != ChapterDownloadStatus.COMPLETED) {
                            append(" · Pend.: $pending")
                        }
                        if (chapter.failedCount > 0) {
                            append(" · Err.: ${chapter.failedCount}")
                        }
                    },
                    fontFamily = KuroMonoFont,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (chapter.failedCount > 0) kuro.danger else kuro.textMuted
                )
                Text(
                    text = buildString {
                        if (speed.isNotBlank()) {
                            append(speed)
                            append(" · ")
                        }
                        if (liveElapsed > 0L) {
                            append(formatDurationShort(liveElapsed))
                        }
                        if (eta != null) {
                            append(" · Rest. ~${formatDurationShort(eta)}")
                        }
                    }.ifBlank { "--" },
                    fontFamily = KuroMonoFont,
                    style = MaterialTheme.typography.labelSmall,
                    color = kuro.textSecondary
                )
            }

            if (!chapter.errorMessage.isNullOrBlank()) {
                Text(
                    text = chapter.errorMessage,
                    style = MaterialTheme.typography.labelSmall,
                    color = kuro.danger
                )
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                if (chapter.status == ChapterDownloadStatus.QUEUED || isActive) {
                    OutlinedButton(
                        onClick = onPause,
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("chapter_pause_${chapter.chapterIndex}")
                    ) {
                        Icon(Icons.Default.Pause, null, tint = kuro.warning, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Pausar", color = kuro.warning, maxLines = 1, softWrap = false)
                    }
                }
                if (chapter.status == ChapterDownloadStatus.PAUSED) {
                    Button(
                        onClick = onResume,
                        colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("chapter_resume_${chapter.chapterIndex}")
                    ) {
                        Icon(Icons.Default.PlayArrow, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Reanudar", maxLines = 1, softWrap = false)
                    }
                }
                if (chapter.status == ChapterDownloadStatus.FAILED || chapter.status == ChapterDownloadStatus.CANCELLED) {
                    Button(
                        onClick = onRetry,
                        colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("chapter_retry_${chapter.chapterIndex}")
                    ) {
                        Icon(Icons.Default.Refresh, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Reintentar", maxLines = 1, softWrap = false)
                    }
                }
                if (chapter.status != ChapterDownloadStatus.COMPLETED && chapter.status != ChapterDownloadStatus.CANCELLED) {
                    OutlinedButton(
                        onClick = onCancel,
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("chapter_cancel_${chapter.chapterIndex}")
                    ) {
                        Icon(Icons.Default.Cancel, null, tint = kuro.danger, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Cancelar", color = kuro.danger, maxLines = 1, softWrap = false)
                    }
                }
                OutlinedButton(
                    onClick = onOpenDetails,
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("chapter_details_${chapter.chapterIndex}")
                ) {
                    Icon(Icons.Default.Info, null, tint = kuro.textSecondary, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Detalles", color = kuro.textPrimary, maxLines = 1, softWrap = false)
                }
                if (canOpenChapter) {
                    Button(
                        onClick = onOpenReader,
                        colors = ButtonDefaults.buttonColors(containerColor = kuro.success),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("chapter_read_${chapter.chapterIndex}")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.MenuBook, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Leer", maxLines = 1, softWrap = false)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChapterDetailsDialog(
    chapter: ChapterTaskState,
    canOpenReader: Boolean,
    onRetryChapter: () -> Unit,
    onOpenReader: () -> Unit,
    onDismiss: () -> Unit
) {
    val kuro = LocalKuroColors.current
    var imgFilter by remember { mutableIntStateOf(0) } // 0=Todas, 1=Completadas, 2=Pendientes/Error
    val imgs = remember(chapter.images, imgFilter) {
        when (imgFilter) {
            1 -> chapter.images.filter { it.completed }
            2 -> chapter.images.filter { !it.completed }
            else -> chapter.images
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = kuro.bgBase,
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier
                .fillMaxSize()
                .padding(14.dp)
                .statusBarsPadding()
                .navigationBarsPadding()
                .border(1.dp, kuro.border, RoundedCornerShape(18.dp))
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(kuro.bgSurface)
                        .padding(horizontal = 8.dp, vertical = 8.dp)
                ) {
                    IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Default.Close, "Cerrar detalles", tint = kuro.textPrimary)
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Capítulo ${String.format(Locale.US, "%03d", chapter.chapterNumber)} · ${chapter.title}",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = kuro.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${chapter.downloadedCount}/${chapter.detectedCount} descargadas · ${chapter.failedCount} errores",
                            fontFamily = KuroMonoFont,
                            style = MaterialTheme.typography.labelSmall,
                            color = kuro.textSecondary
                        )
                    }
                }

                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(12.dp)
                ) {
                    if (!chapter.folderPath.isNullOrBlank()) {
                        Text(
                            text = "Carpeta: ${chapter.folderPath}",
                            fontFamily = KuroMonoFont,
                            style = MaterialTheme.typography.labelSmall,
                            color = kuro.textMuted
                        )
                    }
                    if (!chapter.errorMessage.isNullOrBlank()) {
                        Surface(
                            color = kuro.danger.copy(alpha = 0.12f),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Error del capítulo: ${chapter.errorMessage}",
                                style = MaterialTheme.typography.bodySmall,
                                color = kuro.danger,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (canOpenReader) {
                            Button(
                                onClick = onOpenReader,
                                colors = ButtonDefaults.buttonColors(containerColor = kuro.success),
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Icon(Icons.AutoMirrored.Filled.MenuBook, null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Abrir capítulo", maxLines = 1, softWrap = false)
                            }
                        }
                        if (chapter.status != ChapterDownloadStatus.COMPLETED) {
                            OutlinedButton(
                                onClick = onRetryChapter,
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Icon(Icons.Default.Refresh, null, tint = kuro.accent, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Reintentar capítulo", color = kuro.accent, maxLines = 1, softWrap = false)
                            }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        val done = chapter.images.count { it.completed }
                        val miss = chapter.images.count { !it.completed }
                        FilterChip(
                            selected = imgFilter == 0,
                            onClick = { imgFilter = 0 },
                            label = { Text("Todas (${chapter.images.size})") }
                        )
                        FilterChip(
                            selected = imgFilter == 1,
                            onClick = { imgFilter = 1 },
                            label = { Text("Listas ($done)") }
                        )
                        FilterChip(
                            selected = imgFilter == 2,
                            onClick = { imgFilter = 2 },
                            label = { Text("Faltantes/Error ($miss)") }
                        )
                    }
                }

                HorizontalDivider(color = kuro.border, thickness = 0.5.dp)

                if (imgs.isEmpty()) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(24.dp)
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Default.Collections, null, tint = kuro.textMuted, modifier = Modifier.size(34.dp))
                            Text("No hay imágenes en este filtro.", color = kuro.textSecondary)
                        }
                    }
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        items(imgs, key = { it.imageIndex }) { img ->
                            Surface(
                                color = kuro.bgCard,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(
                                        1.dp,
                                        if (!img.error.isNullOrBlank()) kuro.danger.copy(alpha = 0.45f) else kuro.border,
                                        RoundedCornerShape(10.dp)
                                    )
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.padding(8.dp)
                                ) {
                                    val thumbFile = img.localPath?.let { File(it) }?.takeIf { it.exists() && it.length() > 0L }
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .size(48.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(kuro.bgElevated)
                                    ) {
                                        if (thumbFile != null) {
                                            AsyncImage(
                                                model = thumbFile,
                                                contentDescription = img.fileName,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize()
                                            )
                                        } else {
                                            Icon(
                                                if (!img.error.isNullOrBlank()) Icons.Default.BrokenImage else Icons.Default.Schedule,
                                                null,
                                                tint = if (!img.error.isNullOrBlank()) kuro.danger else kuro.textMuted,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = img.fileName,
                                            fontFamily = KuroMonoFont,
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = kuro.textPrimary
                                        )
                                        Text(
                                            text = when {
                                                !img.error.isNullOrBlank() -> "Error: ${img.error}"
                                                img.completed -> "${img.width}x${img.height} · ${formatBytesCompact(img.byteSize)}"
                                                else -> "Pendiente de descarga"
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (!img.error.isNullOrBlank()) kuro.danger else kuro.textMuted,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Icon(
                                        if (img.completed) Icons.Default.CheckCircle else if (!img.error.isNullOrBlank()) Icons.Default.ErrorOutline else Icons.Default.Schedule,
                                        null,
                                        tint = if (img.completed) kuro.success else if (!img.error.isNullOrBlank()) kuro.danger else kuro.textMuted,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
