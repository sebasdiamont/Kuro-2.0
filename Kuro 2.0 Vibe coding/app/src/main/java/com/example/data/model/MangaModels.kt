package com.example.data.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

object KuroFeatureFlags {
    /** Toggle to true to re-enable the automated Manga-by-URL entry points in the UI. */
    const val ENABLE_AUTO_MANGA_URL: Boolean = true
    /** Toggle to true to re-enable Video Editor entry points in the UI. */
    const val ENABLE_VIDEO_EDITOR: Boolean = false
}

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
    @SerialName("docx") DOCX("docx"),
    @SerialName("doc") DOC("doc"),
    @SerialName("html") HTML("html"),
    @SerialName("txt") TXT("txt"),
    @SerialName("md") MD("md"),
    @SerialName("rtf") RTF("rtf"),
    @SerialName("odt") ODT("odt"),
    @SerialName("fb2") FB2("fb2"),
    @SerialName("folder") FOLDER("folder"),
    @SerialName("image") IMAGE("image"),
    @SerialName("rar") RAR("rar"),
    @SerialName("cb7") CB7("cb7"),
    @SerialName("7z") SEVEN_Z("7z"),
    @SerialName("other") OTHER("other");

    val isBookFormat: Boolean
        get() = this == EPUB || this == DOCX || this == DOC || this == HTML ||
            this == TXT || this == MD || this == RTF || this == ODT || this == FB2

    val isTextOrPdfBook: Boolean
        get() = isBookFormat || this == PDF

    val isMangaArchive: Boolean
        get() = this == CBZ || this == CBR || this == ZIP || this == RAR ||
            this == CB7 || this == SEVEN_Z

    val isMangaFormat: Boolean
        get() = isMangaArchive || this == PDF || this == FOLDER || this == IMAGE

    val displayLabel: String
        get() = when (this) {
            SEVEN_Z -> "7Z"
            else -> ext.uppercase()
        }

    val mimeType: String
        get() = when (this) {
            EPUB -> "application/epub+zip"
            PDF -> "application/pdf"
            DOCX -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
            DOC -> "application/msword"
            HTML -> "text/html"
            TXT -> "text/plain"
            MD -> "text/markdown"
            RTF -> "application/rtf"
            ODT -> "application/vnd.oasis.opendocument.text"
            FB2 -> "application/x-fictionbook+xml"
            CBZ -> "application/vnd.comicbook+zip"
            CBR -> "application/vnd.comicbook-rar"
            ZIP -> "application/zip"
            RAR -> "application/vnd.rar"
            CB7, SEVEN_Z -> "application/x-7z-compressed"
            IMAGE -> "image/*"
            FOLDER, OTHER -> "application/octet-stream"
        }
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
    val endPage: Int = 0,
    val folderPath: String? = null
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
    val internalFilePath: String? = null,
    val language: String = ""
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
enum class TranslationApiFormat(
    val id: String,
    val labelEs: String,
    val descriptionEs: String
) {
    @SerialName("free_builtin")
    FREE_BUILTIN(
        id = "free_builtin",
        labelEs = "Servicio gratuito integrado",
        descriptionEs = "Funciona de inmediato sin clave API ni registro usando el servicio web público de traducción. Sujeto a límites de frecuencia y tamaño de texto."
    ),
    @SerialName("mlkit_offline")
    MLKIT_OFFLINE(
        id = "mlkit_offline",
        labelEs = "Local (Sin conexión)",
        descriptionEs = "Traduce localmente en el dispositivo usando ML Kit nativo o modelos descargables de prosa abiertos (sin internet ni API)."
    ),
    @SerialName("openai_compatible")
    OPENAI_COMPATIBLE(
        id = "openai_compatible",
        labelEs = "OpenAI / Compatible",
        descriptionEs = "Compatible con OpenAI y APIs que implementan /chat/completions (OpenRouter, Groq, DeepSeek, Ollama, etc.)."
    ),
    @SerialName("gemini_api")
    GEMINI_API(
        id = "gemini_api",
        labelEs = "Gemini (Google AI)",
        descriptionEs = "API oficial de Google Gemini con clave API propia y nombre de modelo manual."
    ),
    @SerialName("custom_rest_json")
    CUSTOM_REST_JSON(
        id = "custom_rest_json",
        labelEs = "Endpoint REST / JSON personalizado",
        descriptionEs = "Adaptador flexible POST JSON para endpoints personalizados con cabeceras y autenticación configurables."
    )
}

@Serializable
enum class TranslationAuthMode(val id: String, val labelEs: String) {
    @SerialName("none") NONE("none", "Sin autenticación"),
    @SerialName("bearer") BEARER("bearer", "Bearer Token (Authorization)"),
    @SerialName("header_key") HEADER_KEY("header_key", "Cabecera API personalizada"),
    @SerialName("query_param") QUERY_PARAM("query_param", "Parámetro URL (?key=)")
}

@Serializable
data class TranslationProviderProfile(
    val id: String,
    val name: String,
    val format: TranslationApiFormat,
    val baseUrl: String = "",
    val endpointPath: String = "",
    val modelId: String = "",
    val authMode: TranslationAuthMode = TranslationAuthMode.BEARER,
    val authHeaderName: String = "Authorization",
    val extraHeadersJson: String = "",
    val timeoutSeconds: Int = 45,
    val temperature: Float = 0.15f,
    val maxConcurrency: Int = 0, // 0 = automático según motor y RAM del dispositivo; 1..6 = límite manual
    val isBuiltIn: Boolean = false,
    val supportsMangaTextTranslation: Boolean = true,
    val supportsBookTranslation: Boolean = true
) {
    val requiresApiKey: Boolean
        get() = when (format) {
            TranslationApiFormat.FREE_BUILTIN, TranslationApiFormat.MLKIT_OFFLINE -> false
            TranslationApiFormat.OPENAI_COMPATIBLE -> authMode != TranslationAuthMode.NONE
            TranslationApiFormat.GEMINI_API -> true
            TranslationApiFormat.CUSTOM_REST_JSON -> authMode != TranslationAuthMode.NONE
        }

    val requiresManualModelId: Boolean
        get() = format == TranslationApiFormat.OPENAI_COMPATIBLE || format == TranslationApiFormat.GEMINI_API
}

const val FREE_BUILTIN_PROVIDER_ID = "kuro_free_default"
const val MLKIT_OFFLINE_PROVIDER_ID = "kuro_mlkit_offline"
const val GEMINI_BUILTIN_PROVIDER_ID = "kuro_gemini_default"
const val MIGRATED_LEGACY_GEMINI_PROVIDER_ID = "kuro_migrated_gemini"

val DEFAULT_TRANSLATION_PROVIDERS: List<TranslationProviderProfile> = listOf(
    TranslationProviderProfile(
        id = FREE_BUILTIN_PROVIDER_ID,
        name = "Traductor gratuito integrado",
        format = TranslationApiFormat.FREE_BUILTIN,
        baseUrl = "https://translate.googleapis.com/translate_a/single",
        endpointPath = "",
        modelId = "",
        authMode = TranslationAuthMode.NONE,
        authHeaderName = "",
        timeoutSeconds = 24,
        temperature = 0.0f,
        isBuiltIn = true,
        supportsMangaTextTranslation = true,
        supportsBookTranslation = true
    ),
    TranslationProviderProfile(
        id = MLKIT_OFFLINE_PROVIDER_ID,
        name = "Local (Sin conexión)",
        format = TranslationApiFormat.MLKIT_OFFLINE,
        baseUrl = "",
        endpointPath = "",
        modelId = "",
        authMode = TranslationAuthMode.NONE,
        authHeaderName = "",
        timeoutSeconds = 30,
        temperature = 0.0f,
        isBuiltIn = true,
        supportsMangaTextTranslation = true,
        supportsBookTranslation = true
    ),
    TranslationProviderProfile(
        id = GEMINI_BUILTIN_PROVIDER_ID,
        name = "Gemini (Google AI)",
        format = TranslationApiFormat.GEMINI_API,
        baseUrl = "https://generativelanguage.googleapis.com/v1beta",
        endpointPath = "",
        modelId = "gemini-2.5-flash",
        authMode = TranslationAuthMode.HEADER_KEY,
        authHeaderName = "x-goog-api-key",
        timeoutSeconds = 60,
        temperature = 0.2f,
        isBuiltIn = true,
        supportsMangaTextTranslation = true,
        supportsBookTranslation = true
    )
)

@Serializable
data class ReaderSettings(
    val readingDirection: ReadingDirection = ReadingDirection.WEBTOON,
    val scaleMode: ScaleMode = ScaleMode.FIT_WIDTH,
    val backgroundColor: ReaderBackgroundColor = ReaderBackgroundColor.BLACK,
    val brightness: Int = 100, // 40..150
    val tempWindowBrightness: Float = -1f, // -1f = follow system, 0.05f..1.0f temporary per-window override
    val invertColors: Boolean = false,
    val preloadPages: Int = 5,
    val showPageCounter: Boolean = true,
    val doubleTapZoom: Boolean = true,
    val isDoubleSpread: Boolean = false,
    val swipeSensitivity: SwipeSensitivity = SwipeSensitivity.NORMAL,
    val largeScreenArea: Boolean = false,
    val autoHideControls: Boolean = true,
    val orientationLock: String = "auto", // auto, portrait, landscape
    // Manga advanced prefs
    val mangaPageGapDp: Int = 0,
    val mangaRotationDeg: Int = 0, // 0, 90, 180, 270
    val mangaCustomBgHex: String = "#000000",
    val autoPageAdvanceEnabled: Boolean = false,
    val autoPageAdvanceSeconds: Int = 8,
    val cascadeAutoScrollEnabled: Boolean = false, // Disabled by default, Cascade-only
    val cascadeAutoScrollSpeed: Float = 1.0f, // 0.3f..3.0f
    // EPUB specific persisted prefs
    val epubFontSize: Int = 100,
    val epubFontWeight: Int = 400, // 300..700
    val epubLineHeight: Float = 1.6f,
    val epubParagraphSpacing: Float = 0.85f, // em
    val epubMarginDp: Int = 18,
    val epubTextAlign: String = "left", // left, justify, start
    val epubTextIndentEm: Float = 0f,
    val epubMaxWidthDp: Int = 720,
    val epubPaginatedMode: Boolean = false,
    val epubAutoScrollEnabled: Boolean = false,
    val epubAutoScrollSpeed: Float = 1.0f,
    val epubAutoNextChapter: Boolean = true,
    val epubFontFamily: String = "Georgia, serif",
    val epubTheme: String = "sepia", // light, dark, amoled, sepia, custom
    val epubCustomBgHex: String = "#15171C",
    val epubCustomTextHex: String = "#E8E8EE",
    val epubCustomFontPath: String? = null,
    val savedCustomFonts: List<SavedCustomFont> = emptyList(),
    val activeBookProfileId: String = "book_comodo",
    val activeMangaProfileId: String = "manga_comodo",
    val mangaTranslationSourceLang: String = "auto",
    val mangaTranslationTargetLang: String = "es",
    val mangaTranslationAutoEnabled: Boolean = true,
    val mangaTranslationProvider: String = "free_builtin", // legacy compat + quick indicator
    val mangaTranslationProviderId: String = FREE_BUILTIN_PROVIDER_ID,
    val mangaTranslationModelOverride: String = "",
    val mangaTranslationGeminiModel: String = "", // deprecated legacy field kept only for JSON schema compatibility
    val mangaTranslationAdvancedUi: Boolean = false,
    val mangaTranslationFontScale: Float = 1.0f, // 0.75f..1.45f
    val mangaTranslationColorMode: String = "auto", // "auto" | "light_box" | "dark_box" | "violet_accent" | "custom"
    val mangaTranslationPresentation: String = "solid_box", // "solid_box" (Recuadro sólido) | "blurred_bg" (Texto difuminado) | "experimental" (Detección inteligente + fusión adaptativa)
    val mangaTranslationFontFamily: String = "default", // "default" | "sans" | "serif" | "mono"
    val mangaTranslationFontWeight: String = "default", // "default" | "normal" | "medium" | "semibold" | "bold"
    val mangaTranslationTextAlign: String = "center", // "left" | "center" | "right"
    val mangaTranslationLineHeightMult: Float = 1.25f, // 1.00f..1.60f
    val mangaTranslationAutoFit: Boolean = true,
    val mangaTranslationFixedFontSp: Float = 12f, // 7f..24f
    val mangaTranslationTextColorHex: String = "",
    val mangaTranslationBgColorHex: String = "",
    val mangaTranslationBgOpacity: Float = -1f, // -1f = follow presentation default
    val mangaTranslationInnerPaddingDp: Float = 3.0f, // 0f..10f
    val mangaTranslationVerticalPos: String = "center", // "top" | "center" | "bottom"
    val mangaTranslationStrictBubbleSplit: Boolean = true,
    val mangaTranslationTranslateSfx: Boolean = true,
    val mangaTranslationFallbackOffline: Boolean = true,
    val mangaTranslationOfflineCacheEnabled: Boolean = false,
    val mangaTranslationBlocksPerBatch: Int = 32,
    val mangaTranslationContextPages: Boolean = true,
    val mangaTranslationBubbleMergeMode: String = "balanced" // "wide" | "balanced" | "strict"
)

@Serializable
data class BookReadingProfile(
    val id: String,
    val name: String,
    val isBuiltIn: Boolean = false,
    val fontSize: Int = 100,
    val fontWeight: Int = 400,
    val lineHeight: Float = 1.6f,
    val paragraphSpacing: Float = 0.85f,
    val marginDp: Int = 18,
    val textAlign: String = "left",
    val textIndentEm: Float = 0f,
    val maxWidthDp: Int = 720,
    val fontFamily: String = "Georgia, serif",
    val customFontPath: String? = null,
    val theme: String = "sepia",
    val customBgHex: String = "#15171C",
    val customTextHex: String = "#E8E8EE",
    val paginatedMode: Boolean = false,
    val autoScrollSpeed: Float = 1.0f,
    val keepScreenAwake: Boolean = true
)

@Serializable
data class MangaReadingProfile(
    val id: String,
    val name: String,
    val isBuiltIn: Boolean = false,
    val readingDirection: ReadingDirection = ReadingDirection.WEBTOON,
    val scaleMode: ScaleMode = ScaleMode.FIT_WIDTH,
    val isDoubleSpread: Boolean = false,
    val backgroundColor: ReaderBackgroundColor = ReaderBackgroundColor.BLACK,
    val customBgHex: String = "#000000",
    val pageGapDp: Int = 0,
    val brightness: Int = 100,
    val invertColors: Boolean = false,
    val autoPageAdvanceSeconds: Int = 8,
    val cascadeAutoScrollSpeed: Float = 1.0f,
    val orientationLock: String = "auto"
)

val DEFAULT_BOOK_PROFILES = listOf(
    BookReadingProfile(
        id = "book_nocturno",
        name = "Nocturno",
        isBuiltIn = true,
        fontSize = 105,
        fontWeight = 400,
        lineHeight = 1.65f,
        marginDp = 20,
        theme = "amoled"
    ),
    BookReadingProfile(
        id = "book_diurno",
        name = "Diurno",
        isBuiltIn = true,
        fontSize = 100,
        fontWeight = 400,
        lineHeight = 1.55f,
        marginDp = 18,
        theme = "light"
    ),
    BookReadingProfile(
        id = "book_comodo",
        name = "Cómodo",
        isBuiltIn = true,
        fontSize = 108,
        fontWeight = 400,
        lineHeight = 1.7f,
        paragraphSpacing = 0.95f,
        marginDp = 22,
        theme = "sepia"
    ),
    BookReadingProfile(
        id = "book_rapido",
        name = "Rápido",
        isBuiltIn = true,
        fontSize = 95,
        fontWeight = 500,
        lineHeight = 1.45f,
        paragraphSpacing = 0.6f,
        marginDp = 14,
        theme = "dark",
        autoScrollSpeed = 1.4f
    )
)

val DEFAULT_MANGA_PROFILES = listOf(
    MangaReadingProfile(
        id = "manga_nocturno",
        name = "Nocturno",
        isBuiltIn = true,
        readingDirection = ReadingDirection.WEBTOON,
        backgroundColor = ReaderBackgroundColor.BLACK,
        brightness = 80
    ),
    MangaReadingProfile(
        id = "manga_diurno",
        name = "Diurno",
        isBuiltIn = true,
        readingDirection = ReadingDirection.RTL,
        scaleMode = ScaleMode.FIT_SCREEN,
        backgroundColor = ReaderBackgroundColor.WHITE,
        brightness = 110
    ),
    MangaReadingProfile(
        id = "manga_comodo",
        name = "Cómodo",
        isBuiltIn = true,
        readingDirection = ReadingDirection.WEBTOON,
        scaleMode = ScaleMode.FIT_WIDTH,
        backgroundColor = ReaderBackgroundColor.CHARCOAL,
        pageGapDp = 0
    ),
    MangaReadingProfile(
        id = "manga_rapido",
        name = "Rápido",
        isBuiltIn = true,
        readingDirection = ReadingDirection.LTR,
        scaleMode = ScaleMode.FIT_WIDTH,
        autoPageAdvanceSeconds = 6,
        cascadeAutoScrollSpeed = 1.5f
    )
)

@Serializable
data class BookNote(
    val id: String,
    val mangaId: String,
    val chapterIndex: Int,
    val chapterTitle: String = "",
    val excerpt: String = "",
    val note: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

@Serializable
data class BookBookmark(
    val id: String,
    val mangaId: String,
    val chapterIndex: Int,
    val chapterTitle: String = "",
    val scrollRatio: Float = 0f,
    val label: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

@Serializable
data class ReadingTimeStats(
    val mangaId: String,
    val totalReadingSeconds: Long = 0L,
    val lastSessionSeconds: Long = 0L,
    val updatedAt: Long = System.currentTimeMillis()
)

@Serializable
data class SavedBatchChapterEntry(
    val title: String,
    val url: String,
    val canonicalUrl: String,
    val originalIndex: Int,
    val isLocked: Boolean = false
)

@Serializable
data class SavedCrawlBatch(
    val id: String,
    val sourceUrl: String,
    val seriesTitle: String,
    val name: String,
    val targetType: String = "MANGA",
    val chapters: List<SavedBatchChapterEntry> = emptyList(),
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Serializable
enum class VideoStorageMode {
    @SerialName("internal") INTERNAL,
    @SerialName("reference") REFERENCE
}

@Serializable
data class VideoFolder(
    val id: String,
    val name: String,
    val createdAt: Long = System.currentTimeMillis()
)

@Serializable
data class VideoItem(
    val id: String,
    val title: String,
    val originalFilename: String,
    val folderId: String? = null,
    val storageMode: VideoStorageMode = VideoStorageMode.REFERENCE,
    val fileUri: String? = null,
    val internalPath: String? = null,
    val thumbnailPath: String? = null,
    val durationMs: Long = 0L,
    val width: Int = 0,
    val height: Int = 0,
    val fileSize: Long = 0L,
    val lastPositionMs: Long = 0L,
    val addedAt: Long = System.currentTimeMillis(),
    val lastPlayedAt: Long = 0L,
    val externalSubtitleUri: String? = null
)

@Serializable
enum class PrivateContentType {
    @SerialName("video") VIDEO,
    @SerialName("manga") MANGA,
    @SerialName("book") BOOK,
    @SerialName("document") DOCUMENT,
    @SerialName("image") IMAGE
}

@Serializable
data class PrivateVaultFolder(
    val id: String,
    val name: String,
    val createdAt: Long = System.currentTimeMillis()
)

@Serializable
data class PrivateVaultItemMeta(
    val id: String,
    val title: String,
    val originalFilename: String,
    val mimeType: String = "application/octet-stream",
    val contentType: PrivateContentType = PrivateContentType.DOCUMENT,
    val formatExt: String = "cbz",
    val folderId: String? = null,
    val encryptedFileName: String,
    val encryptedThumbName: String? = null,
    val originalSizeBytes: Long = 0L,
    val durationMs: Long = 0L,
    val pageCount: Int = 1,
    val lastPositionMs: Long = 0L,
    val currentPage: Int = 1,
    val addedAt: Long = System.currentTimeMillis()
)

@Serializable
data class TtsVoiceInfo(
    val name: String,
    val localeTag: String,
    val displayLocale: String,
    val isNetworkRequired: Boolean,
    val quality: Int,
    val isInstalled: Boolean = true
) {
    fun isSpanish(): Boolean {
        val tag = localeTag.lowercase()
        return tag == "es" || tag.startsWith("es-") || tag.startsWith("es_")
    }

    fun spanishRegionLabel(): String {
        val tag = localeTag.lowercase().replace('_', '-')
        return when {
            tag == "es-es" -> "España"
            tag == "es-419" -> "Latinoamérica"
            tag == "es-mx" -> "México"
            tag == "es-ar" -> "Argentina"
            tag == "es-co" -> "Colombia"
            tag == "es-cl" -> "Chile"
            tag == "es-pe" -> "Perú"
            tag == "es-us" -> "EE. UU. (LatAm)"
            tag.startsWith("es-") -> "Español (${tag.removePrefix("es-").uppercase()})"
            tag == "es" -> "Español"
            else -> displayLocale
        }
    }
}

@Serializable
data class TtsEngineInfo(
    val packageName: String,
    val label: String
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
    val url: String,
    val folder: String = "General"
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
    val isTranslated: Boolean = false,
    val faviconPath: String? = null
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
    val coverUrl: String = "",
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

@Serializable
enum class ChapterDownloadStatus(val labelEs: String) {
    @SerialName("queued") QUEUED("En cola"),
    @SerialName("detecting") DETECTING_IMAGES("Reconociendo imágenes"),
    @SerialName("downloading") DOWNLOADING("Descargando"),
    @SerialName("paused") PAUSED("Pausado"),
    @SerialName("completed") COMPLETED("Completado"),
    @SerialName("failed") FAILED("Error al descargar"),
    @SerialName("cancelled") CANCELLED("Cancelado")
}

@Serializable
data class ChapterImageDownloadDetail(
    val imageIndex: Int,
    val fileName: String = "",
    val sourceUrl: String = "",
    val localPath: String? = null,
    val byteSize: Long = 0L,
    val width: Int = 0,
    val height: Int = 0,
    val completed: Boolean = false,
    val isThumbnailWarning: Boolean = false,
    val error: String? = null
)

@Serializable
data class ChapterTaskState(
    val chapterIndex: Int,
    val chapterNumber: Int,
    val title: String,
    val chapterUrl: String = "",
    val folderPath: String? = null,
    val status: ChapterDownloadStatus = ChapterDownloadStatus.QUEUED,
    val detectedCount: Int = 0,
    val downloadedCount: Int = 0,
    val failedCount: Int = 0,
    val bytesDownloaded: Long = 0L,
    val speedBytesPerSec: Long = 0L,
    val startedAtMs: Long? = null,
    val completedAtMs: Long? = null,
    val elapsedMs: Long = 0L,
    val errorMessage: String? = null,
    val images: List<ChapterImageDownloadDetail> = emptyList()
) {
    val progressPercent: Int
        get() = when {
            status == ChapterDownloadStatus.COMPLETED && detectedCount > 0 -> 100
            detectedCount <= 0 -> 0
            else -> ((downloadedCount.toFloat() / detectedCount.toFloat()) * 100f).toInt().coerceIn(0, 100)
        }

    val progressFraction: Float
        get() = progressPercent / 100f

    fun observedEtaMs(): Long? {
        if (status != ChapterDownloadStatus.DOWNLOADING) return null
        if (downloadedCount < 2 || detectedCount <= downloadedCount || elapsedMs < 900L) return null
        val msPerImage = elapsedMs.toDouble() / downloadedCount.toDouble()
        val remaining = (detectedCount - downloadedCount).coerceAtLeast(0)
        return (msPerImage * remaining).toLong().coerceAtLeast(500L)
    }
}

@Serializable
enum class DocumentTranslationProvider(
    val id: String,
    val labelEs: String,
    val descriptionEs: String,
    val requiresApiKey: Boolean
) {
    @SerialName("google_docs")
    GOOGLE_DOCS(
        id = "google_docs",
        labelEs = "Google Translator (Documentos)",
        descriptionEs = "Traduce documentos EPUB/PDF con Google Translate de forma invisible y descarga el libro dentro de Kuro.",
        requiresApiKey = false
    ),
    @SerialName("wordbridge")
    WORDBRIDGE(
        id = "wordbridge",
        labelEs = "WordBridge",
        descriptionEs = "Traduce documentos usando wordbridge-traduction.lovable.app de forma invisible y los descarga directo en la app.",
        requiresApiKey = false
    );

    companion object {
        fun fromId(id: String?): DocumentTranslationProvider = when {
            id.equals("wordbridge", ignoreCase = true) -> WORDBRIDGE
            else -> GOOGLE_DOCS
        }
    }
}

@Serializable
enum class DocumentTranslationStage(val labelEs: String) {
    @SerialName("preparing") PREPARING("Preparando documento"),
    @SerialName("sending") SENDING("Enviando al servicio"),
    @SerialName("waiting") WAITING("Esperando traducción"),
    @SerialName("translating") TRANSLATING("Traduciendo"),
    @SerialName("receiving") RECEIVING("Recibiendo archivo"),
    @SerialName("validating") VALIDATING("Validando documento"),
    @SerialName("importing") IMPORTING("Importando a Kuro"),
    @SerialName("completed") COMPLETED("Completado"),
    @SerialName("paused") PAUSED("Pausado"),
    @SerialName("error") ERROR("Error");

    val order: Int get() = ordinal + 1
}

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
    WebBookmark("bm_mangadex", "MangaDex", "https://mangadex.org", "Manga"),
    WebBookmark("bm_webtoon", "WEBTOON", "https://www.webtoons.com", "Manga"),
    WebBookmark("bm_mangaplus", "MANGA Plus", "https://mangaplus.shueisha.co.jp", "Manga"),
    WebBookmark("bm_ao3", "AO3 (Novelas)", "https://archiveofourown.org", "Novelas"),
    WebBookmark("bm_wattpad", "Wattpad", "https://www.wattpad.com", "Novelas"),
    WebBookmark("bm_webnovel", "Webnovel", "https://www.webnovel.com", "Novelas"),
    WebBookmark("bm_archive", "Internet Archive", "https://archive.org/details/comics", "Archivo"),
    WebBookmark("bm_ddg", "DuckDuckGo", "https://duckduckgo.com", "Buscadores"),
    WebBookmark("bm_google", "Google", "https://www.google.com", "Buscadores")
)

val DEFAULT_WEB_BOOKMARK_IDS: Set<String> = DEFAULT_WEB_BOOKMARKS.map { it.id }.toSet()

fun isProtectedDefaultBookmark(id: String): Boolean = id in DEFAULT_WEB_BOOKMARK_IDS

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
    val lastError: String? = null,
    val isLowQuality: Boolean = false,
    val qualityReason: String = "",
    val candidateUrls: List<String> = emptyList()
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

enum class MangaAutoPilotStep(val labelEs: String) {
    IDLE("Inactivo"),
    PREPARANDO_CAPITULOS("Preparando capítulos"),
    NAVEGANDO("Navegando al capítulo"),
    ESPERANDO_PAGINA("Esperando carga completa"),
    ABRIENDO_MENU("Preparando captura"),
    ACTIVANDO_CAPTURA("Reconociendo imágenes"),
    ESPERANDO_CAPTURA("Reconociendo imágenes"),
    REGISTRANDO_RESULTADO("Registrando resultado"),
    SIGUIENTE_CAPITULO("Pasando al siguiente capítulo"),
    REVISION_FINAL("Revisión final"),
    COMPLETADO("Completado"),
    ERROR("Error")
}

data class MangaAutoPilotState(
    val isActive: Boolean = false,
    val isVisualExpanded: Boolean = false,
    val targetType: CrawlTargetType = CrawlTargetType.MANGA,
    val taskId: String = "",
    val seriesTitle: String = "",
    val author: String = "",
    val summary: String = "",
    val sourceUrl: String = "",
    val coverUrl: String = "",
    val seriesId: String? = null,
    val translateTargetLang: String? = null,
    val openEditorBeforeSave: Boolean = false,
    val openReaderAfter: Boolean = true,
    val readingDirection: ReadingDirection = ReadingDirection.WEBTOON,
    val queue: List<DiscoveredChapterLink> = emptyList(),
    val currentIndex: Int = 0,
    val completedChaptersCount: Int = 0,
    val extractedPagesTotal: Int = 0,
    val statusText: String = "",
    val isPaused: Boolean = false,
    val step: MangaAutoPilotStep = MangaAutoPilotStep.IDLE,
    val failedChapters: List<CrawlFailedChapter> = emptyList(),
    val lastErrorMessage: String? = null,
    val retryTrigger: Int = 0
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
    val coverUrl: String = "",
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
    val braveShieldsEnabled: Boolean = true,
    val braveShieldsAggressive: Boolean = true,
    val webSearchEngine: String = "google",
    val webHomepageMode: String = "portal",
    val webHomepageUrl: String = "https://www.google.com",
    val webCompactBookmarks: Boolean = true,
    val webShowFavicons: Boolean = true,
    val webShowQuickAccess: Boolean = true,
    val webBookmarksExpanded: Boolean = true,
    val webQuickAccessExpanded: Boolean = true,
    val webBookmarks: List<WebBookmark> = DEFAULT_WEB_BOOKMARKS,
    val webHistory: List<WebHistoryItem> = emptyList(),
    val savedWebPages: List<SavedWebPage> = emptyList(),
    val lastWebUrl: String? = null,
    val lastWebScrollY: Int = 0,
    val savedWebTabs: List<WebTabState> = emptyList(),
    val activeWebTabId: String = "tab_main",
    val webTranslationEnabled: Boolean = false,
    val webTranslationTargetLang: String = "es",
    val bookProfiles: List<BookReadingProfile> = DEFAULT_BOOK_PROFILES,
    val mangaProfiles: List<MangaReadingProfile> = DEFAULT_MANGA_PROFILES,
    val cleanIntermediateDocxAfterEpub: Boolean = false,
    val ttsEnginePackage: String = "",
    val ttsVoiceName: String = "",
    val ttsSpeechRate: Float = 1.0f,
    val ttsPitch: Float = 1.0f,
    val privateVaultAutoLockSeconds: Int = 180,
    val translatorProviderId: String = "google_docs",
    val offscreenWebViewConcurrency: Int = 4,
    val webCaptureAutoScrollEnabled: Boolean = false,
    val webAutoClearCacheEnabled: Boolean = false,
    val webAutoClearCacheIntervalMinutes: Int = 5,
    val webAutoClearCacheKeepLogins: Boolean = true,
    val aiMaxRamMb: Int = 0,
    val geminiApiKey: String = "", // deprecated legacy field; migrated automatically to SecureTranslationCredentialStore
    val bookTranslationTargetLang: String = "es",
    val bookTranslationGeminiModel: String = "", // deprecated legacy field kept only for compatibility
    val translationProviders: List<TranslationProviderProfile> = DEFAULT_TRANSLATION_PROVIDERS,
    val bookTranslationProviderId: String = FREE_BUILTIN_PROVIDER_ID,
    val bookTranslationModelOverride: String = "",
    val translatorUiAdvancedMode: Boolean = false,
    val autoOptimizeMangaStorage: Boolean = true,
    val mangaOptimizationPreset: String = "high_fidelity",
    val autoOptimizeVideoStorage: Boolean = false,
    val videoOptimizationPreset: String = "high_fidelity",
    val liquidGlassEnabled: Boolean = false,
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
