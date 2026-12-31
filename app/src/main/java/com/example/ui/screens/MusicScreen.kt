package com.example.ui.screens

import android.annotation.SuppressLint
import android.text.format.Formatter
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.DisposableEffect
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.AutoGraph
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Logout
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.example.data.model.PrivateVaultFolder
import com.example.data.model.VideoItem
import com.example.data.model.VideoFolder
import com.example.data.model.VideoStorageMode
import kotlinx.coroutines.launch
import com.example.data.music.KuroMusicDetailPage
import com.example.data.music.KuroMusicHomeChip
import com.example.data.music.KuroMusicHomeFeed
import com.example.data.music.KuroMusicHomeShelf
import com.example.data.music.KuroMusicMoodGenre
import com.example.data.music.KuroMusicMoodSection
import com.example.data.music.KuroMusicTab
import com.example.data.music.KuroMusicSearchFilter
import com.example.data.music.KuroMusicShelfItem
import com.example.data.music.MusicAlbumSummary
import com.example.data.music.MusicArtistSummary
import com.example.data.music.MusicDownloadStatus
import com.example.data.music.MusicDownloadTask
import com.example.data.music.MusicPlayerUiState
import com.example.data.music.MusicPlaylist
import com.example.data.music.MusicSearchResult
import com.example.data.music.MusicSearchResultType
import com.example.data.music.MusicTrack
import com.example.data.music.YtmAccountLibraryState
import com.example.data.music.YtmAccountManager
import com.example.data.music.YtmAccountSession
import com.example.data.music.YtmChannelOption
import com.example.data.music.bitchord.BitChordInnertube
import com.example.data.music.bitchord.normalizeDataSyncId
import com.example.data.web.HiddenWebViewHost
import com.example.ui.components.KuroMusicAccentRed
import com.example.ui.components.KuroMusicColors
import com.example.ui.components.KuroMusicFloatingTabBar
import com.example.ui.components.KuroMusicPillSegmentedControl
import com.example.ui.components.LocalFloatingGlassDockBottomPadding
import com.example.ui.components.LocalLiquidGlassActive
import com.example.ui.components.rememberKuroMusicColors
import com.example.ui.components.rememberKuroMusicDetailPalette
import com.example.ui.modals.MusicCoverThumbnail
import com.example.ui.modals.formatMusicTime
import com.example.ui.theme.KuroMonoFont
import com.example.ui.theme.LocalKuroColors
import com.example.ui.theme.LocalKuroStrings
import com.example.ui.theme.kuroTr
import com.example.ui.theme.localizedLabel
import com.example.ui.theme.t
import java.io.File
import java.util.Locale
import kotlin.math.ceil

private enum class LibraryDrillDown {
    ROOT,
    SONGS,
    FAVORITES,
    PLAYLISTS,
    ARTISTS,
    ALBUMS
}

@Composable
fun MusicScreen(
    tracks: List<MusicTrack>,
    playlists: List<MusicPlaylist>,
    artists: List<MusicArtistSummary>,
    albums: List<MusicAlbumSummary>,
    lyricsTrackIds: Set<String>,
    playerState: MusicPlayerUiState,
    downloadQueue: List<MusicDownloadTask>,
    searchQuery: String,
    searchResults: List<MusicSearchResult>,
    isSearching: Boolean,
    searchError: String?,
    totalMusicBytes: Long,
    onSearchQueryChange: (String) -> Unit,
    onSubmitSearch: (MusicSearchResultType?) -> Unit,
    onClearSearch: () -> Unit,
    onDownloadSearchResult: (MusicSearchResult, String?) -> Unit,
    onExpandAndDownloadCollection: (MusicSearchResult, String?) -> Unit,
    onCancelDownloadTask: (String) -> Unit,
    onRetryDownloadTask: (String) -> Unit,
    onClearFinishedDownloads: () -> Unit,
    onPlayTracks: (List<MusicTrack>, Int, Boolean) -> Unit,
    onAddNextInQueue: (MusicTrack) -> Unit,
    onAddToQueueEnd: (MusicTrack) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onUpdateTrackMeta: (String, String, String, String) -> Unit,
    onDeleteTrack: (String) -> Unit,
    onCreatePlaylist: (String, List<String>) -> Unit,
    onRenamePlaylist: (String, String) -> Unit,
    onDeletePlaylist: (String) -> Unit,
    onAddTrackToPlaylist: (String, String) -> Unit,
    onRemoveTrackFromPlaylist: (String, String) -> Unit,
    onOpenLyricsForTrack: (MusicTrack) -> Unit,
    // Kuro Music online & extended parameters (with defaults for complete safety)
    activeTab: KuroMusicTab = KuroMusicTab.HOME,
    onSelectTab: (KuroMusicTab) -> Unit = {},
    homeFeed: KuroMusicHomeFeed = KuroMusicHomeFeed(),
    selectedHomeChipParams: String? = null,
    isLoadingHome: Boolean = false,
    homeError: String? = null,
    onLoadHomeIfNeeded: () -> Unit = {},
    onRefreshHome: () -> Unit = {},
    onSelectHomeChip: (KuroMusicHomeChip?) -> Unit = {},
    onLoadMoreHome: () -> Unit = {},
    exploreSections: List<KuroMusicMoodSection> = emptyList(),
    isLoadingExplore: Boolean = false,
    exploreError: String? = null,
    onLoadExploreIfNeeded: () -> Unit = {},
    onRefreshExplore: () -> Unit = {},
    selectedMood: KuroMusicMoodGenre? = null,
    moodShelves: List<KuroMusicHomeShelf> = emptyList(),
    isLoadingMoodDetail: Boolean = false,
    onOpenMoodGenre: (KuroMusicMoodGenre) -> Unit = {},
    onCloseMoodDetail: () -> Unit = {},
    searchFilter: KuroMusicSearchFilter = KuroMusicSearchFilter.ALL,
    onSelectSearchFilter: (KuroMusicSearchFilter) -> Unit = {},
    searchSuggestions: List<String> = emptyList(),
    searchHistory: List<String> = emptyList(),
    topSearchResult: KuroMusicShelfItem? = null,
    onSelectSearchHistory: (String) -> Unit = {},
    onRemoveSearchHistory: (String) -> Unit = {},
    onClearSearchHistory: () -> Unit = {},
    activeDetailPage: KuroMusicDetailPage? = null,
    isLoadingDetail: Boolean = false,
    detailError: String? = null,
    onOpenBrowseItem: (browseId: String, titleHint: String) -> Unit = { _, _ -> },
    onCloseDetailPage: () -> Unit = {},
    onPlayStreamOrLocal: (MusicTrack, List<MusicTrack>) -> Unit = { t, q ->
        val list = if (q.isEmpty()) listOf(t) else q
        val idx = list.indexOfFirst { it.id == t.id || (it.sourceVideoId.isNotBlank() && it.sourceVideoId == t.sourceVideoId) }.coerceAtLeast(0)
        onPlayTracks(list, idx, false)
    },
    onDownloadMusicTrack: (MusicTrack) -> Unit = {},
    onImportLocalAudio: (List<android.net.Uri>) -> Unit = {},
    videos: List<VideoItem> = emptyList(),
    videoFolders: List<VideoFolder> = emptyList(),
    onPlayVideo: (VideoItem) -> Unit = {},
    onImportVideos: (List<android.net.Uri>, VideoStorageMode, String?) -> Unit = { _, _, _ -> },
    onOpenUrlDownloader: (String?) -> Unit = {},
    onDeleteVideos: (Set<String>) -> Unit = {},
    onRenameVideo: (String, String) -> Unit = { _, _ -> },
    onExportVideoToDevice: (VideoItem) -> Unit = {},
    vaultConfigured: Boolean = false,
    vaultUnlocked: Boolean = false,
    vaultFolders: List<PrivateVaultFolder> = emptyList(),
    onMoveVideosToVault: (Set<String>, String?) -> Unit = { _, _ -> },
    onUnlockVault: suspend (CharArray) -> Boolean = { false },
    onGoToPrivateVault: () -> Unit = {},
    ytmSession: YtmAccountSession = YtmAccountSession(),
    ytmLibrary: YtmAccountLibraryState = YtmAccountLibraryState(),
    ytmChannels: List<YtmChannelOption> = emptyList(),
    onSelectYtmChannel: (YtmChannelOption) -> Unit = {},
    onCompleteYtmSignIn: (String) -> Unit = {},
    onSignOutYtm: () -> Unit = {},
    onRefreshYtmLibrary: () -> Unit = {},
    onLoadYtmLibraryIfNeeded: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val s = LocalKuroStrings.current
    val kuro = LocalKuroColors.current
    val bc = rememberKuroMusicColors(isDark = kuro.isDark)

    var localTab by remember { mutableStateOf(activeTab) }
    val currentTab = if (onSelectTab !== {}) activeTab else localTab
    fun switchTab(next: KuroMusicTab) {
        localTab = next
        onSelectTab(next)
    }

    var libraryDrill by remember { mutableStateOf(LibraryDrillDown.ROOT) }
    var selectedPlaylistId by remember { mutableStateOf<String?>(null) }
    var selectedArtistName by remember { mutableStateOf<String?>(null) }
    var selectedAlbumKey by remember { mutableStateOf<Pair<String, String>?>(null) }
    var showDownloadsDialog by remember { mutableStateOf(false) }

    var editingTrack by remember { mutableStateOf<MusicTrack?>(null) }
    var showCreatePlaylistDialog by remember { mutableStateOf(false) }
    var playlistRenameTarget by remember { mutableStateOf<MusicPlaylist?>(null) }
    var addToPlaylistTargetTrack by remember { mutableStateOf<MusicTrack?>(null) }
    var showYtmLoginDialog by remember { mutableStateOf(false) }
    var showYtmAccountDialog by remember { mutableStateOf(false) }

    LaunchedEffect(currentTab, ytmSession.isSignedIn) {
        when (currentTab) {
            KuroMusicTab.HOME -> onLoadHomeIfNeeded()
            KuroMusicTab.EXPLORE -> onLoadExploreIfNeeded()
            KuroMusicTab.LIBRARY -> if (ytmSession.isSignedIn) onLoadYtmLibraryIfNeeded()
            else -> Unit
        }
    }

    val activeDownloadsCount = remember(downloadQueue) {
        downloadQueue.count { it.status == MusicDownloadStatus.QUEUED || it.status == MusicDownloadStatus.DOWNLOADING }
    }

    BackHandler(
        enabled = showDownloadsDialog ||
            activeDetailPage != null ||
            isLoadingDetail ||
            selectedMood != null ||
            selectedPlaylistId != null ||
            selectedArtistName != null ||
            selectedAlbumKey != null ||
            libraryDrill != LibraryDrillDown.ROOT ||
            currentTab != KuroMusicTab.HOME
    ) {
        when {
            showDownloadsDialog -> showDownloadsDialog = false
            activeDetailPage != null || isLoadingDetail -> onCloseDetailPage()
            selectedMood != null -> onCloseMoodDetail()
            selectedPlaylistId != null -> selectedPlaylistId = null
            selectedArtistName != null -> selectedArtistName = null
            selectedAlbumKey != null -> selectedAlbumKey = null
            libraryDrill != LibraryDrillDown.ROOT -> libraryDrill = LibraryDrillDown.ROOT
            currentTab != KuroMusicTab.HOME -> switchTab(KuroMusicTab.HOME)
        }
    }

    val dockBottomPad = LocalFloatingGlassDockBottomPadding.current
    val liquidGlassActive = LocalLiquidGlassActive.current
    val bottomScrollPad = (if (playerState.currentTrack != null) 144.dp else 86.dp) + dockBottomPad

    Box(
        modifier = modifier
            .fillMaxSize()
            .then(if (liquidGlassActive) Modifier else Modifier.background(bc.background))
            .testTag("music_screen_root")
    ) {
        when {
            activeDetailPage != null || isLoadingDetail || !detailError.isNullOrBlank() -> {
                KuroMusicDetailOverlay(
                    detail = activeDetailPage,
                    isLoading = isLoadingDetail,
                    error = detailError,
                    colors = bc,
                    localTracks = tracks,
                    downloadQueue = downloadQueue,
                    bottomPad = bottomScrollPad,
                    onBack = onCloseDetailPage,
                    onPlayTrack = { track, all -> onPlayStreamOrLocal(track, all) },
                    onShuffleAll = { list ->
                        if (list.isNotEmpty()) {
                            onPlayTracks(list, 0, true)
                        }
                    },
                    onDownloadTrack = onDownloadSearchResult,
                    onDownloadAll = { results ->
                        results.forEach { onDownloadSearchResult(it, null) }
                    },
                    onAddNext = onAddNextInQueue,
                    onAddEnd = onAddToQueueEnd,
                    onOpenBrowseItem = onOpenBrowseItem
                )
            }

            selectedMood != null -> {
                KuroMusicMoodDetailOverlay(
                    mood = selectedMood,
                    shelves = moodShelves,
                    isLoading = isLoadingMoodDetail,
                    colors = bc,
                    bottomPad = bottomScrollPad,
                    onBack = onCloseMoodDetail,
                    onItemClick = { item ->
                        val track = item.toMusicTrack()
                        if (track != null) {
                            onPlayStreamOrLocal(track, listOf(track))
                        } else if (!item.browseId.isNullOrBlank()) {
                            onOpenBrowseItem(item.browseId, item.title)
                        }
                    },
                    onDownloadItem = { item ->
                        val res = item.toSearchResult()
                        if (res.type == MusicSearchResultType.TRACK) {
                            onDownloadSearchResult(res, null)
                        } else {
                            onExpandAndDownloadCollection(res, null)
                        }
                    }
                )
            }

            else -> {
                when (currentTab) {
                    KuroMusicTab.HOME -> {
                        KuroMusicHomeTab(
                            colors = bc,
                            homeFeed = homeFeed,
                            selectedChipParams = selectedHomeChipParams,
                            isLoading = isLoadingHome,
                            error = homeError,
                            localTracks = tracks,
                            activeDownloadsCount = activeDownloadsCount,
                            bottomPad = bottomScrollPad,
                            onRefresh = onRefreshHome,
                            onSelectChip = onSelectHomeChip,
                            onLoadMore = onLoadMoreHome,
                            onOpenDownloads = { showDownloadsDialog = true },
                            onItemClick = { item, shelfItems ->
                                val tr = item.toMusicTrack()
                                if (tr != null) {
                                    val siblingTracks = shelfItems.mapNotNull { it.toMusicTrack() }
                                    onPlayStreamOrLocal(tr, siblingTracks.ifEmpty { listOf(tr) })
                                } else if (!item.browseId.isNullOrBlank()) {
                                    onOpenBrowseItem(item.browseId, item.title)
                                }
                            },
                            onDownloadItem = { item ->
                                val res = item.toSearchResult()
                                if (res.type == MusicSearchResultType.TRACK) {
                                    onDownloadSearchResult(res, null)
                                } else {
                                    onExpandAndDownloadCollection(res, null)
                                }
                            },
                            onAddNext = { item -> item.toMusicTrack()?.let(onAddNextInQueue) },
                            onAddEnd = { item -> item.toMusicTrack()?.let(onAddToQueueEnd) },
                            onPlayLocalTracks = onPlayTracks,
                            ytmSession = ytmSession,
                            onAccountClick = {
                                if (ytmSession.isSignedIn) showYtmAccountDialog = true else showYtmLoginDialog = true
                            },
                            onOpenUrlDownloader = { onOpenUrlDownloader(null) }
                        )
                    }

                    KuroMusicTab.EXPLORE -> {
                        KuroMusicExploreTab(
                            colors = bc,
                            sections = exploreSections,
                            isLoading = isLoadingExplore,
                            error = exploreError,
                            activeDownloadsCount = activeDownloadsCount,
                            bottomPad = bottomScrollPad,
                            onRefresh = onRefreshExplore,
                            onOpenDownloads = { showDownloadsDialog = true },
                            onSelectMood = onOpenMoodGenre
                        )
                    }

                    KuroMusicTab.SEARCH -> {
                        KuroMusicSearchTab(
                            colors = bc,
                            query = searchQuery,
                            selectedFilter = searchFilter,
                            suggestions = searchSuggestions,
                            searchHistory = searchHistory,
                            topResult = topSearchResult,
                            results = searchResults,
                            isSearching = isSearching,
                            error = searchError,
                            localTracks = tracks,
                            downloadQueue = downloadQueue,
                            activeDownloadsCount = activeDownloadsCount,
                            bottomPad = bottomScrollPad,
                            onQueryChange = onSearchQueryChange,
                            onSelectFilter = { filter ->
                                onSelectSearchFilter(filter)
                                val mapped = when (filter) {
                                    KuroMusicSearchFilter.SONGS, KuroMusicSearchFilter.VIDEOS -> MusicSearchResultType.TRACK
                                    KuroMusicSearchFilter.ALBUMS -> MusicSearchResultType.ALBUM
                                    KuroMusicSearchFilter.PLAYLISTS -> MusicSearchResultType.PLAYLIST
                                    KuroMusicSearchFilter.ARTISTS -> MusicSearchResultType.ARTIST
                                    KuroMusicSearchFilter.ALL -> null
                                }
                                if (searchQuery.isNotBlank()) onSubmitSearch(mapped)
                            },
                            onSubmit = {
                                val mapped = when (searchFilter) {
                                    KuroMusicSearchFilter.SONGS, KuroMusicSearchFilter.VIDEOS -> MusicSearchResultType.TRACK
                                    KuroMusicSearchFilter.ALBUMS -> MusicSearchResultType.ALBUM
                                    KuroMusicSearchFilter.PLAYLISTS -> MusicSearchResultType.PLAYLIST
                                    KuroMusicSearchFilter.ARTISTS -> MusicSearchResultType.ARTIST
                                    KuroMusicSearchFilter.ALL -> null
                                }
                                onSubmitSearch(mapped)
                            },
                            onClear = onClearSearch,
                            onUseSuggestionOrHistory = onSelectSearchHistory,
                            onRemoveHistory = onRemoveSearchHistory,
                            onClearHistory = onClearSearchHistory,
                            onOpenDownloads = { showDownloadsDialog = true },
                            onPlayResult = { res, allRes ->
                                if (res.type == MusicSearchResultType.TRACK) {
                                    val localMatch = tracks.firstOrNull {
                                        it.sourceVideoId == res.id && it.filePath.isNotBlank()
                                    }
                                    val trackObj = localMatch ?: MusicTrack(
                                        id = "stream_${res.id}",
                                        title = res.title,
                                        artist = res.artist.ifBlank { "YouTube Music" },
                                        album = res.album.ifBlank { s.t("Sencillos", "Singles") },
                                        durationMs = res.durationSec * 1000L,
                                        thumbnailUrl = res.thumbnailUrl,
                                        sourceUrl = res.sourceUrl,
                                        sourceVideoId = res.id,
                                        isExplicit = res.isExplicit,
                                        isStreamOnly = localMatch == null
                                    )
                                    val trackQueue = allRes.filter { it.type == MusicSearchResultType.TRACK }.map { r ->
                                        tracks.firstOrNull { it.sourceVideoId == r.id && it.filePath.isNotBlank() }
                                            ?: MusicTrack(
                                                id = "stream_${r.id}",
                                                title = r.title,
                                                artist = r.artist.ifBlank { "YouTube Music" },
                                                album = r.album.ifBlank { s.t("Sencillos", "Singles") },
                                                durationMs = r.durationSec * 1000L,
                                                thumbnailUrl = r.thumbnailUrl,
                                                sourceUrl = r.sourceUrl,
                                                sourceVideoId = r.id,
                                                isExplicit = r.isExplicit,
                                                isStreamOnly = true
                                            )
                                    }
                                    onPlayStreamOrLocal(trackObj, trackQueue)
                                } else {
                                    onOpenBrowseItem(res.browseId.ifBlank { res.id }, res.title)
                                }
                            },
                            onTopResultAction = { top ->
                                val tr = top.toMusicTrack()
                                if (tr != null) {
                                    onPlayStreamOrLocal(tr, listOf(tr))
                                } else if (!top.browseId.isNullOrBlank()) {
                                    onOpenBrowseItem(top.browseId, top.title)
                                }
                            },
                            onDownloadResult = { res ->
                                if (res.type == MusicSearchResultType.TRACK) {
                                    onDownloadSearchResult(res, null)
                                } else {
                                    onExpandAndDownloadCollection(res, null)
                                }
                            },
                            onAddNext = { res ->
                                if (res.type == MusicSearchResultType.TRACK) {
                                    onAddNextInQueue(
                                        MusicTrack(
                                            id = "stream_${res.id}",
                                            title = res.title,
                                            artist = res.artist,
                                            album = res.album,
                                            durationMs = res.durationSec * 1000L,
                                            thumbnailUrl = res.thumbnailUrl,
                                            sourceUrl = res.sourceUrl,
                                            sourceVideoId = res.id,
                                            isExplicit = res.isExplicit,
                                            isStreamOnly = true
                                        )
                                    )
                                }
                            },
                            onAddEnd = { res ->
                                if (res.type == MusicSearchResultType.TRACK) {
                                    onAddToQueueEnd(
                                        MusicTrack(
                                            id = "stream_${res.id}",
                                            title = res.title,
                                            artist = res.artist,
                                            album = res.album,
                                            durationMs = res.durationSec * 1000L,
                                            thumbnailUrl = res.thumbnailUrl,
                                            sourceUrl = res.sourceUrl,
                                            sourceVideoId = res.id,
                                            isExplicit = res.isExplicit,
                                            isStreamOnly = true
                                        )
                                    )
                                }
                            }
                        )
                    }

                    KuroMusicTab.LIBRARY -> {
                        KuroMusicLibraryTab(
                            colors = bc,
                            tracks = tracks,
                            playlists = playlists,
                            artists = artists,
                            albums = albums,
                            lyricsTrackIds = lyricsTrackIds,
                            totalMusicBytes = totalMusicBytes,
                            activeDownloadsCount = activeDownloadsCount,
                            drillDown = libraryDrill,
                            selectedPlaylistId = selectedPlaylistId,
                            selectedArtistName = selectedArtistName,
                            selectedAlbumKey = selectedAlbumKey,
                            bottomPad = bottomScrollPad,
                            onChangeDrillDown = { libraryDrill = it },
                            onSelectPlaylistId = { selectedPlaylistId = it },
                            onSelectArtistName = { selectedArtistName = it },
                            onSelectAlbumKey = { selectedAlbumKey = it },
                            onOpenDownloads = { showDownloadsDialog = true },
                            onGoSearch = { switchTab(KuroMusicTab.SEARCH) },
                            onPlayTracks = onPlayTracks,
                            onAddNextInQueue = onAddNextInQueue,
                            onAddToQueueEnd = onAddToQueueEnd,
                            onToggleFavorite = onToggleFavorite,
                            onEditTrack = { editingTrack = it },
                            onDeleteTrack = onDeleteTrack,
                            onAddToPlaylistRequest = { addToPlaylistTargetTrack = it },
                            onOpenLyrics = onOpenLyricsForTrack,
                            onCreatePlaylistRequest = { showCreatePlaylistDialog = true },
                            onRenamePlaylistRequest = { playlistRenameTarget = it },
                            onDeletePlaylist = onDeletePlaylist,
                            onRemoveTrackFromPlaylist = onRemoveTrackFromPlaylist,
                            onImportLocalAudio = onImportLocalAudio,
                            ytmSession = ytmSession,
                            ytmLibrary = ytmLibrary,
                            onOpenYtmSignIn = { showYtmLoginDialog = true },
                            onOpenYtmAccountDialog = { showYtmAccountDialog = true },
                            onRefreshYtmLibrary = onRefreshYtmLibrary,
                            onOpenBrowseItem = onOpenBrowseItem
                        )
                    }

                    KuroMusicTab.VIDEOS -> {
                        KuroMusicVideosTab(
                            colors = bc,
                            videos = videos,
                            videoFolders = videoFolders,
                            activeDownloadsCount = activeDownloadsCount,
                            bottomPad = bottomScrollPad,
                            onOpenDownloads = { showDownloadsDialog = true },
                            onPlayVideo = onPlayVideo,
                            onImportVideos = onImportVideos,
                            onOpenUrlDownloader = onOpenUrlDownloader,
                            onDeleteVideos = onDeleteVideos,
                            onRenameVideo = onRenameVideo,
                            onExportVideoToDevice = onExportVideoToDevice,
                            vaultConfigured = vaultConfigured,
                            vaultUnlocked = vaultUnlocked,
                            vaultFolders = vaultFolders,
                            onMoveVideosToVault = onMoveVideosToVault,
                            onUnlockVault = onUnlockVault,
                            onGoToPrivateVault = onGoToPrivateVault
                        )
                    }
                }
            }
        }

        // Kuro Music Floating Pill Tab Bar anchored cleanly at the bottom
        KuroMusicFloatingTabBar(
            selectedTab = currentTab,
            onSelectTab = { next ->
                onCloseDetailPage()
                onCloseMoodDetail()
                libraryDrill = LibraryDrillDown.ROOT
                selectedPlaylistId = null
                selectedArtistName = null
                selectedAlbumKey = null
                switchTab(next)
            },
            colors = bc,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = dockBottomPad + 8.dp)
        )
    }

    // Download Queue Manager Modal Sheet / Dialog
    if (showDownloadsDialog) {
        DownloadQueueDialog(
            downloadQueue = downloadQueue,
            colors = bc,
            onCancel = onCancelDownloadTask,
            onRetry = onRetryDownloadTask,
            onClearFinished = onClearFinishedDownloads,
            onDismiss = { showDownloadsDialog = false }
        )
    }

    // Metadata Editor
    editingTrack?.let { tr ->
        EditTrackDialog(
            track = tr,
            onSave = { t, a, alb ->
                onUpdateTrackMeta(tr.id, t, a, alb)
                editingTrack = null
            },
            onDismiss = { editingTrack = null }
        )
    }

    // New Playlist Dialog
    if (showCreatePlaylistDialog) {
        CreateOrRenamePlaylistDialog(
            title = s.t("Nueva playlist", "New playlist"),
            initialName = "",
            confirmLabel = s.createWord,
            onConfirm = { name ->
                onCreatePlaylist(name, emptyList())
                showCreatePlaylistDialog = false
            },
            onDismiss = { showCreatePlaylistDialog = false }
        )
    }

    // Rename Playlist Dialog
    playlistRenameTarget?.let { pl ->
        CreateOrRenamePlaylistDialog(
            title = s.t("Renombrar playlist", "Rename playlist"),
            initialName = pl.name,
            confirmLabel = s.saveWord,
            onConfirm = { name ->
                onRenamePlaylist(pl.id, name)
                playlistRenameTarget = null
            },
            onDismiss = { playlistRenameTarget = null }
        )
    }

    // Add Track to Playlist Dialog
    addToPlaylistTargetTrack?.let { tr ->
        LibraryAddToPlaylistDialog(
            track = tr,
            playlists = playlists,
            onAddToExisting = { plId ->
                onAddTrackToPlaylist(plId, tr.id)
                addToPlaylistTargetTrack = null
            },
            onCreateAndAdd = { name ->
                onCreatePlaylist(name, listOf(tr.id))
                addToPlaylistTargetTrack = null
            },
            onDismiss = { addToPlaylistTargetTrack = null }
        )
    }

    if (showYtmAccountDialog && ytmSession.isSignedIn) {
        YtmAccountOverviewDialog(
            session = ytmSession,
            channels = ytmChannels,
            colors = bc,
            isSyncing = ytmLibrary.isLoading,
            onSelectChannel = { ch ->
                onSelectYtmChannel(ch)
                showYtmAccountDialog = false
            },
            onSyncNow = {
                onRefreshYtmLibrary()
                onRefreshHome()
                showYtmAccountDialog = false
            },
            onSwitchAccount = {
                showYtmAccountDialog = false
                showYtmLoginDialog = true
            },
            onSignOut = {
                showYtmAccountDialog = false
                onSignOutYtm()
            },
            onDismiss = { showYtmAccountDialog = false }
        )
    }

    if (showYtmLoginDialog) {
        YtmSignInWebViewDialog(
            colors = bc,
            onSessionCaptured = { mergedCookies ->
                showYtmLoginDialog = false
                onCompleteYtmSignIn(mergedCookies)
            },
            onDismiss = { showYtmLoginDialog = false }
        )
    }
}

// =============================================================================
// TOP BAR HELPER (Kuro Music Large Title + Download Queue Pill)
// =============================================================================

@Composable
private fun KuroMusicPageHeader(
    title: String,
    colors: KuroMusicColors,
    activeDownloadsCount: Int,
    onOpenDownloads: () -> Unit,
    extraAction: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .height(28.dp)
                    .clip(CircleShape)
                    .background(Brush.verticalGradient(listOf(colors.accent, KuroMusicAccentRed)))
            )
            Text(
                text = title,
                fontSize = 30.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = (-0.6).sp,
                color = colors.onBackground
            )
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            extraAction?.invoke()
            Box(
                modifier = Modifier
                    .heightIn(min = 40.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .background(if (activeDownloadsCount > 0) KuroMusicAccentRed.copy(alpha = 0.14f) else colors.surfaceVariant)
                    .border(
                        0.8.dp,
                        if (activeDownloadsCount > 0) KuroMusicAccentRed.copy(alpha = 0.65f) else colors.outline.copy(alpha = 0.72f),
                        RoundedCornerShape(13.dp)
                    )
                    .clickable { onOpenDownloads() }
                    .padding(horizontal = 12.dp, vertical = 7.dp),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CloudDownload,
                        contentDescription = kuroTr("Cola de descargas", "Download queue"),
                        tint = if (activeDownloadsCount > 0) KuroMusicAccentRed else colors.onBackground,
                        modifier = Modifier.size(18.dp)
                    )
                    if (activeDownloadsCount > 0) {
                        Text(
                            text = "$activeDownloadsCount",
                            fontFamily = KuroMonoFont,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = KuroMusicAccentRed,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }
    }
}

// =============================================================================
// TAB 1: HOME (Chips + Marcación rápida 3-row Grid + Quick Picks + Carousels)
// =============================================================================

@Composable
private fun KuroMusicHomeTab(
    colors: KuroMusicColors,
    homeFeed: KuroMusicHomeFeed,
    selectedChipParams: String?,
    isLoading: Boolean,
    error: String?,
    localTracks: List<MusicTrack>,
    activeDownloadsCount: Int,
    bottomPad: androidx.compose.ui.unit.Dp,
    onRefresh: () -> Unit,
    onSelectChip: (KuroMusicHomeChip?) -> Unit,
    onLoadMore: () -> Unit,
    onOpenDownloads: () -> Unit,
    onItemClick: (KuroMusicShelfItem, List<KuroMusicShelfItem>) -> Unit,
    onDownloadItem: (KuroMusicShelfItem) -> Unit,
    onAddNext: (KuroMusicShelfItem) -> Unit,
    onAddEnd: (KuroMusicShelfItem) -> Unit,
    onPlayLocalTracks: (List<MusicTrack>, Int, Boolean) -> Unit,
    ytmSession: YtmAccountSession = YtmAccountSession(),
    onAccountClick: () -> Unit = {},
    onOpenUrlDownloader: () -> Unit = {}
) {
    val s = LocalKuroStrings.current
    val offlineShowcase = remember(localTracks) {
        localTracks.sortedByDescending { maxOf(it.lastPlayedAt, it.addedAt) }.take(9)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = bottomPad)
    ) {
        item {
            KuroMusicPageHeader(
                title = s.t("Escuchar", "Listen Now"),
                colors = colors,
                activeDownloadsCount = activeDownloadsCount,
                onOpenDownloads = onOpenDownloads,
                extraAction = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        IconButton(
                            onClick = onOpenUrlDownloader,
                            modifier = Modifier.size(34.dp).testTag("music_home_download_btn")
                        ) {
                            Icon(Icons.Rounded.Download, s.t("Descargar multimedia", "Download media"), tint = colors.accent, modifier = Modifier.size(20.dp))
                        }
                        IconButton(
                            onClick = onAccountClick,
                            modifier = Modifier.size(34.dp).testTag("ytm_account_btn")
                        ) {
                            if (ytmSession.isSignedIn && ytmSession.avatarUrl.isNotBlank()) {
                                AsyncImage(
                                    model = ytmSession.avatarUrl,
                                    contentDescription = ytmSession.accountName.ifBlank { s.t("Cuenta YT Music", "YT Music account") },
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(26.dp)
                                        .clip(CircleShape)
                                        .border(1.5.dp, KuroMusicAccentRed, CircleShape)
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.AccountCircle,
                                    contentDescription = if (ytmSession.isSignedIn) s.t("Cuenta YT Music", "YT Music account") else s.t("Iniciar sesión YT Music", "Sign in to YT Music"),
                                    tint = if (ytmSession.isSignedIn) KuroMusicAccentRed else colors.onSurfaceVariant,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                        }
                        IconButton(onClick = onRefresh, modifier = Modifier.size(34.dp)) {
                            Icon(Icons.Rounded.Refresh, s.t("Actualizar", "Refresh"), tint = colors.onSurfaceVariant, modifier = Modifier.size(20.dp))
                        }
                    }
                }
            )
        }

        // Mood / Activity Chips Strip (Kuro Music top chips)
        if (homeFeed.chips.isNotEmpty()) {
            item {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(homeFeed.chips) { chip ->
                        val selected = selectedChipParams == chip.params
                        Box(
                            modifier = Modifier
                                .heightIn(min = 40.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (selected) KuroMusicAccentRed.copy(alpha = 0.16f) else colors.surfaceVariant)
                                .border(
                                    width = if (selected) 1.dp else 0.75.dp,
                                    color = if (selected) KuroMusicAccentRed else colors.outline.copy(alpha = 0.72f),
                                    shape = RoundedCornerShape(12.dp)
                                )
                                .clickable {
                                    onSelectChip(if (selected) null else chip)
                                }
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = chip.title,
                                fontSize = 13.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                                color = if (selected) KuroMusicAccentRed else colors.onBackground,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
            }
        }

        if (isLoading && homeFeed.shelves.isEmpty()) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 56.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    CircularProgressIndicator(color = KuroMusicAccentRed, modifier = Modifier.size(32.dp))
                    Spacer(Modifier.height(10.dp))
                    Text(s.t("Cargando inicio Kuro Music…", "Loading Kuro Music home…"), fontSize = 13.sp, color = colors.onSurfaceVariant)
                }
            }
        } else if (!error.isNullOrBlank() && homeFeed.shelves.isEmpty()) {
            item {
                Surface(
                    color = colors.surfaceVariant,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 10.dp)
                        .border(0.75.dp, colors.outline, RoundedCornerShape(14.dp))
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(error, color = colors.onBackground, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        Spacer(Modifier.height(10.dp))
                        Button(
                            onClick = onRefresh,
                            colors = ButtonDefaults.buttonColors(containerColor = KuroMusicAccentRed)
                        ) { Text(s.retryWord, maxLines = 1, softWrap = false) }
                    }
                }
            }
        }

        // Quick Access Banner for Link Downloading (Music, Playlists & Video URLs)
        item {
            Surface(
                color = colors.surfaceVariant,
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 6.dp)
                    .border(0.85.dp, colors.accent.copy(alpha = 0.42f), RoundedCornerShape(20.dp))
                    .clip(RoundedCornerShape(20.dp))
                    .clickable(onClick = onOpenUrlDownloader)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .background(
                            Brush.horizontalGradient(
                                colors = listOf(colors.accent.copy(alpha = 0.14f), Color.Transparent)
                            )
                        )
                        .padding(14.dp)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(colors.accent.copy(alpha = 0.18f))
                            .border(0.75.dp, colors.accent.copy(alpha = 0.42f), RoundedCornerShape(14.dp))
                    ) {
                        Icon(Icons.Rounded.CloudDownload, null, tint = colors.accent, modifier = Modifier.size(22.dp))
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = s.t("Descargar por enlace", "Download from link"),
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = colors.onBackground
                        )
                        Text(
                            text = s.t("Pega enlaces de música, playlists o vídeos (YouTube, Spotify, TikTok…)", "Paste links for music, playlists, or videos (YouTube, Spotify, TikTok…)"),
                            fontSize = 12.sp,
                            color = colors.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(colors.accent)
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = s.t("Pegar URL", "Paste URL"),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimary,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
        }

        if (offlineShowcase.isNotEmpty()) {
            item {
                Text(
                    text = s.t("Tu música offline", "Your offline music"),
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = colors.onBackground,
                    modifier = Modifier.padding(start = 18.dp, end = 18.dp, top = 4.dp, bottom = 8.dp)
                )
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 18.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    itemsIndexed(offlineShowcase) { idx, tr ->
                        Column(
                            modifier = Modifier
                                .width(126.dp)
                                .clickable { onPlayLocalTracks(offlineShowcase, idx, false) }
                        ) {
                            MusicCoverThumbnail(
                                coverPath = tr.coverPath,
                                thumbnailUrl = tr.thumbnailUrl,
                                cornerRadius = 14.dp,
                                modifier = Modifier
                                    .size(126.dp)
                                    .shadow(8.dp, RoundedCornerShape(14.dp))
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = tr.title,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.onBackground,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = tr.artist,
                                fontSize = 12.sp,
                                color = colors.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                Spacer(Modifier.height(18.dp))
            }
        }

        // Online Kuro Music Shelves
        homeFeed.shelves.forEachIndexed { shelfIdx, shelf ->
            item(key = "shelf_${shelfIdx}_${shelf.title}") {
                if (shelf.isQuickPicks) {
                    KuroMusicQuickPicksShelf(
                        shelf = shelf,
                        colors = colors,
                        onItemClick = { item -> onItemClick(item, shelf.items) },
                        onDownloadItem = onDownloadItem,
                        onAddNext = onAddNext,
                        onAddEnd = onAddEnd
                    )
                } else {
                    KuroMusicCarouselShelf(
                        shelf = shelf,
                        colors = colors,
                        onItemClick = { item -> onItemClick(item, shelf.items) }
                    )
                }
                Spacer(Modifier.height(18.dp))
            }
        }

        if (!homeFeed.continuationToken.isNullOrBlank()) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    OutlinedButton(onClick = onLoadMore) {
                        if (isLoading) {
                            CircularProgressIndicator(color = KuroMusicAccentRed, modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                        }
                        Text(s.t("Cargar más mezclas", "Load more mixes"), color = colors.onBackground)
                    }
                }
            }
        }
    }
}

@Composable
private fun KuroMusicQuickPicksShelf(
    shelf: KuroMusicHomeShelf,
    colors: KuroMusicColors,
    onItemClick: (KuroMusicShelfItem) -> Unit,
    onDownloadItem: (KuroMusicShelfItem) -> Unit,
    onAddNext: (KuroMusicShelfItem) -> Unit,
    onAddEnd: (KuroMusicShelfItem) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        if (shelf.subtitle.isNotBlank()) {
            Text(
                text = shelf.subtitle.uppercase(Locale.ROOT),
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = colors.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 18.dp)
            )
        }
        Text(
            text = shelf.title,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            color = colors.onBackground,
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 4.dp)
        )
        Spacer(Modifier.height(4.dp))
        val columns = remember(shelf.items) { shelf.items.chunked(4) }
        LazyRow(
            contentPadding = PaddingValues(horizontal = 18.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(columns) { col ->
                Column(
                    modifier = Modifier.width(305.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    col.forEach { item ->
                        var menuOpen by remember(item.title, item.videoId) { mutableStateOf(false) }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onItemClick(item) }
                                .padding(horizontal = 4.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            MusicCoverThumbnail(
                                coverPath = null,
                                thumbnailUrl = item.thumbnailUrl,
                                cornerRadius = 8.dp,
                                modifier = Modifier.size(48.dp)
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.title,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.onBackground,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = item.subtitle,
                                    fontSize = 12.sp,
                                    color = colors.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Box {
                                IconButton(
                                    onClick = { menuOpen = true },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(Icons.Rounded.MoreHoriz, null, tint = colors.onSurfaceVariant, modifier = Modifier.size(18.dp))
                                }
                                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                                    if (item.isSong) {
                                        DropdownMenuItem(
                                            text = { Text(kuroTr("Reproducir siguiente", "Play next")) },
                                            onClick = { menuOpen = false; onAddNext(item) }
                                        )
                                        DropdownMenuItem(
                                            text = { Text(kuroTr("Añadir a la cola", "Add to queue")) },
                                            onClick = { menuOpen = false; onAddEnd(item) }
                                        )
                                    }
                                    DropdownMenuItem(
                                        text = { Text(kuroTr("Descargar offline", "Download offline")) },
                                        leadingIcon = { Icon(Icons.Rounded.Download, null) },
                                        onClick = { menuOpen = false; onDownloadItem(item) }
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

@Composable
private fun KuroMusicCarouselShelf(
    shelf: KuroMusicHomeShelf,
    colors: KuroMusicColors,
    onItemClick: (KuroMusicShelfItem) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        if (shelf.subtitle.isNotBlank()) {
            Text(
                text = shelf.subtitle.uppercase(Locale.ROOT),
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = colors.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 18.dp)
            )
        }
        Text(
            text = shelf.title,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            color = colors.onBackground,
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 4.dp)
        )
        Spacer(Modifier.height(4.dp))
        LazyRow(
            contentPadding = PaddingValues(horizontal = 18.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(shelf.items) { item ->
                Column(
                    modifier = Modifier
                        .width(152.dp)
                        .clickable { onItemClick(item) }
                ) {
                    MusicCoverThumbnail(
                        coverPath = null,
                        thumbnailUrl = item.thumbnailUrl,
                        cornerRadius = if (item.isArtist) 76.dp else 10.dp,
                        modifier = Modifier.size(152.dp)
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = item.title,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (item.subtitle.isNotBlank()) {
                        Text(
                            text = item.subtitle,
                            fontSize = 12.sp,
                            color = colors.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

// =============================================================================
// TAB 2: EXPLORE (Kuro Music Colorful MoodGenreSleeve Cards)
// =============================================================================

@Composable
private fun KuroMusicExploreTab(
    colors: KuroMusicColors,
    sections: List<KuroMusicMoodSection>,
    isLoading: Boolean,
    error: String?,
    activeDownloadsCount: Int,
    bottomPad: androidx.compose.ui.unit.Dp,
    onRefresh: () -> Unit,
    onOpenDownloads: () -> Unit,
    onSelectMood: (KuroMusicMoodGenre) -> Unit
) {
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val s = LocalKuroStrings.current
        val columns = if (maxWidth >= 600.dp) 3 else 2
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = bottomPad)
        ) {
            item {
                KuroMusicPageHeader(
                    title = s.t("Explorar", "Explore"),
                    colors = colors,
                    activeDownloadsCount = activeDownloadsCount,
                    onOpenDownloads = onOpenDownloads,
                    extraAction = {
                        IconButton(onClick = onRefresh, modifier = Modifier.size(34.dp)) {
                            Icon(Icons.Rounded.Refresh, s.t("Actualizar", "Refresh"), tint = colors.onSurfaceVariant, modifier = Modifier.size(20.dp))
                        }
                    }
                )
            }

            if (isLoading && sections.isEmpty()) {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 56.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        CircularProgressIndicator(color = KuroMusicAccentRed, modifier = Modifier.size(32.dp))
                        Spacer(Modifier.height(10.dp))
                        Text(s.t("Cargando géneros y ambientes…", "Loading genres & moods…"), fontSize = 13.sp, color = colors.onSurfaceVariant)
                    }
                }
            } else if (!error.isNullOrBlank() && sections.isEmpty()) {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(error, color = colors.onBackground)
                        Spacer(Modifier.height(8.dp))
                        Button(
                            onClick = onRefresh,
                            colors = ButtonDefaults.buttonColors(containerColor = KuroMusicAccentRed)
                        ) { Text(s.retryWord) }
                    }
                }
            }

            sections.forEach { sec ->
                item {
                    Text(
                        text = sec.title,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.onBackground,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp)
                    )
                }
                val rows = sec.items.chunked(columns)
                items(rows) { rowItems ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 5.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        rowItems.forEach { genre ->
                            KuroMusicMoodSleeveCard(
                                item = genre,
                                onClick = { onSelectMood(genre) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        repeat(columns - rowItems.size) {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
                item { Spacer(Modifier.height(12.dp)) }
            }
        }
    }
}

@Composable
private fun KuroMusicMoodSleeveCard(
    item: KuroMusicMoodGenre,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val base = remember(item.title, item.stripeColorLong) {
        item.stripeColorLong?.let { Color(it.toInt()) } ?: fallbackMoodColor(item.title)
    }
    val stripe = lerp(base, Color.Black, 0.08f)
    val shadowTone = lerp(base, Color.Black, 0.65f)
    val highlightTone = lerp(base, Color.White, 0.30f)

    Box(
        modifier = modifier
            .aspectRatio(1.72f)
            .clip(RoundedCornerShape(14.dp))
            .background(
                Brush.linearGradient(
                    listOf(lerp(shadowTone, highlightTone, 0.35f), shadowTone)
                )
            )
            .border(0.75.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(14.dp))
            .clickable { onClick() }
    ) {
        // Left solid mood stripe matching Kuro Music MoodGenreSleeve
        Box(
            modifier = Modifier
                .width(6.dp)
                .fillMaxHeight()
                .background(stripe)
                .align(Alignment.CenterStart)
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f to Color.Black.copy(alpha = 0.22f),
                        0.65f to Color.Transparent
                    )
                )
        )
        Text(
            text = item.title,
            style = TextStyle(
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                shadow = Shadow(Color.Black.copy(alpha = 0.38f), offset = Offset(0f, 1f), blurRadius = 6f)
            ),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(start = 16.dp, end = 12.dp, top = 12.dp)
        )
    }
}

private fun fallbackMoodColor(title: String): Color = when ((title.hashCode() and Int.MAX_VALUE) % 8) {
    0 -> Color(0xFFCC6A55)
    1 -> Color(0xFFC07A92)
    2 -> Color(0xFF9C8AC0)
    3 -> Color(0xFF8090C8)
    4 -> Color(0xFFD0A060)
    5 -> Color(0xFF6A88B0)
    6 -> Color(0xFF6CA58B)
    else -> Color(0xFFBA6875)
}

@Composable
private fun KuroMusicMoodDetailOverlay(
    mood: KuroMusicMoodGenre,
    shelves: List<KuroMusicHomeShelf>,
    isLoading: Boolean,
    colors: KuroMusicColors,
    bottomPad: androidx.compose.ui.unit.Dp,
    onBack: () -> Unit,
    onItemClick: (KuroMusicShelfItem) -> Unit,
    onDownloadItem: (KuroMusicShelfItem) -> Unit
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background),
        contentPadding = PaddingValues(bottom = bottomPad)
    ) {
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, kuroTr("Atrás", "Back"), tint = KuroMusicAccentRed)
                }
                Text(
                    text = mood.title,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                    color = colors.onBackground
                )
            }
        }
        if (isLoading && shelves.isEmpty()) {
            item {
                Box(modifier = Modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = KuroMusicAccentRed)
                }
            }
        }
        shelves.forEach { shelf ->
            item {
                KuroMusicCarouselShelf(
                    shelf = shelf,
                    colors = colors,
                    onItemClick = onItemClick
                )
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

// =============================================================================
// TAB 3: SEARCH (Segmented Filters + History + Suggestions + Top Result)
// =============================================================================

@Composable
private fun KuroMusicSearchTab(
    colors: KuroMusicColors,
    query: String,
    selectedFilter: KuroMusicSearchFilter,
    suggestions: List<String>,
    searchHistory: List<String>,
    topResult: KuroMusicShelfItem?,
    results: List<MusicSearchResult>,
    isSearching: Boolean,
    error: String?,
    localTracks: List<MusicTrack>,
    downloadQueue: List<MusicDownloadTask>,
    activeDownloadsCount: Int,
    bottomPad: androidx.compose.ui.unit.Dp,
    onQueryChange: (String) -> Unit,
    onSelectFilter: (KuroMusicSearchFilter) -> Unit,
    onSubmit: () -> Unit,
    onClear: () -> Unit,
    onUseSuggestionOrHistory: (String) -> Unit,
    onRemoveHistory: (String) -> Unit,
    onClearHistory: () -> Unit,
    onOpenDownloads: () -> Unit,
    onPlayResult: (MusicSearchResult, List<MusicSearchResult>) -> Unit,
    onTopResultAction: (KuroMusicShelfItem) -> Unit,
    onDownloadResult: (MusicSearchResult) -> Unit,
    onAddNext: (MusicSearchResult) -> Unit,
    onAddEnd: (MusicSearchResult) -> Unit
) {
    val s = LocalKuroStrings.current
    val filters = KuroMusicSearchFilter.entries
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(bottom = 0.dp)
    ) {
        KuroMusicPageHeader(
            title = s.t("Buscar", "Search"),
            colors = colors,
            activeDownloadsCount = activeDownloadsCount,
            onOpenDownloads = onOpenDownloads
        )

        // Rounded Squircle Search Box
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .heightIn(min = 46.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(colors.surfaceVariant)
                .border(0.75.dp, colors.outline.copy(alpha = 0.75f), RoundedCornerShape(12.dp))
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Rounded.Search, null, tint = colors.onSurfaceVariant, modifier = Modifier.size(19.dp))
            Spacer(Modifier.width(8.dp))
            Box(modifier = Modifier.weight(1f)) {
                if (query.isEmpty()) {
                    Text(
                        text = s.t("Artistas, canciones, letras o enlace YouTube…", "Artists, songs, lyrics, or YouTube link…"),
                        color = colors.onSurfaceVariant,
                        fontSize = 14.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    singleLine = true,
                    textStyle = TextStyle(color = colors.onBackground, fontSize = 15.sp),
                    cursorBrush = SolidColor(KuroMusicAccentRed),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { onSubmit() }),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (query.isNotEmpty()) {
                IconButton(onClick = onClear, modifier = Modifier.size(24.dp)) {
                    Icon(Icons.Rounded.Close, s.clearLabel, tint = colors.onSurfaceVariant, modifier = Modifier.size(18.dp))
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        // Kuro Music PillSegmentedControl for Search Filters
        KuroMusicPillSegmentedControl(
            options = filters.map { it.localizedLabel(s) },
            selectedIndex = filters.indexOf(selectedFilter).coerceAtLeast(0),
            onSelect = { idx -> onSelectFilter(filters[idx]) },
            colors = colors,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
        )

        Spacer(Modifier.height(8.dp))

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 6.dp, bottom = bottomPad),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (isSearching) {
                item {
                    Box(modifier = Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = KuroMusicAccentRed, modifier = Modifier.size(30.dp))
                    }
                }
            } else if (!error.isNullOrBlank()) {
                item {
                    Surface(
                        color = KuroMusicAccentRed.copy(alpha = 0.12f),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(0.75.dp, KuroMusicAccentRed.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                        ) {
                            Text(
                                text = error,
                                color = KuroMusicAccentRed,
                                fontSize = 13.sp,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = onSubmit) {
                                Text(
                                    text = s.t("Reintentar", "Retry"),
                                    color = KuroMusicAccentRed,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp
                                )
                            }
                        }
                    }
                }
            } else if (results.isEmpty() && query.isBlank()) {
                if (searchHistory.isNotEmpty()) {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(s.t("Búsquedas recientes", "Recent searches"), fontWeight = FontWeight.Bold, fontSize = 16.sp, color = colors.onBackground)
                            TextButton(onClick = onClearHistory) {
                                Text(s.clearLabel, color = KuroMusicAccentRed, fontSize = 13.sp)
                            }
                        }
                    }
                    items(searchHistory) { hist ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onUseSuggestionOrHistory(hist) }
                                .padding(vertical = 8.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.History, null, tint = colors.onSurfaceVariant, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(10.dp))
                            Text(hist, color = colors.onBackground, fontSize = 15.sp, modifier = Modifier.weight(1f))
                            IconButton(onClick = { onRemoveHistory(hist) }, modifier = Modifier.size(28.dp)) {
                                Icon(Icons.Rounded.Close, null, tint = colors.onSurfaceVariant, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                } else {
                    item {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(Icons.Rounded.Search, null, tint = colors.onSurfaceVariant.copy(alpha = 0.45f), modifier = Modifier.size(46.dp))
                            Spacer(Modifier.height(8.dp))
                            Text(s.t("Busca música para reproducir o descargar", "Search music to stream or download"), color = colors.onSurfaceVariant, fontSize = 14.sp)
                        }
                    }
                }
            } else {
                // Live Search Suggestions if typing
                if (suggestions.isNotEmpty() && results.isEmpty()) {
                    items(suggestions) { sug ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onUseSuggestionOrHistory(sug) }
                                .padding(vertical = 10.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.Search, null, tint = colors.onSurfaceVariant, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(10.dp))
                            Text(sug, color = colors.onBackground, fontSize = 15.sp)
                        }
                    }
                }

                // Top Result Card (Kuro Music style)
                if (topResult != null) {
                    item {
                        Text(s.t("Mejor resultado", "Top result"), fontWeight = FontWeight.Bold, fontSize = 17.sp, color = colors.onBackground)
                        Spacer(Modifier.height(6.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(colors.surfaceVariant)
                                .border(0.75.dp, colors.outline.copy(alpha = 0.75f), RoundedCornerShape(14.dp))
                                .clickable { onTopResultAction(topResult) }
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            MusicCoverThumbnail(
                                coverPath = null,
                                thumbnailUrl = topResult.thumbnailUrl,
                                cornerRadius = if (topResult.isArtist) 36.dp else 10.dp,
                                modifier = Modifier.size(72.dp)
                            )
                            Spacer(Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = topResult.title,
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = colors.onBackground,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (topResult.subtitle.isNotBlank()) {
                                    Text(
                                        text = topResult.subtitle,
                                        fontSize = 13.sp,
                                        color = colors.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .background(KuroMusicAccentRed),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (topResult.isSong) Icons.Rounded.PlayArrow else Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                    contentDescription = null,
                                    tint = Color.White
                                )
                            }
                        }
                    }
                }

                itemsIndexed(results) { _, item ->
                    val alreadyDownloaded = remember(localTracks, item.id) {
                        localTracks.any { it.sourceVideoId == item.id && it.filePath.isNotBlank() }
                    }
                    val task = remember(downloadQueue, item.id) {
                        downloadQueue.firstOrNull {
                            it.videoId == item.id &&
                                (it.status == MusicDownloadStatus.QUEUED || it.status == MusicDownloadStatus.DOWNLOADING)
                        }
                    }
                    var menuOpen by remember(item.id) { mutableStateOf(false) }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onPlayResult(item, results) }
                            .padding(vertical = 6.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        MusicCoverThumbnail(
                            coverPath = null,
                            thumbnailUrl = item.thumbnailUrl,
                            cornerRadius = if (item.type == MusicSearchResultType.ARTIST) 26.dp else 8.dp,
                            modifier = Modifier.size(52.dp)
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                Text(
                                    text = item.title,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.onBackground,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                if (item.isExplicit) {
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(4.dp))
                                            .border(0.75.dp, colors.outline, RoundedCornerShape(4.dp))
                                            .padding(horizontal = 4.dp, vertical = 1.dp)
                                    ) {
                                        Text("E", fontSize = 9.sp, fontWeight = FontWeight.Bold, fontFamily = KuroMonoFont, color = colors.onSurfaceVariant)
                                    }
                                }
                            }
                            Text(
                                text = buildString {
                                    append(
                                        when (item.type) {
                                            MusicSearchResultType.ALBUM -> s.t("Álbum", "Album")
                                            MusicSearchResultType.PLAYLIST -> "Playlist"
                                            MusicSearchResultType.ARTIST -> s.t("Artista", "Artist")
                                            MusicSearchResultType.TRACK -> s.t("Canción", "Song")
                                        }
                                    )
                                    if (item.artist.isNotBlank()) append(" · ${item.artist}")
                                    if (item.durationText.isNotBlank()) append(" · ${item.durationText}")
                                },
                                fontSize = 12.sp,
                                color = colors.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        if (alreadyDownloaded) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = s.t("Descargada", "Downloaded"),
                                tint = KuroMusicAccentRed,
                                modifier = Modifier.padding(horizontal = 6.dp).size(20.dp)
                            )
                        } else if (task != null) {
                            CircularProgressIndicator(
                                color = KuroMusicAccentRed,
                                strokeWidth = 2.dp,
                                modifier = Modifier.padding(horizontal = 6.dp).size(18.dp)
                            )
                        } else if (item.type != MusicSearchResultType.ARTIST) {
                            IconButton(
                                onClick = { onDownloadResult(item) },
                                modifier = Modifier.size(34.dp)
                            ) {
                                Icon(Icons.Rounded.Download, s.t("Descargar", "Download"), tint = colors.onSurfaceVariant, modifier = Modifier.size(19.dp))
                            }
                        }

                        if (item.type == MusicSearchResultType.TRACK) {
                            Box {
                                IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(32.dp)) {
                                    Icon(Icons.Rounded.MoreHoriz, null, tint = colors.onSurfaceVariant, modifier = Modifier.size(18.dp))
                                }
                                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                                    DropdownMenuItem(
                                        text = { Text(s.t("Reproducir siguiente", "Play next")) },
                                        onClick = { menuOpen = false; onAddNext(item) }
                                    )
                                    DropdownMenuItem(
                                        text = { Text(s.t("Añadir a la cola", "Add to queue")) },
                                        onClick = { menuOpen = false; onAddEnd(item) }
                                    )
                                    DropdownMenuItem(
                                        text = { Text(s.t("Descargar offline", "Download offline")) },
                                        onClick = { menuOpen = false; onDownloadResult(item) }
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

// =============================================================================
// TAB 4: LIBRARY (Replay Card + Grouped Link List + Playlists + Offline Grid)
// =============================================================================

@Composable
private fun KuroMusicLibraryTab(
    colors: KuroMusicColors,
    tracks: List<MusicTrack>,
    playlists: List<MusicPlaylist>,
    artists: List<MusicArtistSummary>,
    albums: List<MusicAlbumSummary>,
    lyricsTrackIds: Set<String>,
    totalMusicBytes: Long,
    activeDownloadsCount: Int,
    drillDown: LibraryDrillDown,
    selectedPlaylistId: String?,
    selectedArtistName: String?,
    selectedAlbumKey: Pair<String, String>?,
    bottomPad: androidx.compose.ui.unit.Dp,
    onChangeDrillDown: (LibraryDrillDown) -> Unit,
    onSelectPlaylistId: (String?) -> Unit,
    onSelectArtistName: (String?) -> Unit,
    onSelectAlbumKey: (Pair<String, String>?) -> Unit,
    onOpenDownloads: () -> Unit,
    onGoSearch: () -> Unit,
    onPlayTracks: (List<MusicTrack>, Int, Boolean) -> Unit,
    onAddNextInQueue: (MusicTrack) -> Unit,
    onAddToQueueEnd: (MusicTrack) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onEditTrack: (MusicTrack) -> Unit,
    onDeleteTrack: (String) -> Unit,
    onAddToPlaylistRequest: (MusicTrack) -> Unit,
    onOpenLyrics: (MusicTrack) -> Unit,
    onCreatePlaylistRequest: () -> Unit,
    onRenamePlaylistRequest: (MusicPlaylist) -> Unit,
    onDeletePlaylist: (String) -> Unit,
    onRemoveTrackFromPlaylist: (String, String) -> Unit,
    onImportLocalAudio: (List<android.net.Uri>) -> Unit = {},
    ytmSession: YtmAccountSession = YtmAccountSession(),
    ytmLibrary: YtmAccountLibraryState = YtmAccountLibraryState(),
    onOpenYtmSignIn: () -> Unit = {},
    onOpenYtmAccountDialog: () -> Unit = {},
    onRefreshYtmLibrary: () -> Unit = {},
    onOpenBrowseItem: (String, String) -> Unit = { _, _ -> }
) {
    val s = LocalKuroStrings.current
    val context = LocalContext.current
    val favTracks = remember(tracks) { tracks.filter { it.isFavorite } }
    val audioPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            onImportLocalAudio(uris)
        }
    }

    // Drill-down: Selected Playlist
    selectedPlaylistId?.let { plId ->
        val pl = playlists.firstOrNull { it.id == plId }
        if (pl != null) {
            val trackMap = remember(tracks) { tracks.associateBy { it.id } }
            val plTracks = remember(pl.trackIds, trackMap) { pl.trackIds.mapNotNull { trackMap[it] } }
            LibraryTrackCollectionScreen(
                title = pl.name,
                subtitle = s.t("${plTracks.size} pistas", "${plTracks.size} tracks"),
                tracks = plTracks,
                lyricsTrackIds = lyricsTrackIds,
                colors = colors,
                bottomPad = bottomPad,
                onBack = { onSelectPlaylistId(null) },
                onPlay = { idx, shuffle -> onPlayTracks(plTracks, idx, shuffle) },
                onAddNext = onAddNextInQueue,
                onAddEnd = onAddToQueueEnd,
                onToggleFavorite = onToggleFavorite,
                onEditTrack = onEditTrack,
                onDeleteTrack = { trId -> onRemoveTrackFromPlaylist(pl.id, trId) },
                deleteLabel = s.t("Quitar de playlist", "Remove from playlist"),
                onAddToPlaylist = onAddToPlaylistRequest,
                onOpenLyrics = onOpenLyrics,
                headerExtraAction = {
                    IconButton(onClick = { onRenamePlaylistRequest(pl) }) {
                        Icon(Icons.Rounded.Edit, s.t("Renombrar", "Rename"), tint = KuroMusicAccentRed)
                    }
                    IconButton(onClick = { onDeletePlaylist(pl.id); onSelectPlaylistId(null) }) {
                        Icon(Icons.Rounded.Delete, s.t("Eliminar playlist", "Delete playlist"), tint = KuroMusicAccentRed)
                    }
                }
            )
            return
        }
    }

    // Drill-down: Selected Artist
    selectedArtistName?.let { artistName ->
        val artistTracks = remember(tracks, artistName) {
            tracks.filter { it.artist.equals(artistName, ignoreCase = true) }
        }
        LibraryTrackCollectionScreen(
            title = artistName,
            subtitle = s.t("${artistTracks.size} canciones en el dispositivo", "${artistTracks.size} songs on device"),
            tracks = artistTracks,
            lyricsTrackIds = lyricsTrackIds,
            colors = colors,
            bottomPad = bottomPad,
            onBack = { onSelectArtistName(null) },
            onPlay = { idx, shuffle -> onPlayTracks(artistTracks, idx, shuffle) },
            onAddNext = onAddNextInQueue,
            onAddEnd = onAddToQueueEnd,
            onToggleFavorite = onToggleFavorite,
            onEditTrack = onEditTrack,
            onDeleteTrack = onDeleteTrack,
            deleteLabel = s.t("Eliminar del dispositivo", "Delete from device"),
            onAddToPlaylist = onAddToPlaylistRequest,
            onOpenLyrics = onOpenLyrics
        )
        return
    }

    // Drill-down: Selected Album
    selectedAlbumKey?.let { (albTitle, albArtist) ->
        val albumTracks = remember(tracks, albTitle, albArtist) {
            tracks.filter {
                it.album.equals(albTitle, ignoreCase = true) &&
                    it.artist.equals(albArtist, ignoreCase = true)
            }
        }
        LibraryTrackCollectionScreen(
            title = albTitle,
            subtitle = s.t("$albArtist · ${albumTracks.size} pistas", "$albArtist · ${albumTracks.size} tracks"),
            tracks = albumTracks,
            lyricsTrackIds = lyricsTrackIds,
            colors = colors,
            bottomPad = bottomPad,
            onBack = { onSelectAlbumKey(null) },
            onPlay = { idx, shuffle -> onPlayTracks(albumTracks, idx, shuffle) },
            onAddNext = onAddNextInQueue,
            onAddEnd = onAddToQueueEnd,
            onToggleFavorite = onToggleFavorite,
            onEditTrack = onEditTrack,
            onDeleteTrack = onDeleteTrack,
            deleteLabel = s.t("Eliminar del dispositivo", "Delete from device"),
            onAddToPlaylist = onAddToPlaylistRequest,
            onOpenLyrics = onOpenLyrics
        )
        return
    }

    when (drillDown) {
        LibraryDrillDown.SONGS -> {
            LibraryTrackCollectionScreen(
                title = s.t("Descargas offline", "Offline downloads"),
                subtitle = s.t("${tracks.size} canciones · ${Formatter.formatShortFileSize(context, totalMusicBytes)}", "${tracks.size} songs · ${Formatter.formatShortFileSize(context, totalMusicBytes)}"),
                tracks = tracks,
                lyricsTrackIds = lyricsTrackIds,
                colors = colors,
                bottomPad = bottomPad,
                onBack = { onChangeDrillDown(LibraryDrillDown.ROOT) },
                onPlay = { idx, shuffle -> onPlayTracks(tracks, idx, shuffle) },
                onAddNext = onAddNextInQueue,
                onAddEnd = onAddToQueueEnd,
                onToggleFavorite = onToggleFavorite,
                onEditTrack = onEditTrack,
                onDeleteTrack = onDeleteTrack,
                deleteLabel = s.t("Eliminar del dispositivo", "Delete from device"),
                onAddToPlaylist = onAddToPlaylistRequest,
                onOpenLyrics = onOpenLyrics
            )
            return
        }

        LibraryDrillDown.FAVORITES -> {
            LibraryTrackCollectionScreen(
                title = s.t("Favoritas", "Favorites"),
                subtitle = s.t("${favTracks.size} canciones marcadas", "${favTracks.size} starred songs"),
                tracks = favTracks,
                lyricsTrackIds = lyricsTrackIds,
                colors = colors,
                bottomPad = bottomPad,
                onBack = { onChangeDrillDown(LibraryDrillDown.ROOT) },
                onPlay = { idx, shuffle -> onPlayTracks(favTracks, idx, shuffle) },
                onAddNext = onAddNextInQueue,
                onAddEnd = onAddToQueueEnd,
                onToggleFavorite = onToggleFavorite,
                onEditTrack = onEditTrack,
                onDeleteTrack = onDeleteTrack,
                deleteLabel = s.t("Eliminar del dispositivo", "Delete from device"),
                onAddToPlaylist = onAddToPlaylistRequest,
                onOpenLyrics = onOpenLyrics
            )
            return
        }

        LibraryDrillDown.ARTISTS -> {
            Column(modifier = Modifier.fillMaxSize()) {
                LibrarySubHeader(s.t("Artistas", "Artists"), colors, onBack = { onChangeDrillDown(LibraryDrillDown.ROOT) })
                LazyColumn(contentPadding = PaddingValues(start = 18.dp, end = 18.dp, bottom = bottomPad)) {
                    items(artists) { art ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelectArtistName(art.name) }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            MusicCoverThumbnail(art.coverPath, Modifier.size(50.dp), art.thumbnailUrl, 25.dp)
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(art.name, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, color = colors.onBackground)
                                Text(s.t("${art.trackCount} canciones · ${art.albumCount} álbumes", "${art.trackCount} songs · ${art.albumCount} albums"), fontSize = 12.sp, color = colors.onSurfaceVariant)
                            }
                            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = colors.onSurfaceVariant)
                        }
                        HorizontalDivider(color = colors.outline, thickness = 0.75.dp)
                    }
                }
            }
            return
        }

        LibraryDrillDown.ALBUMS -> {
            Column(modifier = Modifier.fillMaxSize()) {
                LibrarySubHeader(s.t("Álbumes", "Albums"), colors, onBack = { onChangeDrillDown(LibraryDrillDown.ROOT) })
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 8.dp, bottom = bottomPad),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    items(albums) { alb ->
                        Column(
                            modifier = Modifier.clickable { onSelectAlbumKey(alb.title to alb.artist) }
                        ) {
                            MusicCoverThumbnail(
                                coverPath = alb.coverPath,
                                thumbnailUrl = alb.thumbnailUrl,
                                cornerRadius = 12.dp,
                                modifier = Modifier.fillMaxWidth().aspectRatio(1f)
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(alb.title, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = colors.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(alb.artist, fontSize = 12.sp, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
            return
        }

        LibraryDrillDown.PLAYLISTS -> {
            Column(modifier = Modifier.fillMaxSize()) {
                LibrarySubHeader(
                    "Playlists",
                    colors,
                    onBack = { onChangeDrillDown(LibraryDrillDown.ROOT) },
                    extraAction = {
                        IconButton(onClick = onCreatePlaylistRequest) {
                            Icon(Icons.Rounded.Add, s.createWord, tint = KuroMusicAccentRed)
                        }
                    }
                )
                LazyColumn(contentPadding = PaddingValues(start = 18.dp, end = 18.dp, bottom = bottomPad)) {
                    items(playlists) { pl ->
                        val trackMap = remember(tracks) { tracks.associateBy { it.id } }
                        val firstCover = pl.trackIds.firstNotNullOfOrNull { trackMap[it]?.coverPath }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelectPlaylistId(pl.id) }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            MusicCoverThumbnail(firstCover, Modifier.size(52.dp), cornerRadius = 8.dp)
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(pl.name, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, color = colors.onBackground)
                                Text(s.t("${pl.trackIds.size} canciones", "${pl.trackIds.size} songs"), fontSize = 12.sp, color = colors.onSurfaceVariant)
                            }
                            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = colors.onSurfaceVariant)
                        }
                        HorizontalDivider(color = colors.outline, thickness = 0.75.dp)
                    }
                }
            }
            return
        }

        LibraryDrillDown.ROOT -> Unit
    }

    // ROOT KURO MUSIC LIBRARY PAGE
    val totalPlays = remember(tracks) { tracks.sumOf { it.playCount } }
    val topPlayed = remember(tracks) { tracks.filter { it.playCount > 0 }.sortedByDescending { it.playCount }.take(10) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = bottomPad)
    ) {
        item {
            KuroMusicPageHeader(
                title = s.libraryWord,
                colors = colors,
                activeDownloadsCount = activeDownloadsCount,
                onOpenDownloads = onOpenDownloads,
                extraAction = {
                    IconButton(onClick = onCreatePlaylistRequest, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Rounded.Add, s.t("Nueva playlist", "New playlist"), tint = KuroMusicAccentRed, modifier = Modifier.size(22.dp))
                    }
                }
            )
        }

        // Kuro Music Replay Recap Card
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 4.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(
                        Brush.linearGradient(
                            listOf(
                                KuroMusicAccentRed.copy(alpha = 0.88f),
                                Color(0xFF7D1B35),
                                Color(0xFF1D1024)
                            )
                        )
                    )
                    .clickable {
                        if (topPlayed.isNotEmpty()) {
                            onPlayTracks(topPlayed, 0, false)
                        } else if (tracks.isNotEmpty()) {
                            onPlayTracks(tracks, 0, true)
                        } else {
                            onGoSearch()
                        }
                    }
                    .padding(16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Rounded.AutoGraph, null, tint = Color.White, modifier = Modifier.size(16.dp))
                            Text("KURO REPLAY", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color.White.copy(alpha = 0.85f))
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = if (totalPlays > 0) s.t("$totalPlays reproducciones registradas", "$totalPlays plays recorded") else s.t("Tu resumen musical offline", "Your offline music recap"),
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = s.t("${tracks.size} canciones · ${Formatter.formatShortFileSize(context, totalMusicBytes)}", "${tracks.size} songs · ${Formatter.formatShortFileSize(context, totalMusicBytes)}"),
                            fontSize = 12.sp,
                            color = Color.White.copy(alpha = 0.78f)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.22f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.PlayArrow, null, tint = Color.White, modifier = Modifier.size(24.dp))
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
        }

        // YouTube Music Account & Cloud Library Card
        item {
            Surface(
                color = colors.surfaceVariant,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 4.dp)
                    .border(0.75.dp, colors.outline, RoundedCornerShape(14.dp))
            ) {
                if (!ytmSession.isSignedIn) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenYtmSignIn() }
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(Icons.Rounded.AccountCircle, null, tint = KuroMusicAccentRed, modifier = Modifier.size(32.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = s.t("Conectar YouTube Music", "Connect YouTube Music"),
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = colors.onBackground
                            )
                            Text(
                                text = s.t("Sincroniza tus Me Gusta, playlists, álbumes e historial", "Sync your likes, playlists, albums, and history"),
                                fontSize = 12.sp,
                                color = colors.onSurfaceVariant,
                                maxLines = 2
                            )
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(KuroMusicAccentRed)
                                .padding(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = s.t("Entrar", "Sign in"),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                } else {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onOpenYtmAccountDialog() }
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            if (ytmSession.avatarUrl.isNotBlank()) {
                                AsyncImage(
                                    model = ytmSession.avatarUrl,
                                    contentDescription = ytmSession.accountName,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(CircleShape)
                                        .border(1.dp, KuroMusicAccentRed, CircleShape)
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.AccountCircle,
                                    contentDescription = null,
                                    tint = KuroMusicAccentRed,
                                    modifier = Modifier.size(40.dp)
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = ytmSession.accountName.ifBlank { s.t("Cuenta YouTube Music", "YouTube Music Account") },
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = colors.onBackground,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val sub = ytmSession.accountHandle.ifBlank { ytmSession.accountEmail }.ifBlank { s.t("Sesión activa en YouTube Music", "Signed in to YouTube Music") }
                                Text(
                                    text = sub,
                                    fontSize = 12.sp,
                                    color = colors.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(onClick = onRefreshYtmLibrary, modifier = Modifier.size(34.dp)) {
                                if (ytmLibrary.isLoading) {
                                    CircularProgressIndicator(color = KuroMusicAccentRed, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                                } else {
                                    Icon(Icons.Rounded.Sync, s.t("Sincronizar", "Sync"), tint = KuroMusicAccentRed, modifier = Modifier.size(20.dp))
                                }
                            }
                        }
                        HorizontalDivider(color = colors.outline, thickness = 0.75.dp)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onOpenBrowseItem(
                                        ytmLibrary.likedPlaylistBrowseId.ifBlank { "VLLM" },
                                        s.t("Tus Me Gusta", "Your Likes")
                                    )
                                }
                                .padding(horizontal = 14.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.Favorite, null, tint = KuroMusicAccentRed, modifier = Modifier.size(19.dp))
                            Spacer(Modifier.width(12.dp))
                            Text(s.t("Tus Me Gusta (YT Music)", "Liked Songs (YT Music)"), fontSize = 14.sp, fontWeight = FontWeight.Medium, color = colors.onBackground, modifier = Modifier.weight(1f))
                            if (ytmLibrary.likedSongsCountHint.isNotBlank()) {
                                Text(ytmLibrary.likedSongsCountHint, fontSize = 12.sp, color = colors.onSurfaceVariant)
                                Spacer(Modifier.width(4.dp))
                            }
                            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = colors.onSurfaceVariant, modifier = Modifier.size(18.dp))
                        }
                        HorizontalDivider(color = colors.outline, thickness = 0.75.dp, modifier = Modifier.padding(start = 45.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onOpenBrowseItem("FEmusic_history", s.t("Historial YT Music", "YT Music History")) }
                                .padding(horizontal = 14.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.History, null, tint = KuroMusicAccentRed, modifier = Modifier.size(19.dp))
                            Spacer(Modifier.width(12.dp))
                            Text(s.t("Historial de YouTube Music", "YouTube Music History"), fontSize = 14.sp, fontWeight = FontWeight.Medium, color = colors.onBackground, modifier = Modifier.weight(1f))
                            if (ytmLibrary.historyTracks.isNotEmpty()) {
                                Text(s.t("${ytmLibrary.historyTracks.size} pistas", "${ytmLibrary.historyTracks.size} tracks"), fontSize = 12.sp, color = colors.onSurfaceVariant)
                                Spacer(Modifier.width(4.dp))
                            }
                            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = colors.onSurfaceVariant, modifier = Modifier.size(18.dp))
                        }
                        if (!ytmLibrary.error.isNullOrBlank()) {
                            Text(
                                text = ytmLibrary.error,
                                fontSize = 11.sp,
                                color = KuroMusicAccentRed,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
        }

        // Apple Music / Kuro Music Link Rows
        val links = listOf(
            Triple(s.t("Descargas", "Downloads"), s.t("${tracks.size} pistas offline", "${tracks.size} offline tracks"), Icons.Rounded.Download) to { onChangeDrillDown(LibraryDrillDown.SONGS) },
            Triple(s.t("Favoritas", "Favorites"), s.t("${favTracks.size} canciones", "${favTracks.size} songs"), Icons.Rounded.Favorite) to { onChangeDrillDown(LibraryDrillDown.FAVORITES) },
            Triple("Playlists", s.t("${playlists.size} listas", "${playlists.size} lists"), Icons.Rounded.PlaylistPlay) to { onChangeDrillDown(LibraryDrillDown.PLAYLISTS) },
            Triple(s.t("Artistas", "Artists"), s.t("${artists.size} artistas", "${artists.size} artists"), Icons.Rounded.Person) to { onChangeDrillDown(LibraryDrillDown.ARTISTS) },
            Triple(s.t("Álbumes", "Albums"), s.t("${albums.size} álbumes", "${albums.size} albums"), Icons.Rounded.Album) to { onChangeDrillDown(LibraryDrillDown.ALBUMS) },
            Triple(s.t("Importar música local", "Import local music"), "MP3, M4A, FLAC, OGG", Icons.Rounded.Add) to { audioPicker.launch(arrayOf("audio/*")) },
            Triple(s.t("Gestor de descargas", "Download manager"), if (activeDownloadsCount > 0) s.t("$activeDownloadsCount en progreso", "$activeDownloadsCount in progress") else s.t("Ver cola", "View queue"), Icons.Rounded.CloudDownload) to onOpenDownloads
        )

        items(links) { (meta, onClick) ->
            val (label, countText, icon) = meta
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onClick() }
                    .padding(horizontal = 18.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(icon, null, tint = KuroMusicAccentRed, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(14.dp))
                Text(label, fontSize = 16.sp, fontWeight = FontWeight.Medium, color = colors.onBackground, modifier = Modifier.weight(1f))
                Text(countText, fontSize = 13.sp, color = colors.onSurfaceVariant)
                Spacer(Modifier.width(4.dp))
                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = colors.onSurfaceVariant, modifier = Modifier.size(20.dp))
            }
            HorizontalDivider(
                color = colors.outline,
                thickness = 0.75.dp,
                modifier = Modifier.padding(start = 54.dp, end = 18.dp)
            )
        }

        // Playlists Horizontal Shelf
        item {
            Spacer(Modifier.height(18.dp))
            Text(
                text = "Playlists",
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = colors.onBackground,
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 6.dp)
            )
            LazyRow(
                contentPadding = PaddingValues(horizontal = 18.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    Column(
                        modifier = Modifier
                            .width(136.dp)
                            .clickable { onCreatePlaylistRequest() }
                    ) {
                        Box(
                            modifier = Modifier
                                .size(136.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(colors.surfaceVariant)
                                .border(0.75.dp, colors.outline, RoundedCornerShape(12.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.Add, null, tint = KuroMusicAccentRed, modifier = Modifier.size(36.dp))
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(s.t("Nueva playlist", "New playlist"), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = KuroMusicAccentRed)
                    }
                }
                items(playlists) { pl ->
                    val trackMap = remember(tracks) { tracks.associateBy { it.id } }
                    val cover = pl.trackIds.firstNotNullOfOrNull { trackMap[it]?.coverPath }
                    Column(
                        modifier = Modifier
                            .width(136.dp)
                            .clickable { onSelectPlaylistId(pl.id) }
                    ) {
                        MusicCoverThumbnail(cover, Modifier.size(136.dp), cornerRadius = 12.dp)
                        Spacer(Modifier.height(6.dp))
                        Text(pl.name, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = colors.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(s.t("${pl.trackIds.size} pistas", "${pl.trackIds.size} tracks"), fontSize = 12.sp, color = colors.onSurfaceVariant)
                    }
                }
            }
        }

        // Synced YouTube Music Cloud Playlists & Saved Albums
        if (ytmSession.isSignedIn && ytmLibrary.playlists.isNotEmpty()) {
            item {
                Spacer(Modifier.height(16.dp))
                KuroMusicCarouselShelf(
                    shelf = KuroMusicHomeShelf(
                        title = s.t("Playlists de YouTube Music", "YouTube Music Playlists"),
                        subtitle = s.t("TU BIBLIOTECA EN LA NUBE", "YOUR CLOUD LIBRARY"),
                        items = ytmLibrary.playlists
                    ),
                    colors = colors,
                    onItemClick = { item ->
                        item.browseId?.takeIf { it.isNotBlank() }?.let { bId ->
                            onOpenBrowseItem(bId, item.title)
                        }
                    }
                )
            }
        }
        if (ytmSession.isSignedIn && ytmLibrary.albums.isNotEmpty()) {
            item {
                Spacer(Modifier.height(16.dp))
                KuroMusicCarouselShelf(
                    shelf = KuroMusicHomeShelf(
                        title = s.t("Álbumes guardados en YT Music", "Saved Albums on YT Music"),
                        items = ytmLibrary.albums
                    ),
                    colors = colors,
                    onItemClick = { item ->
                        item.browseId?.takeIf { it.isNotBlank() }?.let { bId ->
                            onOpenBrowseItem(bId, item.title)
                        }
                    }
                )
            }
        }
        if (ytmSession.isSignedIn && ytmLibrary.artists.isNotEmpty()) {
            item {
                Spacer(Modifier.height(16.dp))
                KuroMusicCarouselShelf(
                    shelf = KuroMusicHomeShelf(
                        title = s.t("Artistas seguidos en YT Music", "Followed Artists on YT Music"),
                        items = ytmLibrary.artists
                    ),
                    colors = colors,
                    onItemClick = { item ->
                        item.browseId?.takeIf { it.isNotBlank() }?.let { bId ->
                            onOpenBrowseItem(bId, item.title)
                        }
                    }
                )
            }
        }

        // Recently Added Grid on Device
        if (tracks.isNotEmpty()) {
            item {
                Spacer(Modifier.height(18.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(s.t("Añadidas recientemente", "Recently added"), fontSize = 20.sp, fontWeight = FontWeight.Bold, color = colors.onBackground)
                    TextButton(onClick = { onPlayTracks(tracks, 0, true) }) {
                        Text(s.t("Aleatorio", "Shuffle"), color = KuroMusicAccentRed, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            val recentChunks = tracks.take(12).chunked(2)
            items(recentChunks) { pair ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    pair.forEach { tr ->
                        val idx = tracks.indexOfFirst { it.id == tr.id }.coerceAtLeast(0)
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clickable { onPlayTracks(tracks, idx, false) }
                        ) {
                            MusicCoverThumbnail(
                                coverPath = tr.coverPath,
                                thumbnailUrl = tr.thumbnailUrl,
                                cornerRadius = 12.dp,
                                modifier = Modifier.fillMaxWidth().aspectRatio(1f)
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(tr.title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = colors.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(tr.artist, fontSize = 12.sp, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun LibrarySubHeader(
    title: String,
    colors: KuroMusicColors,
    onBack: () -> Unit,
    extraAction: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, kuroTr("Volver", "Back"), tint = KuroMusicAccentRed)
            }
            Text(title, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = colors.onBackground)
        }
        extraAction?.invoke()
    }
}

@Composable
private fun LibraryTrackCollectionScreen(
    title: String,
    subtitle: String,
    tracks: List<MusicTrack>,
    lyricsTrackIds: Set<String>,
    colors: KuroMusicColors,
    bottomPad: androidx.compose.ui.unit.Dp,
    onBack: () -> Unit,
    onPlay: (Int, Boolean) -> Unit,
    onAddNext: (MusicTrack) -> Unit,
    onAddEnd: (MusicTrack) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onEditTrack: (MusicTrack) -> Unit,
    onDeleteTrack: (String) -> Unit,
    deleteLabel: String,
    onAddToPlaylist: (MusicTrack) -> Unit,
    onOpenLyrics: (MusicTrack) -> Unit,
    headerExtraAction: (@Composable () -> Unit)? = null
) {
    val s = LocalKuroStrings.current
    Column(modifier = Modifier.fillMaxSize()) {
        LibrarySubHeader(title, colors, onBack, headerExtraAction)
        Text(
            text = subtitle,
            fontSize = 13.sp,
            color = colors.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 18.dp)
        )
        if (tracks.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = { onPlay(0, false) },
                    colors = ButtonDefaults.buttonColors(containerColor = KuroMusicAccentRed),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.PlayArrow, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(s.t("Reproducir", "Play"), fontWeight = FontWeight.SemiBold)
                }
                Button(
                    onClick = { onPlay(0, true) },
                    colors = ButtonDefaults.buttonColors(containerColor = colors.surfaceVariant, contentColor = KuroMusicAccentRed),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.Shuffle, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(s.t("Aleatorio", "Shuffle"), fontWeight = FontWeight.SemiBold)
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, bottom = bottomPad)
        ) {
            itemsIndexed(tracks) { idx, track ->
                var menuOpen by remember(track.id) { mutableStateOf(false) }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onPlay(idx, false) }
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    MusicCoverThumbnail(track.coverPath, Modifier.size(48.dp), track.thumbnailUrl, 8.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(track.title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = colors.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            Text(
                                text = "${track.artist} · ${formatMusicTime(track.durationMs)}",
                                fontSize = 12.sp,
                                color = colors.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            if (track.id in lyricsTrackIds) {
                                Icon(Icons.Rounded.Lyrics, null, tint = KuroMusicAccentRed, modifier = Modifier.size(13.dp))
                            }
                        }
                    }
                    IconButton(onClick = { onToggleFavorite(track.id) }, modifier = Modifier.size(34.dp)) {
                        Icon(
                            imageVector = if (track.isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                            contentDescription = null,
                            tint = if (track.isFavorite) KuroMusicAccentRed else colors.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Box {
                        IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(34.dp)) {
                            Icon(Icons.Rounded.MoreVert, null, tint = colors.onSurfaceVariant, modifier = Modifier.size(18.dp))
                        }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            DropdownMenuItem(text = { Text(s.t("Reproducir siguiente", "Play next")) }, onClick = { menuOpen = false; onAddNext(track) })
                            DropdownMenuItem(text = { Text(s.t("Añadir a la cola", "Add to queue")) }, onClick = { menuOpen = false; onAddEnd(track) })
                            DropdownMenuItem(text = { Text(s.t("Añadir a playlist", "Add to playlist")) }, onClick = { menuOpen = false; onAddToPlaylist(track) })
                            DropdownMenuItem(text = { Text(s.t("Ver / editar letra", "View / edit lyrics")) }, onClick = { menuOpen = false; onOpenLyrics(track) })
                            DropdownMenuItem(text = { Text(s.t("Editar metadatos", "Edit metadata")) }, onClick = { menuOpen = false; onEditTrack(track) })
                            DropdownMenuItem(text = { Text(deleteLabel, color = KuroMusicAccentRed) }, onClick = { menuOpen = false; onDeleteTrack(track.id) })
                        }
                    }
                }
                HorizontalDivider(color = colors.outline, thickness = 0.75.dp, modifier = Modifier.padding(start = 60.dp))
            }
        }
    }
}

// =============================================================================
// DETAIL OVERLAY (Kuro Music DetailScreen for Album / Artist / Playlist)
// =============================================================================

@Composable
private fun KuroMusicDetailOverlay(
    detail: KuroMusicDetailPage?,
    isLoading: Boolean,
    error: String?,
    colors: KuroMusicColors,
    localTracks: List<MusicTrack>,
    downloadQueue: List<MusicDownloadTask>,
    bottomPad: androidx.compose.ui.unit.Dp,
    onBack: () -> Unit,
    onPlayTrack: (MusicTrack, List<MusicTrack>) -> Unit,
    onShuffleAll: (List<MusicTrack>) -> Unit,
    onDownloadTrack: (MusicSearchResult, String?) -> Unit,
    onDownloadAll: (List<MusicSearchResult>) -> Unit,
    onAddNext: (MusicTrack) -> Unit,
    onAddEnd: (MusicTrack) -> Unit,
    onOpenBrowseItem: (String, String) -> Unit
) {
    val s = LocalKuroStrings.current
    val palette = rememberKuroMusicDetailPalette(
        coverPath = null,
        thumbnailUrl = detail?.thumbnailUrl,
        defaultBg = colors.background
    )

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    0f to palette.washColor.copy(alpha = if (colors.isDark) 0.52f else 0.25f),
                    0.42f to colors.background,
                    1f to colors.background
                )
            ),
        contentPadding = PaddingValues(bottom = bottomPad)
    ) {
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, s.backWord, tint = KuroMusicAccentRed)
                }
            }
        }

        if (isLoading && detail == null) {
            item {
                Box(modifier = Modifier.fillMaxWidth().padding(64.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = KuroMusicAccentRed)
                }
            }
            return@LazyColumn
        }

        if (!error.isNullOrBlank() && detail == null) {
            item {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(error, color = colors.onBackground)
                    Spacer(Modifier.height(10.dp))
                    Button(onClick = onBack, colors = ButtonDefaults.buttonColors(containerColor = KuroMusicAccentRed)) {
                        Text(s.backWord)
                    }
                }
            }
            return@LazyColumn
        }

        if (detail != null) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    MusicCoverThumbnail(
                        coverPath = null,
                        thumbnailUrl = detail.thumbnailUrl,
                        cornerRadius = if (detail.isArtist) 105.dp else 14.dp,
                        modifier = Modifier
                            .size(210.dp)
                            .shadow(18.dp, if (detail.isArtist) CircleShape else RoundedCornerShape(14.dp))
                    )
                    Spacer(Modifier.height(16.dp))
                    Text(
                        text = detail.title,
                        fontSize = 23.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.onBackground,
                        textAlign = TextAlign.Center
                    )
                    if (detail.subtitle.isNotBlank()) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = detail.subtitle,
                            fontSize = 14.sp,
                            color = colors.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                    if (detail.description.isNotBlank()) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = detail.description,
                            fontSize = 12.sp,
                            color = colors.onSurfaceVariant,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center
                        )
                    }

                    if (detail.tracks.isNotEmpty()) {
                        Spacer(Modifier.height(16.dp))
                        val asTracks = remember(detail.tracks, localTracks) {
                            detail.tracks.map { r ->
                                localTracks.firstOrNull { it.sourceVideoId == r.id && it.filePath.isNotBlank() }
                                    ?: MusicTrack(
                                        id = "stream_${r.id}",
                                        title = r.title,
                                        artist = r.artist.ifBlank { detail.title },
                                        album = detail.title,
                                        durationMs = r.durationSec * 1000L,
                                        thumbnailUrl = r.thumbnailUrl.ifBlank { detail.thumbnailUrl },
                                        sourceUrl = r.sourceUrl,
                                        sourceVideoId = r.id,
                                        isExplicit = r.isExplicit,
                                        isStreamOnly = true
                                    )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Button(
                                onClick = { onPlayTrack(asTracks.first(), asTracks) },
                                colors = ButtonDefaults.buttonColors(containerColor = KuroMusicAccentRed),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Rounded.PlayArrow, null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(s.t("Reproducir", "Play"), fontWeight = FontWeight.SemiBold)
                            }
                            Button(
                                onClick = { onShuffleAll(asTracks) },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = colors.surfaceVariant,
                                    contentColor = KuroMusicAccentRed
                                ),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Rounded.Shuffle, null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(s.t("Aleatorio", "Shuffle"), fontWeight = FontWeight.SemiBold)
                            }
                        }

                        Spacer(Modifier.height(8.dp))

                        OutlinedButton(
                            onClick = { onDownloadAll(detail.tracks) },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Rounded.CloudDownload, null, tint = KuroMusicAccentRed, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(s.t("Descargar todo offline (${detail.tracks.size})", "Download all offline (${detail.tracks.size})"), color = KuroMusicAccentRed, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                }
            }

            itemsIndexed(detail.tracks) { idx, r ->
                val localMatch = localTracks.firstOrNull { it.sourceVideoId == r.id && it.filePath.isNotBlank() }
                val activeTask = downloadQueue.firstOrNull {
                    it.videoId == r.id && (it.status == MusicDownloadStatus.QUEUED || it.status == MusicDownloadStatus.DOWNLOADING)
                }
                val trackObj = localMatch ?: MusicTrack(
                    id = "stream_${r.id}",
                    title = r.title,
                    artist = r.artist.ifBlank { detail.title },
                    album = detail.title,
                    durationMs = r.durationSec * 1000L,
                    thumbnailUrl = r.thumbnailUrl.ifBlank { detail.thumbnailUrl },
                    sourceUrl = r.sourceUrl,
                    sourceVideoId = r.id,
                    isExplicit = r.isExplicit,
                    isStreamOnly = true
                )
                val queueTracks = detail.tracks.map { item ->
                    localTracks.firstOrNull { it.sourceVideoId == item.id && it.filePath.isNotBlank() }
                        ?: MusicTrack(
                            id = "stream_${item.id}",
                            title = item.title,
                            artist = item.artist.ifBlank { detail.title },
                            album = detail.title,
                            durationMs = item.durationSec * 1000L,
                            thumbnailUrl = item.thumbnailUrl.ifBlank { detail.thumbnailUrl },
                            sourceUrl = item.sourceUrl,
                            sourceVideoId = item.id,
                            isExplicit = item.isExplicit,
                            isStreamOnly = true
                        )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onPlayTrack(trackObj, queueTracks) }
                        .padding(horizontal = 18.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${idx + 1}",
                        fontSize = 13.sp,
                        fontFamily = KuroMonoFont,
                        color = colors.onSurfaceVariant,
                        modifier = Modifier.width(26.dp)
                    )
                    if (!detail.isAlbum) {
                        MusicCoverThumbnail(null, Modifier.size(44.dp), r.thumbnailUrl, 8.dp)
                        Spacer(Modifier.width(10.dp))
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(r.title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = colors.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            text = buildString {
                                append(r.artist.ifBlank { detail.title })
                                if (r.durationText.isNotBlank()) append(" · ${r.durationText}")
                            },
                            fontSize = 12.sp,
                            color = colors.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (localMatch != null) {
                        Icon(Icons.Rounded.CheckCircle, null, tint = KuroMusicAccentRed, modifier = Modifier.size(19.dp))
                    } else if (activeTask != null) {
                        CircularProgressIndicator(color = KuroMusicAccentRed, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                    } else {
                        IconButton(onClick = { onDownloadTrack(r, null) }, modifier = Modifier.size(34.dp)) {
                            Icon(Icons.Rounded.Download, null, tint = colors.onSurfaceVariant, modifier = Modifier.size(19.dp))
                        }
                    }
                    var m by remember(r.id) { mutableStateOf(false) }
                    Box {
                        IconButton(onClick = { m = true }, modifier = Modifier.size(30.dp)) {
                            Icon(Icons.Rounded.MoreHoriz, null, tint = colors.onSurfaceVariant, modifier = Modifier.size(18.dp))
                        }
                        DropdownMenu(expanded = m, onDismissRequest = { m = false }) {
                            DropdownMenuItem(text = { Text(s.t("Reproducir siguiente", "Play next")) }, onClick = { m = false; onAddNext(trackObj) })
                            DropdownMenuItem(text = { Text(s.t("Añadir a la cola", "Add to queue")) }, onClick = { m = false; onAddEnd(trackObj) })
                        }
                    }
                }
                HorizontalDivider(color = colors.outline, thickness = 0.75.dp, modifier = Modifier.padding(start = 44.dp, end = 18.dp))
            }

            // Related Artist / Album Shelves
            detail.sections.forEach { sec ->
                item {
                    Spacer(Modifier.height(18.dp))
                    KuroMusicCarouselShelf(
                        shelf = sec,
                        colors = colors,
                        onItemClick = { sItem ->
                            val tr = sItem.toMusicTrack()
                            if (tr != null) {
                                onPlayTrack(tr, listOf(tr))
                            } else if (!sItem.browseId.isNullOrBlank()) {
                                onOpenBrowseItem(sItem.browseId, sItem.title)
                            }
                        }
                    )
                }
            }
        }
    }
}

// =============================================================================
// DIALOGS (Downloads Queue Manager + Playlist + Metadata)
// =============================================================================

@Composable
private fun DownloadQueueDialog(
    downloadQueue: List<MusicDownloadTask>,
    colors: KuroMusicColors,
    onCancel: (String) -> Unit,
    onRetry: (String) -> Unit,
    onClearFinished: () -> Unit,
    onDismiss: () -> Unit
) {
    val s = LocalKuroStrings.current
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(16.dp),
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(s.t("Cola de descargas", "Download queue"), fontWeight = FontWeight.Bold)
                if (downloadQueue.any {
                        it.status == MusicDownloadStatus.COMPLETED ||
                            it.status == MusicDownloadStatus.FAILED ||
                            it.status == MusicDownloadStatus.CANCELLED
                    }
                ) {
                    TextButton(onClick = onClearFinished) {
                        Text(s.clearLabel, color = KuroMusicAccentRed, fontSize = 12.sp)
                    }
                }
            }
        },
        text = {
            if (downloadQueue.isEmpty()) {
                Text(s.t("No hay descargas activas o recientes.", "No active or recent downloads."), color = colors.onSurfaceVariant)
            } else {
                LazyColumn(
                    modifier = Modifier.heightIn(max = 360.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(downloadQueue) { task ->
                        Surface(
                            color = colors.surfaceVariant,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(0.75.dp, colors.outline, RoundedCornerShape(10.dp))
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    MusicCoverThumbnail(null, Modifier.size(38.dp), task.thumbnailUrl, 6.dp)
                                    Spacer(Modifier.width(8.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(task.title, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(
                                            text = task.errorMessage?.takeIf { task.status == MusicDownloadStatus.FAILED } ?: task.statusMessage,
                                            fontSize = 11.sp,
                                            color = if (task.status == MusicDownloadStatus.FAILED) KuroMusicAccentRed else colors.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    when (task.status) {
                                        MusicDownloadStatus.QUEUED, MusicDownloadStatus.DOWNLOADING -> {
                                            IconButton(onClick = { onCancel(task.id) }, modifier = Modifier.size(28.dp)) {
                                                Icon(Icons.Rounded.Close, s.cancelWord, modifier = Modifier.size(16.dp))
                                            }
                                        }
                                        MusicDownloadStatus.FAILED, MusicDownloadStatus.CANCELLED -> {
                                            IconButton(onClick = { onRetry(task.id) }, modifier = Modifier.size(28.dp)) {
                                                Icon(Icons.Rounded.Refresh, s.retryWord, tint = KuroMusicAccentRed, modifier = Modifier.size(16.dp))
                                            }
                                        }
                                        MusicDownloadStatus.COMPLETED -> {
                                            Icon(Icons.Rounded.CheckCircle, null, tint = KuroMusicAccentRed, modifier = Modifier.size(18.dp))
                                        }
                                    }
                                }
                                if (task.status == MusicDownloadStatus.DOWNLOADING) {
                                    Spacer(Modifier.height(6.dp))
                                    val p = task.progressPercent
                                    if (p != null) {
                                        LinearProgressIndicator(
                                            progress = { (p / 100f).coerceIn(0f, 1f) },
                                            color = KuroMusicAccentRed,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(4.dp)
                                                .clip(RoundedCornerShape(4.dp))
                                        )
                                    } else {
                                        LinearProgressIndicator(
                                            color = KuroMusicAccentRed,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(4.dp)
                                                .clip(RoundedCornerShape(4.dp))
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(s.closeWord, color = KuroMusicAccentRed) }
        }
    )
}

@Composable
private fun EditTrackDialog(
    track: MusicTrack,
    onSave: (String, String, String) -> Unit,
    onDismiss: () -> Unit
) {
    val s = LocalKuroStrings.current
    var title by remember(track.id) { mutableStateOf(track.title) }
    var artist by remember(track.id) { mutableStateOf(track.artist) }
    var album by remember(track.id) { mutableStateOf(track.album) }
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(16.dp),
        title = { Text(s.t("Editar información", "Edit information")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text(s.t("Título", "Title")) }, singleLine = true)
                OutlinedTextField(value = artist, onValueChange = { artist = it }, label = { Text(s.t("Artista", "Artist")) }, singleLine = true)
                OutlinedTextField(value = album, onValueChange = { album = it }, label = { Text(s.t("Álbum", "Album")) }, singleLine = true)
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(title, artist, album) },
                colors = ButtonDefaults.buttonColors(containerColor = KuroMusicAccentRed)
            ) { Text(s.saveWord) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(s.cancelWord) } }
    )
}

@Composable
private fun CreateOrRenamePlaylistDialog(
    title: String,
    initialName: String,
    confirmLabel: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val s = LocalKuroStrings.current
    var name by remember(initialName) { mutableStateOf(initialName) }
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(16.dp),
        title = { Text(title, fontWeight = FontWeight.Bold) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                placeholder = { Text(s.t("Nombre de la playlist", "Playlist name")) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            Button(
                onClick = { if (name.isNotBlank()) onConfirm(name.trim()) },
                enabled = name.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = KuroMusicAccentRed)
            ) { Text(confirmLabel) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(s.cancelWord) } }
    )
}

@Composable
private fun LibraryAddToPlaylistDialog(
    track: MusicTrack,
    playlists: List<MusicPlaylist>,
    onAddToExisting: (String) -> Unit,
    onCreateAndAdd: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val s = LocalKuroStrings.current
    var newName by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(16.dp),
        title = { Text(s.t("Añadir a playlist", "Add to playlist"), fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(track.title, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { newName = it },
                        placeholder = { Text(s.t("Nueva playlist…", "New playlist…")) },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = { if (newName.isNotBlank()) onCreateAndAdd(newName.trim()) },
                        enabled = newName.isNotBlank(),
                        colors = ButtonDefaults.buttonColors(containerColor = KuroMusicAccentRed)
                    ) {
                        Icon(Icons.Rounded.Add, null)
                    }
                }
                HorizontalDivider(thickness = 0.75.dp)
                LazyColumn(modifier = Modifier.heightIn(max = 220.dp)) {
                    items(playlists) { pl ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onAddToExisting(pl.id) }
                                .padding(vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(pl.name, fontWeight = FontWeight.SemiBold)
                            Text(s.t("${pl.trackIds.size} pistas", "${pl.trackIds.size} tracks"), style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(s.closeWord, color = KuroMusicAccentRed) } }
    )
}

@Composable
private fun KuroMusicVideosTab(
    colors: KuroMusicColors,
    videos: List<VideoItem>,
    videoFolders: List<VideoFolder>,
    activeDownloadsCount: Int,
    bottomPad: androidx.compose.ui.unit.Dp,
    onOpenDownloads: () -> Unit,
    onPlayVideo: (VideoItem) -> Unit,
    onImportVideos: (List<android.net.Uri>, VideoStorageMode, String?) -> Unit,
    onOpenUrlDownloader: (String?) -> Unit,
    onDeleteVideos: (Set<String>) -> Unit,
    onRenameVideo: (String, String) -> Unit,
    onExportVideoToDevice: (VideoItem) -> Unit,
    vaultConfigured: Boolean = false,
    vaultUnlocked: Boolean = false,
    vaultFolders: List<PrivateVaultFolder> = emptyList(),
    onMoveVideosToVault: (Set<String>, String?) -> Unit = { _, _ -> },
    onUnlockVault: suspend (CharArray) -> Boolean = { false },
    onGoToPrivateVault: () -> Unit = {}
) {
    val s = LocalKuroStrings.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var searchQuery by remember { mutableStateOf("") }
    var renameTarget by remember { mutableStateOf<VideoItem?>(null) }
    var renameText by remember { mutableStateOf("") }
    var vaultTarget by remember { mutableStateOf<VideoItem?>(null) }
    var inlineVaultPass by remember { mutableStateOf("") }
    var inlineVaultError by remember { mutableStateOf(false) }
    var inlineShowPass by remember { mutableStateOf(false) }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            onImportVideos(uris, VideoStorageMode.INTERNAL, null)
        }
    }

    val filteredVideos = remember(videos, searchQuery) {
        if (searchQuery.isBlank()) videos
        else videos.filter {
            it.title.contains(searchQuery, true) || it.originalFilename.contains(searchQuery, true)
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = bottomPad)
    ) {
        item {
            KuroMusicPageHeader(
                title = s.t("Vídeos", "Videos"),
                colors = colors,
                activeDownloadsCount = activeDownloadsCount,
                onOpenDownloads = onOpenDownloads,
                extraAction = {
                    Surface(
                        color = colors.surfaceVariant,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .heightIn(min = 40.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .border(0.75.dp, colors.outline, RoundedCornerShape(10.dp))
                            .clickable { importLauncher.launch(arrayOf("video/*")) }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, tint = colors.accent, modifier = Modifier.size(18.dp))
                            Text(
                                text = s.t("Importar", "Import"),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = colors.onBackground,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            )
        }

        item {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text(s.t("Buscar vídeos...", "Search videos..."), color = colors.onSurfaceVariant) },
                leadingIcon = { Icon(Icons.Rounded.Search, null, tint = colors.onSurfaceVariant, modifier = Modifier.size(18.dp)) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 6.dp),
                shape = RoundedCornerShape(12.dp)
            )
        }

        item {
            Surface(
                color = colors.surfaceVariant,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 8.dp)
                    .border(0.75.dp, colors.accent.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                    .clip(RoundedCornerShape(14.dp))
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(16.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(Icons.Rounded.CloudDownload, null, tint = colors.accent, modifier = Modifier.size(24.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = s.t("Descargar vídeo por enlace", "Download video from link"),
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = colors.onBackground
                            )
                            Text(
                                text = s.t(
                                    "YouTube, TikTok, Instagram, X o web directa (${videos.size} guardados · ${videoFolders.size} carpetas)",
                                    "YouTube, TikTok, Instagram, X, or direct web (${videos.size} saved · ${videoFolders.size} folders)"
                                ),
                                fontSize = 12.sp,
                                color = colors.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Button(
                            onClick = { onOpenUrlDownloader(null) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.accent,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 46.dp)
                        ) {
                            Icon(Icons.Rounded.Download, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(s.t("Descargar por URL", "Download from URL"), fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                        }
                        OutlinedButton(
                            onClick = { importLauncher.launch(arrayOf("video/*")) },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.heightIn(min = 46.dp)
                        ) {
                            Icon(Icons.Rounded.Add, null, tint = colors.accent, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Local", color = colors.onBackground, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
                        }
                    }
                }
            }
        }

        if (filteredVideos.isEmpty()) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 40.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Rounded.VideoLibrary, null, tint = colors.onSurfaceVariant, modifier = Modifier.size(48.dp))
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = if (searchQuery.isBlank()) s.t("Aún no hay vídeos en tu lista", "No videos in your list yet") else s.t("Sin resultados para \"$searchQuery\"", "No results for \"$searchQuery\""),
                            color = colors.onSurfaceVariant,
                            fontSize = 14.sp
                        )
                    }
                }
            }
        } else {
            items(filteredVideos, key = { it.id }) { vid ->
                var menuOpen by remember { mutableStateOf(false) }
                Surface(
                    color = colors.surfaceVariant,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 6.dp)
                        .border(0.75.dp, colors.outline, RoundedCornerShape(14.dp))
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { onPlayVideo(vid) }
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(72.dp, 46.dp)
                                .clip(RoundedCornerShape(9.dp))
                                .background(colors.outline)
                        ) {
                            val thumbFile = vid.thumbnailPath?.takeIf { it.isNotBlank() }?.let { File(it) }
                            if (thumbFile != null && thumbFile.exists()) {
                                AsyncImage(
                                    model = thumbFile,
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Icon(
                                    Icons.Rounded.PlayArrow,
                                    contentDescription = null,
                                    tint = colors.accent,
                                    modifier = Modifier.align(Alignment.Center)
                                )
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = vid.title.ifBlank { vid.originalFilename },
                                color = colors.onBackground,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(Modifier.height(2.dp))
                            val durLabel = if (vid.durationMs > 0L) formatMusicTime(vid.durationMs) else s.t("Vídeo", "Video")
                            Text(
                                text = "${Formatter.formatFileSize(context, vid.fileSize)} • $durLabel",
                                color = colors.onSurfaceVariant,
                                fontSize = 12.sp
                            )
                        }
                        Box {
                            IconButton(onClick = { menuOpen = true }) {
                                Icon(Icons.Rounded.MoreHoriz, s.t("Opciones", "Options"), tint = colors.onSurfaceVariant, modifier = Modifier.size(19.dp))
                            }
                            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                                DropdownMenuItem(
                                    text = { Text(s.t("Reproducir", "Play")) },
                                    onClick = { menuOpen = false; onPlayVideo(vid) }
                                )
                                DropdownMenuItem(
                                    text = { Text(s.t("Renombrar", "Rename")) },
                                    onClick = {
                                        menuOpen = false
                                        renameTarget = vid
                                        renameText = vid.title.ifBlank { vid.originalFilename }
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(s.t("Guardar en dispositivo", "Save to device")) },
                                    onClick = { menuOpen = false; onExportVideoToDevice(vid) }
                                )
                                DropdownMenuItem(
                                    text = { Text(s.t("Mover a la bóveda", "Move to Vault")) },
                                    leadingIcon = {
                                        Icon(
                                            Icons.Rounded.Lock,
                                            contentDescription = null,
                                            tint = colors.accent,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    },
                                    onClick = {
                                        menuOpen = false
                                        inlineVaultPass = ""
                                        inlineVaultError = false
                                        inlineShowPass = false
                                        vaultTarget = vid
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(s.deleteWord, color = colors.accent) },
                                    onClick = { menuOpen = false; onDeleteVideos(setOf(vid.id)) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    renameTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            shape = RoundedCornerShape(16.dp),
            title = { Text(s.t("Renombrar vídeo", "Rename video"), fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = renameText,
                    onValueChange = { renameText = it },
                    label = { Text(s.t("Título", "Title")) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val clean = renameText.trim()
                        if (clean.isNotBlank()) onRenameVideo(target.id, clean)
                        renameTarget = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = colors.accent)
                ) {
                    Text(s.saveWord)
                }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) { Text(s.cancelWord) }
            }
        )
    }

    vaultTarget?.let { target ->
        AlertDialog(
            onDismissRequest = {
                vaultTarget = null
                inlineVaultPass = ""
                inlineVaultError = false
            },
            shape = RoundedCornerShape(16.dp),
            title = { Text(s.t("Mover a la bóveda", "Move to Vault"), fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        target.title.ifBlank { target.originalFilename },
                        color = colors.onSurfaceVariant,
                        fontSize = 13.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        s.t("Baúl Privado (Cifrado AES-256-GCM)", "Private Vault (AES-256-GCM Encrypted)"),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = colors.accent
                    )
                    when {
                        !vaultConfigured -> {
                            Surface(
                                color = colors.surfaceVariant,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(1.dp, colors.outline, RoundedCornerShape(12.dp))
                            ) {
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.padding(12.dp)
                                ) {
                                    Text(
                                        s.t(
                                            "El Baúl Privado aún no tiene contraseña configurada. Configúralo en Privado para cifrar y trasladar vídeos aquí.",
                                            "The Private Vault does not have a password set up yet. Configure it in Private to encrypt and move videos here."
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.onSurfaceVariant
                                    )
                                    OutlinedButton(
                                        onClick = {
                                            vaultTarget = null
                                            onGoToPrivateVault()
                                        },
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    ) {
                                        Icon(Icons.Rounded.Lock, null, tint = colors.accent, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(s.t("Configurar Privado", "Set up Private"))
                                    }
                                }
                            }
                        }

                        !vaultUnlocked -> {
                            Surface(
                                color = colors.surfaceVariant,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(1.dp, colors.accent.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                            ) {
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.padding(12.dp)
                                ) {
                                    Text(
                                        s.t(
                                            "Desbloquea el baúl privado para elegir carpeta privada de destino:",
                                            "Unlock the private vault to choose a destination folder:"
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.onSurfaceVariant
                                    )
                                    OutlinedTextField(
                                        value = inlineVaultPass,
                                        onValueChange = { inlineVaultPass = it; inlineVaultError = false },
                                        label = { Text(s.t("Contraseña privada", "Private password")) },
                                        singleLine = true,
                                        visualTransformation = if (inlineShowPass) VisualTransformation.None else PasswordVisualTransformation(),
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                                        trailingIcon = {
                                            IconButton(onClick = { inlineShowPass = !inlineShowPass }, modifier = Modifier.size(48.dp)) {
                                                Icon(
                                                    if (inlineShowPass) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                                    s.t("Mostrar/ocultar", "Show/hide")
                                                )
                                            }
                                        },
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    if (inlineVaultError) {
                                        Text(
                                            s.t("Contraseña incorrecta.", "Incorrect password."),
                                            color = colors.accent,
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                    }
                                    Button(
                                        onClick = {
                                            scope.launch {
                                                val ok = onUnlockVault(inlineVaultPass.toCharArray())
                                                if (!ok) inlineVaultError = true else inlineVaultPass = ""
                                            }
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = colors.accent),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 48.dp)
                                    ) {
                                        Icon(Icons.Rounded.Lock, null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(s.t("Desbloquear baúl", "Unlock vault"))
                                    }
                                }
                            }
                        }

                        else -> {
                            Surface(
                                color = colors.accent.copy(alpha = 0.14f),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .border(1.dp, colors.accent.copy(alpha = 0.35f), RoundedCornerShape(10.dp))
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        onMoveVideosToVault(setOf(target.id), null)
                                        vaultTarget = null
                                    }
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                                ) {
                                    Icon(Icons.Rounded.Shield, null, tint = colors.accent, modifier = Modifier.size(18.dp))
                                    Text(
                                        s.t("Baúl Privado (Raíz)", "Private Vault (Root)"),
                                        color = colors.onBackground,
                                        fontWeight = FontWeight.SemiBold,
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                }
                            }
                            vaultFolders.forEach { vf ->
                                Surface(
                                    color = colors.accent.copy(alpha = 0.10f),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .border(1.dp, colors.accent.copy(alpha = 0.25f), RoundedCornerShape(10.dp))
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable {
                                            onMoveVideosToVault(setOf(target.id), vf.id)
                                            vaultTarget = null
                                        }
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                                    ) {
                                        Icon(Icons.Rounded.Lock, null, tint = colors.accent, modifier = Modifier.size(18.dp))
                                        Text(
                                            "${s.tabPrivate} · ${vf.name}",
                                            color = colors.onBackground,
                                            style = MaterialTheme.typography.bodyMedium
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(
                    onClick = {
                        vaultTarget = null
                        inlineVaultPass = ""
                        inlineVaultError = false
                    }
                ) { Text(s.cancelWord) }
            }
        )
    }
}

// =============================================================================
// YOUTUBE MUSIC ACCOUNT OVERVIEW & WEBVIEW SIGN-IN DIALOGS
// =============================================================================

@Composable
private fun YtmAccountOverviewDialog(
    session: YtmAccountSession,
    channels: List<YtmChannelOption> = emptyList(),
    colors: KuroMusicColors,
    isSyncing: Boolean,
    onSelectChannel: (YtmChannelOption) -> Unit = {},
    onSyncNow: () -> Unit,
    onSwitchAccount: () -> Unit,
    onSignOut: () -> Unit,
    onDismiss: () -> Unit
) {
    val s = LocalKuroStrings.current
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(16.dp),
        containerColor = colors.surface,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (session.avatarUrl.isNotBlank()) {
                    AsyncImage(
                        model = session.avatarUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .border(1.dp, KuroMusicAccentRed, CircleShape)
                    )
                } else {
                    Icon(Icons.Rounded.AccountCircle, null, tint = KuroMusicAccentRed, modifier = Modifier.size(44.dp))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = session.accountName.ifBlank { "YouTube Music" },
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp,
                        color = colors.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val meta = listOf(session.accountHandle, session.accountEmail)
                        .filter { it.isNotBlank() }
                        .joinToString(" · ")
                    if (meta.isNotBlank()) {
                        Text(
                            text = meta,
                            fontSize = 12.sp,
                            color = colors.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = s.t(
                        "Tu sesión está cifrada localmente en este dispositivo para cargar tus Me Gusta, playlists, álbumes e historial en Kuro Music.",
                        "Your session is encrypted locally on this device to load your likes, playlists, albums, and history in Kuro Music."
                    ),
                    fontSize = 13.sp,
                    color = colors.onSurfaceVariant
                )
                if (channels.size > 1) {
                    Text(
                        text = s.t("Canales disponibles", "Available channels"),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onBackground
                    )
                    channels.take(4).forEach { ch ->
                        OutlinedButton(
                            onClick = { onSelectChannel(ch) },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text(
                                text = if (ch.isSelected) s.t("${ch.name} (Activo)", "${ch.name} (Active)") else ch.name,
                                color = if (ch.isSelected) KuroMusicAccentRed else colors.onBackground,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                OutlinedButton(
                    onClick = onSyncNow,
                    enabled = !isSyncing,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Rounded.Sync, null, tint = KuroMusicAccentRed, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(s.t("Sincronizar biblioteca ahora", "Sync library now"), color = colors.onBackground)
                }
                OutlinedButton(
                    onClick = onSwitchAccount,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Rounded.Person, null, tint = colors.onBackground, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(s.t("Cambiar de cuenta", "Switch account"), color = colors.onBackground)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onSignOut,
                colors = ButtonDefaults.buttonColors(containerColor = KuroMusicAccentRed)
            ) {
                Icon(Icons.Rounded.Logout, null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(s.t("Cerrar sesión", "Sign out"))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(s.closeWord, color = colors.onSurfaceVariant)
            }
        }
    )
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun YtmSignInWebViewDialog(
    colors: KuroMusicColors,
    onSessionCaptured: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val s = LocalKuroStrings.current
    val context = LocalContext.current
    var isLoading by remember { mutableStateOf(true) }
    var statusText by remember { mutableStateOf(s.t("Inicia sesión con tu cuenta de Google…", "Sign in with your Google account…")) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var captured by remember { mutableStateOf(false) }

    fun collectAndCheckYtmCookies(forceFeedback: Boolean) {
        if (captured) return
        val cm = CookieManager.getInstance()
        runCatching { cm.flush() }
        val merged = YtmAccountManager.mergeCookieStrings(
            runCatching { cm.getCookie("https://music.youtube.com/") }.getOrNull(),
            runCatching { cm.getCookie("https://www.youtube.com/") }.getOrNull(),
            runCatching { cm.getCookie("https://youtube.com/") }.getOrNull()
        )
        if (YtmAccountManager.hasAuthCookies(merged)) {
            val view = webViewRef
            if (view != null) {
                val probeJs = """
                    (function(){
                      try {
                        var d = window.ytcfg && window.ytcfg.data_;
                        if (!d) return '';
                        return JSON.stringify({
                          loggedIn: !!d.LOGGED_IN,
                          dataSyncId: d.DATASYNC_ID || '',
                          pageId: d.DELEGATED_SESSION_ID || '',
                          sessionIndex: d.SESSION_INDEX || '0',
                          visitorData: d.VISITOR_DATA || '',
                          clientVersion: d.INNERTUBE_CLIENT_VERSION || ''
                        });
                      } catch(e) { return ''; }
                    })();
                """.trimIndent()
                runCatching {
                    view.evaluateJavascript(probeJs) { rawResult ->
                        if (captured) return@evaluateJavascript
                        captured = true
                        runCatching {
                            val cleanJson = rawResult
                                ?.removeSurrounding("\"")
                                ?.replace("\\\"", "\"")
                                ?.replace("\\\\", "\\")
                                .orEmpty()
                            if (cleanJson.startsWith("{")) {
                                val obj = org.json.JSONObject(cleanJson)
                                val pageId = obj.optString("pageId").takeIf { it.isNotBlank() }
                                val ds = pageId ?: normalizeDataSyncId(obj.optString("dataSyncId"))
                                val authUser = obj.optString("sessionIndex").takeIf { it.isNotBlank() }
                                val vd = obj.optString("visitorData").takeIf { it.isNotBlank() }
                                val cver = obj.optString("clientVersion").takeIf { it.isNotBlank() }
                                BitChordInnertube.adoptSessionScope(ds, pageId, authUser, vd, cver)
                            }
                        }
                        onSessionCaptured(merged)
                    }
                    return
                }
            }
            captured = true
            onSessionCaptured(merged)
        } else if (forceFeedback) {
            statusText = s.t(
                "Aún no se detecta la sesión completa. Termina el acceso en Google y vuelve a pulsar «Listo».",
                "Full session not detected yet. Finish Google sign-in and tap 'Done' again."
            )
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            runCatching {
                webViewRef?.stopLoading()
                webViewRef?.removeAllViews()
                webViewRef?.destroy()
            }
            webViewRef = null
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = colors.background,
            shape = RoundedCornerShape(0.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(colors.surface)
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, s.closeWord, tint = colors.onBackground)
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = s.t("Iniciar sesión en YouTube Music", "Sign in to YouTube Music"),
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = colors.onBackground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = statusText,
                            fontSize = 11.sp,
                            color = colors.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    TextButton(onClick = { collectAndCheckYtmCookies(forceFeedback = true) }) {
                        Text(s.t("Listo", "Done"), color = KuroMusicAccentRed, fontWeight = FontWeight.Bold)
                    }
                }
                if (isLoading) {
                    LinearProgressIndicator(
                        color = KuroMusicAccentRed,
                        trackColor = colors.surfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .clip(RoundedCornerShape(4.dp))
                    )
                }
                AndroidView(
                    factory = { ctx ->
                        WebView(ctx).apply {
                            val cm = CookieManager.getInstance()
                            cm.setAcceptCookie(true)
                            cm.setAcceptThirdPartyCookies(this, true)
                            settings.apply {
                                javaScriptEnabled = true
                                domStorageEnabled = true
                                databaseEnabled = true
                                loadsImagesAutomatically = true
                                mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                                useWideViewPort = true
                                loadWithOverviewMode = true
                                allowFileAccess = false
                                allowContentAccess = false
                                javaScriptCanOpenWindowsAutomatically = false
                                setSupportMultipleWindows(false)
                                userAgentString = HiddenWebViewHost.resolveBrowserUserAgent(ctx)
                            }
                            webChromeClient = WebChromeClient()
                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(
                                    view: WebView?,
                                    request: WebResourceRequest?
                                ): Boolean {
                                    val scheme = request?.url?.scheme?.lowercase(Locale.ROOT).orEmpty()
                                    return scheme != "http" && scheme != "https"
                                }

                                override fun onPageFinished(view: WebView?, url: String?) {
                                    isLoading = false
                                    val u = url.orEmpty()
                                    val host = runCatching { android.net.Uri.parse(u).host?.lowercase(Locale.ROOT) }.getOrNull().orEmpty()
                                    if (host == "music.youtube.com" || host.endsWith(".music.youtube.com")) {
                                        statusText = s.t("Verificando sesión de YouTube Music…", "Verifying YouTube Music session…")
                                        collectAndCheckYtmCookies(forceFeedback = false)
                                    } else if (host.contains("youtube.com")) {
                                        collectAndCheckYtmCookies(forceFeedback = false)
                                    } else {
                                        statusText = s.t("Completa tu inicio de sesión con Google", "Complete your Google sign-in")
                                    }
                                }
                            }
                            webViewRef = this
                            val hlParam = if (s.isEnglish) "en" else "es"
                            loadUrl("https://accounts.google.com/ServiceLogin?service=youtube&uilel=3&passive=true&continue=https%3A%2F%2Fmusic.youtube.com%2F&hl=$hlParam")
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                )
            }
        }
    }
}

