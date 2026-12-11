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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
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
import android.content.Intent
import androidx.compose.material.icons.filled.Share
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import com.example.data.model.ChapterDownloadStatus
import com.example.data.model.CrawlTargetType
import com.example.data.model.DocumentTranslationProvider
import com.example.data.web.BackgroundBookTask
import com.example.data.web.BackgroundTaskKind
import com.example.data.web.BackgroundTaskStage
import com.example.data.web.BackgroundTaskStatus
import com.example.data.web.KuroDownloadWorker
import com.example.data.web.NovelAcquisitionSource
import com.example.ui.theme.KuroMonoFont
import com.example.ui.theme.LocalKuroColors
import com.example.ui.theme.LocalKuroStrings
import kotlinx.coroutines.delay
import java.io.File
import java.util.Locale

@Composable
fun BackgroundTaskMiniBanner(
    tasks: List<BackgroundBookTask>,
    onOpenTasks: () -> Unit,
    modifier: Modifier = Modifier
) {
    val active = tasks.firstOrNull {
        it.status == BackgroundTaskStatus.RUNNING || it.status == BackgroundTaskStatus.QUEUED
    } ?: return
    val kuro = LocalKuroColors.current
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(active.id, active.status) {
        while (true) {
            nowMs = System.currentTimeMillis()
            delay(1000L)
        }
    }
    val liveElapsed = (nowMs - active.startedAtMs).coerceAtLeast(active.elapsedMs)
    val eta = active.observedEtaMs()
    val speedLabel = KuroDownloadWorker.formatSpeedBytesPerSec(active.currentSpeedBytesPerSec)

    Surface(
        color = kuro.bgCard,
        shape = RoundedCornerShape(14.dp),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .border(1.dp, kuro.accent.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onOpenTasks)
            .testTag("background_task_mini_banner")
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CircularProgressIndicator(
                    color = kuro.accent,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(15.dp)
                )
                Text(
                    text = active.title,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = kuro.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (speedLabel.isNotBlank()) {
                    Text(
                        text = speedLabel,
                        fontFamily = KuroMonoFont,
                        style = MaterialTheme.typography.labelSmall,
                        color = kuro.success
                    )
                }
                Text(
                    text = "${active.stage.stepIndex}/${BackgroundTaskStage.entries.size} · ${(active.progressFraction * 100).toInt()}%",
                    fontFamily = KuroMonoFont,
                    style = MaterialTheme.typography.labelSmall,
                    color = kuro.accent
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            LinearProgressIndicator(
                progress = { active.progressFraction },
                color = kuro.accent,
                trackColor = kuro.bgElevated,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(RoundedCornerShape(99.dp))
            )
            Spacer(modifier = Modifier.height(4.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = active.statusDetail,
                    style = MaterialTheme.typography.labelSmall,
                    color = kuro.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (eta != null) {
                        "Transc. ${formatDurationShort(liveElapsed)} · Rest. ~${formatDurationShort(eta)}"
                    } else {
                        "Transc. ${formatDurationShort(liveElapsed)}"
                    },
                    fontFamily = KuroMonoFont,
                    style = MaterialTheme.typography.labelSmall,
                    color = kuro.textMuted
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TaskTelemetryCard(
    task: BackgroundBookTask,
    nowMs: Long,
    onPauseTask: (String) -> Unit,
    onResumeTask: (String) -> Unit,
    onCancelTask: (String) -> Unit,
    onRemoveTask: (String) -> Unit,
    onSwitchSource: (String, String) -> Unit,
    onOpenCreatedBook: (String) -> Unit,
    onOpenChapterMonitor: (String) -> Unit = {},
    onPauseChapter: (String, Int) -> Unit = { _, _ -> },
    onResumeChapter: (String, Int) -> Unit = { _, _ -> },
    onRetryChapter: (String, Int) -> Unit = { _, _ -> },
    onRetryDocumentDelivery: (String) -> Unit = {}
) {
    val kuro = LocalKuroColors.current
    val context = LocalContext.current
    var showRemoveTaskConfirm by remember { mutableStateOf(false) }
    val isRunning = task.status == BackgroundTaskStatus.RUNNING || task.status == BackgroundTaskStatus.QUEUED
    val isPaused = task.status == BackgroundTaskStatus.PAUSED
    val elapsed = if (isRunning) (nowMs - task.startedAtMs).coerceAtLeast(task.elapsedMs) else task.elapsedMs
    val eta = task.observedEtaMs()
    val speedLabel = KuroDownloadWorker.formatSpeedBytesPerSec(task.currentSpeedBytesPerSec)

    val borderColor = when (task.status) {
        BackgroundTaskStatus.COMPLETED -> kuro.success.copy(alpha = 0.5f)
        BackgroundTaskStatus.FAILED -> kuro.danger.copy(alpha = 0.55f)
        BackgroundTaskStatus.PAUSED -> kuro.warning.copy(alpha = 0.55f)
        BackgroundTaskStatus.CANCELLED -> kuro.border
        else -> kuro.accent.copy(alpha = 0.55f)
    }

    Surface(
        color = kuro.bgElevated,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, borderColor, RoundedCornerShape(16.dp))
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                when (task.status) {
                    BackgroundTaskStatus.COMPLETED -> Icon(Icons.Default.CheckCircle, null, tint = kuro.success, modifier = Modifier.size(20.dp))
                    BackgroundTaskStatus.FAILED -> Icon(Icons.Default.ErrorOutline, null, tint = kuro.danger, modifier = Modifier.size(20.dp))
                    BackgroundTaskStatus.PAUSED -> Icon(Icons.Default.Pause, null, tint = kuro.warning, modifier = Modifier.size(20.dp))
                    BackgroundTaskStatus.CANCELLED -> Icon(Icons.Default.Cancel, null, tint = kuro.textMuted, modifier = Modifier.size(20.dp))
                    else -> CircularProgressIndicator(color = kuro.accent, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = task.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = kuro.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = buildString {
                            append(task.siteName)
                            append(" · ")
                            append(
                                when (task.taskKind) {
                                    BackgroundTaskKind.DOCUMENT_TRANSLATION -> {
                                        val prov = DocumentTranslationProvider.fromId(task.translationProviderId)
                                        if (task.docFormat.equals("pdf", true)) "PDF (${prov.labelEs})" else "EPUB (${prov.labelEs})"
                                    }
                                    BackgroundTaskKind.MANUAL_MANGA -> "Manga (Por capítulos)"
                                    BackgroundTaskKind.BOOK_CRAWL -> {
                                        if (task.targetType == CrawlTargetType.NOVEL) "EPUB" else "Manga (Por capítulos)"
                                    }
                                }
                            )
                            if (task.activeSourceLabel.isNotBlank()) {
                                append(" · ${task.activeSourceLabel}")
                            }
                            if (!task.translateTargetLang.isNullOrBlank()) {
                                append(" · ${task.sourceLang.uppercase()}→${task.translateTargetLang.uppercase()}")
                            }
                        },
                        fontFamily = KuroMonoFont,
                        style = MaterialTheme.typography.labelSmall,
                        color = kuro.textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (!task.translateTargetLang.isNullOrBlank()) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(kuro.infoAccent.copy(alpha = 0.14f))
                            .padding(horizontal = 7.dp, vertical = 3.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(Icons.Default.Translate, null, tint = kuro.infoAccent, modifier = Modifier.size(12.dp))
                            Text(
                                text = "${task.sourceLang.uppercase()}→${task.translateTargetLang.uppercase()}",
                                fontFamily = KuroMonoFont,
                                style = MaterialTheme.typography.labelSmall,
                                color = kuro.infoAccent
                            )
                        }
                    }
                }
                if (!isRunning) {
                    IconButton(onClick = { showRemoveTaskConfirm = true }, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Default.DeleteOutline, "Eliminar tarea", tint = kuro.textMuted, modifier = Modifier.size(20.dp))
                    }
                }
            }

            if (showRemoveTaskConfirm) {
                AlertDialog(
                    onDismissRequest = { showRemoveTaskConfirm = false },
                    containerColor = kuro.bgCard,
                    title = { Text("¿Eliminar tarea?", color = kuro.textPrimary, fontWeight = FontWeight.Bold) },
                    text = {
                        Text(
                            "Se quitará «${task.title}» del historial de descargas.",
                            style = MaterialTheme.typography.bodySmall,
                            color = kuro.textSecondary
                        )
                    },
                    confirmButton = {
                        Button(
                            onClick = {
                                showRemoveTaskConfirm = false
                                onRemoveTask(task.id)
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = kuro.danger)
                        ) { Text("Eliminar") }
                    },
                    dismissButton = {
                        TextButton(onClick = { showRemoveTaskConfirm = false }) {
                            Text("Cancelar", color = kuro.textSecondary)
                        }
                    }
                )
            }

            // Stage label & speed
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Etapa ${task.stage.stepIndex}/${BackgroundTaskStage.entries.size}: ${task.stage.labelEs} · ${(task.progressFraction * 100).toInt()}%",
                    fontFamily = KuroMonoFont,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = when (task.status) {
                        BackgroundTaskStatus.FAILED -> kuro.danger
                        BackgroundTaskStatus.PAUSED -> kuro.warning
                        else -> kuro.accent
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (speedLabel.isNotBlank() || task.bytesDownloaded > 0L) {
                    Text(
                        text = buildString {
                            if (speedLabel.isNotBlank()) append(speedLabel)
                            if (task.bytesDownloaded > 0L) {
                                if (isNotEmpty()) append(" · ")
                                append(formatBytesCompact(task.bytesDownloaded))
                            }
                        },
                        fontFamily = KuroMonoFont,
                        style = MaterialTheme.typography.labelSmall,
                        color = kuro.success
                    )
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                BackgroundTaskStage.entries.forEach { st ->
                    val isDone = task.status == BackgroundTaskStatus.COMPLETED || st.stepIndex < task.stage.stepIndex
                    val isCurrent = task.status != BackgroundTaskStatus.COMPLETED && st.stepIndex == task.stage.stepIndex
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(4.dp)
                            .clip(RoundedCornerShape(99.dp))
                            .background(
                                when {
                                    task.status == BackgroundTaskStatus.FAILED && isCurrent -> kuro.danger
                                    isPaused && isCurrent -> kuro.warning
                                    isDone -> kuro.success
                                    isCurrent -> kuro.accent
                                    else -> kuro.bgBase
                                }
                            )
                    )
                }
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

            Text(
                text = task.errorMessage ?: task.statusDetail,
                style = MaterialTheme.typography.bodySmall,
                color = if (task.status == BackgroundTaskStatus.FAILED) kuro.danger else kuro.textSecondary
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Unidades ${task.completedUnits}/${task.totalUnits}" +
                        if (task.failedUnits > 0) " · ${task.failedUnits} fallidos" else "",
                    fontFamily = KuroMonoFont,
                    style = MaterialTheme.typography.labelSmall,
                    color = kuro.textMuted
                )
                Text(
                    text = if (isRunning) {
                        if (eta != null) "Transc. ${formatDurationShort(elapsed)} · Rest. ~${formatDurationShort(eta)}"
                        else "Transc. ${formatDurationShort(elapsed)} · Calculando ETA"
                    } else {
                        "Duración ${formatDurationShort(elapsed)}"
                    },
                    fontFamily = KuroMonoFont,
                    style = MaterialTheme.typography.labelSmall,
                    color = kuro.textMuted
                )
            }

            // Inline Per-Chapter Progress List for Manga downloads
            if (task.targetType == CrawlTargetType.MANGA && task.chapterStates.isNotEmpty()) {
                val previewChapters = remember(task.chapterStates) {
                    val priority = task.chapterStates.filter {
                        it.status == ChapterDownloadStatus.DOWNLOADING ||
                            it.status == ChapterDownloadStatus.DETECTING_IMAGES ||
                            it.status == ChapterDownloadStatus.FAILED ||
                            it.status == ChapterDownloadStatus.PAUSED
                    }
                    val rest = task.chapterStates.filter { it !in priority }
                    (priority + rest).take(4)
                }
                Surface(
                    color = kuro.bgBase,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, kuro.border, RoundedCornerShape(12.dp))
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.padding(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            val doneCaps = task.chapterStates.count { it.status == ChapterDownloadStatus.COMPLETED }
                            Text(
                                text = "Capítulos ($doneCaps/${task.chapterStates.size} listos)",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = kuro.textPrimary
                            )
                            TextButton(
                                onClick = { onOpenChapterMonitor(task.id) },
                                modifier = Modifier
                                    .heightIn(min = 40.dp)
                                    .testTag("open_chapter_monitor_${task.id}")
                            ) {
                                Text("Ver todos (${task.chapterStates.size})", color = kuro.accent)
                            }
                        }
                        previewChapters.forEach { ch ->
                            val chColor = when (ch.status) {
                                ChapterDownloadStatus.COMPLETED -> kuro.success
                                ChapterDownloadStatus.FAILED -> kuro.danger
                                ChapterDownloadStatus.PAUSED -> kuro.warning
                                ChapterDownloadStatus.CANCELLED -> kuro.textMuted
                                else -> kuro.accent
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { onOpenChapterMonitor(task.id) }
                                    .padding(vertical = 2.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = buildString {
                                            append(String.format(Locale.US, "Capítulo %03d", ch.chapterNumber))
                                            if (ch.detectedCount > 0) {
                                                append(" — ${ch.downloadedCount}/${ch.detectedCount} imág.")
                                                if (ch.status == ChapterDownloadStatus.DOWNLOADING) {
                                                    append(" — ${ch.progressPercent} %")
                                                } else {
                                                    append(" — ${ch.status.labelEs}")
                                                }
                                            } else {
                                                append(" — ${ch.status.labelEs}")
                                            }
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = chColor,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (ch.detectedCount > 0) {
                                        Spacer(Modifier.height(2.dp))
                                        LinearProgressIndicator(
                                            progress = { ch.progressFraction },
                                            color = chColor,
                                            trackColor = kuro.bgCard,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(3.dp)
                                                .clip(RoundedCornerShape(99.dp))
                                        )
                                    }
                                }
                                when (ch.status) {
                                    ChapterDownloadStatus.QUEUED,
                                    ChapterDownloadStatus.DETECTING_IMAGES,
                                    ChapterDownloadStatus.DOWNLOADING -> {
                                        IconButton(
                                            onClick = { onPauseChapter(task.id, ch.chapterIndex) },
                                            modifier = Modifier.size(48.dp)
                                        ) {
                                            Icon(Icons.Default.Pause, "Pausar capítulo", tint = kuro.warning, modifier = Modifier.size(16.dp))
                                        }
                                    }
                                    ChapterDownloadStatus.PAUSED -> {
                                        IconButton(
                                            onClick = { onResumeChapter(task.id, ch.chapterIndex) },
                                            modifier = Modifier.size(48.dp)
                                        ) {
                                            Icon(Icons.Default.PlayArrow, "Reanudar capítulo", tint = kuro.accent, modifier = Modifier.size(16.dp))
                                        }
                                    }
                                    ChapterDownloadStatus.FAILED,
                                    ChapterDownloadStatus.CANCELLED -> {
                                        IconButton(
                                            onClick = { onRetryChapter(task.id, ch.chapterIndex) },
                                            modifier = Modifier.size(48.dp)
                                        ) {
                                            Icon(Icons.Default.Refresh, "Reintentar capítulo", tint = kuro.accent, modifier = Modifier.size(16.dp))
                                        }
                                    }
                                    ChapterDownloadStatus.COMPLETED -> {
                                        Icon(Icons.Default.CheckCircle, null, tint = kuro.success, modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Document Translation stage + output path summary
            if (task.taskKind == BackgroundTaskKind.DOCUMENT_TRANSLATION) {
                Surface(
                    color = kuro.bgBase,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, kuro.border, RoundedCornerShape(10.dp))
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.padding(10.dp)
                    ) {
                        Text(
                            text = "Estado de traducción: ${task.translationStage?.labelEs ?: task.stage.labelEs}",
                            fontFamily = KuroMonoFont,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = kuro.accent
                        )
                        if (!task.translationOutputPath.isNullOrBlank()) {
                            Text(
                                text = "Archivo: ${File(task.translationOutputPath).name} (${task.translationOutputPath})",
                                fontFamily = KuroMonoFont,
                                style = MaterialTheme.typography.labelSmall,
                                color = kuro.textMuted,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            // Allow manual source switching when a novel task is paused or failed
            if (task.targetType == CrawlTargetType.NOVEL &&
                (task.status == BackgroundTaskStatus.FAILED || task.status == BackgroundTaskStatus.PAUSED)
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    NovelAcquisitionSource.entries.forEach { src ->
                        FilterChip(
                            selected = task.preferredSource.equals(src.id, ignoreCase = true),
                            onClick = { onSwitchSource(task.id, src.id) },
                            label = {
                                Text(
                                    src.shortLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        )
                    }
                }
            }

            if (task.stageDurationsMs.isNotEmpty()) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                ) {
                    task.stageDurationsMs.entries.forEach { (stageKey, durMs) ->
                        val friendly = when (stageKey) {
                            "ANALYZING_SOURCE" -> "Análisis"
                            "DOWNLOADING_CONTENT" -> "Descarga"
                            "VERIFYING_DOWNLOAD" -> "Verif."
                            "EXTRACTING_CLEANING" -> "Extracc."
                            "BACKING_UP_ORIGINAL" -> "Respaldo"
                            "TRANSLATING" -> "Traducc."
                            "BUILDING_EPUB_CBZ" -> "Empaq."
                            "VALIDATING_FINAL" -> "Validac."
                            "SAVING_OFFLINE" -> "Guardado"
                            "TOTAL" -> "Total"
                            else -> stageKey
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (stageKey == "TOTAL") kuro.accentSubtle else kuro.bgBase)
                                .border(
                                    0.5.dp,
                                    if (stageKey == "TOTAL") kuro.accent.copy(alpha = 0.45f) else kuro.border,
                                    RoundedCornerShape(8.dp)
                                )
                                .padding(horizontal = 7.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = "$friendly ${formatMsCompact(durMs)}",
                                fontFamily = KuroMonoFont,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (stageKey == "TOTAL") kuro.accent else kuro.textSecondary
                            )
                        }
                    }
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                if (isRunning) {
                    OutlinedButton(
                        onClick = { onPauseTask(task.id) },
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("pause_task_${task.id}")
                    ) {
                        Icon(Icons.Default.Pause, null, tint = kuro.warning, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Pausar", style = MaterialTheme.typography.labelMedium, color = kuro.warning, maxLines = 1, softWrap = false)
                    }
                    OutlinedButton(
                        onClick = { onCancelTask(task.id) },
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("cancel_task_${task.id}")
                    ) {
                        Icon(Icons.Default.Cancel, null, tint = kuro.danger, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Cancelar", style = MaterialTheme.typography.labelMedium, color = kuro.danger, maxLines = 1, softWrap = false)
                    }
                } else if (task.status == BackgroundTaskStatus.PAUSED ||
                    task.status == BackgroundTaskStatus.FAILED ||
                    task.status == BackgroundTaskStatus.CANCELLED
                ) {
                    Button(
                        onClick = { onResumeTask(task.id) },
                        colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("resume_task_${task.id}")
                    ) {
                        Icon(
                            if (isPaused) Icons.Default.PlayArrow else Icons.Default.Refresh,
                            null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            if (isPaused) "Reanudar (Etapa ${task.resumeFromStage.stepIndex})"
                            else "Reintentar (Etapa ${task.resumeFromStage.stepIndex})",
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                } else if (task.status == BackgroundTaskStatus.COMPLETED && !task.createdMangaId.isNullOrBlank()) {
                    Button(
                        onClick = { onOpenCreatedBook(task.createdMangaId) },
                        colors = ButtonDefaults.buttonColors(containerColor = kuro.success),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("open_task_book_${task.id}")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.MenuBook, null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Abrir libro offline", style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
                    }
                }
                if (task.targetType == CrawlTargetType.MANGA && task.chapterStates.isNotEmpty()) {
                    OutlinedButton(
                        onClick = { onOpenChapterMonitor(task.id) },
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("chapters_btn_${task.id}")
                    ) {
                        Text("Monitor capítulos (${task.chapterStates.size})", color = kuro.accent, maxLines = 1, softWrap = false)
                    }
                }
                if (task.taskKind == BackgroundTaskKind.DOCUMENT_TRANSLATION &&
                    !isRunning &&
                    task.translationCanRetryDeliveryOnly &&
                    task.status != BackgroundTaskStatus.COMPLETED
                ) {
                    OutlinedButton(
                        onClick = { onRetryDocumentDelivery(task.id) },
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("retry_doc_delivery_${task.id}")
                    ) {
                        Icon(Icons.Default.Refresh, null, tint = kuro.accent, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Reintentar guardado/importación", color = kuro.accent, maxLines = 1, softWrap = false)
                    }
                }
                if (task.taskKind == BackgroundTaskKind.DOCUMENT_TRANSLATION &&
                    !task.translationOutputPath.isNullOrBlank() &&
                    File(task.translationOutputPath).exists()
                ) {
                    OutlinedButton(
                        onClick = {
                            val outFile = File(task.translationOutputPath)
                            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", outFile)
                            val mime = if (outFile.extension.equals("pdf", true)) "application/pdf" else "application/epub+zip"
                            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                type = mime
                                putExtra(Intent.EXTRA_STREAM, uri)
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            context.startActivity(Intent.createChooser(shareIntent, outFile.name))
                        },
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.Default.Share, null, tint = kuro.textPrimary, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Compartir archivo", color = kuro.textPrimary, maxLines = 1, softWrap = false)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BackgroundTasksModal(
    tasks: List<BackgroundBookTask>,
    onPauseTask: (String) -> Unit = {},
    onResumeTask: (String) -> Unit,
    onCancelTask: (String) -> Unit,
    onRemoveTask: (String) -> Unit,
    onPauseAll: () -> Unit = {},
    onResumeAll: () -> Unit = {},
    onSwitchSource: (String, String) -> Unit = { _, _ -> },
    onOpenCreatedBook: (String) -> Unit,
    onOpenChapterMonitor: (String) -> Unit = {},
    onPauseChapter: (String, Int) -> Unit = { _, _ -> },
    onResumeChapter: (String, Int) -> Unit = { _, _ -> },
    onRetryChapter: (String, Int) -> Unit = { _, _ -> },
    onRetryDocumentDelivery: (String) -> Unit = {},
    onClearFinished: () -> Unit,
    onDismiss: () -> Unit
) {
    val kuro = LocalKuroColors.current
    val s = LocalKuroStrings.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var showClearFinishedConfirm by remember { mutableStateOf(false) }
    LaunchedEffect(tasks) {
        while (tasks.any { it.status == BackgroundTaskStatus.RUNNING || it.status == BackgroundTaskStatus.QUEUED }) {
            nowMs = System.currentTimeMillis()
            delay(1000L)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = kuro.bgCard,
        dragHandle = null
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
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
                    Icon(Icons.Default.CloudDownload, null, tint = kuro.accent)
                    Column {
                        Text(
                            text = if (s.isEnglish) "Background Downloads & Books" else "Procesos en Segundo Plano",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = kuro.textPrimary
                        )
                        Text(
                            text = "Puntos de guardado por etapa · WorkManager persistente",
                            style = MaterialTheme.typography.labelSmall,
                            color = kuro.textMuted
                        )
                    }
                }
                if (tasks.any { it.status == BackgroundTaskStatus.COMPLETED || it.status == BackgroundTaskStatus.CANCELLED }) {
                    TextButton(
                        onClick = { showClearFinishedConfirm = true },
                        modifier = Modifier.testTag("background_tasks_clear_finished")
                    ) {
                        Text("Limpiar", style = MaterialTheme.typography.labelSmall, color = kuro.textSecondary)
                    }
                }
                IconButton(onClick = onDismiss, modifier = Modifier.testTag("background_tasks_close")) {
                    Icon(Icons.Default.Close, "Cerrar panel de tareas", tint = kuro.textMuted)
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            val activeCount = tasks.count { it.status == BackgroundTaskStatus.RUNNING || it.status == BackgroundTaskStatus.QUEUED }
            val resumableCount = tasks.count { it.status == BackgroundTaskStatus.PAUSED || it.status == BackgroundTaskStatus.FAILED }
            if (activeCount > 0 || resumableCount > 0) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 10.dp)
                ) {
                    if (activeCount > 0) {
                        OutlinedButton(
                            onClick = onPauseAll,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("modal_pause_all_btn")
                        ) {
                            Icon(Icons.Default.Pause, null, tint = kuro.warning, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Pausar todo ($activeCount)", color = kuro.warning, maxLines = 1, softWrap = false)
                        }
                    }
                    if (resumableCount > 0) {
                        Button(
                            onClick = onResumeAll,
                            colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("modal_resume_all_btn")
                        ) {
                            Icon(Icons.Default.PlayArrow, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Reanudar todo ($resumableCount)", maxLines = 1, softWrap = false)
                        }
                    }
                }
            }

            if (tasks.isEmpty()) {
                Surface(
                    color = kuro.bgElevated,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, kuro.border, RoundedCornerShape(16.dp))
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(24.dp)
                    ) {
                        Icon(Icons.Default.Schedule, null, tint = kuro.textMuted, modifier = Modifier.size(34.dp))
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "No hay descargas o traducciones en segundo plano.",
                            style = MaterialTheme.typography.bodySmall,
                            color = kuro.textSecondary
                        )
                    }
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 460.dp)
                ) {
                    items(tasks, key = { it.id }) { task ->
                        TaskTelemetryCard(
                            task = task,
                            nowMs = nowMs,
                            onPauseTask = onPauseTask,
                            onResumeTask = onResumeTask,
                            onCancelTask = onCancelTask,
                            onRemoveTask = onRemoveTask,
                            onSwitchSource = onSwitchSource,
                            onOpenCreatedBook = onOpenCreatedBook,
                            onOpenChapterMonitor = onOpenChapterMonitor,
                            onPauseChapter = onPauseChapter,
                            onResumeChapter = onResumeChapter,
                            onRetryChapter = onRetryChapter,
                            onRetryDocumentDelivery = onRetryDocumentDelivery
                        )
                    }
                }
            }
        }
    }

    if (showClearFinishedConfirm) {
        AlertDialog(
            onDismissRequest = { showClearFinishedConfirm = false },
            containerColor = kuro.bgCard,
            title = { Text("¿Limpiar tareas finalizadas?", color = kuro.textPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "Se quitarán de la lista las tareas completadas o canceladas. Tus libros guardados no se borrarán.",
                    style = MaterialTheme.typography.bodySmall,
                    color = kuro.textSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showClearFinishedConfirm = false
                        onClearFinished()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.danger)
                ) { Text("Limpiar") }
            },
            dismissButton = {
                TextButton(onClick = { showClearFinishedConfirm = false }) {
                    Text("Cancelar", color = kuro.textSecondary)
                }
            }
        )
    }
}

fun formatDurationShort(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val mins = totalSec / 60L
    val secs = totalSec % 60L
    return String.format("%02d:%02d", mins, secs)
}

fun formatMsCompact(ms: Long): String {
    return when {
        ms < 1000L -> "${ms.coerceAtLeast(0L)}ms"
        ms < 60_000L -> String.format("%.1fs", ms / 1000f)
        else -> formatDurationShort(ms)
    }
}

fun formatBytesCompact(bytes: Long): String {
    val b = bytes.coerceAtLeast(0L)
    return when {
        b < 1024L -> "$b B"
        b < 1024L * 1024L -> "${b / 1024L} KB"
        else -> String.format("%.1f MB", b / (1024.0 * 1024.0))
    }
}
