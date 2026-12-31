package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.example.data.model.KuroFeatureFlags
import com.example.data.web.BackgroundBookTask
import com.example.data.web.BackgroundTaskStatus
import com.example.ui.components.KuroEmptyStateCard
import com.example.ui.components.LocalLiquidGlassActive
import com.example.ui.components.LocalFloatingGlassDockBottomPadding
import com.example.ui.modals.TaskTelemetryCard
import com.example.ui.theme.KuroMonoFont
import com.example.ui.theme.LocalKuroColors
import com.example.ui.theme.LocalKuroStrings
import com.example.ui.theme.t
import kotlinx.coroutines.delay

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DownloadsScreen(
    tasks: List<BackgroundBookTask>,
    onPauseTask: (String) -> Unit,
    onResumeTask: (String) -> Unit,
    onCancelTask: (String) -> Unit,
    onRemoveTask: (String) -> Unit,
    onSwitchSource: (String, String) -> Unit,
    onOpenCreatedBook: (String) -> Unit,
    onClearFinished: () -> Unit,
    onOpenAutoNovel: () -> Unit,
    onGoToLibraryManga: () -> Unit = {},
    onGoToVideos: () -> Unit = {},
    onOpenMusicDownloader: () -> Unit = {},
    onTranslateExternalBook: () -> Unit = {},
    onPauseAllTasks: () -> Unit = {},
    onResumeAllTasks: () -> Unit = {},
    onOpenChapterMonitor: (String) -> Unit = {},
    onPauseChapter: (String, Int) -> Unit = { _, _ -> },
    onResumeChapter: (String, Int) -> Unit = { _, _ -> },
    onRetryChapter: (String, Int) -> Unit = { _, _ -> },
    onRetryDocumentDelivery: (String) -> Unit = {}
) {
    val kuro = LocalKuroColors.current
    val s = LocalKuroStrings.current
    val context = LocalContext.current
    var selectedFilter by remember { mutableIntStateOf(0) }
    var showCloudPanel by remember { mutableStateOf(false) }
    var showClearFinishedConfirm by remember { mutableStateOf(false) }

    var hasNotifPermission by remember {
        mutableStateOf(
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    val notifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasNotifPermission = granted
    }

    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(tasks) {
        while (tasks.any { it.status == BackgroundTaskStatus.RUNNING || it.status == BackgroundTaskStatus.QUEUED }) {
            nowMs = System.currentTimeMillis()
            delay(1000L)
        }
    }

    val activeTasks = tasks.filter {
        it.status == BackgroundTaskStatus.RUNNING || it.status == BackgroundTaskStatus.QUEUED
    }
    val pausedOrFailedTasks = tasks.filter {
        it.status == BackgroundTaskStatus.PAUSED ||
            it.status == BackgroundTaskStatus.FAILED ||
            it.status == BackgroundTaskStatus.CANCELLED
    }
    val completedTasks = tasks.filter { it.status == BackgroundTaskStatus.COMPLETED }

    val filteredTasks = when (selectedFilter) {
        0 -> activeTasks
        1 -> pausedOrFailedTasks
        else -> completedTasks
    }

    Box(
        contentAlignment = Alignment.TopCenter,
        modifier = Modifier
            .fillMaxSize()
            .then(if (LocalLiquidGlassActive.current) Modifier else Modifier.background(kuro.bgBase))
    ) {
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 12.dp + LocalFloatingGlassDockBottomPadding.current),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .widthIn(max = 760.dp)
                .fillMaxSize()
                .testTag("downloads_screen")
        ) {
            item {
                Column(
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Surface(
                        color = kuro.bgSurface,
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(0.8.dp, kuro.accent.copy(alpha = 0.24f), RoundedCornerShape(20.dp))
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(
                                    Brush.linearGradient(
                                        colors = listOf(kuro.accent.copy(alpha = 0.12f), Color.Transparent)
                                    )
                                )
                                .padding(horizontal = 16.dp, vertical = 14.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .width(4.dp)
                                        .height(34.dp)
                                        .clip(CircleShape)
                                        .background(Brush.verticalGradient(listOf(kuro.accent, kuro.accentSecondary)))
                                )
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = s.t("Cola y procesos activos", "Queue & active tasks"),
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = kuro.textPrimary
                                    )
                                    Text(
                                        text = s.t(
                                            "${activeTasks.size} ACTIVAS · ${pausedOrFailedTasks.size} PAUSA · ${completedTasks.size} LISTAS",
                                            "${activeTasks.size} ACTIVE · ${pausedOrFailedTasks.size} PAUSED · ${completedTasks.size} DONE"
                                        ),
                                        fontFamily = KuroMonoFont,
                                        fontSize = 10.sp,
                                        letterSpacing = 0.6.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = kuro.accent.copy(alpha = 0.88f)
                                    )
                                }
                            }
                            if (completedTasks.isNotEmpty() || tasks.any { it.status == BackgroundTaskStatus.CANCELLED }) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .heightIn(min = 38.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(kuro.bgCard)
                                        .border(0.75.dp, kuro.border.copy(alpha = 0.72f), RoundedCornerShape(12.dp))
                                        .clickable { showClearFinishedConfirm = true }
                                        .padding(horizontal = 12.dp, vertical = 6.dp)
                                        .testTag("downloads_clear_finished_btn")
                                ) {
                                    Text(
                                        s.t("Limpiar", "Clear"),
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        softWrap = false,
                                        color = kuro.textSecondary
                                    )
                                }
                            }
                        }
                    }

                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (KuroFeatureFlags.ENABLE_AUTO_MANGA_URL) {
                            item {
                                DownloadsActionPill(
                                    icon = Icons.Default.Collections,
                                    label = "Manga URL",
                                    accent = kuro.accent,
                                    onClick = onGoToLibraryManga,
                                    testTag = "downloads_goto_library_manga_btn"
                                )
                            }
                        }
                        item {
                            DownloadsActionPill(
                                icon = Icons.AutoMirrored.Filled.MenuBook,
                                label = s.t("Novela URL", "Novel URL"),
                                accent = kuro.infoAccent,
                                onClick = onOpenAutoNovel,
                                testTag = "downloads_novel_by_url_btn"
                            )
                        }
                        item {
                            DownloadsActionPill(
                                icon = Icons.Default.MusicNote,
                                label = s.t("Música URL", "Music URL"),
                                accent = kuro.accent,
                                onClick = onOpenMusicDownloader,
                                testTag = "downloads_music_by_url_btn"
                            )
                        }
                        item {
                            DownloadsActionPill(
                                icon = Icons.Default.VideoLibrary,
                                label = s.t("Vídeos", "Videos"),
                                accent = kuro.accentSecondary,
                                onClick = onGoToVideos,
                                testTag = "downloads_goto_videos_btn"
                            )
                        }
                        item {
                            DownloadsActionPill(
                                icon = Icons.Default.Translate,
                                label = s.t("Traducir archivo", "Translate file"),
                                accent = kuro.success,
                                onClick = onTranslateExternalBook,
                                testTag = "downloads_translate_external_btn"
                            )
                        }
                        if (activeTasks.isNotEmpty()) {
                            item {
                                DownloadsActionPill(
                                    icon = Icons.Default.Pause,
                                    label = s.t("Pausar todo", "Pause all"),
                                    accent = kuro.warning,
                                    onClick = onPauseAllTasks,
                                    testTag = "downloads_pause_all_btn"
                                )
                            }
                        }
                        val resumableCount = tasks.count {
                            it.status == BackgroundTaskStatus.PAUSED || it.status == BackgroundTaskStatus.FAILED
                        }
                        if (resumableCount > 0) {
                            item {
                                DownloadsActionPill(
                                    icon = Icons.Default.PlayArrow,
                                    label = s.t("Reanudar ($resumableCount)", "Resume ($resumableCount)"),
                                    accent = kuro.success,
                                    onClick = onResumeAllTasks,
                                    testTag = "downloads_resume_all_btn"
                                )
                            }
                        }
                    }
                    androidx.compose.material3.HorizontalDivider(
                        thickness = 0.75.dp,
                        color = kuro.borderSubtle.copy(alpha = 0.55f)
                    )
                }
            }

            if (!hasNotifPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                item {
                    Surface(
                        color = kuro.warning.copy(alpha = 0.09f),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(0.8.dp, kuro.warning.copy(alpha = 0.42f), RoundedCornerShape(16.dp))
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.padding(14.dp)
                        ) {
                            Icon(Icons.Default.NotificationsActive, null, tint = kuro.warning)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    s.t("Activa notificaciones de descarga", "Enable download notifications"),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = kuro.textPrimary
                                )
                                Text(
                                    s.t(
                                        "Permite ver el progreso y pausar o reanudar fuera de la app.",
                                        "Lets you view progress and pause or resume outside the app."
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = kuro.textSecondary
                                )
                            }
                            Button(
                                onClick = { notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) },
                                colors = ButtonDefaults.buttonColors(containerColor = kuro.warning),
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                modifier = Modifier
                                    .heightIn(min = 44.dp)
                                    .testTag("downloads_enable_notif_btn")
                            ) {
                                Text(s.t("Permitir", "Allow"), maxLines = 1, softWrap = false)
                            }
                        }
                    }
                }
            }

            item {
                Surface(
                    color = kuro.bgSurface,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(0.75.dp, kuro.border.copy(alpha = 0.72f), RoundedCornerShape(16.dp))
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(4.dp)
                    ) {
                        val tabs = listOf(
                            Triple(0, s.t("Activas", "Active") to activeTasks.size, "downloads_tab_active"),
                            Triple(1, s.t("En pausa", "Paused") to pausedOrFailedTasks.size, "downloads_tab_paused"),
                            Triple(2, s.t("Listas", "Done") to completedTasks.size, "downloads_tab_done")
                        )
                        tabs.forEach { (idx, pair, tag) ->
                            val (label, count) = pair
                            val selected = selectedFilter == idx
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 42.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (selected) kuro.accent.copy(alpha = 0.16f) else Color.Transparent)
                                    .then(
                                        if (selected) Modifier.border(0.75.dp, kuro.accent.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                                        else Modifier
                                    )
                                    .clickable { selectedFilter = idx }
                                    .padding(horizontal = 8.dp, vertical = 6.dp)
                                    .testTag(tag)
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (selected) kuro.accent else kuro.textSecondary,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.Center
                                )
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .padding(start = 5.dp)
                                        .clip(CircleShape)
                                        .background(if (selected) kuro.accent else kuro.bgElevated)
                                        .padding(horizontal = 6.dp, vertical = 1.dp)
                                ) {
                                    Text(
                                        text = "$count",
                                        fontFamily = KuroMonoFont,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (selected) Color.White else kuro.textMuted,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (filteredTasks.isEmpty()) {
                item {
                    KuroEmptyStateCard(
                        icon = Icons.Default.Schedule,
                        title = when (selectedFilter) {
                            0 -> s.t("Sin procesos en curso", "No active tasks")
                            1 -> s.t("Sin tareas pausadas", "No paused tasks")
                            else -> s.t("Sin descargas finalizadas", "No finished downloads")
                        },
                        subtitle = when (selectedFilter) {
                            0 -> s.t(
                                "Las descargas de capítulos, novelas y vídeos en segundo plano aparecerán aquí con velocidad y progreso.",
                                "Background chapter, novel, and video downloads will appear here with speed and progress."
                            )
                            1 -> s.t(
                                "Las tareas pausadas o con error pueden reanudarse desde esta pestaña.",
                                "Paused or failed tasks can be resumed from this tab."
                            )
                            else -> s.t(
                                "Las tareas terminadas aparecerán aquí hasta que decidas limpiarlas.",
                                "Finished tasks will remain here until you choose to clear them."
                            )
                        }
                    )
                }
            } else {
                items(filteredTasks, key = { it.id }) { task ->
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

            item {
                Surface(
                    color = kuro.bgSurface,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(0.75.dp, kuro.border.copy(alpha = 0.72f), RoundedCornerShape(16.dp))
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { showCloudPanel = !showCloudPanel }
                        .testTag("downloads_cloud_disclosure_card")
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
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
                                Icon(Icons.Default.CloudOff, null, tint = kuro.textMuted, modifier = Modifier.size(18.dp))
                                Text(
                                    text = s.t("Procesamiento local en dispositivo", "Local on-device processing"),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = kuro.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Icon(
                                if (showCloudPanel) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                contentDescription = null,
                                tint = kuro.textMuted
                            )
                        }
                        AnimatedVisibility(visible = showCloudPanel) {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.padding(top = 10.dp)
                            ) {
                                Text(
                                    text = s.t(
                                        "Todas las descargas de manga y novelas por URL, traducciones y empaquetados CBZ/EPUB se ejecutan localmente con checkpoints para reanudar sin perder progreso.",
                                        "All manga and novel URL downloads, translations, and CBZ/EPUB packaging run locally on your device with checkpoints so you can resume without losing progress."
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = kuro.textSecondary
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showClearFinishedConfirm) {
        AlertDialog(
            onDismissRequest = { showClearFinishedConfirm = false },
            containerColor = kuro.bgCard,
            title = {
                Text(
                    s.t("¿Limpiar tareas finalizadas?", "Clear finished tasks?"),
                    color = kuro.textPrimary,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    s.t(
                        "Se quitarán de la lista las tareas completadas o canceladas. Tus obras ya importadas en la biblioteca no se eliminarán.",
                        "Completed or canceled tasks will be removed from this list. Works already imported into your library will not be deleted."
                    ),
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
                ) { Text(s.t("Limpiar", "Clear")) }
            },
            dismissButton = {
                TextButton(onClick = { showClearFinishedConfirm = false }) {
                    Text(s.t("Cancelar", "Cancel"), color = kuro.textSecondary)
                }
            }
        )
    }
}

@Composable
private fun DownloadsActionPill(
    icon: ImageVector,
    label: String,
    accent: Color,
    onClick: () -> Unit,
    testTag: String
) {
    val kuro = LocalKuroColors.current
    Surface(
        color = kuro.bgSurface,
        shape = RoundedCornerShape(13.dp),
        modifier = Modifier
            .heightIn(min = 42.dp)
            .border(0.75.dp, accent.copy(alpha = 0.34f), RoundedCornerShape(13.dp))
            .clip(RoundedCornerShape(13.dp))
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
            modifier = Modifier
                .background(
                    Brush.horizontalGradient(
                        colors = listOf(accent.copy(alpha = 0.12f), Color.Transparent)
                    )
                )
                .padding(horizontal = 13.dp, vertical = 9.dp)
        ) {
            Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(16.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = kuro.textPrimary,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}
