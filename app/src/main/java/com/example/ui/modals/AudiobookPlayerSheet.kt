package com.example.ui.modals

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.audio.AudiobookTtsController
import com.example.ui.theme.LocalKuroColors

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AudiobookPlayerSheet(
    controller: AudiobookTtsController,
    onPersistVoicePrefs: (enginePkg: String, voiceName: String, rate: Float, pitch: Float) -> Unit,
    onDismiss: () -> Unit
) {
    val kuro = LocalKuroColors.current
    val context = LocalContext.current
    val state by controller.state.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()

    var showVoicePicker by remember { mutableStateOf(false) }

    val notifPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        controller.play()
    }

    fun playWithNotificationPermissionCheck() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            controller.play()
        }
    }

    LaunchedEffect(state.paragraphIndex, state.chapterIndex) {
        if (state.paragraphs.isNotEmpty()) {
            runCatching {
                listState.animateScrollToItem(state.paragraphIndex.coerceIn(0, state.paragraphs.lastIndex))
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = kuro.bgSurface,
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(10.dp)
                .border(1.dp, kuro.border, RoundedCornerShape(20.dp))
                .testTag("audiobook_player_dialog")
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Header
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    Icon(Icons.Default.Headphones, null, tint = kuro.accent)
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            state.bookTitle.ifBlank { "Audiolibro Kuro" },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = kuro.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            "${state.chapterTitle} (${state.chapterIndex + 1}/${state.totalChapters.coerceAtLeast(1)})",
                            style = MaterialTheme.typography.labelSmall,
                            color = kuro.accent,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.defaultMinSize(48.dp, 48.dp)
                    ) {
                        Icon(Icons.Default.Close, "Cerrar", tint = kuro.textMuted)
                    }
                }
                HorizontalDivider(color = kuro.border)

                if (!state.statusMessage.isNullOrBlank()) {
                    Surface(
                        color = kuro.warning.copy(alpha = 0.14f),
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text(
                            state.statusMessage!!,
                            style = MaterialTheme.typography.bodySmall,
                            color = kuro.warning,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                // Live narrated transcript
                LazyColumn(
                    state = listState,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    itemsIndexed(state.paragraphs) { idx, para ->
                        val active = idx == state.paragraphIndex
                        Surface(
                            color = if (active) kuro.accentSubtle else kuro.bgCard,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(
                                    width = if (active) 1.5.dp else 0.5.dp,
                                    color = if (active) kuro.accent else kuro.border,
                                    shape = RoundedCornerShape(10.dp)
                                )
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { controller.jumpToParagraph(idx) }
                        ) {
                            Text(
                                text = para,
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (active) kuro.textPrimary else kuro.textSecondary,
                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                }

                HorizontalDivider(color = kuro.border)

                // Controls Panel
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth().background(kuro.bgCard).padding(14.dp)
                ) {
                    // Playback buttons
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        IconButton(
                            onClick = { controller.jumpToChapter(state.chapterIndex - 1) },
                            modifier = Modifier.defaultMinSize(48.dp, 48.dp)
                        ) {
                            Icon(Icons.Default.SkipPrevious, "Capítulo anterior", tint = kuro.textPrimary)
                        }
                        OutlinedButton(
                            onClick = { controller.previousParagraph() },
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text("Párrafo -", maxLines = 1, softWrap = false)
                        }
                        Button(
                            onClick = {
                                if (state.isPlaying) controller.pause() else playWithNotificationPermissionCheck()
                            },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("audiobook_play_pause_btn")
                        ) {
                            Icon(if (state.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow, null)
                            Spacer(Modifier.width(6.dp))
                            Text(if (state.isPlaying) "Pausar" else "Escuchar", maxLines = 1, softWrap = false)
                        }
                        OutlinedButton(
                            onClick = { controller.nextParagraph() },
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text("Párrafo +", maxLines = 1, softWrap = false)
                        }
                        IconButton(
                            onClick = { controller.jumpToChapter(state.chapterIndex + 1) },
                            modifier = Modifier.defaultMinSize(48.dp, 48.dp)
                        ) {
                            Icon(Icons.Default.SkipNext, "Capítulo siguiente", tint = kuro.textPrimary)
                        }
                    }

                    // Rate & Pitch sliders
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Velocidad ${"%.2f".format(state.speechRate)}x", style = MaterialTheme.typography.labelSmall, color = kuro.textSecondary)
                            Slider(
                                value = state.speechRate,
                                onValueChange = {
                                    controller.setSpeechRate(it)
                                    onPersistVoicePrefs(state.selectedEnginePackage, state.selectedVoiceName, it, state.pitch)
                                },
                                valueRange = 0.5f..2.5f
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Tono ${"%.2f".format(state.pitch)}x", style = MaterialTheme.typography.labelSmall, color = kuro.textSecondary)
                            Slider(
                                value = state.pitch,
                                onValueChange = {
                                    controller.setPitch(it)
                                    onPersistVoicePrefs(state.selectedEnginePackage, state.selectedVoiceName, state.speechRate, it)
                                },
                                valueRange = 0.5f..2.0f
                            )
                        }
                    }

                    // Sleep timer & Auto-next chapter
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            val sleepOpts = listOf(0 to "Off", 15 to "15m", 30 to "30m", 60 to "60m")
                            sleepOpts.forEach { (mins, lbl) ->
                                FilterChip(
                                    selected = !state.stopAtChapterEnd && state.sleepMinutesRemaining == mins && (mins == 0 || state.sleepMinutesRemaining > 0),
                                    onClick = { controller.setSleepTimerMinutes(mins, atChapterEnd = false) },
                                    leadingIcon = if (mins == 0) { { Icon(Icons.Default.Bedtime, null, modifier = Modifier.size(14.dp)) } } else null,
                                    label = { Text(lbl, style = MaterialTheme.typography.labelSmall) }
                                )
                            }
                            FilterChip(
                                selected = state.stopAtChapterEnd,
                                onClick = { controller.setSleepTimerMinutes(0, atChapterEnd = !state.stopAtChapterEnd) },
                                label = { Text("Fin cap.", style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                        IconButton(
                            onClick = { controller.stop() },
                            modifier = Modifier.defaultMinSize(48.dp, 48.dp)
                        ) {
                            Icon(Icons.Default.Stop, "Detener audiolibro", tint = kuro.danger)
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            "Pasar al siguiente capítulo automáticamente",
                            style = MaterialTheme.typography.bodySmall,
                            color = kuro.textSecondary,
                            modifier = Modifier.weight(1f).padding(end = 8.dp)
                        )
                        Switch(checked = state.autoNextChapter, onCheckedChange = { controller.setAutoNextChapter(it) })
                    }

                    // Voice & TTS Manager Bar
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Box(modifier = Modifier.widthIn(min = 160.dp, max = 240.dp)) {
                            OutlinedButton(
                                onClick = { showVoicePicker = true },
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            ) {
                                Icon(Icons.Default.RecordVoiceOver, null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    state.selectedVoiceName.ifBlank { "Voz del sistema" }.take(18),
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            DropdownMenu(expanded = showVoicePicker, onDismissRequest = { showVoicePicker = false }) {
                                state.availableVoices.take(40).forEach { voice ->
                                    val offlineTag = if (voice.isNetworkRequired) " (Red)" else " (Offline)"
                                    DropdownMenuItem(
                                        text = { Text("${voice.displayLocale} · ${voice.name.take(18)}$offlineTag") },
                                        onClick = {
                                            controller.selectVoice(voice.name)
                                            onPersistVoicePrefs(state.selectedEnginePackage, voice.name, state.speechRate, state.pitch)
                                            showVoicePicker = false
                                        }
                                    )
                                }
                            }
                        }
                        OutlinedButton(
                            onClick = { controller.speakSample() },
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text("Probar", maxLines = 1, softWrap = false)
                        }
                        IconButton(
                            onClick = { runCatching { context.startActivity(controller.openInstallTtsDataIntent()) } },
                            modifier = Modifier.defaultMinSize(48.dp, 48.dp)
                        ) {
                            Icon(Icons.Default.Download, "Instalar voces TTS", tint = kuro.accent)
                        }
                        IconButton(
                            onClick = { runCatching { context.startActivity(controller.openSystemTtsSettingsIntent()) } },
                            modifier = Modifier.defaultMinSize(48.dp, 48.dp)
                        ) {
                            Icon(Icons.Default.Settings, "Ajustes TTS Android", tint = kuro.textPrimary)
                        }
                        IconButton(
                            onClick = { controller.refreshVoices() },
                            modifier = Modifier.defaultMinSize(48.dp, 48.dp)
                        ) {
                            Icon(Icons.Default.Refresh, "Recargar voces", tint = kuro.textSecondary)
                        }
                    }
                }
            }
        }
    }
}
