package com.example.data.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class ReadingDirection(val label: String) {
    @SerialName("webtoon") WEBTOON("Cascada"),
    @SerialName("rtl") RTL("Manga (RTL)"),
    @SerialName("ltr") LTR("Cómic (LTR)")
}

@Serializable
enum class ReadingStatus(val label: String) {
    @SerialName("reading") READING("Leyendo actualmente"),
    @SerialName("completed") COMPLETED("Completado"),
    @SerialName("plan_to_read") PLAN_TO_READ("Por leer"),
    @SerialName("on_hold") ON_HOLD("En pausa"),
    @SerialName("dropped") DROPPED("Abandonado")
}

@Serializable
enum class SupportedFormat(val ext: String) {
    @SerialName("cbz") CBZ("cbz"),
    @SerialName("cbr") CBR("cbr"),
    @SerialName("zip") ZIP("zip"),
    @SerialName("pdf") PDF("pdf"),
    @SerialName("epub") EPUB("epub"),
    @SerialName("folder") FOLDER("folder"),
    @SerialName("image") IMAGE("image"),
    @SerialName("7z") SEVEN_Z("7z"),
    @SerialName("other") OTHER("other")
}

@Serializable
enum class ViewMode {
    @SerialName("grid-large") GRID_LARGE,
    @SerialName("grid-compact") GRID_COMPACT,
    @SerialName("list") LIST
}

@Serializable
enum class SortOption(val label: String) {
    @SerialName("lastRead") LAST_READ("Última lectura"),
    @SerialName("title") TITLE("Título alfabético"),
    @SerialName("dateAdded") DATE_ADDED("Fecha de añadido"),
    @SerialName("progress") PROGRESS("Mayor progreso"),
    @SerialName("author") AUTHOR("Autor / Mangaka"),
    @SerialName("manual") MANUAL("Orden Manual")
}

@Serializable
enum class ScaleMode(val label: String) {
    @SerialName("fit-width") FIT_WIDTH("Ajustar Ancho"),
    @SerialName("fit-height") FIT_HEIGHT("Ajustar Alto"),
    @SerialName("fit-screen") FIT_SCREEN("Pantalla Completa"),
    @SerialName("original") ORIGINAL("Original"),
    @SerialName("large-screen") LARGE_SCREEN("Área Ampliada")
}

@Serializable
enum class StorageType {
    @SerialName("internal") INTERNAL,
    @SerialName("reference") REFERENCE
}

@Serializable
enum class AppThemeMode(val label: String, val description: String) {
    @SerialName("amoled") AMOLED("AMOLED Negro", "Negro puro para batería"),
    @SerialName("dark") DARK("Modo Carbón", "Gris oscuro relajante"),
    @SerialName("light") LIGHT("Modo Claro", "Fondo blanco / texto oscuro"),
    @SerialName("system") SYSTEM("Sistema", "Automático según teléfono")
}

@Serializable
enum class ReaderBackgroundColor(val label: String, val hex: String) {
    @SerialName("black") BLACK("AMOLED", "#000000"),
    @SerialName("charcoal") CHARCOAL("Carbón", "#18181B"),
    @SerialName("sepia") SEPIA("Sepia", "#F4ECD8"),
    @SerialName("white") WHITE("Blanco", "#FFFFFF")
}

@Serializable
enum class SwipeSensitivity(val label: String, val thresholdDp: Float) {
    @SerialName("low") LOW("Baja", 90f),
    @SerialName("normal") NORMAL("Normal", 56f),
    @SerialName("high") HIGH("Alta", 32f)
}

@Serializable
data class MangaChapter(
    val id: String,
    val mangaId: String,
    val title: String,
    val chapterNumber: Int,
    val pageCount: Int,
    val currentPage: Int = 1,
    val isRead: Boolean = false,
    val fileUri: String? = null,
    val startPage: Int = 1,
    val endPage: Int = 0
)

@Serializable
data class Bookmark(
    val id: String,
    val mangaId: String,
    val chapterId: String? = null,
    val pageNumber: Int,
    val note: String? = null,
    val createdAt: Long = System.currentTimeMillis()
)

@Serializable
data class Series(
    val id: String,
    val title: String,
    val description: String = "",
    val author: String = "",
    val genre: String = "",
    val coverPath: String? = null,
    val tomeIds: List<String> = emptyList(),
    val sortBy: String = "manual", // manual, number, title
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Serializable
data class MangaItem(
    val id: String,
    val title: String,
    val originalFilename: String,
    val author: String = "Autor desconocido",
    val description: String = "",
    val format: SupportedFormat = SupportedFormat.CBZ,
    val coverPath: String = "",
    val pageCount: Int = 1,
    val currentPage: Int = 1,
    val scrollPosition: Int = 0,
    val lastReadDate: Long = 0L,
    val addedDate: Long = System.currentTimeMillis(),
    val status: ReadingStatus = ReadingStatus.READING,
    val collections: List<String> = emptyList(),
    val tags: List<String> = emptyList(),
    val genre: String = "General",
    val readingDirection: ReadingDirection = ReadingDirection.RTL,
    val fileSize: Long = 0L,
    val isFavorite: Boolean = false,
    val chapters: List<MangaChapter> = emptyList(),
    val rating: Float? = null,
    val seriesId: String? = null,
    val volumeNumber: Int? = null,
    val volumeLabel: String? = null,
    val orderIndex: Int? = null,
    val storageType: StorageType = StorageType.REFERENCE,
    val isAvailable: Boolean = true,
    val fileUri: String? = null,
    val internalFilePath: String? = null
) {
    val progressPercent: Int
        get() = if (pageCount > 0) ((currentPage.toFloat() / pageCount) * 100).toInt().coerceIn(0, 100) else 0

    val isFinished: Boolean
        get() = status == ReadingStatus.COMPLETED || (pageCount > 0 && currentPage >= pageCount)
}

@Serializable
data class Collection(
    val id: String,
    val name: String,
    val description: String = "",
    val color: String = "#8B5CF6",
    val iconName: String = "Folder",
    val isPinned: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
)

@Serializable
data class SavedCustomFont(
    val name: String,
    val filePath: String
)

@Serializable
data class ReaderSettings(
    val readingDirection: ReadingDirection = ReadingDirection.WEBTOON,
    val scaleMode: ScaleMode = ScaleMode.FIT_WIDTH,
    val backgroundColor: ReaderBackgroundColor = ReaderBackgroundColor.BLACK,
    val brightness: Int = 100, // 40..150
    val invertColors: Boolean = false,
    val preloadPages: Int = 5,
    val showPageCounter: Boolean = true,
    val doubleTapZoom: Boolean = true,
    val isDoubleSpread: Boolean = false,
    val swipeSensitivity: SwipeSensitivity = SwipeSensitivity.NORMAL,
    val largeScreenArea: Boolean = false,
    val autoHideControls: Boolean = true,
    // EPUB specific persisted prefs
    val epubFontSize: Int = 100,
    val epubLineHeight: Float = 1.6f,
    val epubFontFamily: String = "Georgia, serif",
    val epubTheme: String = "sepia",
    val epubCustomFontPath: String? = null,
    val savedCustomFonts: List<SavedCustomFont> = emptyList()
)

@Serializable
data class CustomThemeColors(
    val primary: String = "#8B5CF6",
    val secondary: String = "#A78BFA",
    val background: String = "#0F1013",
    val cards: String = "#18191E",
    val elevated: String = "#222329",
    val textPrimary: String = "#F4F4F5",
    val textSecondary: String = "#A1A1AA",
    val borders: String = "#27272A"
)

@Serializable
data class WebBookmark(
    val id: String,
    val title: String,
    val url: String
)

@Serializable
data class WebHistoryItem(
    val id: String,
    val title: String,
    val url: String,
    val visitedAt: Long = System.currentTimeMillis()
)

@Serializable
data class SavedWebPage(
    val id: String,
    val title: String,
    val url: String,
    val category: String = "General",
    val notes: String = "",
    val savedAt: Long = System.currentTimeMillis()
)

@Serializable
data class WebTabState(
    val id: String,
    val title: String = "Nueva pestaña",
    val url: String? = null,
    val scrollY: Int = 0,
    val isTranslated: Boolean = false
)

@Serializable
data class EditableTextChapter(
    val id: String,
    val chapterNumber: Int,
    val title: String,
    val bodyText: String
)

@Serializable
data class EditableWebBookPayload(
    val mangaId: String? = null,
    val title: String,
    val author: String,
    val summary: String = "",
    val sourceUrl: String = "",
    val seriesId: String? = null,
    val chapters: List<EditableTextChapter> = emptyList(),
    val updatedAt: Long = System.currentTimeMillis()
)

data class TranslationLanguageOption(
    val code: String,
    val labelEs: String,
    val labelEn: String
)

val SUPPORTED_TRANSLATION_LANGUAGES = listOf(
    TranslationLanguageOption("auto", "Detectar idioma", "Auto-detect"),
    TranslationLanguageOption("es", "Español", "Spanish"),
    TranslationLanguageOption("en", "Inglés", "English"),
    TranslationLanguageOption("pt", "Portugués", "Portuguese"),
    TranslationLanguageOption("fr", "Francés", "French"),
    TranslationLanguageOption("ja", "Japonés", "Japanese"),
    TranslationLanguageOption("ko", "Coreano", "Korean"),
    TranslationLanguageOption("zh-CN", "Chino", "Chinese"),
    TranslationLanguageOption("it", "Italiano", "Italian"),
    TranslationLanguageOption("de", "Alemán", "German")
)

enum class CrawlTargetType { NOVEL, MANGA }

enum class DiscoveredChapterStatus {
    DETECTED,
    SELECTED,
    IN_BATCH,
    DOWNLOADED,
    FAILED,
    LOCKED
}

data class DiscoveredChapterLink(
    val id: String,
    val index: Int,
    val title: String,
    val url: String,
    val canonicalUrl: String = url,
    val discoveryOrder: Int = index,
    val isLocked: Boolean = false,
    val lockReason: String = "",
    val selected: Boolean = !isLocked,
    val status: DiscoveredChapterStatus = if (isLocked) DiscoveredChapterStatus.LOCKED else if (selected) DiscoveredChapterStatus.SELECTED else DiscoveredChapterStatus.DETECTED
)

data class WebSeriesCrawlDraft(
    val sourceUrl: String,
    val siteName: String,
    val seriesTitle: String,
    val author: String,
    val summary: String = "",
    val ao3WorkId: String? = null,
    val suggestedType: CrawlTargetType = CrawlTargetType.NOVEL,
    val warningMessage: String? = null,
    val chapters: List<DiscoveredChapterLink> = emptyList(),
    val nextPageUrl: String? = null
)

data class CrawlFailedChapter(
    val link: DiscoveredChapterLink,
    val reason: String
)

data class CrawlExtractionReport(
    val draft: WebSeriesCrawlDraft,
    val targetType: CrawlTargetType,
    val title: String,
    val author: String,
    val readingDirection: ReadingDirection,
    val seriesId: String?,
    val translateTargetLang: String?,
    val totalDetected: Int,
    val totalSelected: Int,
    val succeededCount: Int,
    val lockedSkipped: List<CrawlFailedChapter> = emptyList(),
    val failedChapters: List<CrawlFailedChapter> = emptyList(),
    val createdMangaId: String? = null,
    val isPartialSuccess: Boolean = false
)

data class LocalMangaChapterDraft(
    val id: String,
    val chapterNumber: Int,
    val title: String,
    val imageUris: List<String> = emptyList()
)

data class LocalBookChapterDraft(
    val id: String,
    val chapterNumber: Int,
    val title: String,
    val bodyText: String
)

val DEFAULT_WEB_BOOKMARKS = listOf(
    WebBookmark("bm_mangadex", "MangaDex", "https://mangadex.org"),
    WebBookmark("bm_webtoon", "WEBTOON", "https://www.webtoons.com"),
    WebBookmark("bm_mangaplus", "MANGA Plus", "https://mangaplus.shueisha.co.jp"),
    WebBookmark("bm_ao3", "AO3 (Novelas)", "https://archiveofourown.org"),
    WebBookmark("bm_wattpad", "Wattpad", "https://www.wattpad.com"),
    WebBookmark("bm_webnovel", "Webnovel", "https://www.webnovel.com"),
    WebBookmark("bm_archive", "Internet Archive", "https://archive.org/details/comics"),
    WebBookmark("bm_ddg", "DuckDuckGo", "https://duckduckgo.com"),
    WebBookmark("bm_google", "Google", "https://www.google.com")
)

data class ExtractedWebImage(
    val id: String,
    val url: String,
    val width: Int = 0,
    val height: Int = 0,
    val alt: String = "",
    val isCanvasDataUri: Boolean = false,
    val selected: Boolean = true,
    val highResUrl: String? = null,
    val viewerPageUrl: String? = null,
    val lastError: String? = null
)

data class CapturedImageDiagnostic(
    val id: String,
    val urlUsed: String,
    val width: Int,
    val height: Int,
    val byteSize: Int,
    val format: String,
    val isThumbnailWarning: Boolean,
    val candidatesTested: Int = 1,
    val note: String = ""
)

data class WebCaptureBuildResult(
    val manga: MangaItem?,
    val savedCount: Int,
    val requestedCount: Int,
    val originalResCount: Int = 0,
    val smallOnlyCount: Int = 0,
    val diagnostics: List<CapturedImageDiagnostic> = emptyList(),
    val failedImages: List<ExtractedWebImage> = emptyList()
)

data class WebCaptureDraft(
    val pageUrl: String,
    val pageTitle: String,
    val userAgent: String,
    val cookies: String,
    val images: List<ExtractedWebImage>
)

data class StagedWebChapter(
    val id: String,
    val chapterNumber: Int,
    val title: String,
    val pageUrl: String,
    val userAgent: String,
    val cookies: String,
    val images: List<ExtractedWebImage>
)

data class ExtractedNovelChapter(
    val id: String,
    val chapterNumber: Int,
    val title: String,
    val htmlBody: String,
    val plainPreview: String,
    val wordCount: Int,
    val selected: Boolean = true
)

data class WebNovelDraft(
    val pageUrl: String,
    val siteName: String,
    val title: String,
    val author: String,
    val summary: String,
    val ao3WorkId: String? = null,
    val isProtectedOrLocked: Boolean = false,
    val protectionReason: String? = null,
    val chapters: List<ExtractedNovelChapter>
)

enum class BackupExportFormat(val ext: String, val label: String) {
    KUROBACKUP("kurobackup", ".kurobackup (Completo Kuro)"),
    ZIP("zip", ".zip (Carpetas originales)"),
    PDF("pdf", ".pdf (Documento portable)"),
    EPUB("epub", ".epub (Libro / Manga)")
}

enum class DuplicateConflictResolution {
    SKIP_DUPLICATES,
    KEEP_AS_COPY,
    OVERWRITE_EXISTING
}

@Serializable
data class AppSettings(
    val theme: AppThemeMode = AppThemeMode.AMOLED,
    val accentColor: String = "#8B5CF6",
    val defaultReadingDirection: ReadingDirection = ReadingDirection.WEBTOON,
    val defaultImportStrategy: String = "copy",
    val thumbnailQuality: String = "high",
    val autoSaveProgress: Boolean = true,
    val libraryViewMode: ViewMode = ViewMode.GRID_LARGE,
    val sortBy: SortOption = SortOption.LAST_READ,
    val sortOrder: String = "desc",
    val language: String = "system",
    val keepScreenAwake: Boolean = true,
    val swipeSensitivity: SwipeSensitivity = SwipeSensitivity.NORMAL,
    val readerSettings: ReaderSettings = ReaderSettings(),
    val customThemeColors: CustomThemeColors = CustomThemeColors(),
    val useCustomColors: Boolean = false,
    val adGuardDnsEnabled: Boolean = true,
    val adGuardBlockPopups: Boolean = true,
    val webSearchEngine: String = "duckduckgo",
    val webBookmarks: List<WebBookmark> = DEFAULT_WEB_BOOKMARKS,
    val webHistory: List<WebHistoryItem> = emptyList(),
    val savedWebPages: List<SavedWebPage> = emptyList(),
    val lastWebUrl: String? = null,
    val lastWebScrollY: Int = 0,
    val webTranslationEnabled: Boolean = false,
    val webTranslationTargetLang: String = "es"
)

enum class ImportItemStatus { PENDING, PROCESSING, SUCCESS, ERROR }

data class ImportQueueItem(
    val id: String,
    val fileName: String,
    val fileSize: Long,
    val format: SupportedFormat,
    val status: ImportItemStatus = ImportItemStatus.PENDING,
    val progress: Int = 0,
    val error: String? = null,
    val storageType: StorageType = StorageType.INTERNAL
)

@Serializable
enum class BackupScope {
    @SerialName("config_progress") CONFIG_PROGRESS,
    @SerialName("library_org") LIBRARY_ORG,
    @SerialName("full_with_files") FULL_WITH_FILES,
    @SerialName("custom") CUSTOM
}

@Serializable
data class BackupCustomOptions(
    val includeSettings: Boolean = true,
    val includeProgress: Boolean = true,
    val includeBookmarks: Boolean = true,
    val includeCollections: Boolean = true,
    val includeSeries: Boolean = true,
    val includeMangaMetadata: Boolean = true,
    val includeInternalFiles: Boolean = false
)

@Serializable
data class BackupCounts(
    val mangas: Int = 0,
    val series: Int = 0,
    val collections: Int = 0,
    val bookmarks: Int = 0,
    val filesIncluded: Int = 0
)

@Serializable
data class BackupFileEntry(
    val mangaId: String,
    val filename: String,
    val size: Long
)

@Serializable
data class BackupManifest(
    val version: Int = 2,
    val schemaVersion: String = "2.0.0",
    val appName: String = "Kuro Library",
    val exportedAt: String = "",
    val scope: BackupScope = BackupScope.LIBRARY_ORG,
    val devicePlatform: String = "Android",
    val counts: BackupCounts = BackupCounts(),
    val fileList: List<BackupFileEntry> = emptyList()
)

@Serializable
data class ReadingProgressBackupItem(
    val id: String,
    val title: String,
    val originalFilename: String,
    val currentPage: Int,
    val scrollPosition: Int = 0,
    val status: ReadingStatus,
    val lastReadDate: Long = 0L,
    val isFavorite: Boolean = false
)

@Serializable
data class BackupPayload(
    val manifest: BackupManifest,
    val settings: AppSettings? = null,
    val series: List<Series>? = null,
    val collections: List<Collection>? = null,
    val bookmarks: List<Bookmark>? = null,
    val mangas: List<MangaItem>? = null,
    val readingProgress: List<ReadingProgressBackupItem>? = null
)

data class PresetPalette(
    val id: String,
    val name: String,
    val desc: String,
    val colors: CustomThemeColors
)

val PRESET_PALETTES = listOf(
    PresetPalette(
        id = "kuro",
        name = "Kuro Púrpura",
        desc = "Oscuro con acentos violeta neón",
        colors = CustomThemeColors(
            primary = "#8B5CF6",
            secondary = "#A78BFA",
            background = "#0F1013",
            cards = "#18191E",
            elevated = "#222329",
            textPrimary = "#F4F4F5",
            textSecondary = "#A1A1AA",
            borders = "#27272A"
        )
    ),
    PresetPalette(
        id = "cyberpunk",
        name = "Cyberpunk Neón",
        desc = "Cian eléctrico y esmeralda",
        colors = CustomThemeColors(
            primary = "#06B6D4",
            secondary = "#10B981",
            background = "#090D16",
            cards = "#111827",
            elevated = "#1F2937",
            textPrimary = "#F9FAFB",
            textSecondary = "#9CA3AF",
            borders = "#1E293B"
        )
    ),
    PresetPalette(
        id = "samurai",
        name = "Carmesí Samurai",
        desc = "Rojo carmín imperial japonés",
        colors = CustomThemeColors(
            primary = "#E11D48",
            secondary = "#F43F5E",
            background = "#120B0E",
            cards = "#1C1015",
            elevated = "#281720",
            textPrimary = "#FFF1F2",
            textSecondary = "#FDA4AF",
            borders = "#381C25"
        )
    ),
    PresetPalette(
        id = "sapphire",
        name = "Zafiro Océano",
        desc = "Azul cobalto y cielo nocturno",
        colors = CustomThemeColors(
            primary = "#3B82F6",
            secondary = "#60A5FA",
            background = "#080D1A",
            cards = "#0F172A",
            elevated = "#1E293B",
            textPrimary = "#F8FAFC",
            textSecondary = "#94A3B8",
            borders = "#1E293B"
        )
    ),
    PresetPalette(
        id = "amber",
        name = "Ámbar Retro",
        desc = "Dorado cálido y sepia oscuro",
        colors = CustomThemeColors(
            primary = "#F59E0B",
            secondary = "#FBBF24",
            background = "#14120E",
            cards = "#1C1914",
            elevated = "#28241D",
            textPrimary = "#FEF3C7",
            textSecondary = "#D97706",
            borders = "#383023"
        )
    ),
    PresetPalette(
        id = "mono",
        name = "Monocromo",
        desc = "Blanco puro sobre negro",
        colors = CustomThemeColors(
            primary = "#E5E5E5",
            secondary = "#A3A3A3",
            background = "#000000",
            cards = "#0F0F0F",
            elevated = "#1A1A1A",
            textPrimary = "#FFFFFF",
            textSecondary = "#A3A3A3",
            borders = "#262626"
        )
    ),
    PresetPalette(
        id = "solar",
        name = "Solar Claro",
        desc = "Papel blanco con violeta",
        colors = CustomThemeColors(
            primary = "#7C3AED",
            secondary = "#6D28D9",
            background = "#F8FAFC",
            cards = "#FFFFFF",
            elevated = "#F1F5F9",
            textPrimary = "#0F172A",
            textSecondary = "#334155",
            borders = "#E2E8F0"
        )
    )
)

val DEFAULT_COLLECTIONS_LIST = listOf(
    Collection(id = "manga", name = "Manga", description = "Lecturas japonesas tradicionales", color = "#8B5CF6", iconName = "BookOpen", isPinned = true),
    Collection(id = "manhwa", name = "Manhwa / Webtoons", description = "Cómics a color coreanos", color = "#EC4899", iconName = "Flame", isPinned = true),
    Collection(id = "comics", name = "Cómics Occidentales", description = "Historietas americanas y europeas", color = "#3B82F6", iconName = "Sparkles", isPinned = true),
    Collection(id = "favorites", name = "Favoritos", description = "Mis obras preferidas", color = "#F59E0B", iconName = "Heart", isPinned = true),
    Collection(id = "reading", name = "Leyendo Actualmente", description = "En progreso de lectura", color = "#10B981", iconName = "BookmarkCheck", isPinned = false),
    Collection(id = "completed", name = "Completados", description = "Mangas y tomos terminados", color = "#6366F1", iconName = "CheckCircle2", isPinned = false)
)

val DEFAULT_COLLECTION_IDS = setOf("manga", "manhwa", "comics", "favorites", "reading", "completed")
