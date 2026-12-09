package com.example.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.KuroDatabase
import com.example.data.local.SettingsDataStore
import com.example.data.model.AppSettings
import com.example.data.model.BackupCustomOptions
import com.example.data.model.BackupScope
import com.example.data.model.Bookmark
import com.example.data.model.Collection
import com.example.data.model.ExtractedWebImage
import com.example.data.model.ImportItemStatus
import com.example.data.model.ImportQueueItem
import com.example.data.model.MangaItem
import com.example.data.model.ReadingDirection
import com.example.data.model.ReaderSettings
import com.example.data.model.Series
import com.example.data.model.SortOption
import com.example.data.model.StorageType
import com.example.data.model.SupportedFormat
import com.example.data.model.ViewMode
import com.example.data.model.BackupExportFormat
import com.example.data.model.DuplicateConflictResolution
import com.example.data.model.ExtractedNovelChapter
import com.example.data.model.StagedWebChapter
import com.example.data.model.WebBookmark
import com.example.data.model.WebCaptureDraft
import com.example.data.model.WebNovelDraft
import com.example.data.parser.FileParserService
import com.example.data.repository.BackupInspection
import com.example.data.repository.FileDiagnosticsReport
import com.example.data.repository.KuroRepository
import com.example.data.repository.RestoreSummary
import com.example.data.repository.StorageUsageStats
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

enum class NavTab(val label: String) {
    HOME("Inicio"),
    LIBRARY("Biblioteca"),
    WEB("Web"),
    SERIES("Series"),
    COLLECTIONS("Colecciones"),
    HISTORY("Historial"),
    SETTINGS("Ajustes")
}

data class KuroUiState(
    val currentTab: NavTab = NavTab.HOME,
    val isLoading: Boolean = true,
    val showOnboarding: Boolean = false,
    val selectedSeriesId: String? = null,
    val selectedCollectionId: String? = null,
    // Reader
    val activeReaderManga: MangaItem? = null,
    val readerStartPage: Int = 1,
    // Web Browser & Capture
    val webCurrentUrl: String? = null,
    val webCaptureDraft: WebCaptureDraft? = null,
    val stagedWebChapters: List<StagedWebChapter> = emptyList(),
    val stagedMangaTitle: String = "",
    val stagedMangaAuthor: String = "",
    val stagedMangaDirection: ReadingDirection? = null,
    val stagedMangaSeriesId: String? = null,
    val webNovelDraft: WebNovelDraft? = null,
    val stagedNovelChapters: List<ExtractedNovelChapter> = emptyList(),
    val stagedNovelTitle: String = "",
    val stagedNovelAuthor: String = "",
    val stagedNovelSummary: String = "",
    val stagedNovelSourceUrl: String = "",
    val stagedNovelSeriesId: String? = null,
    val isCreatingWebManga: Boolean = false,
    val webCreateProgress: Pair<Int, Int>? = null,
    val adGuardBlockedCount: Int = 0,
    // Modals
    val selectedDetailsMangaId: String? = null,
    val isImportOpen: Boolean = false,
    val importTargetSeriesId: String? = null,
    val editingMangaId: String? = null,
    val collectionTargetMangaId: String? = null,
    val deleteTargetMangaId: String? = null,
    val chapterManagerMangaId: String? = null,
    // Import queue
    val importQueue: List<ImportQueueItem> = emptyList(),
    val isImporting: Boolean = false,
    // Filters
    val searchQuery: String = "",
    val showFilters: Boolean = false,
    val formatFilter: String = "all",
    val statusFilter: String = "all",
    val storageFilter: String = "all",
    // Tools & Feedback
    val storageStats: StorageUsageStats = StorageUsageStats(),
    val diagnosticsReport: FileDiagnosticsReport? = null,
    val isDiagnosing: Boolean = false,
    val backupProgressText: String? = null,
    val pendingRestoreInspection: BackupInspection? = null,
    val restoreSummary: RestoreSummary? = null,
    val relinkTargetMangaId: String? = null,
    val snackbarMessage: String? = null
)

class KuroViewModel(application: Application) : AndroidViewModel(application) {
    private val db = KuroDatabase.getInstance(application)
    private val settingsStore = SettingsDataStore(application)
    val repository = KuroRepository(application, db, settingsStore)

    private val _uiState = MutableStateFlow(KuroUiState())
    val uiState: StateFlow<KuroUiState> = _uiState.asStateFlow()

    private val tabHistory = ArrayDeque<NavTab>()

    val mangas: StateFlow<List<MangaItem>> = repository.mangasFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val seriesList: StateFlow<List<Series>> = repository.seriesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val collections: StateFlow<List<Collection>> = repository.collectionsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val settings: StateFlow<AppSettings> = repository.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AppSettings())

    val filteredMangas: StateFlow<List<MangaItem>> = combine(
        mangas,
        _uiState,
        settings
    ) { list, ui, appSettings ->
        val q = ui.searchQuery.trim().lowercase()
        val filtered = list.filter { m ->
            val matchesSearch = q.isEmpty() ||
                m.title.lowercase().contains(q) ||
                m.author.lowercase().contains(q) ||
                m.genre.lowercase().contains(q) ||
                m.tags.any { it.lowercase().contains(q) }
            val matchesFormat = ui.formatFilter == "all" || m.format.ext == ui.formatFilter
            val matchesStatus = ui.statusFilter == "all" || when (ui.statusFilter) {
                "reading" -> m.status == com.example.data.model.ReadingStatus.READING
                "completed" -> m.status == com.example.data.model.ReadingStatus.COMPLETED
                "plan_to_read" -> m.status == com.example.data.model.ReadingStatus.PLAN_TO_READ
                "on_hold" -> m.status == com.example.data.model.ReadingStatus.ON_HOLD
                "dropped" -> m.status == com.example.data.model.ReadingStatus.DROPPED
                "favorites" -> m.isFavorite
                else -> true
            }
            val matchesStorage = ui.storageFilter == "all" || when (ui.storageFilter) {
                "internal" -> m.storageType == StorageType.INTERNAL
                "reference" -> m.storageType == StorageType.REFERENCE
                "unavailable" -> !m.isAvailable
                else -> true
            }
            matchesSearch && matchesFormat && matchesStatus && matchesStorage
        }

        val sorted = when (appSettings.sortBy) {
            SortOption.TITLE -> filtered.sortedBy { it.title.lowercase() }
            SortOption.AUTHOR -> filtered.sortedBy { it.author.lowercase() }
            SortOption.DATE_ADDED -> filtered.sortedBy { it.addedDate }
            SortOption.PROGRESS -> filtered.sortedBy { it.progressPercent }
            SortOption.MANUAL -> filtered.sortedBy { it.orderIndex ?: Int.MAX_VALUE }
            SortOption.LAST_READ -> filtered.sortedBy { maxOf(it.lastReadDate, it.addedDate) }
        }
        if (appSettings.sortOrder == "desc" && appSettings.sortBy != SortOption.TITLE && appSettings.sortBy != SortOption.AUTHOR) {
            sorted.reversed()
        } else {
            sorted
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    init {
        viewModelScope.launch {
            repository.initializeIfFresh()
            val onboardingDone = settingsStore.isOnboardingCompleted()
            refreshStorageStats()
            _uiState.update { it.copy(isLoading = false, showOnboarding = !onboardingDone) }
        }
    }

    fun completeOnboarding() {
        viewModelScope.launch {
            settingsStore.setOnboardingCompleted(true)
            _uiState.update { it.copy(showOnboarding = false) }
        }
    }

    fun replayOnboarding() {
        _uiState.update { it.copy(showOnboarding = true) }
    }

    fun navigateToTab(tab: NavTab) {
        val current = _uiState.value.currentTab
        if (current != tab) {
            tabHistory.addLast(current)
            _uiState.update {
                it.copy(
                    currentTab = tab,
                    selectedSeriesId = if (tab != NavTab.SERIES) null else it.selectedSeriesId,
                    selectedCollectionId = if (tab != NavTab.COLLECTIONS) null else it.selectedCollectionId
                )
            }
        }
    }

    fun handleBackPressed(): Boolean {
        val st = _uiState.value
        if (st.activeReaderManga != null) {
            closeReader(st.activeReaderManga.currentPage)
            return true
        }
        if (st.webNovelDraft != null) {
            _uiState.update { it.copy(webNovelDraft = null) }
            return true
        }
        if (st.webCaptureDraft != null) {
            _uiState.update { it.copy(webCaptureDraft = null) }
            return true
        }
        if (st.chapterManagerMangaId != null) {
            _uiState.update { it.copy(chapterManagerMangaId = null) }
            return true
        }
        if (st.isImportOpen) {
            _uiState.update { it.copy(isImportOpen = false, importTargetSeriesId = null) }
            return true
        }
        if (st.editingMangaId != null) {
            _uiState.update { it.copy(editingMangaId = null) }
            return true
        }
        if (st.collectionTargetMangaId != null) {
            _uiState.update { it.copy(collectionTargetMangaId = null) }
            return true
        }
        if (st.deleteTargetMangaId != null) {
            _uiState.update { it.copy(deleteTargetMangaId = null) }
            return true
        }
        if (st.selectedDetailsMangaId != null) {
            _uiState.update { it.copy(selectedDetailsMangaId = null) }
            return true
        }
        if (st.diagnosticsReport != null) {
            _uiState.update { it.copy(diagnosticsReport = null) }
            return true
        }
        if (st.pendingRestoreInspection != null) {
            _uiState.update { it.copy(pendingRestoreInspection = null) }
            return true
        }
        if (st.currentTab == NavTab.SERIES && st.selectedSeriesId != null) {
            _uiState.update { it.copy(selectedSeriesId = null) }
            return true
        }
        if (st.currentTab == NavTab.COLLECTIONS && st.selectedCollectionId != null) {
            _uiState.update { it.copy(selectedCollectionId = null) }
            return true
        }
        val prev = if (tabHistory.isNotEmpty()) tabHistory.removeLast() else null
        if (prev != null) {
            _uiState.update { it.copy(currentTab = prev) }
            return true
        }
        if (st.currentTab != NavTab.HOME) {
            _uiState.update { it.copy(currentTab = NavTab.HOME) }
            return true
        }
        return false
    }

    // Filters & Sorting
    fun setSearchQuery(q: String) = _uiState.update { it.copy(searchQuery = q) }
    fun toggleFiltersVisible() = _uiState.update { it.copy(showFilters = !it.showFilters) }
    fun setFormatFilter(f: String) = _uiState.update { it.copy(formatFilter = f) }
    fun setStatusFilter(s: String) = _uiState.update { it.copy(statusFilter = s) }
    fun setStorageFilter(s: String) = _uiState.update { it.copy(storageFilter = s) }
    fun clearFilters() = _uiState.update {
        it.copy(searchQuery = "", formatFilter = "all", statusFilter = "all", storageFilter = "all")
    }

    fun setViewMode(mode: ViewMode) {
        viewModelScope.launch {
            repository.updateSettings { it.copy(libraryViewMode = mode) }
        }
    }

    fun setSortOption(option: SortOption) {
        viewModelScope.launch {
            repository.updateSettings { it.copy(sortBy = option) }
        }
    }

    // Selection & Modals
    fun selectSeries(id: String?) = _uiState.update { it.copy(selectedSeriesId = id) }
    fun selectCollection(id: String?) = _uiState.update { it.copy(selectedCollectionId = id) }
    fun openDetails(mangaId: String?) = _uiState.update { it.copy(selectedDetailsMangaId = mangaId) }
    fun openImportModal(targetSeriesId: String? = null) = _uiState.update {
        it.copy(isImportOpen = true, importTargetSeriesId = targetSeriesId)
    }
    fun closeImportModal() = _uiState.update {
        it.copy(isImportOpen = false, importTargetSeriesId = null, importQueue = emptyList())
    }
    fun openEditModal(mangaId: String?) = _uiState.update { it.copy(editingMangaId = mangaId) }
    fun openCollectionAssignModal(mangaId: String?) = _uiState.update { it.copy(collectionTargetMangaId = mangaId) }
    fun openDeleteModal(mangaId: String?) = _uiState.update { it.copy(deleteTargetMangaId = mangaId) }
    fun openChapterManager(mangaId: String?) = _uiState.update { it.copy(chapterManagerMangaId = mangaId) }
    fun setRelinkTarget(mangaId: String?) = _uiState.update { it.copy(relinkTargetMangaId = mangaId) }

    // Reading
    fun openMangaReader(manga: MangaItem, startPage: Int? = null) {
        viewModelScope.launch {
            val isAvail = repository.checkFileAvailability(manga.id)
            val refreshed = mangas.value.firstOrNull { it.id == manga.id } ?: manga.copy(isAvailable = isAvail)
            val page = (startPage ?: refreshed.currentPage).coerceIn(1, refreshed.pageCount.coerceAtLeast(1))
            val updated = refreshed.copy(lastReadDate = System.currentTimeMillis(), isAvailable = isAvail)
            repository.saveManga(updated)
            _uiState.update {
                it.copy(
                    activeReaderManga = updated,
                    readerStartPage = page,
                    selectedDetailsMangaId = null
                )
            }
        }
    }

    fun closeReader(lastPage: Int, scrollPos: Int = 0) {
        val active = _uiState.value.activeReaderManga ?: return
        viewModelScope.launch {
            repository.updateMangaProgress(active.id, lastPage, scrollPos)
            _uiState.update { it.copy(activeReaderManga = null) }
        }
    }

    fun saveReaderPageProgress(mangaId: String, page: Int, scrollPos: Int = 0) {
        viewModelScope.launch {
            repository.updateMangaProgress(mangaId, page, scrollPos)
            _uiState.update { state ->
                val cur = state.activeReaderManga
                if (cur != null && cur.id == mangaId) {
                    state.copy(activeReaderManga = cur.copy(currentPage = page, scrollPosition = scrollPos))
                } else state
            }
        }
    }

    // Library mutations
    fun toggleFavorite(manga: MangaItem) {
        viewModelScope.launch { repository.toggleFavorite(manga) }
    }

    fun toggleReadStatus(manga: MangaItem) {
        viewModelScope.launch { repository.toggleReadStatus(manga) }
    }

    fun saveManga(manga: MangaItem) {
        viewModelScope.launch {
            repository.saveManga(manga)
            _uiState.update { state ->
                val active = state.activeReaderManga
                if (active?.id == manga.id) state.copy(activeReaderManga = manga) else state
            }
        }
    }

    fun updateCoverFromUri(manga: MangaItem, uri: Uri) {
        viewModelScope.launch {
            runCatching {
                val path = FileParserService.copyCoverImageUri(getApplication(), manga.id, uri)
                repository.saveManga(manga.copy(coverPath = path))
                showSnackbar("Portada actualizada")
            }.onFailure {
                showSnackbar("No se pudo actualizar la portada: ${it.message}")
            }
        }
    }

    fun deleteManga(mangaId: String, internalOnly: Boolean) {
        viewModelScope.launch {
            repository.deleteManga(mangaId, internalOnly)
            refreshStorageStats()
            _uiState.update {
                it.copy(
                    deleteTargetMangaId = null,
                    selectedDetailsMangaId = if (it.selectedDetailsMangaId == mangaId) null else it.selectedDetailsMangaId,
                    snackbarMessage = if (internalOnly) "Copia interna eliminada; el título pasó a referencia" else "Título eliminado de la biblioteca"
                )
            }
        }
    }

    fun importUris(uris: List<Uri>, strategy: StorageType) {
        if (uris.isEmpty()) return
        val targetSeries = _uiState.value.importTargetSeriesId
        viewModelScope.launch {
            val ctx = getApplication<Application>()
            val queue = uris.map { uri ->
                val (name, size) = FileParserService.queryUriDisplayNameAndSize(ctx, uri)
                ImportQueueItem(
                    id = UUID.randomUUID().toString(),
                    fileName = name,
                    fileSize = size,
                    format = FileParserService.getFormatFromFilename(name),
                    status = ImportItemStatus.PENDING,
                    storageType = strategy
                )
            }
            _uiState.update { it.copy(isImporting = true, importQueue = queue) }

            var successCount = 0
            uris.forEachIndexed { idx, uri ->
                val qId = queue[idx].id
                _uiState.update { st ->
                    st.copy(importQueue = st.importQueue.map {
                        if (it.id == qId) it.copy(status = ImportItemStatus.PROCESSING, progress = 40) else it
                    })
                }
                val res = runCatching {
                    repository.importFromUri(uri, strategy, targetSeries)
                }
                _uiState.update { st ->
                    st.copy(importQueue = st.importQueue.map {
                        if (it.id == qId) {
                            if (res.isSuccess) {
                                successCount++
                                it.copy(status = ImportItemStatus.SUCCESS, progress = 100)
                            } else {
                                it.copy(
                                    status = ImportItemStatus.ERROR,
                                    error = res.exceptionOrNull()?.message ?: "Error al importar archivo"
                                )
                            }
                        } else it
                    })
                }
            }
            refreshStorageStats()
            _uiState.update {
                it.copy(
                    isImporting = false,
                    snackbarMessage = if (successCount > 0) "$successCount archivo(s) importado(s)" else "No se pudieron importar los archivos"
                )
            }
        }
    }

    fun importFolderUri(treeUri: Uri, strategy: StorageType) {
        val targetSeries = _uiState.value.importTargetSeriesId
        viewModelScope.launch {
            val qId = UUID.randomUUID().toString()
            _uiState.update {
                it.copy(
                    isImporting = true,
                    importQueue = listOf(
                        ImportQueueItem(
                            id = qId,
                            fileName = "Carpeta de imágenes",
                            fileSize = 0L,
                            format = SupportedFormat.FOLDER,
                            status = ImportItemStatus.PROCESSING,
                            progress = 50,
                            storageType = strategy
                        )
                    )
                )
            }
            val res = runCatching { repository.importFolderFromUri(treeUri, strategy, targetSeries) }
            refreshStorageStats()
            _uiState.update { st ->
                st.copy(
                    isImporting = false,
                    importQueue = st.importQueue.map {
                        if (res.isSuccess) it.copy(status = ImportItemStatus.SUCCESS, progress = 100, fileName = res.getOrNull()?.title ?: it.fileName)
                        else it.copy(status = ImportItemStatus.ERROR, error = res.exceptionOrNull()?.message)
                    },
                    snackbarMessage = if (res.isSuccess) "Carpeta importada correctamente" else res.exceptionOrNull()?.message
                )
            }
        }
    }

    fun convertReferenceToInternal(mangaId: String, uri: Uri) {
        viewModelScope.launch {
            runCatching {
                val updated = repository.convertReferenceToInternal(mangaId, uri)
                refreshStorageStats()
                _uiState.update { st ->
                    val active = st.activeReaderManga
                    st.copy(
                        activeReaderManga = if (active?.id == mangaId) updated else active,
                        snackbarMessage = "Copia interna guardada correctamente"
                    )
                }
            }.onFailure {
                showSnackbar(it.message ?: "No se pudo copiar el archivo")
            }
        }
    }

    fun relinkReferenceFile(mangaId: String, uri: Uri) {
        viewModelScope.launch {
            runCatching {
                val updated = repository.relinkReferenceFile(mangaId, uri)
                refreshStorageStats()
                _uiState.update { st ->
                    val active = st.activeReaderManga
                    st.copy(
                        relinkTargetMangaId = null,
                        activeReaderManga = if (active?.id == mangaId) updated else active,
                        snackbarMessage = "Archivo original re-vinculado"
                    )
                }
                if (_uiState.value.diagnosticsReport != null) {
                    runDiagnostics()
                }
            }.onFailure {
                showSnackbar(it.message ?: "No se pudo vincular el archivo")
            }
        }
    }

    // Bookmarks
    fun observeBookmarks(mangaId: String): Flow<List<Bookmark>> = repository.observeBookmarks(mangaId)

    fun addBookmark(mangaId: String, pageNumber: Int, note: String? = null) {
        viewModelScope.launch {
            repository.saveBookmark(
                Bookmark(
                    id = "bm_${System.currentTimeMillis()}",
                    mangaId = mangaId,
                    pageNumber = pageNumber,
                    note = note
                )
            )
            showSnackbar("Marcador guardado en página $pageNumber")
        }
    }

    fun deleteBookmark(id: String) {
        viewModelScope.launch { repository.deleteBookmark(id) }
    }

    // Series
    fun saveSeries(series: Series) {
        viewModelScope.launch {
            repository.saveSeries(series)
            showSnackbar("Serie guardada")
        }
    }

    fun deleteSeries(seriesId: String) {
        viewModelScope.launch {
            repository.deleteSeries(seriesId)
            _uiState.update {
                it.copy(
                    selectedSeriesId = if (it.selectedSeriesId == seriesId) null else it.selectedSeriesId,
                    snackbarMessage = "Serie eliminada (los tomos permanecen en la biblioteca)"
                )
            }
        }
    }

    fun addTomeToSeries(seriesId: String, mangaId: String, volumeNumber: Int? = null, volumeLabel: String? = null) {
        viewModelScope.launch {
            repository.addTomeToSeries(seriesId, mangaId, volumeNumber, volumeLabel)
        }
    }

    fun removeTomeFromSeries(mangaId: String) {
        viewModelScope.launch {
            repository.removeTomeFromSeries(mangaId)
            showSnackbar("Tomo quitado de la serie")
        }
    }

    fun reorderSeriesTomes(seriesId: String, orderedIds: List<String>) {
        viewModelScope.launch {
            repository.reorderSeriesTomes(seriesId, orderedIds)
        }
    }

    fun updateTomeMetadata(manga: MangaItem, volumeNumber: Int?, volumeLabel: String?, title: String) {
        viewModelScope.launch {
            repository.saveManga(
                manga.copy(
                    title = title.ifBlank { manga.title },
                    volumeNumber = volumeNumber,
                    volumeLabel = volumeLabel?.takeIf { it.isNotBlank() }
                )
            )
        }
    }

    // Collections
    fun saveCollection(col: Collection) {
        viewModelScope.launch {
            repository.saveCollection(col)
            showSnackbar("Colección guardada")
        }
    }

    fun deleteCollection(id: String) {
        viewModelScope.launch {
            repository.deleteCollection(id)
            _uiState.update {
                it.copy(
                    selectedCollectionId = if (it.selectedCollectionId == id) null else it.selectedCollectionId,
                    snackbarMessage = "Colección eliminada"
                )
            }
        }
    }

    fun updateMangaCollections(manga: MangaItem, collectionIds: List<String>) {
        viewModelScope.launch {
            repository.saveManga(manga.copy(collections = collectionIds))
            showSnackbar("Colecciones actualizadas")
        }
    }

    // Settings & Maintenance
    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        viewModelScope.launch {
            repository.updateSettings(transform)
        }
    }

    fun updateReaderSettings(transform: (ReaderSettings) -> ReaderSettings) {
        viewModelScope.launch {
            repository.updateSettings { it.copy(readerSettings = transform(it.readerSettings)) }
        }
    }

    fun clearAllData() {
        viewModelScope.launch {
            repository.clearAllData()
            refreshStorageStats()
            _uiState.update {
                it.copy(
                    selectedSeriesId = null,
                    selectedCollectionId = null,
                    snackbarMessage = "Biblioteca restablecida"
                )
            }
        }
    }

    fun refreshStorageStats() {
        viewModelScope.launch {
            val stats = repository.getStorageUsage()
            _uiState.update { it.copy(storageStats = stats) }
        }
    }

    fun runDiagnostics() {
        viewModelScope.launch {
            _uiState.update { it.copy(isDiagnosing = true) }
            val report = repository.diagnoseAllFiles()
            _uiState.update { it.copy(isDiagnosing = false, diagnosticsReport = report) }
        }
    }

    fun clearDiagnostics() = _uiState.update { it.copy(diagnosticsReport = null) }

    fun freeInternalCopies(mangaIds: Set<String>) {
        viewModelScope.launch {
            val (count, freedBytes) = repository.freeInternalCopies(mangaIds)
            refreshStorageStats()
            val mb = String.format("%.1f MB", freedBytes / (1024f * 1024f))
            showSnackbar("$count copia(s) liberada(s) ($mb recuperados)")
        }
    }

    // Backup & Restore
    fun exportJsonBackup(uri: Uri, scope: BackupScope, custom: BackupCustomOptions = BackupCustomOptions()) {
        viewModelScope.launch {
            _uiState.update { it.copy(backupProgressText = "Generando archivo de respaldo JSON...") }
            runCatching {
                repository.exportBackupJsonToUri(uri, scope, custom)
            }.onSuccess {
                _uiState.update { it.copy(backupProgressText = null, snackbarMessage = "Respaldo JSON exportado correctamente") }
            }.onFailure { err ->
                _uiState.update { it.copy(backupProgressText = null, snackbarMessage = "Error al exportar: ${err.message}") }
            }
        }
    }

    fun exportZipBackup(uri: Uri) {
        viewModelScope.launch {
            _uiState.update { it.copy(backupProgressText = "Preparando copia de seguridad completa (.zip)...") }
            runCatching {
                repository.exportFullZipToUri(uri) { msg ->
                    _uiState.update { it.copy(backupProgressText = msg) }
                }
            }.onSuccess {
                _uiState.update { it.copy(backupProgressText = null, snackbarMessage = "Copia ZIP completa exportada") }
            }.onFailure { err ->
                _uiState.update { it.copy(backupProgressText = null, snackbarMessage = "Error al exportar ZIP: ${err.message}") }
            }
        }
    }

    fun exportSelectiveSingle(uri: Uri, selectedIds: Set<String>, format: BackupExportFormat) {
        viewModelScope.launch {
            _uiState.update { it.copy(backupProgressText = "Preparando exportación (${format.ext.uppercase()})...") }
            runCatching {
                repository.exportSelectiveToUri(uri, selectedIds, format) { msg ->
                    _uiState.update { it.copy(backupProgressText = msg) }
                }
            }.onSuccess {
                _uiState.update {
                    it.copy(
                        backupProgressText = null,
                        snackbarMessage = "Exportación .${format.ext} guardada en almacenamiento externo"
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        backupProgressText = null,
                        snackbarMessage = "Error al exportar .${format.ext}: ${err.message}"
                    )
                }
            }
        }
    }

    fun exportSelectiveTree(treeUri: Uri, selectedIds: Set<String>, format: BackupExportFormat) {
        viewModelScope.launch {
            _uiState.update { it.copy(backupProgressText = "Exportando ${selectedIds.size} archivo(s)...") }
            runCatching {
                repository.exportSelectiveMultipleToTreeUri(treeUri, selectedIds, format) { msg ->
                    _uiState.update { it.copy(backupProgressText = msg) }
                }
            }.onSuccess { count ->
                _uiState.update {
                    it.copy(
                        backupProgressText = null,
                        snackbarMessage = "$count archivo(s) .${format.ext} exportados a la carpeta elegida"
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        backupProgressText = null,
                        snackbarMessage = "Error al exportar carpeta: ${err.message}"
                    )
                }
            }
        }
    }

    fun inspectRestoreFile(uri: Uri) {
        viewModelScope.launch {
            _uiState.update { it.copy(backupProgressText = "Analizando respaldo...") }
            runCatching {
                repository.inspectBackupUri(uri)
            }.onSuccess { inspection ->
                _uiState.update { it.copy(backupProgressText = null, pendingRestoreInspection = inspection) }
            }.onFailure { err ->
                _uiState.update { it.copy(backupProgressText = null, snackbarMessage = err.message ?: "Archivo de respaldo inválido") }
            }
        }
    }

    fun clearRestoreInspection() = _uiState.update { it.copy(pendingRestoreInspection = null) }

    fun applyRestore(overwrite: Boolean) {
        applyRestoreWithResolution(
            resolution = if (overwrite) DuplicateConflictResolution.OVERWRITE_EXISTING else DuplicateConflictResolution.SKIP_DUPLICATES,
            clearLibraryFirst = overwrite
        )
    }

    fun applyRestoreWithResolution(
        resolution: DuplicateConflictResolution,
        clearLibraryFirst: Boolean = false
    ) {
        val inspection = _uiState.value.pendingRestoreInspection ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(pendingRestoreInspection = null, backupProgressText = "Restaurando datos...") }
            runCatching {
                repository.applyRestoreWithResolution(inspection, resolution, clearLibraryFirst) { msg ->
                    _uiState.update { it.copy(backupProgressText = msg) }
                }
            }.onSuccess { summary ->
                refreshStorageStats()
                _uiState.update {
                    it.copy(
                        backupProgressText = null,
                        restoreSummary = summary,
                        snackbarMessage = "Restauración completada: ${summary.mangasRestored} títulos"
                    )
                }
            }.onFailure { err ->
                _uiState.update { it.copy(backupProgressText = null, snackbarMessage = "Error al restaurar: ${err.message}") }
            }
        }
    }

    fun dismissRestoreSummary() = _uiState.update { it.copy(restoreSummary = null) }

    // Web Browser & Multi-Chapter Image Capture
    fun openWebUrl(url: String?) = _uiState.update { it.copy(webCurrentUrl = url) }

    fun incrementAdGuardBlocked() = _uiState.update { it.copy(adGuardBlockedCount = it.adGuardBlockedCount + 1) }

    fun resetAdGuardBlocked() = _uiState.update { it.copy(adGuardBlockedCount = 0) }

    fun openWebCaptureDraft(draft: WebCaptureDraft) {
        _uiState.update { it.copy(webCaptureDraft = draft) }
    }

    fun dismissWebCaptureDraft() {
        if (!_uiState.value.isCreatingWebManga) {
            _uiState.update { it.copy(webCaptureDraft = null) }
        }
    }

    fun confirmChapterAndAddMore(
        mangaTitle: String,
        mangaAuthor: String,
        readingDirection: ReadingDirection,
        seriesId: String?,
        chapterTitle: String,
        images: List<ExtractedWebImage>,
        closeModalToContinue: Boolean
    ) {
        val draft = _uiState.value.webCaptureDraft ?: return
        val selected = images.filter { it.selected }
        if (selected.isEmpty()) {
            showSnackbar("Selecciona al menos una imagen para confirmar el capítulo")
            return
        }
        _uiState.update { st ->
            val nextNum = st.stagedWebChapters.size + 1
            val newCh = StagedWebChapter(
                id = "staged_ch_${System.currentTimeMillis()}_$nextNum",
                chapterNumber = nextNum,
                title = chapterTitle.trim().ifBlank { "Capítulo $nextNum" },
                pageUrl = draft.pageUrl,
                userAgent = draft.userAgent,
                cookies = draft.cookies,
                images = selected
            )
            st.copy(
                stagedWebChapters = st.stagedWebChapters + newCh,
                stagedMangaTitle = mangaTitle.trim().ifBlank { st.stagedMangaTitle.ifBlank { draft.pageTitle } },
                stagedMangaAuthor = mangaAuthor.trim().ifBlank { st.stagedMangaAuthor },
                stagedMangaDirection = readingDirection,
                stagedMangaSeriesId = seriesId,
                webCaptureDraft = if (closeModalToContinue) null else st.webCaptureDraft,
                snackbarMessage = "Capítulo $nextNum confirmado (${selected.size} págs.). Navega al siguiente capítulo."
            )
        }
    }

    fun removeStagedWebChapter(chapterId: String) {
        _uiState.update { st ->
            val updated = st.stagedWebChapters
                .filterNot { it.id == chapterId }
                .mapIndexed { idx, ch -> ch.copy(chapterNumber = idx + 1) }
            st.copy(stagedWebChapters = updated)
        }
    }

    fun clearStagedWebChapters() {
        _uiState.update {
            it.copy(
                stagedWebChapters = emptyList(),
                stagedMangaTitle = "",
                stagedMangaAuthor = "",
                stagedMangaDirection = null,
                stagedMangaSeriesId = null
            )
        }
    }

    fun finalizeStagedWebManga(openAfter: Boolean = false) {
        val st = _uiState.value
        if (st.stagedWebChapters.isEmpty() || st.isCreatingWebManga) return
        val total = st.stagedWebChapters.sumOf { ch -> ch.images.count { it.selected } }
        viewModelScope.launch {
            _uiState.update { it.copy(isCreatingWebManga = true, webCreateProgress = 0 to total) }
            runCatching {
                repository.createMultiChapterMangaFromWeb(
                    title = st.stagedMangaTitle.ifBlank { "Manga Web" },
                    author = st.stagedMangaAuthor.ifBlank { "Web" },
                    readingDirection = st.stagedMangaDirection ?: settings.value.defaultReadingDirection,
                    seriesId = st.stagedMangaSeriesId,
                    chapters = st.stagedWebChapters,
                    onProgress = { done, tot -> _uiState.update { s -> s.copy(webCreateProgress = done to tot) } }
                )
            }.onSuccess { created ->
                refreshStorageStats()
                _uiState.update {
                    it.copy(
                        isCreatingWebManga = false,
                        webCreateProgress = null,
                        webCaptureDraft = null,
                        stagedWebChapters = emptyList(),
                        stagedMangaTitle = "",
                        stagedMangaAuthor = "",
                        stagedMangaDirection = null,
                        stagedMangaSeriesId = null,
                        snackbarMessage = "\"${created.title}\" guardado (${created.chapters.size} caps. · ${created.pageCount} págs.)",
                        activeReaderManga = if (openAfter) created else it.activeReaderManga,
                        readerStartPage = if (openAfter) 1 else it.readerStartPage
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isCreatingWebManga = false,
                        webCreateProgress = null,
                        snackbarMessage = err.message ?: "No se pudo crear el manga multi-capítulo"
                    )
                }
            }
        }
    }

    fun createMangaFromWebCapture(
        title: String,
        author: String,
        readingDirection: ReadingDirection,
        seriesId: String?,
        images: List<ExtractedWebImage>,
        chapterTitle: String = "Capítulo 1",
        openAfter: Boolean = false
    ) {
        val st = _uiState.value
        val draft = st.webCaptureDraft ?: return
        if (st.isCreatingWebManga) return

        val selected = images.filter { it.selected }
        val chaptersToBuild = if (st.stagedWebChapters.isNotEmpty()) {
            if (selected.isNotEmpty()) {
                val nextNum = st.stagedWebChapters.size + 1
                st.stagedWebChapters + StagedWebChapter(
                    id = "staged_final_$nextNum",
                    chapterNumber = nextNum,
                    title = chapterTitle.trim().ifBlank { "Capítulo $nextNum" },
                    pageUrl = draft.pageUrl,
                    userAgent = draft.userAgent,
                    cookies = draft.cookies,
                    images = selected
                )
            } else {
                st.stagedWebChapters
            }
        } else {
            listOf(
                StagedWebChapter(
                    id = "staged_single",
                    chapterNumber = 1,
                    title = chapterTitle.trim().ifBlank { "Capítulo 1" },
                    pageUrl = draft.pageUrl,
                    userAgent = draft.userAgent,
                    cookies = draft.cookies,
                    images = selected
                )
            )
        }

        val totalImages = chaptersToBuild.sumOf { it.images.size }
        viewModelScope.launch {
            _uiState.update { it.copy(isCreatingWebManga = true, webCreateProgress = 0 to totalImages) }
            runCatching {
                repository.createMultiChapterMangaFromWeb(
                    title = title.ifBlank { st.stagedMangaTitle.ifBlank { "Manga Web" } },
                    author = author.ifBlank { st.stagedMangaAuthor },
                    readingDirection = readingDirection,
                    seriesId = seriesId ?: st.stagedMangaSeriesId,
                    chapters = chaptersToBuild,
                    onProgress = { done, total ->
                        _uiState.update { cur -> cur.copy(webCreateProgress = done to total) }
                    }
                )
            }.onSuccess { created ->
                refreshStorageStats()
                _uiState.update {
                    it.copy(
                        isCreatingWebManga = false,
                        webCreateProgress = null,
                        webCaptureDraft = null,
                        stagedWebChapters = emptyList(),
                        stagedMangaTitle = "",
                        stagedMangaAuthor = "",
                        stagedMangaDirection = null,
                        stagedMangaSeriesId = null,
                        snackbarMessage = "\"${created.title}\" guardado (${created.chapters.size} cap. · ${created.pageCount} págs.)",
                        activeReaderManga = if (openAfter) created else it.activeReaderManga,
                        readerStartPage = if (openAfter) 1 else it.readerStartPage
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isCreatingWebManga = false,
                        webCreateProgress = null,
                        snackbarMessage = err.message ?: "No se pudo crear el manga desde la web"
                    )
                }
            }
        }
    }

    // Web Novel & Book Capture (AO3 / Wattpad / Webnovel / Web)
    fun openWebNovelDraft(draft: WebNovelDraft) {
        _uiState.update { it.copy(webNovelDraft = draft) }
    }

    fun dismissWebNovelDraft() {
        if (!_uiState.value.isCreatingWebManga) {
            _uiState.update { it.copy(webNovelDraft = null) }
        }
    }

    fun stageNovelChapterAndAddMore(
        novelTitle: String,
        novelAuthor: String,
        novelSummary: String,
        seriesId: String?,
        chapters: List<ExtractedNovelChapter>
    ) {
        val draft = _uiState.value.webNovelDraft ?: return
        val selected = chapters.filter { it.selected && it.htmlBody.isNotBlank() }
        if (selected.isEmpty()) {
            showSnackbar("Selecciona al menos un capítulo con texto")
            return
        }
        _uiState.update { st ->
            val baseNum = st.stagedNovelChapters.size
            val renumbered = selected.mapIndexed { idx, ch ->
                ch.copy(
                    id = "novel_st_${System.currentTimeMillis()}_${baseNum + idx}",
                    chapterNumber = baseNum + idx + 1
                )
            }
            st.copy(
                stagedNovelChapters = st.stagedNovelChapters + renumbered,
                stagedNovelTitle = novelTitle.trim().ifBlank { st.stagedNovelTitle.ifBlank { draft.title } },
                stagedNovelAuthor = novelAuthor.trim().ifBlank { st.stagedNovelAuthor.ifBlank { draft.author } },
                stagedNovelSummary = novelSummary.trim().ifBlank { st.stagedNovelSummary.ifBlank { draft.summary } },
                stagedNovelSourceUrl = st.stagedNovelSourceUrl.ifBlank { draft.pageUrl },
                stagedNovelSeriesId = seriesId,
                webNovelDraft = null,
                snackbarMessage = "${renumbered.size} capítulo(s) añadido(s). Navega al siguiente capítulo."
            )
        }
    }

    fun clearStagedNovelChapters() {
        _uiState.update {
            it.copy(
                stagedNovelChapters = emptyList(),
                stagedNovelTitle = "",
                stagedNovelAuthor = "",
                stagedNovelSummary = "",
                stagedNovelSourceUrl = "",
                stagedNovelSeriesId = null
            )
        }
    }

    fun createNovelEpubFromWeb(
        title: String,
        author: String,
        summary: String,
        seriesId: String?,
        currentChapters: List<ExtractedNovelChapter>,
        openAfter: Boolean
    ) {
        val st = _uiState.value
        if (st.isCreatingWebManga) return
        val combined = st.stagedNovelChapters + currentChapters.filter { it.selected }
        if (combined.isEmpty()) {
            showSnackbar("No hay capítulos seleccionados para guardar")
            return
        }
        val sourceUrl = st.stagedNovelSourceUrl.ifBlank { st.webNovelDraft?.pageUrl ?: "" }
        viewModelScope.launch {
            _uiState.update { it.copy(isCreatingWebManga = true) }
            runCatching {
                repository.createNovelEpubFromWeb(
                    title = title.ifBlank { st.stagedNovelTitle.ifBlank { "Novela Web" } },
                    author = author.ifBlank { st.stagedNovelAuthor },
                    summary = summary.ifBlank { st.stagedNovelSummary },
                    sourceUrl = sourceUrl,
                    seriesId = seriesId ?: st.stagedNovelSeriesId,
                    chapters = combined
                )
            }.onSuccess { created ->
                refreshStorageStats()
                _uiState.update {
                    it.copy(
                        isCreatingWebManga = false,
                        webNovelDraft = null,
                        stagedNovelChapters = emptyList(),
                        stagedNovelTitle = "",
                        stagedNovelAuthor = "",
                        stagedNovelSummary = "",
                        stagedNovelSourceUrl = "",
                        stagedNovelSeriesId = null,
                        snackbarMessage = "\"${created.title}\" guardado como EPUB (${created.pageCount} caps.)",
                        activeReaderManga = if (openAfter) created else it.activeReaderManga,
                        readerStartPage = if (openAfter) 1 else it.readerStartPage
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isCreatingWebManga = false,
                        snackbarMessage = err.message ?: "No se pudo generar el EPUB"
                    )
                }
            }
        }
    }

    fun finalizeStagedNovelEpub(openAfter: Boolean = false) {
        val st = _uiState.value
        if (st.stagedNovelChapters.isEmpty()) return
        createNovelEpubFromWeb(
            title = st.stagedNovelTitle,
            author = st.stagedNovelAuthor,
            summary = st.stagedNovelSummary,
            seriesId = st.stagedNovelSeriesId,
            currentChapters = emptyList(),
            openAfter = openAfter
        )
    }

    fun downloadAo3OfficialEpub(
        workId: String,
        fallbackTitle: String,
        seriesId: String?,
        userAgent: String,
        cookies: String,
        openAfter: Boolean
    ) {
        if (_uiState.value.isCreatingWebManga) return
        viewModelScope.launch {
            _uiState.update { it.copy(isCreatingWebManga = true) }
            runCatching {
                repository.downloadAo3OfficialEpub(workId, fallbackTitle, seriesId, userAgent, cookies)
            }.onSuccess { created ->
                refreshStorageStats()
                _uiState.update {
                    it.copy(
                        isCreatingWebManga = false,
                        webNovelDraft = null,
                        snackbarMessage = "EPUB oficial de AO3 guardado: \"${created.title}\"",
                        activeReaderManga = if (openAfter) created else it.activeReaderManga,
                        readerStartPage = if (openAfter) 1 else it.readerStartPage
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isCreatingWebManga = false,
                        snackbarMessage = err.message ?: "No se pudo descargar el EPUB oficial de AO3"
                    )
                }
            }
        }
    }

    fun toggleWebBookmark(title: String, url: String) {
        val cleanUrl = url.trim()
        if (cleanUrl.isBlank()) return
        viewModelScope.launch {
            repository.updateSettings { st ->
                val exists = st.webBookmarks.any { it.url.equals(cleanUrl, ignoreCase = true) }
                val updated = if (exists) {
                    st.webBookmarks.filterNot { it.url.equals(cleanUrl, ignoreCase = true) }
                } else {
                    val label = title.trim().ifBlank { cleanUrl.removePrefix("https://").removePrefix("http://").substringBefore("/") }
                    listOf(WebBookmark(id = "bm_${System.currentTimeMillis()}", title = label, url = cleanUrl)) + st.webBookmarks
                }
                st.copy(webBookmarks = updated)
            }
        }
    }

    fun showSnackbar(msg: String) = _uiState.update { it.copy(snackbarMessage = msg) }
    fun consumeSnackbar() = _uiState.update { it.copy(snackbarMessage = null) }
}
