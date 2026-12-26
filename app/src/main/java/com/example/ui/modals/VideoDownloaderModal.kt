package com.example.ui.modals

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.text.format.Formatter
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import com.example.data.model.VideoFolder
import com.example.data.model.VideoItem
import com.example.data.music.ExternalAudioFormat
import com.example.data.music.ExternalMusicCollectionResult
import com.example.data.web.DetectedWebVideoItem
import com.example.data.web.DynamicWebSearchVideoDownloader
import com.example.data.web.ExternalDownloadDestination
import com.example.data.web.HighSpeedDownloadEngine
import com.example.data.web.OnlineVideoDownloaderService
import com.example.data.web.VideoQualityOption
import com.example.data.web.VideoSiteStrategyMemory
import com.example.ui.theme.KuroMonoFont
import com.example.ui.theme.LocalKuroColors

enum class VideoDownloaderEntryMode {
    URL_SERVICE,
    WEB_PAGE_CAPTURE
}

enum class ExternalDownloaderMediaMode {
    AUTO_VIDEO,
    MUSIC_AND_PLAYLISTS
}

data class VideoDownloaderUiState(
    val isOpen: Boolean = false,
    val mode: VideoDownloaderEntryMode = VideoDownloaderEntryMode.URL_SERVICE,
    val mediaMode: ExternalDownloaderMediaMode = ExternalDownloaderMediaMode.AUTO_VIDEO,
    val inputUrl: String = "",
    val manualDownloaderPageUrl: String = "",
    val pageTitle: String = "",
    val serviceUsed: String = "",
    val isResolving: Boolean = false,
    val resolveStatusText: String = "",
    val resolveError: String? = null,
    val detectedVideos: List<DetectedWebVideoItem> = emptyList(),
    val selectedVideoId: String? = null,
    val selectedOptionId: String? = null,
    val targetFolderId: String? = null,
    val destination: ExternalDownloadDestination = ExternalDownloadDestination.APP_ONLY,
    val isDownloading: Boolean = false,
    val isPaused: Boolean = false,
    val pausedStageFilePath: String? = null,
    val pausedVideo: DetectedWebVideoItem? = null,
    val pausedOption: VideoQualityOption? = null,
    val pausedCustomTitle: String = "",
    val pausedFolderId: String? = null,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = -1L,
    val speedBytesPerSec: Long = 0L,
    val activeConnections: Int = 1,
    val isPauseSupported: Boolean = true,
    val ytdlpPercent: Float? = null,
    val downloadStatusText: String = "",
    val downloadError: String? = null,
    val completedVideo: VideoItem? = null,
    val completedDeviceLocation: String? = null,
    val completedDeviceUri: String? = null,
    val completedFilename: String? = null,
    // External Music & Playlists
    val selectedAudioFormat: ExternalAudioFormat = ExternalAudioFormat.M4A,
    val musicCollection: ExternalMusicCollectionResult? = null,
    val selectedMusicTrackIds: Set<String> = emptySet(),
    val musicFolderName: String = "",
    val musicBatchCompletedCount: Int = 0,
    val musicBatchFailedCount: Int = 0,
    val musicBatchTotalCount: Int = 0,
    val musicBatchCurrentTitle: String = "",
    val completedMusicSummary: String? = null
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VideoDownloaderModal(
    state: VideoDownloaderUiState,
    folders: List<VideoFolder>,
    onUrlChange: (String) -> Unit,
    onManualDownloaderPageUrlChange: (String) -> Unit = {},
    onResolveUrl: (String) -> Unit,
    onResolveWithManualPage: (String, String) -> Unit = { _, _ -> },
    onDownloadOnWeb: (String) -> Unit = {},
    onSelectVideo: (String) -> Unit,
    onSelectQuality: (String) -> Unit,
    onSelectFolder: (String?) -> Unit,
    onSelectDestination: (ExternalDownloadDestination) -> Unit,
    onStartDownload: (
        video: DetectedWebVideoItem,
        option: VideoQualityOption,
        customTitle: String,
        folderId: String?,
        destination: ExternalDownloadDestination
    ) -> Unit,
    onCancelResolve: () -> Unit = {},
    onPauseDownload: () -> Unit = {},
    onResumeDownload: () -> Unit = {},
    onCancelDownload: () -> Unit,
    onPlayCompletedVideo: (VideoItem) -> Unit,
    onOpenInWebBrowser: (String) -> Unit = {},
    onToggleMusicTrack: (String) -> Unit = {},
    onSelectAllMusicTracks: (Boolean) -> Unit = {},
    onSelectAudioFormat: (ExternalAudioFormat) -> Unit = {},
    onMusicFolderNameChange: (String) -> Unit = {},
    onStartMusicDownload: () -> Unit = {},
    onOpenKuroMusic: () -> Unit = {},
    onSwitchToMangaUrl: (() -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val kuro = LocalKuroColors.current
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current

    val selectedVideo = remember(state.detectedVideos, state.selectedVideoId) {
        state.detectedVideos.firstOrNull { it.id == state.selectedVideoId }
            ?: state.detectedVideos.firstOrNull()
    }
    val selectedOption = remember(selectedVideo, state.selectedOptionId) {
        selectedVideo?.options?.firstOrNull { it.id == state.selectedOptionId }
            ?: selectedVideo?.options?.firstOrNull()
    }

    var customTitle by remember(selectedVideo?.id) {
        mutableStateOf(selectedVideo?.title.orEmpty())
    }
    LaunchedEffect(selectedVideo?.id, selectedVideo?.title) {
        if (selectedVideo != null && customTitle.isBlank()) {
            customTitle = selectedVideo.title
        }
    }

    var pendingDownloadTrigger by remember { mutableStateOf<(() -> Unit)?>(null) }
    val notifPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        pendingDownloadTrigger?.invoke()
        pendingDownloadTrigger = null
    }

    val isMusicFlow = state.mediaMode == ExternalDownloaderMediaMode.MUSIC_AND_PLAYLISTS ||
        state.musicCollection != null
    val showHubTabs = onSwitchToMangaUrl != null &&
        state.mode == VideoDownloaderEntryMode.URL_SERVICE &&
        !isMusicFlow

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = kuro.bgCard,
        title = {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(kuro.accentSubtle)
                    ) {
                        Icon(
                            imageVector = when {
                                isMusicFlow -> Icons.Default.MusicNote
                                state.mode == VideoDownloaderEntryMode.WEB_PAGE_CAPTURE -> Icons.Default.VideoLibrary
                                else -> Icons.Default.CloudDownload
                            },
                            contentDescription = null,
                            tint = kuro.accent
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = when {
                                isMusicFlow -> "Descargar música o playlist"
                                state.mode == VideoDownloaderEntryMode.WEB_PAGE_CAPTURE -> "Vídeos en esta página"
                                else -> "Descargar por enlace"
                            },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = kuro.textPrimary
                        )
                        Text(
                            text = if (isMusicFlow) {
                                "Spotify, YT Music, SoundCloud, Deezer, Bandcamp y MP3"
                            } else {
                                "Sin límite de velocidad · Flujos paralelos"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = kuro.accent
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .size(40.dp)
                            .testTag("video_downloader_header_close_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = if (state.isDownloading || state.isResolving) "Minimizar en segundo plano" else "Cerrar",
                            tint = kuro.textSecondary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                if (showHubTabs) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(kuro.bgElevated)
                            .border(1.dp, kuro.border, RoundedCornerShape(14.dp))
                            .padding(4.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 40.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(kuro.accentSubtle)
                                .border(1.dp, kuro.accent.copy(alpha = 0.65f), RoundedCornerShape(10.dp))
                                .padding(horizontal = 8.dp, vertical = 6.dp)
                                .testTag("downloader_hub_tab_videos")
                        ) {
                            Icon(Icons.Default.VideoLibrary, null, tint = kuro.accent, modifier = Modifier.size(16.dp))
                            Text(
                                text = "Vídeos y más",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = kuro.accent,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 40.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onSwitchToMangaUrl?.invoke() }
                                .padding(horizontal = 8.dp, vertical = 6.dp)
                                .testTag("downloader_hub_tab_manga")
                        ) {
                            Icon(Icons.Default.Collections, null, tint = kuro.textMuted, modifier = Modifier.size(16.dp))
                            Text(
                                text = "Manga por URL",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Medium,
                                color = kuro.textSecondary,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 520.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                // 1. URL Input Section Card
                if (state.mode == VideoDownloaderEntryMode.URL_SERVICE) {
                    val isMusicUi = state.mediaMode == ExternalDownloaderMediaMode.MUSIC_AND_PLAYLISTS ||
                        state.musicCollection != null
                    Surface(
                        color = kuro.bgElevated,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, kuro.border, RoundedCornerShape(16.dp))
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.padding(14.dp)
                        ) {
                            Text(
                                text = "1 · ENLACE O FUENTE",
                                fontFamily = KuroMonoFont,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = kuro.accent
                            )
                            OutlinedTextField(
                                value = state.inputUrl,
                                onValueChange = onUrlChange,
                                enabled = !state.isResolving && !state.isDownloading,
                                label = {
                                    Text(
                                        if (isMusicUi) {
                                            "Enlace de Spotify, YT Music, SoundCloud, etc."
                                        } else {
                                            "Enlace de TikTok, Instagram, YouTube, X, etc."
                                        }
                                    )
                                },
                                placeholder = {
                                    Text(
                                        if (isMusicUi) "https://open.spotify.com/playlist/..."
                                        else "https://www.tiktok.com/..."
                                    )
                                },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                keyboardActions = KeyboardActions(
                                    onSearch = {
                                        if (state.inputUrl.isNotBlank() && !state.isResolving) {
                                            onResolveUrl(state.inputUrl)
                                        }
                                    }
                                ),
                                trailingIcon = {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        if (state.inputUrl.isNotBlank()) {
                                            IconButton(
                                                onClick = { onUrlChange("") },
                                                enabled = !state.isResolving && !state.isDownloading,
                                                modifier = Modifier.size(44.dp)
                                            ) {
                                                Icon(Icons.Default.Close, "Limpiar", tint = kuro.textMuted)
                                            }
                                        }
                                        IconButton(
                                            onClick = {
                                                val pasted = runCatching { clipboard.getText()?.text?.trim().orEmpty() }.getOrDefault("")
                                                if (pasted.isNotBlank()) onUrlChange(pasted)
                                            },
                                            enabled = !state.isResolving && !state.isDownloading,
                                            modifier = Modifier
                                                .size(44.dp)
                                                .testTag("video_url_paste_btn")
                                        ) {
                                            Icon(Icons.Default.ContentPaste, "Pegar enlace", tint = kuro.accent)
                                        }
                                    }
                                },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("video_url_input")
                            )

                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                val tags = if (isMusicUi) {
                                    listOf("Spotify", "YT Music", "Playlists", "SoundCloud", "Deezer", "Apple Music", "Bandcamp", "MP3 / M4A")
                                } else {
                                    listOf("TikTok", "Instagram", "Facebook", "X / Twitter", "Reddit", "Pinterest", "Vimeo", "Dailymotion", "MP4 / M3U8")
                                }
                                tags.forEach { tag ->
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(kuro.bgCard)
                                            .border(1.dp, kuro.border, RoundedCornerShape(8.dp))
                                            .padding(horizontal = 8.dp, vertical = 4.dp)
                                    ) {
                                        Text(
                                            text = tag,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = kuro.textSecondary,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                }
                            }

                            if (!isMusicUi) {
                                var memoryRefreshTick by remember { mutableStateOf(0) }
                                val siteMemory = remember(state.inputUrl, state.detectedVideos.size, memoryRefreshTick) {
                                    VideoSiteStrategyMemory.getRecordForUrl(context, state.inputUrl)
                                }
                                val memoryDesc = remember(siteMemory) {
                                    VideoSiteStrategyMemory.describeRecordShort(siteMemory)
                                }
                                if (siteMemory != null && memoryDesc.isNotBlank()) {
                                    Surface(
                                        color = kuro.success.copy(alpha = 0.12f),
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .border(1.dp, kuro.success.copy(alpha = 0.4f), RoundedCornerShape(10.dp))
                                            .testTag("video_site_memory_badge")
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                                        ) {
                                            Icon(Icons.Default.Bolt, null, tint = kuro.success, modifier = Modifier.size(16.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = "${siteMemory.displayLabel} · $memoryDesc",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    color = kuro.success,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = "Se probará primero y usará alternativas si falla",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = kuro.textSecondary
                                                )
                                            }
                                            IconButton(
                                                onClick = {
                                                    VideoSiteStrategyMemory.clearMemoryForUrl(context, state.inputUrl)
                                                    memoryRefreshTick++
                                                },
                                                modifier = Modifier.size(28.dp)
                                            ) {
                                                Icon(
                                                    Icons.Default.Close,
                                                    contentDescription = "Olvidar página recordada",
                                                    tint = kuro.textMuted,
                                                    modifier = Modifier.size(15.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            if (!isMusicUi) {
                                var memoryRefreshTick by remember { mutableStateOf(0) }
                                val siteMemory = remember(state.inputUrl, state.detectedVideos.size, memoryRefreshTick) {
                                    VideoSiteStrategyMemory.getRecordForUrl(context, state.inputUrl)
                                }
                                val memoryDesc = remember(siteMemory) {
                                    VideoSiteStrategyMemory.describeRecordShort(siteMemory)
                                }
                                if (siteMemory != null && memoryDesc.isNotBlank()) {
                                    Surface(
                                        color = kuro.success.copy(alpha = 0.12f),
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .border(1.dp, kuro.success.copy(alpha = 0.4f), RoundedCornerShape(10.dp))
                                            .testTag("video_site_memory_badge")
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                                        ) {
                                            Icon(Icons.Default.Bolt, null, tint = kuro.success, modifier = Modifier.size(16.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = "${siteMemory.displayLabel} · $memoryDesc",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    color = kuro.success,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = "Se probará primero y usará alternativas si falla",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = kuro.textSecondary
                                                )
                                            }
                                            IconButton(
                                                onClick = {
                                                    VideoSiteStrategyMemory.clearMemoryForUrl(context, state.inputUrl)
                                                    memoryRefreshTick++
                                                },
                                                modifier = Modifier.size(28.dp)
                                            ) {
                                                Icon(
                                                    Icons.Default.Close,
                                                    contentDescription = "Olvidar página recordada",
                                                    tint = kuro.textMuted,
                                                    modifier = Modifier.size(15.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            Button(
                                enabled = state.inputUrl.isNotBlank() && !state.isResolving && !state.isDownloading,
                                onClick = { onResolveUrl(state.inputUrl) },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = kuro.accent,
                                    contentColor = MaterialTheme.colorScheme.onPrimary
                                ),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("video_url_resolve_btn")
                            ) {
                                if (state.isResolving) {
                                    CircularProgressIndicator(
                                        color = MaterialTheme.colorScheme.onPrimary,
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = state.resolveStatusText.ifBlank { "Analizando enlace…" },
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                } else {
                                    Icon(Icons.Default.Search, contentDescription = null)
                                    Spacer(Modifier.width(8.dp))
                                    Text("Analizar enlace en línea", fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }

                    // Manual downloader page fallback & "Descargar en la web" actions (video mode only when nothing resolved yet)
                    if (state.detectedVideos.isEmpty() &&
                        state.musicCollection == null &&
                        state.mediaMode == ExternalDownloaderMediaMode.AUTO_VIDEO
                    ) {
                        var showManualOverride by remember {
                            mutableStateOf(state.resolveError != null || state.manualDownloaderPageUrl.isNotBlank())
                        }
                        LaunchedEffect(state.resolveError) {
                            if (state.resolveError != null) {
                                showManualOverride = true
                            }
                        }

                        if (!showManualOverride) {
                            TextButton(
                                enabled = !state.isResolving && !state.isDownloading,
                                onClick = { showManualOverride = true },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("toggle_manual_downloader_page_btn")
                            ) {
                                Icon(Icons.Default.OpenInNew, null, modifier = Modifier.size(16.dp), tint = kuro.textSecondary)
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "¿Prefieres poner el link de una página de descarga manualmente?",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = kuro.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        AnimatedVisibility(visible = showManualOverride) {
                            Surface(
                                color = kuro.bgElevated,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(
                                        1.dp,
                                        if (state.resolveError != null) kuro.accent.copy(alpha = 0.55f) else kuro.border,
                                        RoundedCornerShape(14.dp)
                                    )
                            ) {
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.padding(12.dp)
                                ) {
                                    Text(
                                        text = if (state.resolveError != null) {
                                            "¿No encontró nada? Pega una página de descarga manualmente"
                                        } else {
                                            "Usar página de descarga manual"
                                        },
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = kuro.textPrimary
                                    )
                                    Text(
                                        text = "Pega el enlace de cualquier web descargadora y Kuro le enviará tu vídeo automáticamente.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = kuro.textSecondary
                                    )
                                    OutlinedTextField(
                                        value = state.manualDownloaderPageUrl,
                                        onValueChange = onManualDownloaderPageUrlChange,
                                        enabled = !state.isResolving && !state.isDownloading,
                                        label = { Text("Link de página de descarga") },
                                        placeholder = { Text("https://...") },
                                        singleLine = true,
                                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                                        keyboardActions = KeyboardActions(
                                            onGo = {
                                                if (state.inputUrl.isNotBlank() &&
                                                    state.manualDownloaderPageUrl.isNotBlank() &&
                                                    !state.isResolving
                                                ) {
                                                    onResolveWithManualPage(state.inputUrl, state.manualDownloaderPageUrl)
                                                }
                                            }
                                        ),
                                        trailingIcon = {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                if (state.manualDownloaderPageUrl.isNotBlank()) {
                                                    IconButton(
                                                        onClick = { onManualDownloaderPageUrlChange("") },
                                                        enabled = !state.isResolving && !state.isDownloading,
                                                        modifier = Modifier.size(48.dp)
                                                    ) {
                                                        Icon(Icons.Default.Close, "Limpiar página", tint = kuro.textMuted)
                                                    }
                                                }
                                                IconButton(
                                                    onClick = {
                                                        val pasted = runCatching { clipboard.getText()?.text?.trim().orEmpty() }.getOrDefault("")
                                                        if (pasted.isNotBlank()) onManualDownloaderPageUrlChange(pasted)
                                                    },
                                                    enabled = !state.isResolving && !state.isDownloading,
                                                    modifier = Modifier
                                                        .size(48.dp)
                                                        .testTag("manual_downloader_page_paste_btn")
                                                ) {
                                                    Icon(Icons.Default.ContentPaste, "Pegar página", tint = kuro.accent)
                                                }
                                            }
                                        },
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("manual_downloader_page_input")
                                    )
                                    Button(
                                        enabled = state.inputUrl.isNotBlank() &&
                                            state.manualDownloaderPageUrl.isNotBlank() &&
                                            !state.isResolving &&
                                            !state.isDownloading,
                                        onClick = {
                                            onResolveWithManualPage(state.inputUrl, state.manualDownloaderPageUrl)
                                        },
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = kuro.bgCard,
                                            contentColor = kuro.accent
                                        ),
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 48.dp)
                                            .border(1.dp, kuro.accent.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
                                            .testTag("manual_downloader_page_resolve_btn")
                                    ) {
                                        Icon(Icons.Default.CloudDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(8.dp))
                                        Text("Usar esta página para descargar", fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }

                        val previewWebQuery = remember(state.inputUrl) {
                            DynamicWebSearchVideoDownloader.buildWebSearchQueryForVideoUrl(state.inputUrl)
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            OutlinedButton(
                                enabled = !state.isResolving && !state.isDownloading,
                                onClick = {
                                    val candidateInput = state.inputUrl.ifBlank {
                                        runCatching { clipboard.getText()?.text?.trim().orEmpty() }
                                            .getOrDefault("")
                                            .takeIf { OnlineVideoDownloaderService.normalizeInputUrl(it).isNotBlank() }
                                            .orEmpty()
                                    }
                                    val cleanVideo = OnlineVideoDownloaderService.normalizeInputUrl(candidateInput)
                                    if (cleanVideo.isNotBlank()) {
                                        runCatching { clipboard.setText(AnnotatedString(cleanVideo)) }
                                    }
                                    onDownloadOnWeb(candidateInput)
                                },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("download_on_web_btn")
                            ) {
                                Icon(Icons.Default.Language, contentDescription = null, tint = kuro.accent)
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "Buscar en Google para descargar",
                                    fontWeight = FontWeight.Bold,
                                    color = kuro.textPrimary
                                )
                            }
                            Text(
                                text = "Busca en Google: «$previewWebQuery»",
                                style = MaterialTheme.typography.labelSmall,
                                color = kuro.textMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 4.dp)
                            )
                        }
                    }
                } else {
                    // Web Page Capture Header + Online Service fallback button
                    Surface(
                        color = kuro.bgElevated,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, kuro.border, RoundedCornerShape(12.dp))
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.padding(10.dp)
                        ) {
                            Icon(Icons.Default.Language, null, tint = kuro.accent, modifier = Modifier.size(20.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = state.pageTitle.ifBlank { "Página web activa" },
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = kuro.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = state.inputUrl,
                                    fontFamily = KuroMonoFont,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = kuro.textMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (state.inputUrl.startsWith("http", ignoreCase = true) && !state.isDownloading) {
                                IconButton(
                                    enabled = !state.isResolving,
                                    onClick = { onResolveUrl(state.inputUrl) },
                                    modifier = Modifier
                                        .size(44.dp)
                                        .testTag("web_video_online_fallback_btn")
                                ) {
                                    if (state.isResolving) {
                                        CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(18.dp), color = kuro.accent)
                                    } else {
                                        Icon(Icons.Default.Refresh, "Resolver con servicios en línea", tint = kuro.accent)
                                    }
                                }
                            }
                        }
                    }
                }

                if (state.isResolving && state.mode == VideoDownloaderEntryMode.WEB_PAGE_CAPTURE) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(16.dp), color = kuro.accent)
                        Text(
                            text = state.resolveStatusText.ifBlank { "Consultando servicios en línea…" },
                            style = MaterialTheme.typography.bodySmall,
                            color = kuro.textSecondary
                        )
                    }
                }

                state.resolveError?.let { err ->
                    Surface(
                        color = kuro.danger.copy(alpha = 0.12f),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, kuro.danger.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(12.dp)
                        ) {
                            Text(
                                text = err,
                                style = MaterialTheme.typography.bodySmall,
                                color = kuro.danger
                            )
                            val fallbackWebTarget = state.manualDownloaderPageUrl
                                .trim()
                                .takeIf { it.startsWith("http://", ignoreCase = true) || it.startsWith("https://", ignoreCase = true) }
                                ?: state.inputUrl.trim().takeIf { it.startsWith("http://", ignoreCase = true) || it.startsWith("https://", ignoreCase = true) }
                            if (state.mode == VideoDownloaderEntryMode.URL_SERVICE && fallbackWebTarget != null) {
                                OutlinedButton(
                                    onClick = { onOpenInWebBrowser(fallbackWebTarget) },
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                ) {
                                    Icon(Icons.Default.Language, null, tint = kuro.accent)
                                    Spacer(Modifier.width(8.dp))
                                    Text("Abrir en Navegador Web Kuro", color = kuro.textPrimary)
                                }
                            }
                        }
                    }
                }

                if (state.mode == VideoDownloaderEntryMode.WEB_PAGE_CAPTURE &&
                    !state.isResolving &&
                    state.detectedVideos.isEmpty() &&
                    state.resolveError == null
                ) {
                    Surface(
                        color = kuro.bgElevated,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, kuro.border, RoundedCornerShape(14.dp))
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(14.dp)
                        ) {
                            Text(
                                text = "No se detectaron streams directos en el DOM.",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = kuro.textPrimary
                            )
                            Text(
                                text = "Si la página usa un reproductor social o protegido, pulsa el botón para extraerlo mediante servicios en línea.",
                                style = MaterialTheme.typography.bodySmall,
                                color = kuro.textSecondary
                            )
                            if (state.inputUrl.startsWith("http", ignoreCase = true)) {
                                OutlinedButton(
                                    onClick = { onResolveUrl(state.inputUrl) },
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                ) {
                                    Icon(Icons.Default.CloudDownload, null)
                                    Spacer(Modifier.width(8.dp))
                                    Text("Extraer esta página con servicios en línea")
                                }
                                val webCaptureQuery = remember(state.inputUrl) {
                                    DynamicWebSearchVideoDownloader.buildWebSearchQueryForVideoUrl(state.inputUrl)
                                }
                                OutlinedButton(
                                    onClick = {
                                        val cleanVideo = OnlineVideoDownloaderService.normalizeInputUrl(state.inputUrl)
                                        if (cleanVideo.isNotBlank()) {
                                            runCatching { clipboard.setText(AnnotatedString(cleanVideo)) }
                                        }
                                        onDownloadOnWeb(state.inputUrl)
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("web_capture_google_search_btn")
                                ) {
                                    Icon(Icons.Default.Language, null, tint = kuro.accent)
                                    Spacer(Modifier.width(8.dp))
                                    Text("Buscar en Google: $webCaptureQuery", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }

                // Multi-video Picker (shown when >= 1 video is available)
                if (state.detectedVideos.isNotEmpty()) {
                    if (state.serviceUsed.isNotBlank()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Default.Bolt, null, tint = kuro.success, modifier = Modifier.size(16.dp))
                            Text(
                                text = "Detectado con ${state.serviceUsed} · ${state.detectedVideos.size} vídeo(s)",
                                style = MaterialTheme.typography.labelMedium,
                                color = kuro.success,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }

                    if (state.detectedVideos.size > 1) {
                        Text(
                            text = "Elige el vídeo (${state.detectedVideos.size} encontrados)",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = kuro.textPrimary
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            state.detectedVideos.forEachIndexed { idx, vid ->
                                val isSel = vid.id == selectedVideo?.id
                                Surface(
                                    color = if (isSel) kuro.accentSubtle.copy(alpha = 0.55f) else kuro.bgElevated,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 52.dp)
                                        .border(
                                            1.dp,
                                            if (isSel) kuro.accent else kuro.border,
                                            RoundedCornerShape(12.dp)
                                        )
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable(enabled = !state.isDownloading) {
                                            onSelectVideo(vid.id)
                                            customTitle = vid.title
                                        }
                                        .testTag("video_picker_item_$idx")
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        modifier = Modifier.padding(8.dp)
                                    ) {
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier
                                                .size(52.dp, 38.dp)
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(Color.Black.copy(alpha = 0.35f))
                                        ) {
                                            if (vid.thumbnailUrl.isNotBlank()) {
                                                AsyncImage(
                                                    model = vid.thumbnailUrl,
                                                    contentDescription = vid.title,
                                                    contentScale = ContentScale.Crop,
                                                    modifier = Modifier.matchParentSize()
                                                )
                                            } else {
                                                Icon(Icons.Default.PlayArrow, null, tint = kuro.accent)
                                            }
                                        }
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = vid.title,
                                                style = MaterialTheme.typography.labelLarge,
                                                fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                                                color = kuro.textPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            val metaText = buildString {
                                                append("${vid.options.size} calidad(es)")
                                                if (vid.durationText.isNotBlank()) append(" · ${vid.durationText}")
                                            }
                                            Text(
                                                text = metaText,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = kuro.textSecondary
                                            )
                                        }
                                        if (isSel) {
                                            Icon(Icons.Default.CheckCircle, null, tint = kuro.accent, modifier = Modifier.size(20.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // 2. Quality / Format Selection & 3. Destination Cards
                    if (selectedVideo != null) {
                        Surface(
                            color = kuro.bgElevated,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, kuro.border, RoundedCornerShape(16.dp))
                        ) {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.padding(14.dp)
                            ) {
                                Text(
                                    text = "2 · CALIDAD Y TÍTULO",
                                    fontFamily = KuroMonoFont,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = kuro.accent
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    selectedVideo.options.forEachIndexed { optIdx, opt ->
                                        val isOptSel = opt.id == selectedOption?.id
                                        val sizeHint = if (opt.fileSizeBytes > 0L) {
                                            " (${Formatter.formatShortFileSize(context, opt.fileSizeBytes)})"
                                        } else ""
                                        DownloaderOptionPill(
                                            label = "${opt.label}$sizeHint",
                                            selected = isOptSel,
                                            enabled = !state.isDownloading,
                                            icon = if (opt.isAudioOnly) Icons.Default.MusicNote else null,
                                            onClick = { onSelectQuality(opt.id) },
                                            modifier = Modifier.testTag("video_quality_chip_$optIdx")
                                        )
                                    }
                                }

                                OutlinedTextField(
                                    value = customTitle,
                                    onValueChange = { customTitle = it },
                                    enabled = !state.isDownloading,
                                    label = { Text("Nombre del vídeo") },
                                    singleLine = true,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }

                        Surface(
                            color = kuro.bgElevated,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, kuro.border, RoundedCornerShape(16.dp))
                        ) {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.padding(14.dp)
                            ) {
                                Text(
                                    text = "3 · DESTINO Y CARPETA",
                                    fontFamily = KuroMonoFont,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = kuro.accent
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    listOf(
                                        Triple(ExternalDownloadDestination.APP_ONLY, "Solo en Kuro", Icons.Default.VideoLibrary),
                                        Triple(ExternalDownloadDestination.DEVICE_ONLY, "Solo en dispositivo", Icons.Default.PhoneAndroid),
                                        Triple(ExternalDownloadDestination.APP_AND_DEVICE, "App y dispositivo", Icons.Default.SaveAlt)
                                    ).forEach { (dest, label, icon) ->
                                        DownloaderOptionPill(
                                            label = label,
                                            selected = state.destination == dest,
                                            enabled = !state.isDownloading,
                                            icon = icon,
                                            onClick = { onSelectDestination(dest) },
                                            modifier = Modifier.testTag("video_dest_${dest.id}")
                                        )
                                    }
                                }
                                Text(
                                    text = when (state.destination) {
                                        ExternalDownloadDestination.APP_ONLY ->
                                            "Se guarda únicamente dentro de la Sala de Vídeos de Kuro."
                                        ExternalDownloadDestination.DEVICE_ONLY ->
                                            "Se guarda directo en Descargas/Kuro del dispositivo (sin ocupar espacio en Kuro)."
                                        ExternalDownloadDestination.APP_AND_DEVICE ->
                                            "Se guarda en la Sala de Vídeos de Kuro y además en Descargas/Kuro del dispositivo."
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = kuro.textSecondary
                                )

                                if (state.destination != ExternalDownloadDestination.DEVICE_ONLY && folders.isNotEmpty()) {
                                    Text(
                                        text = "Carpeta en Sala de Vídeos",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = kuro.textPrimary
                                    )
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        DownloaderOptionPill(
                                            label = "Sin carpeta",
                                            selected = state.targetFolderId == null,
                                            enabled = !state.isDownloading,
                                            onClick = { onSelectFolder(null) }
                                        )
                                        folders.forEach { folder ->
                                            DownloaderOptionPill(
                                                label = folder.name,
                                                selected = state.targetFolderId == folder.id,
                                                enabled = !state.isDownloading,
                                                icon = Icons.Default.Folder,
                                                onClick = { onSelectFolder(folder.id) }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // External Music & Playlist Section (Spotify, YT Music, SoundCloud, Deezer, Apple Music, Direct Audio)
                val musicCol = state.musicCollection
                if (musicCol != null && musicCol.tracks.isNotEmpty()) {
                    val selectedCount = musicCol.tracks.count { it.id in state.selectedMusicTrackIds }
                    Surface(
                        color = kuro.bgElevated,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, kuro.border, RoundedCornerShape(14.dp))
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.padding(10.dp)
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(52.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(kuro.accentSubtle)
                            ) {
                                if (musicCol.coverUrl.isNotBlank()) {
                                    AsyncImage(
                                        model = musicCol.coverUrl,
                                        contentDescription = musicCol.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.matchParentSize()
                                    )
                                } else {
                                    Icon(Icons.Default.MusicNote, null, tint = kuro.accent)
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = musicCol.platformLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = kuro.accent
                                )
                                Text(
                                    text = musicCol.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = kuro.textPrimary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (musicCol.subtitle.isNotBlank()) {
                                    Text(
                                        text = musicCol.subtitle,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = kuro.textSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }

                    if (musicCol.tracks.size > 1) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Canciones ($selectedCount/${musicCol.tracks.size})",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = kuro.textPrimary
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                TextButton(
                                    enabled = !state.isDownloading,
                                    onClick = { onSelectAllMusicTracks(true) },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                ) { Text("Todas", color = kuro.accent) }
                                TextButton(
                                    enabled = !state.isDownloading,
                                    onClick = { onSelectAllMusicTracks(false) },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                ) { Text("Ninguna", color = kuro.textSecondary) }
                            }
                        }

                        Column(
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 200.dp)
                                .verticalScroll(rememberScrollState())
                        ) {
                            musicCol.tracks.forEachIndexed { idx, tr ->
                                val isChecked = tr.id in state.selectedMusicTrackIds
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(if (isChecked) kuro.accentSubtle.copy(alpha = 0.25f) else kuro.bgElevated)
                                        .clickable(enabled = !state.isDownloading) { onToggleMusicTrack(tr.id) }
                                        .padding(horizontal = 6.dp, vertical = 4.dp)
                                ) {
                                    Checkbox(
                                        checked = isChecked,
                                        enabled = !state.isDownloading,
                                        onCheckedChange = { onToggleMusicTrack(tr.id) },
                                        colors = CheckboxDefaults.colors(checkedColor = kuro.accent)
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "${idx + 1}. ${tr.title}",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = kuro.textPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        val meta = buildString {
                                            if (tr.artist.isNotBlank()) append(tr.artist)
                                            if (tr.durationSec > 0L) {
                                                if (isNotEmpty()) append(" · ")
                                                append(formatMusicTime(tr.durationSec * 1000L))
                                            }
                                        }
                                        if (meta.isNotBlank()) {
                                            Text(
                                                text = meta,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = kuro.textSecondary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Surface(
                        color = kuro.bgElevated,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, kuro.border, RoundedCornerShape(16.dp))
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.padding(14.dp)
                        ) {
                            Text(
                                text = "FORMATOS Y DESTINO",
                                fontFamily = KuroMonoFont,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = kuro.accent
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                ExternalAudioFormat.entries.forEach { fmt ->
                                    DownloaderOptionPill(
                                        label = fmt.label,
                                        selected = state.selectedAudioFormat == fmt,
                                        enabled = !state.isDownloading,
                                        icon = Icons.Default.MusicNote,
                                        onClick = { onSelectAudioFormat(fmt) }
                                    )
                                }
                            }

                            OutlinedTextField(
                                value = state.musicFolderName,
                                onValueChange = onMusicFolderNameChange,
                                enabled = !state.isDownloading,
                                label = { Text(if (musicCol.tracks.size > 1) "Nombre de la playlist / carpeta" else "Nombre de la canción") },
                                singleLine = true,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            )

                            Text(
                                text = "¿Dónde guardarla?",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = kuro.textPrimary
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                listOf(
                                    Triple(ExternalDownloadDestination.APP_ONLY, "Solo en Kuro Music", Icons.Default.MusicNote),
                                    Triple(ExternalDownloadDestination.DEVICE_ONLY, "Solo en dispositivo", Icons.Default.PhoneAndroid),
                                    Triple(ExternalDownloadDestination.APP_AND_DEVICE, "Kuro y dispositivo", Icons.Default.SaveAlt)
                                ).forEach { (dest, label, icon) ->
                                    DownloaderOptionPill(
                                        label = label,
                                        selected = state.destination == dest,
                                        enabled = !state.isDownloading,
                                        icon = icon,
                                        onClick = { onSelectDestination(dest) }
                                    )
                                }
                            }
                            Text(
                                text = when (state.destination) {
                                    ExternalDownloadDestination.APP_ONLY ->
                                        "Se guarda dentro de la biblioteca offline de Kuro Music."
                                    ExternalDownloadDestination.DEVICE_ONLY ->
                                        "Se guarda directo en la carpeta Música/Kuro del dispositivo."
                                    ExternalDownloadDestination.APP_AND_DEVICE ->
                                        "Se guarda en Kuro Music y además en la carpeta Música/Kuro del dispositivo."
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = kuro.textSecondary
                            )
                        }
                    }
                }

                // Live Download Progress Card (active or paused)
                AnimatedVisibility(visible = state.isDownloading || state.isPaused) {
                    Surface(
                        color = if (state.isPaused) kuro.warning.copy(alpha = 0.14f) else kuro.accentSubtle.copy(alpha = 0.45f),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(
                                1.dp,
                                if (state.isPaused) kuro.warning.copy(alpha = 0.45f) else kuro.accent.copy(alpha = 0.45f),
                                RoundedCornerShape(14.dp)
                            )
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(12.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = if (state.isPaused) {
                                        "Descarga en pausa"
                                    } else {
                                        state.downloadStatusText.ifBlank { "Descargando a máxima velocidad…" }
                                    },
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = kuro.textPrimary,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = if (state.isPaused) "Pausado" else "${state.activeConnections} flujo(s)",
                                    fontFamily = KuroMonoFont,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (state.isPaused) kuro.warning else kuro.accent
                                )
                            }

                            if (state.musicBatchTotalCount > 0 && state.isDownloading) {
                                Text(
                                    text = "${state.musicBatchCompletedCount}/${state.musicBatchTotalCount} canciones" +
                                        if (state.musicBatchCurrentTitle.isNotBlank()) " · ${state.musicBatchCurrentTitle}" else "",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = kuro.accent,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            val validYtdlpPct = state.ytdlpPercent?.takeIf { it > 0f }
                            val hasBytesProgress = state.downloadedBytes > 0L && state.totalBytes > 0L
                            val hasPctProgress = validYtdlpPct != null
                            val hasBatchProgress = state.musicBatchTotalCount > 1 && state.isDownloading && !hasBytesProgress && !hasPctProgress
                            if (hasPctProgress && state.isDownloading) {
                                LinearProgressIndicator(
                                    progress = { (validYtdlpPct!! / 100f).coerceIn(0f, 1f) },
                                    color = kuro.accent,
                                    trackColor = kuro.bgElevated,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            } else if (hasBytesProgress) {
                                val pct = (state.downloadedBytes.toFloat() / state.totalBytes.toFloat()).coerceIn(0f, 1f)
                                LinearProgressIndicator(
                                    progress = { pct },
                                    color = if (state.isPaused) kuro.warning else kuro.accent,
                                    trackColor = kuro.bgElevated,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            } else if (hasBatchProgress) {
                                val pct = (state.musicBatchCompletedCount.toFloat() / state.musicBatchTotalCount.toFloat()).coerceIn(0f, 1f)
                                LinearProgressIndicator(
                                    progress = { pct },
                                    color = kuro.accent,
                                    trackColor = kuro.bgElevated,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            } else if (state.isDownloading) {
                                LinearProgressIndicator(
                                    color = kuro.accent,
                                    trackColor = kuro.bgElevated,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            } else {
                                LinearProgressIndicator(
                                    progress = { 0f },
                                    color = kuro.warning,
                                    trackColor = kuro.bgElevated,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                val dlLabel = when {
                                    state.downloadedBytes <= 0L && state.totalBytes <= 0L && validYtdlpPct != null ->
                                        "${validYtdlpPct.toInt()}% procesado"
                                    state.downloadedBytes <= 0L && state.totalBytes > 0L && state.isDownloading ->
                                        "Conectando… (${Formatter.formatShortFileSize(context, state.totalBytes)})"
                                    state.downloadedBytes <= 0L && state.totalBytes > 0L ->
                                        "0 B / ${Formatter.formatShortFileSize(context, state.totalBytes)}"
                                    state.downloadedBytes <= 0L && state.isDownloading ->
                                        "Conectando…"
                                    else -> buildString {
                                        append(Formatter.formatShortFileSize(context, state.downloadedBytes))
                                        if (state.totalBytes > 0L) {
                                            append(" / ")
                                            append(Formatter.formatShortFileSize(context, state.totalBytes))
                                            val bytePct = ((state.downloadedBytes * 100L) / state.totalBytes).coerceIn(0L, 100L)
                                            append(" ($bytePct%)")
                                        }
                                    }
                                }
                                Text(
                                    text = dlLabel,
                                    fontFamily = KuroMonoFont,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = kuro.textSecondary
                                )
                                Text(
                                    text = when {
                                        state.isPaused -> "Listo para reanudar"
                                        state.speedBytesPerSec > 0L -> HighSpeedDownloadEngine.formatSpeedLabel(state.speedBytesPerSec)
                                        validYtdlpPct != null -> "${validYtdlpPct.toInt()}%"
                                        state.downloadedBytes <= 0L -> "Preparando…"
                                        else -> HighSpeedDownloadEngine.formatSpeedLabel(0L)
                                    },
                                    fontFamily = KuroMonoFont,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = if (state.isPaused) kuro.warning else kuro.success
                                )
                            }

                            Text(
                                text = when {
                                    state.isPaused -> "Pulsa Reanudar para continuar desde donde se quedó, o Cancelar para descartarla."
                                    state.isPauseSupported -> "Puedes cerrar esta ventana o salir de la app; la descarga seguirá en segundo plano."
                                    else -> "Puedes cerrar esta ventana o salir de la app; el proceso seguirá en segundo plano."
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = kuro.textSecondary
                            )
                        }
                    }
                }

                state.downloadError?.let { err ->
                    Surface(
                        color = kuro.danger.copy(alpha = 0.12f),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, kuro.danger.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(12.dp)
                        ) {
                            Text(
                                text = err,
                                style = MaterialTheme.typography.bodySmall,
                                color = kuro.danger
                            )
                            if (selectedVideo != null && selectedOption != null && !state.isDownloading) {
                                OutlinedButton(
                                    onClick = {
                                        onStartDownload(
                                            selectedVideo,
                                            selectedOption,
                                            customTitle.ifBlank { selectedVideo.title },
                                            state.targetFolderId,
                                            state.destination
                                        )
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp)
                                ) {
                                    Icon(Icons.Default.Refresh, null, tint = kuro.accent, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Reintentar descarga", fontWeight = FontWeight.Bold, color = kuro.textPrimary)
                                }
                            }
                        }
                    }
                }

                val hasCompletion = state.completedVideo != null ||
                    state.completedDeviceLocation != null ||
                    !state.completedMusicSummary.isNullOrBlank()
                if (hasCompletion) {
                    val doneVid = state.completedVideo
                    val isMusicDone = !state.completedMusicSummary.isNullOrBlank()
                    Surface(
                        color = kuro.success.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, kuro.success.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                            .testTag("video_download_success_card")
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(12.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Default.CheckCircle, null, tint = kuro.success)
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = when {
                                            isMusicDone -> state.completedMusicSummary!!
                                            doneVid != null -> "Guardado en Sala de Vídeos"
                                            else -> "Guardado en el dispositivo"
                                        },
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = kuro.success
                                    )
                                    val displayTitle = doneVid?.title ?: state.completedFilename.orEmpty()
                                    if (displayTitle.isNotBlank()) {
                                        Text(
                                            text = displayTitle,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = kuro.textPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    state.completedDeviceLocation?.let { loc ->
                                        Text(
                                            text = loc,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = kuro.textSecondary
                                        )
                                    }
                                }
                            }
                            if (isMusicDone && state.destination != ExternalDownloadDestination.DEVICE_ONLY) {
                                Button(
                                    onClick = onOpenKuroMusic,
                                    colors = ButtonDefaults.buttonColors(containerColor = kuro.success),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                ) {
                                    Icon(Icons.Default.MusicNote, null)
                                    Spacer(Modifier.width(6.dp))
                                    Text("Abrir en Kuro Music", fontWeight = FontWeight.Bold)
                                }
                            } else if (doneVid != null) {
                                Button(
                                    onClick = { onPlayCompletedVideo(doneVid) },
                                    colors = ButtonDefaults.buttonColors(containerColor = kuro.success),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                ) {
                                    Icon(Icons.Default.PlayArrow, null)
                                    Spacer(Modifier.width(6.dp))
                                    Text("Reproducir ahora", fontWeight = FontWeight.Bold)
                                }
                            } else if (!state.completedDeviceUri.isNullOrBlank()) {
                                OutlinedButton(
                                    onClick = {
                                        runCatching {
                                            val viewIntent = Intent(Intent.ACTION_VIEW).apply {
                                                setDataAndType(Uri.parse(state.completedDeviceUri), if (isMusicDone) "audio/*" else "video/*")
                                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                            }
                                            context.startActivity(viewIntent)
                                        }
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                ) {
                                    Icon(Icons.Default.OpenInNew, null, tint = kuro.success)
                                    Spacer(Modifier.width(6.dp))
                                    Text("Abrir en reproductor del dispositivo", fontWeight = FontWeight.Bold, color = kuro.textPrimary)
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (state.isDownloading) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (state.isPauseSupported) {
                        OutlinedButton(
                            onClick = onPauseDownload,
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Icon(Icons.Default.Pause, null, tint = kuro.warning, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Pausar", color = kuro.textPrimary)
                        }
                    }
                    Button(
                        onClick = onCancelDownload,
                        colors = ButtonDefaults.buttonColors(containerColor = kuro.danger),
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text("Cancelar")
                    }
                }
            } else if (state.isPaused) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = onCancelDownload,
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text("Cancelar", color = kuro.danger)
                    }
                    Button(
                        onClick = onResumeDownload,
                        colors = ButtonDefaults.buttonColors(containerColor = kuro.accent, contentColor = MaterialTheme.colorScheme.onPrimary),
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.Default.PlayArrow, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Reanudar")
                    }
                }
            } else if (state.isResolving) {
                Button(
                    onClick = onCancelResolve,
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.danger),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Detener análisis")
                }
            } else if (state.musicCollection != null && state.musicCollection.tracks.any { it.id in state.selectedMusicTrackIds }) {
                val count = state.musicCollection.tracks.count { it.id in state.selectedMusicTrackIds }
                Button(
                    onClick = {
                        val trigger = { onStartMusicDownload() }
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                        ) {
                            pendingDownloadTrigger = trigger
                            notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            trigger()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("music_start_download_btn")
                ) {
                    Icon(Icons.Default.MusicNote, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (count > 1) "Descargar $count canciones" else "Descargar canción (${state.selectedAudioFormat.ext.uppercase()})",
                        maxLines = 1,
                        softWrap = false
                    )
                }
            } else if (selectedVideo != null && selectedOption != null) {
                Button(
                    onClick = {
                        val trigger = {
                            onStartDownload(
                                selectedVideo,
                                selectedOption,
                                customTitle.ifBlank { selectedVideo.title },
                                state.targetFolderId,
                                state.destination
                            )
                        }
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                        ) {
                            pendingDownloadTrigger = trigger
                            notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            trigger()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("video_start_download_btn")
                ) {
                    Icon(Icons.Default.CloudDownload, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Descargar (${selectedOption.qualityLabel})", maxLines = 1, softWrap = false)
                }
            }
        },
        dismissButton = {
            val canMinimize = state.isDownloading || state.isResolving
            TextButton(
                onClick = onDismiss,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("video_downloader_dismiss_btn")
            ) {
                Text(
                    text = if (canMinimize) "Segundo plano" else "Cerrar",
                    fontWeight = if (canMinimize) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (canMinimize) kuro.accent else kuro.textSecondary
                )
            }
        }
    )
}

@Composable
private fun DownloaderOptionPill(
    label: String,
    selected: Boolean,
    enabled: Boolean,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val kuro = LocalKuroColors.current
    Surface(
        color = if (selected) kuro.accent else kuro.bgCard,
        shape = RoundedCornerShape(11.dp),
        modifier = modifier
            .heightIn(min = 38.dp)
            .border(1.dp, if (selected) kuro.accent else kuro.border, RoundedCornerShape(11.dp))
            .clip(RoundedCornerShape(11.dp))
            .clickable(enabled = enabled, onClick = onClick)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp)
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (selected) MaterialTheme.colorScheme.onPrimary else kuro.accent,
                    modifier = Modifier.size(15.dp)
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) MaterialTheme.colorScheme.onPrimary else kuro.textPrimary,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}
