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
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.data.model.KuroFeatureFlags
import com.example.data.web.BackgroundBookTask
import com.example.data.web.BackgroundTaskStatus
import com.example.ui.modals.TaskTelemetryCard
import com.example.ui.theme.KuroMonoFont
import com.example.ui.theme.LocalKuroColors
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
            .background(kuro.bgBase)
    ) {
        LazyColumn(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .widthIn(max = 760.dp)
                .fillMaxSize()
                .testTag("downloads_screen")
        ) {
            item {
                Surface(
                    color = kuro.bgCard,
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, kuro.accent.copy(alpha = 0.28f), RoundedCornerShape(20.dp))
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier
                            .background(
                                Brush.verticalGradient(
                                    listOf(kuro.accent.copy(alpha = 0.12f), Color.Transparent)
                                )
                            )
                            .padding(14.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(kuro.accentSubtle)
                                ) {
                                    Icon(Icons.Default.CloudDownload, null, tint = kuro.accent, modifier = Modifier.size(22.dp))
                                }
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = "Cola de Descargas",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = kuro.textPrimary
                                    )
                                    Text(
                                        text = "${activeTasks.size} activas · ${pausedOrFailedTasks.size} pausa · ${completedTasks.size} listas",
                                        fontFamily = KuroMonoFont,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = kuro.textSecondary
                                    )
                                }
                            }
                            if (completedTasks.isNotEmpty() || tasks.any { it.status == BackgroundTaskStatus.CANCELLED }) {
                                TextButton(
                                    onClick = { showClearFinishedConfirm = true },
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("downloads_clear_finished_btn")
                                ) {
                                    Text("Limpiar", maxLines = 1, softWrap = false, color = kuro.textSecondary)
                                }
                            }
                        }

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            if (KuroFeatureFlags.ENABLE_AUTO_MANGA_URL) {
                                OutlinedButton(
                                    onClick = onGoToLibraryManga,
                                    shape = CircleShape,
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("downloads_goto_library_manga_btn")
                                ) {
                                    Icon(Icons.Default.Collections, null, tint = kuro.accent, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Manga (Biblioteca)", color = kuro.textPrimary, maxLines = 1, softWrap = false)
                                }
                            }
                            OutlinedButton(
                                onClick = onGoToVideos,
                                shape = CircleShape,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("downloads_goto_videos_btn")
                            ) {
                                Icon(Icons.Default.VideoLibrary, null, tint = kuro.accentSecondary, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Vídeos", color = kuro.textPrimary, maxLines = 1, softWrap = false)
                            }
                            OutlinedButton(
                                onClick = onOpenAutoNovel,
                                shape = CircleShape,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("downloads_novel_by_url_btn")
                            ) {
                                Icon(Icons.AutoMirrored.Filled.MenuBook, null, tint = kuro.infoAccent, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Novela (URL)", color = kuro.textPrimary, maxLines = 1, softWrap = false)
                            }
                            OutlinedButton(
                                onClick = onTranslateExternalBook,
                                shape = CircleShape,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("downloads_translate_external_btn")
                            ) {
                                Icon(Icons.Default.Translate, null, tint = kuro.accentSecondary, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Traducir archivo", color = kuro.textPrimary, maxLines = 1, softWrap = false)
                            }
                            if (activeTasks.isNotEmpty()) {
                                OutlinedButton(
                                    onClick = onPauseAllTasks,
                                    shape = CircleShape,
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("downloads_pause_all_btn")
                                ) {
                                    Icon(Icons.Default.Pause, null, tint = kuro.warning, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Pausar todo", color = kuro.warning, maxLines = 1, softWrap = false)
                                }
                            }
                            val resumableCount = tasks.count {
                                it.status == BackgroundTaskStatus.PAUSED || it.status == BackgroundTaskStatus.FAILED
                            }
                            if (resumableCount > 0) {
                                OutlinedButton(
                                    onClick = onResumeAllTasks,
                                    shape = CircleShape,
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("downloads_resume_all_btn")
                                ) {
                                    Icon(Icons.Default.PlayArrow, null, tint = kuro.success, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Reanudar ($resumableCount)", color = kuro.success, maxLines = 1, softWrap = false)
                                }
                            }
                        }
                    }
                }
            }

            if (!hasNotifPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                item {
                    Surface(
                        color = kuro.warning.copy(alpha = 0.12f),
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, kuro.warning.copy(alpha = 0.45f), RoundedCornerShape(18.dp))
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.padding(14.dp)
                        ) {
                            Icon(Icons.Default.NotificationsActive, null, tint = kuro.warning)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    "Activa notificaciones de descarga",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = kuro.textPrimary
                                )
                                Text(
                                    "Permite ver el progreso y pausar o reanudar fuera de la app.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = kuro.textSecondary
                                )
                            }
                            Button(
                                onClick = { notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) },
                                colors = ButtonDefaults.buttonColors(containerColor = kuro.warning),
                                shape = CircleShape,
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("downloads_enable_notif_btn")
                            ) {
                                Text("Permitir", maxLines = 1, softWrap = false)
                            }
                        }
                    }
                }
            }

            // Segmented Status Switcher Pill
            item {
                Surface(
                    color = kuro.bgElevated,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, kuro.border.copy(alpha = 0.7f), RoundedCornerShape(18.dp))
                        .padding(4.dp)
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        val tabs = listOf(
                            Triple(0, "Activas (${activeTasks.size})", "downloads_tab_active"),
                            Triple(1, "Pausa (${pausedOrFailedTasks.size})", "downloads_tab_paused"),
                            Triple(2, "Listas (${completedTasks.size})", "downloads_tab_done")
                        )
                        tabs.forEach { (idx, label, tag) ->
                            val selected = selectedFilter == idx
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 44.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(if (selected) kuro.accent else Color.Transparent)
                                    .clickable { selectedFilter = idx }
                                    .padding(horizontal = 8.dp, vertical = 8.dp)
                                    .testTag(tag)
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (selected) Color.White else kuro.textSecondary,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                }
            }

            if (filteredTasks.isEmpty()) {
                item {
                    Surface(
                        color = kuro.bgCard,
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, kuro.border.copy(alpha = 0.7f), RoundedCornerShape(20.dp))
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.padding(28.dp)
                        ) {
                            Icon(Icons.Default.Schedule, null, tint = kuro.textMuted, modifier = Modifier.size(40.dp))
                            Text(
                                text = when (selectedFilter) {
                                    0 -> "No hay descargas o traducciones en curso."
                                    1 -> "No hay tareas pausadas ni con error."
                                    else -> "Aún no hay descargas completadas."
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = kuro.textSecondary,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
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
                    color = kuro.bgCard,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, kuro.border.copy(alpha = 0.7f), RoundedCornerShape(18.dp))
                        .clip(RoundedCornerShape(18.dp))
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
                                    text = "Procesamiento local en dispositivo",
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
                                    text = "Todas las descargas de manga y novelas por URL, traducciones y empaquetados CBZ/EPUB se ejecutan localmente con checkpoints para reanudar sin perder progreso.",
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
            title = { Text("¿Limpiar tareas finalizadas?", color = kuro.textPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "Se quitarán de la lista las tareas completadas o canceladas. Tus obras ya importadas en la biblioteca no se eliminarán.",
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
