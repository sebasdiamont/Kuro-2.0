package com.example.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import com.example.data.ai.AiDeviceCompatibilityGrade
import com.example.data.model.AppThemeMode
import com.example.data.model.BackupExportFormat
import com.example.data.model.ChapterDownloadStatus
import com.example.data.model.Collection
import com.example.data.model.DocumentTranslationProvider
import com.example.data.model.DocumentTranslationStage
import com.example.data.model.MangaAutoPilotStep
import com.example.data.model.PresetPalette
import com.example.data.model.ReadingDirection
import com.example.data.model.ReadingStatus
import com.example.data.model.ScaleMode
import com.example.data.model.SortOption
import com.example.data.model.SwipeSensitivity
import com.example.data.model.TranslationApiFormat
import com.example.data.model.TranslationAuthMode
import com.example.data.model.TranslationLanguageOption
import com.example.data.model.WebBookmark
import com.example.data.music.KuroMusicEqualizerPreset
import com.example.data.music.KuroMusicSearchFilter
import com.example.data.music.KuroMusicTab
import com.example.data.repository.DownloadedStorageCategory
import com.example.data.system.KuroErrorCategory
import com.example.data.video.VideoCompressionPreset
import com.example.data.web.MangaCompressionPreset
import com.example.ui.NavTab
import java.util.Locale

@Immutable
data class KuroStrings(
    val isEnglish: Boolean,
    // Navigation tabs
    val tabHome: String,
    val tabLibrary: String,
    val tabWeb: String,
    val tabDownloads: String,
    val tabVideos: String,
    val tabEditor: String,
    val tabPrivate: String,
    val tabSeries: String,
    val tabCollections: String,
    val tabHistory: String,
    val tabSettings: String,
    val tabAiGenerator: String,
    // Header & Search
    val readerSubtitle: String,
    val titleSingular: String,
    val titlePlural: String,
    val searchPlaceholder: String,
    val formatLabel: String,
    val statusLabel: String,
    val fileLabel: String,
    val allLabel: String,
    val allWord: String,
    val doneWord: String,
    val back: String,
    val clearLabel: String,
    val internalCopyShort: String,
    val internalCopyFull: String,
    val originalRefShort: String,
    val noAccessShort: String,
    // Home & Library
    val emptyHomeTitle: String,
    val emptyHomeDesc: String,
    val importLocalFiles: String,
    val inReading: String,
    val completed: String,
    val libraryWord: String,
    val cancelWord: String,
    val saveWord: String,
    val closeWord: String,
    val createWord: String,
    val deleteWord: String,
    val retryWord: String,
    val backWord: String,
    val cancel: String = cancelWord,
    val save: String = saveWord,
    val close: String = closeWord,
    val delete: String = deleteWord,
    val addToFavorites: String = if (isEnglish) "Add to favorites" else "Añadir a favoritos",
    val removeFromFavorites: String = if (isEnglish) "Remove from favorites" else "Quitar de favoritos",
    val markCompleted: String = if (isEnglish) "Mark as completed" else "Marcar como leído",
    val addToCollection: String = if (isEnglish) "Add to collection" else "Añadir a colección",
    val removeFromLibrary: String = if (isEnglish) "Remove from library" else "Eliminar de la biblioteca",
    val isKuroEnglish: Boolean = isEnglish,
    val continueReading: String,
    val featuredReading: String,
    val viewLibrary: String,
    val readBtn: String,
    val recentlyAdded: String,
    val allCount: String,
    val yourFavorites: String,
    val quickCollections: String,
    val viewAll: String,
    val noMatchesTitle: String,
    val emptyLibraryTitle: String,
    val noMatchesDesc: String,
    val emptyLibraryDesc: String,
    val resetFilters: String,
    val importFilesBtn: String,
    // Series / Collections / History
    val seriesTitle: String,
    val newSeries: String,
    val collectionsTitle: String,
    val newCollection: String,
    val historyTitle: String,
    val recentActivity: String,
    val noHistoryYet: String,
    val statsRead: String,
    val statsPages: String,
    val statsCompleted: String,
    val statsAvgProgress: String,
    // Settings
    val settingsTabStorage: String,
    val settingsTabBackups: String,
    val settingsTabReader: String,
    val settingsTabAppearance: String,
    val settingsTabMaintenance: String,
    val languageSectionTitle: String,
    val languageAuto: String,
    val languageSpanish: String,
    val languageEnglish: String,
    val replayIntroBtn: String,
    val aboutDesc: String,
    val resetLibraryBtn: String,
    // Onboarding
    val skipBtn: String,
    val continueBtn: String,
    val startBtn: String,
    val languageSelectHint: String,
    val slide1Title: String,
    val slide1Subtitle: String,
    val slide1Body: String,
    val slide2Title: String,
    val slide2Subtitle: String,
    val slide2Body: String,
    val slide2AdGuardTipTitle: String,
    val slide2AdGuardTipBody: String,
    val slide3Title: String,
    val slide3Subtitle: String,
    val slide3Body: String,
    val slide4Title: String,
    val slide4Subtitle: String,
    val slide4Body: String,
    val slide5Title: String,
    val slide5Subtitle: String,
    val slide5Body: String,
    val slide6Title: String,
    val slide6Subtitle: String,
    val slide6Body: String,
    val slide7Title: String,
    val slide7Subtitle: String,
    val slide7Body: String,
    // Web Browser & AdGuard DNS & Capture
    val webGeneralSearchPlaceholder: String,
    val webStartTitle: String,
    val webStartSubtitle: String,
    val webBookmarksTitle: String,
    val webCaptureHint: String,
    val adGuardTitle: String,
    val adGuardOn: String,
    val adGuardOff: String,
    val adGuardDesc: String,
    val adGuardBlockPopups: String,
    val adGuardBlockedSession: String,
    val adGuardSiteBlockedTitle: String,
    val adGuardSiteBlockedDesc: String,
    val capturePageBtn: String,
    val captureScanning: String,
    val captureNoImages: String,
    val captureReviewTitle: String,
    val captureTitleLabel: String,
    val captureAuthorLabel: String,
    val captureSelectAll: String,
    val captureSelectNone: String,
    val captureLargeOnly: String,
    val captureReverseOrder: String,
    val captureCreateBtn: String,
    val captureCreateAndReadBtn: String
)

val SpanishKuroStrings = KuroStrings(
    isEnglish = false,
    tabHome = "Inicio",
    tabLibrary = "Biblioteca",
    tabWeb = "Web",
    tabDownloads = "Descargas",
    tabVideos = "Vídeos",
    tabEditor = "Editor",
    tabPrivate = "Privado",
    tabSeries = "Series",
    tabCollections = "Colecciones",
    tabHistory = "Historial",
    tabSettings = "Ajustes",
    tabAiGenerator = "Generador IA",
    readerSubtitle = "讀 LECTOR",
    titleSingular = "título",
    titlePlural = "títulos",
    searchPlaceholder = "Buscar título, autor, género o etiqueta...",
    formatLabel = "Formato",
    statusLabel = "Estado",
    fileLabel = "Archivo",
    allLabel = "Todos",
    allWord = "Todas",
    doneWord = "Hecho",
    back = "Volver",
    clearLabel = "Limpiar",
    internalCopyShort = "Copia",
    internalCopyFull = "Copia interna",
    originalRefShort = "Original",
    noAccessShort = "Sin acceso",
    emptyHomeTitle = "Tu santuario de lectura está listo",
    emptyHomeDesc = "Importa libros (EPUB, PDF, DOCX, TXT, HTML...) o manga (CBZ, CBR, CB7, ZIP, carpetas) desde tu dispositivo. 100% privado.",
    importLocalFiles = "Importar archivos locales",
    inReading = "En lectura",
    completed = "Completados",
    libraryWord = "Biblioteca",
    cancelWord = "Cancelar",
    saveWord = "Guardar",
    closeWord = "Cerrar",
    createWord = "Crear",
    deleteWord = "Eliminar",
    retryWord = "Reintentar",
    backWord = "Volver",
    continueReading = "Continuar leyendo",
    featuredReading = "Lectura destacada",
    viewLibrary = "Ver biblioteca",
    readBtn = "Leer",
    recentlyAdded = "Añadidos recientemente",
    allCount = "Todos",
    yourFavorites = "Tus favoritos",
    quickCollections = "Colecciones rápidas",
    viewAll = "Ver todas",
    noMatchesTitle = "Sin coincidencias en la biblioteca",
    emptyLibraryTitle = "No hay títulos en tu biblioteca",
    noMatchesDesc = "Prueba ajustando los filtros o la búsqueda.",
    emptyLibraryDesc = "Importa CBZ, CBR, CB7, ZIP, PDF, EPUB, DOCX o carpetas de imágenes.",
    resetFilters = "Restablecer filtros",
    importFilesBtn = "Importar archivos",
    seriesTitle = "Series y Tomos",
    newSeries = "Nueva Serie",
    collectionsTitle = "Colecciones",
    newCollection = "Nueva",
    historyTitle = "Estadísticas de lectura",
    recentActivity = "Actividad reciente",
    noHistoryYet = "Sin lecturas registradas todavía",
    statsRead = "Leídos",
    statsPages = "Páginas",
    statsCompleted = "Completados",
    statsAvgProgress = "Progreso medio",
    settingsTabStorage = "Almacenamiento",
    settingsTabBackups = "Copias de Seguridad",
    settingsTabReader = "Lector",
    settingsTabAppearance = "Apariencia",
    settingsTabMaintenance = "Mantenimiento",
    languageSectionTitle = "Idioma de la aplicación",
    languageAuto = "Automático (Sistema)",
    languageSpanish = "Español",
    languageEnglish = "English",
    replayIntroBtn = "Ver introducción de bienvenida",
    aboutDesc = "Compatible con EPUB, PDF, DOCX, HTML, TXT, MD, ODT, FB2, CBZ, CBR, CB7, ZIP, 7Z, imágenes y carpetas locales sin depender de cuentas ni nube.",
    resetLibraryBtn = "Restablecer biblioteca completa",
    skipBtn = "Saltar",
    continueBtn = "Continuar",
    startBtn = "Empezar",
    languageSelectHint = "Idioma detectado / elegir idioma",
    slide1Title = "Bienvenido a Kuro Library 2.0",
    slide1Subtitle = "讀 · TU BIBLIOTECA PRIVADA",
    slide1Body = "Lee manga, cómics, libros y documentos de cualquier formato sin conexión, organiza tus vídeos y protege tus archivos sensibles en un baúl cifrado AES-256.",
    slide2Title = "Web, Manga por Capítulos y Novelas",
    slide2Subtitle = "ADGUARD DNS · CAPTURA WEB · NOVELAS",
    slide2Body = "Navega con bloqueo AdGuard DNS y guarda contenido directo en tu biblioteca:\n1. En «Capturar página», selecciona imágenes o capítulos completos para crear manga.\n2. Toca el botón flotante de vídeo para elegir resolución y descargar vídeos web.\n3. Pega enlaces en «Descargar novela por enlace» para guardar capítulos, portada e ilustraciones.",
    slide2AdGuardTipTitle = "Consejo importante",
    slide2AdGuardTipBody = "Si vas a descargar mangas o webtoons mediante enlace (URL), desactiva temporalmente AdGuard desde la barra del navegador web o en Ajustes para evitar bloqueos en los servidores de imágenes. Cuando termines la descarga, vuelve a activarlo.",
    slide3Title = "Lector y Traductor de Manga",
    slide3Subtitle = "GRATIS SIN CLAVE · OCR + APIS OPCIONALES",
    slide3Body = "Lee en Cascada, Manga RTL, Cómic LTR o PDF con perfiles propios.\nEl botón «Traducir manga» funciona gratis desde el primer uso sin claves API ni cuentas, separa burbujas incluso en tiras largas y permite usar ML Kit sin conexión, caché o APIs opcionales.",
    slide4Title = "Lector de Libros y Traductor de Capítulos",
    slide4Subtitle = "MODO PAGINADO · GRATIS SIN CLAVE · RESPALDO",
    slide4Body = "Disfruta EPUB, PDF, DOCX, FB2, ODT y TXT con modo paginado estable, tipografía personalizable, marcadores y notas.\nTraduce capítulos completos gratis sin clave (o con OpenAI, Gemini y endpoints propios opcionales) eligiendo «Leer solo esta vez» o «Reemplazar texto original» con respaldo recuperable.",
    slide5Title = "Series, Colecciones, Descargas y Temas",
    slide5Subtitle = "ORGANIZACIÓN · VÍDEOS · COPIAS JSON/ZIP",
    slide5Body = "Agrupa tomos en Series, crea Colecciones por color, gestiona Descargas y reproduce Vídeos locales o en línea.\nExporta copias de seguridad JSON o ZIP completas y personaliza temas AMOLED, Oscuro, Claro o tu propia paleta.",
    slide6Title = "Superresolución IA y Memoria RAM",
    slide6Subtitle = "ONNX LOCAL 2× / 4× · ACELERACIÓN DE RAM",
    slide6Body = "Restaura páginas borrosas o comprimidas con redes neuronales RealESRGAN y Upscayl directamente en tu teléfono.\nEn la pestaña «RAM y Modelos IA» puedes asignar más memoria para acelerar el proceso y descargar los modelos desde aquí.",
    slide7Title = "Generador IA Local y Audiolibros TTS",
    slide7Subtitle = "DIFUSIÓN LOCAL · AUDIOLIBRO EN SEGUNDO PLANO",
    slide7Body = "Crea imágenes directamente en tu dispositivo con modelos de difusión locales sin depender de servidores externos.\nEscucha cualquier libro o PDF en segundo plano con audiolibro TTS, controles multimedia y sincronización por capítulos.",
    webGeneralSearchPlaceholder = "Buscar en Google o escribir URL...",
    webStartTitle = "Explorador Web de Lectura",
    webStartSubtitle = "Manga, cómics, webtoons, novelas web y sitios de lectura",
    webBookmarksTitle = "Accesos rápidos y marcadores",
    webCaptureHint = "Usa el botón flotante de captura en cualquier página para detectar todas las imágenes, elegir cuáles incluir y reordenarlas antes de crear tu tomo.",
    adGuardTitle = "AdGuard DNS",
    adGuardOn = "AdGuard ON",
    adGuardOff = "DNS Off",
    adGuardDesc = "Filtra anuncios maliciosos, rastreadores y dominios peligrosos mediante dns.adguard-dns.com.",
    adGuardBlockPopups = "Bloquear pop-ups y redirecciones maliciosas",
    adGuardBlockedSession = "Bloqueos en sesión",
    adGuardSiteBlockedTitle = "Dominio bloqueado por AdGuard DNS",
    adGuardSiteBlockedDesc = "Este dominio fue marcado como publicitario, malicioso o rastreador por AdGuard DNS.",
    capturePageBtn = "Capturar página",
    captureScanning = "Escaneando imágenes...",
    captureNoImages = "No se detectaron imágenes en esta página.",
    captureReviewTitle = "Crear Manga desde Web",
    captureTitleLabel = "Título del tomo",
    captureAuthorLabel = "Autor / Fuente",
    captureSelectAll = "Todas",
    captureSelectNone = "Ninguna",
    captureLargeOnly = "Solo ≥300px",
    captureReverseOrder = "Invertir orden",
    captureCreateBtn = "Crear manga",
    captureCreateAndReadBtn = "Crear y leer"
)

val EnglishKuroStrings = KuroStrings(
    isEnglish = true,
    tabHome = "Home",
    tabLibrary = "Library",
    tabWeb = "Web",
    tabDownloads = "Downloads",
    tabVideos = "Videos",
    tabEditor = "Editor",
    tabPrivate = "Private",
    tabSeries = "Series",
    tabCollections = "Collections",
    tabHistory = "History",
    tabSettings = "Settings",
    tabAiGenerator = "AI Generator",
    readerSubtitle = "讀 READER",
    titleSingular = "title",
    titlePlural = "titles",
    searchPlaceholder = "Search title, author, genre, or tag...",
    formatLabel = "Format",
    statusLabel = "Status",
    fileLabel = "File",
    allLabel = "All",
    allWord = "All",
    doneWord = "Done",
    back = "Back",
    clearLabel = "Clear",
    internalCopyShort = "Copy",
    internalCopyFull = "Internal copy",
    originalRefShort = "Original",
    noAccessShort = "Unavailable",
    emptyHomeTitle = "Your reading sanctuary is ready",
    emptyHomeDesc = "Import books (EPUB, PDF, DOCX, TXT, HTML...) or manga (CBZ, CBR, CB7, ZIP, folders) directly from your device. 100% private.",
    importLocalFiles = "Import local files",
    inReading = "Reading",
    completed = "Completed",
    libraryWord = "Library",
    cancelWord = "Cancel",
    saveWord = "Save",
    closeWord = "Close",
    createWord = "Create",
    deleteWord = "Delete",
    retryWord = "Retry",
    backWord = "Back",
    continueReading = "Continue reading",
    featuredReading = "Featured read",
    viewLibrary = "View library",
    readBtn = "Read",
    recentlyAdded = "Recently added",
    allCount = "All",
    yourFavorites = "Your favorites",
    quickCollections = "Quick collections",
    viewAll = "View all",
    noMatchesTitle = "No matches in library",
    emptyLibraryTitle = "No titles in your library",
    noMatchesDesc = "Try adjusting your search query or filters.",
    emptyLibraryDesc = "Import CBZ, CBR, CB7, ZIP, PDF, EPUB, DOCX or image folders.",
    resetFilters = "Reset filters",
    importFilesBtn = "Import files",
    seriesTitle = "Series & Volumes",
    newSeries = "New Series",
    collectionsTitle = "Collections",
    newCollection = "New",
    historyTitle = "Reading statistics",
    recentActivity = "Recent activity",
    noHistoryYet = "No reading activity yet",
    statsRead = "Read",
    statsPages = "Pages",
    statsCompleted = "Completed",
    statsAvgProgress = "Avg. progress",
    settingsTabStorage = "Storage",
    settingsTabBackups = "Backups",
    settingsTabReader = "Reader",
    settingsTabAppearance = "Appearance",
    settingsTabMaintenance = "Maintenance",
    languageSectionTitle = "App language",
    languageAuto = "Automatic (System)",
    languageSpanish = "Español",
    languageEnglish = "English",
    replayIntroBtn = "Replay welcome introduction",
    aboutDesc = "Supports EPUB, PDF, DOCX, HTML, TXT, MD, ODT, FB2, CBZ, CBR, CB7, ZIP, 7Z, images, and local folders completely offline.",
    resetLibraryBtn = "Reset full library",
    skipBtn = "Skip",
    continueBtn = "Continue",
    startBtn = "Get started",
    languageSelectHint = "Detected language / choose language",
    slide1Title = "Welcome to Kuro Library 2.0",
    slide1Subtitle = "讀 · YOUR PRIVATE LIBRARY",
    slide1Body = "Read manga, comics, books, and documents in any format offline, manage your videos, and lock sensitive titles inside an AES-256 encrypted vault.",
    slide2Title = "Web Browser, Manga & URL Novels",
    slide2Subtitle = "ADGUARD DNS · WEB CAPTURE · NOVELS",
    slide2Body = "Browse with AdGuard DNS filtering and save content straight to your library:\n1. Tap «Capture page» to select images or group chapters into manga volumes.\n2. Tap the floating video button to pick resolution and download web videos.\n3. Paste URLs into «Download novel by link» to save chapters, cover art, and photos.",
    slide2AdGuardTipTitle = "Important tip",
    slide2AdGuardTipBody = "When downloading manga or webtoons by link (URL), temporarily disable AdGuard from the web browser bar or in Settings to avoid blocking image servers. Once the download finishes, turn it back on.",
    slide3Title = "Manga Reader & Bubble Translator",
    slide3Subtitle = "FREE BUILT-IN · OCR + OPTIONAL APIS",
    slide3Body = "Read in Webtoon, Manga RTL, Comic LTR, or PDF with custom profiles.\nThe «Translate manga» toggle works free out of the box with zero API keys, splits touching bubbles even on tall strips, and supports offline ML Kit packs, caching, or optional external APIs.",
    slide4Title = "Book Reader & Chapter Translator",
    slide4Subtitle = "PAGINATED MODE · FREE BUILT-IN · BACKUP",
    slide4Body = "Read EPUB, PDF, DOCX, FB2, ODT, and TXT with rock-solid paginated mode, custom typography, bookmarks, and notes.\nTranslate full chapters free with zero keys (or connect OpenAI, Gemini, or custom APIs optionally) and choose «Read once only» or «Replace original» with recoverable backups.",
    slide5Title = "Series, Collections, Videos & Themes",
    slide5Subtitle = "LIBRARY TOOLS · BACKUPS · AMOLED",
    slide5Body = "Organize volumes into Series and colored Collections, track Downloads & Videos, export full JSON or ZIP backups, and switch between AMOLED, Dark, Light, or custom palettes.",
    slide6Title = "Local AI Upscaling & RAM Speed",
    slide6Subtitle = "ONNX 2× / 4× · RAM ACCELERATION",
    slide6Body = "Restore blurry or compressed pages using local RealESRGAN and Upscayl neural models right on your phone.\nSwitch to the «RAM & AI Models» tab right here to set your RAM budget and download AI models now.",
    slide7Title = "On-Device AI Art & TTS Audiobooks",
    slide7Subtitle = "LOCAL DIFFUSION · BACKGROUND TTS",
    slide7Body = "Generate images directly on-device with local diffusion models and no external cloud required.\nListen to any book or PDF in the background with TTS audiobooks, media controls, and chapter sync.",
    webGeneralSearchPlaceholder = "Search Google or enter URL...",
    webStartTitle = "Web Reading Explorer",
    webStartSubtitle = "Manga, comics, webtoons, web novels & reading sites",
    webBookmarksTitle = "Quick portals & bookmarks",
    webCaptureHint = "Tap the floating capture button on any page to detect all images, choose which ones to keep, and reorder them before creating your manga.",
    adGuardTitle = "AdGuard DNS",
    adGuardOn = "AdGuard ON",
    adGuardOff = "DNS Off",
    adGuardDesc = "Filters malicious ads, trackers, and unsafe domains via dns.adguard-dns.com.",
    adGuardBlockPopups = "Block pop-ups & malicious redirects",
    adGuardBlockedSession = "Blocked this session",
    adGuardSiteBlockedTitle = "Domain blocked by AdGuard DNS",
    adGuardSiteBlockedDesc = "This domain was flagged as an ad, tracker, or malicious host by AdGuard DNS.",
    capturePageBtn = "Capture page",
    captureScanning = "Scanning images...",
    captureNoImages = "No images detected on this page.",
    captureReviewTitle = "Create Manga from Web",
    captureTitleLabel = "Volume title",
    captureAuthorLabel = "Author / Source",
    captureSelectAll = "All",
    captureSelectNone = "None",
    captureLargeOnly = "Only ≥300px",
    captureReverseOrder = "Reverse order",
    captureCreateBtn = "Create manga",
    captureCreateAndReadBtn = "Create & read"
)

val LocalKuroStrings = staticCompositionLocalOf { SpanishKuroStrings }

fun resolveLanguageCode(languagePref: String): String {
    return when (languagePref.lowercase()) {
        "es" -> "es"
        "en" -> "en"
        else -> {
            val sysLang = Locale.getDefault().language.lowercase()
            if (sysLang == "es") "es" else "en"
        }
    }
}

fun isKuroEnglish(languagePref: String): Boolean = resolveLanguageCode(languagePref) == "en"

fun resolveKuroStrings(languagePref: String): KuroStrings {
    return if (isKuroEnglish(languagePref)) EnglishKuroStrings else SpanishKuroStrings
}

fun NavTab.localizedLabel(s: KuroStrings): String = when (this) {
    NavTab.HOME -> s.tabHome
    NavTab.LIBRARY -> s.tabLibrary
    NavTab.WEB -> s.tabWeb
    NavTab.DOWNLOADS -> s.tabDownloads
    NavTab.MULTIMEDIA -> "Kuro Music"
    NavTab.EDITOR -> s.tabEditor
    NavTab.PRIVATE -> s.tabPrivate
    NavTab.SERIES -> s.tabSeries
    NavTab.COLLECTIONS -> s.tabCollections
    NavTab.HISTORY -> s.tabHistory
    NavTab.SETTINGS -> s.tabSettings
    NavTab.AI_GENERATOR -> s.tabAiGenerator
}

fun ReadingDirection.localizedLabel(s: KuroStrings): String = if (!s.isEnglish) label else when (this) {
    ReadingDirection.WEBTOON -> "Webtoon"
    ReadingDirection.RTL -> "Manga (RTL)"
    ReadingDirection.LTR -> "Comic (LTR)"
}

fun ReadingStatus.localizedLabel(s: KuroStrings): String = if (!s.isEnglish) label else when (this) {
    ReadingStatus.READING -> "Currently reading"
    ReadingStatus.COMPLETED -> "Completed"
    ReadingStatus.PLAN_TO_READ -> "Plan to read"
    ReadingStatus.ON_HOLD -> "On hold"
    ReadingStatus.DROPPED -> "Dropped"
}

fun SortOption.localizedLabel(s: KuroStrings): String = if (!s.isEnglish) label else when (this) {
    SortOption.LAST_READ -> "Last read"
    SortOption.TITLE -> "Title (A-Z)"
    SortOption.DATE_ADDED -> "Date added"
    SortOption.PROGRESS -> "Highest progress"
    SortOption.AUTHOR -> "Author"
    SortOption.MANUAL -> "Manual order"
}

fun ScaleMode.localizedLabel(s: KuroStrings): String = if (!s.isEnglish) label else when (this) {
    ScaleMode.FIT_WIDTH -> "Fit Width"
    ScaleMode.FIT_HEIGHT -> "Fit Height"
    ScaleMode.FIT_SCREEN -> "Fit Screen"
    ScaleMode.ORIGINAL -> "Original"
    ScaleMode.LARGE_SCREEN -> "Expanded Area"
}

fun AppThemeMode.localizedLabel(s: KuroStrings): String = if (!s.isEnglish) label else when (this) {
    AppThemeMode.AMOLED -> "AMOLED Black"
    AppThemeMode.DARK -> "Charcoal Dark"
    AppThemeMode.LIGHT -> "Light Mode"
    AppThemeMode.SYSTEM -> "System"
}

fun AppThemeMode.localizedDesc(s: KuroStrings): String = if (!s.isEnglish) description else when (this) {
    AppThemeMode.AMOLED -> "Pure black for OLED battery"
    AppThemeMode.DARK -> "Relaxing dark slate"
    AppThemeMode.LIGHT -> "Clean paper white"
    AppThemeMode.SYSTEM -> "Follows device theme"
}

fun SwipeSensitivity.localizedLabel(s: KuroStrings): String = if (!s.isEnglish) label else when (this) {
    SwipeSensitivity.LOW -> "Low"
    SwipeSensitivity.NORMAL -> "Normal"
    SwipeSensitivity.HIGH -> "High"
}

@Composable
fun kuroTr(es: String, en: String): String = if (LocalKuroStrings.current.isEnglish) en else es

fun KuroStrings.t(es: String, en: String): String = if (isEnglish) en else es

fun TranslationLanguageOption.localizedLabel(s: KuroStrings): String =
    if (s.isEnglish) labelEn else labelEs

fun PresetPalette.localizedName(s: KuroStrings): String = if (!s.isEnglish) name else when (id) {
    "kuro" -> "Kuro Purple"
    "cyberpunk" -> "Cyberpunk Neon"
    "samurai" -> "Samurai Crimson"
    "sapphire" -> "Ocean Sapphire"
    "amber" -> "Retro Amber"
    "mono" -> "Monochrome"
    "solar" -> "Solar Light"
    else -> name
}

fun DocumentTranslationProvider.localizedLabel(s: KuroStrings): String = if (!s.isEnglish) labelEs else when (this) {
    DocumentTranslationProvider.GOOGLE_DOCS -> "Google Translate (Documents)"
    DocumentTranslationProvider.WORDBRIDGE -> "WordBridge"
}

fun DocumentTranslationProvider.localizedDesc(s: KuroStrings): String = if (!s.isEnglish) descriptionEs else when (this) {
    DocumentTranslationProvider.GOOGLE_DOCS -> "Translates EPUB/PDF documents with Google Translate seamlessly and saves the translated book into Kuro."
    DocumentTranslationProvider.WORDBRIDGE -> "Translates documents using wordbridge-traduction.lovable.app seamlessly and saves them straight into the app."
}

fun TranslationApiFormat.localizedLabel(s: KuroStrings): String = if (!s.isEnglish) labelEs else when (this) {
    TranslationApiFormat.FREE_BUILTIN -> "Built-in Free Service"
    TranslationApiFormat.MLKIT_OFFLINE -> "Local (Offline)"
    TranslationApiFormat.OPENAI_COMPATIBLE -> "OpenAI / Compatible"
    TranslationApiFormat.GEMINI_API -> "Gemini (Google AI)"
    TranslationApiFormat.CUSTOM_REST_JSON -> "Custom REST / JSON Endpoint"
}

fun TranslationApiFormat.localizedDesc(s: KuroStrings): String = if (!s.isEnglish) descriptionEs else when (this) {
    TranslationApiFormat.FREE_BUILTIN -> "Works right away with no API key or sign-up using public translation endpoints. Subject to rate and text-size limits."
    TranslationApiFormat.MLKIT_OFFLINE -> "Translates locally on-device using native ML Kit or downloadable open prose models (no internet or API required)."
    TranslationApiFormat.OPENAI_COMPATIBLE -> "Compatible with OpenAI and /chat/completions APIs (OpenRouter, Groq, DeepSeek, Ollama, etc.)."
    TranslationApiFormat.GEMINI_API -> "Official Google Gemini API with your own API key and custom model name."
    TranslationApiFormat.CUSTOM_REST_JSON -> "Flexible POST JSON adapter for custom endpoints with configurable headers and auth."
}

fun TranslationAuthMode.localizedLabel(s: KuroStrings): String = if (!s.isEnglish) labelEs else when (this) {
    TranslationAuthMode.NONE -> "No authentication"
    TranslationAuthMode.BEARER -> "Bearer Token (Authorization)"
    TranslationAuthMode.HEADER_KEY -> "Custom API Header"
    TranslationAuthMode.QUERY_PARAM -> "URL Parameter (?key=)"
}

fun ChapterDownloadStatus.localizedLabel(s: KuroStrings): String = if (!s.isEnglish) labelEs else when (this) {
    ChapterDownloadStatus.QUEUED -> "Queued"
    ChapterDownloadStatus.DETECTING_IMAGES -> "Scanning images"
    ChapterDownloadStatus.DOWNLOADING -> "Downloading"
    ChapterDownloadStatus.PAUSED -> "Paused"
    ChapterDownloadStatus.COMPLETED -> "Completed"
    ChapterDownloadStatus.FAILED -> "Download error"
    ChapterDownloadStatus.CANCELLED -> "Cancelled"
}

fun DocumentTranslationStage.localizedLabel(s: KuroStrings): String = if (!s.isEnglish) labelEs else when (this) {
    DocumentTranslationStage.PREPARING -> "Preparing document"
    DocumentTranslationStage.SENDING -> "Sending to service"
    DocumentTranslationStage.WAITING -> "Waiting for translation"
    DocumentTranslationStage.TRANSLATING -> "Translating"
    DocumentTranslationStage.RECEIVING -> "Receiving file"
    DocumentTranslationStage.VALIDATING -> "Validating document"
    DocumentTranslationStage.IMPORTING -> "Importing into Kuro"
    DocumentTranslationStage.COMPLETED -> "Completed"
    DocumentTranslationStage.PAUSED -> "Paused"
    DocumentTranslationStage.ERROR -> "Error"
}

fun MangaAutoPilotStep.localizedLabel(s: KuroStrings): String = if (!s.isEnglish) labelEs else when (this) {
    MangaAutoPilotStep.IDLE -> "Idle"
    MangaAutoPilotStep.PREPARANDO_CAPITULOS -> "Preparing chapters"
    MangaAutoPilotStep.NAVEGANDO -> "Opening chapter"
    MangaAutoPilotStep.ESPERANDO_PAGINA -> "Waiting for page load"
    MangaAutoPilotStep.ABRIENDO_MENU -> "Preparing capture"
    MangaAutoPilotStep.ACTIVANDO_CAPTURA -> "Detecting images"
    MangaAutoPilotStep.ESPERANDO_CAPTURA -> "Detecting images"
    MangaAutoPilotStep.REGISTRANDO_RESULTADO -> "Saving result"
    MangaAutoPilotStep.SIGUIENTE_CAPITULO -> "Moving to next chapter"
    MangaAutoPilotStep.REVISION_FINAL -> "Final review"
    MangaAutoPilotStep.COMPLETADO -> "Completed"
    MangaAutoPilotStep.ERROR -> "Error"
}

fun BackupExportFormat.localizedLabel(s: KuroStrings): String = if (!s.isEnglish) label else when (this) {
    BackupExportFormat.KUROBACKUP -> ".kurobackup (Full Kuro Archive)"
    BackupExportFormat.ZIP -> ".zip (Original folders)"
    BackupExportFormat.PDF -> ".pdf (Portable document)"
    BackupExportFormat.EPUB -> ".epub (Book / Manga)"
}

fun DownloadedStorageCategory.localizedLabel(s: KuroStrings): String = if (!s.isEnglish) labelEs else when (this) {
    DownloadedStorageCategory.LIBRARY -> "Library"
    DownloadedStorageCategory.VIDEO -> "Video"
    DownloadedStorageCategory.MUSIC -> "Music"
    DownloadedStorageCategory.AI_MODEL -> "AI Model"
}

fun MangaCompressionPreset.localizedLabel(s: KuroStrings): String = if (!s.isEnglish) labelEs else when (this) {
    MangaCompressionPreset.HIGH_FIDELITY -> "High fidelity · Visually lossless"
    MangaCompressionPreset.BALANCED -> "Max savings · Very high quality"
    MangaCompressionPreset.LOSSLESS -> "Lossless (WebP Lossless)"
}

fun MangaCompressionPreset.localizedShortLabel(s: KuroStrings): String = if (!s.isEnglish) shortLabelEs else when (this) {
    MangaCompressionPreset.HIGH_FIDELITY -> "High fidelity (92%)"
    MangaCompressionPreset.BALANCED -> "Max savings (86%)"
    MangaCompressionPreset.LOSSLESS -> "Lossless (100%)"
}

fun MangaCompressionPreset.localizedDesc(s: KuroStrings): String = if (!s.isEnglish) descriptionEs else when (this) {
    MangaCompressionPreset.HIGH_FIDELITY -> "WebP quality 92 at 100% original resolution. Cuts 60–85% file size while preserving crisp line art and text."
    MangaCompressionPreset.BALANCED -> "WebP quality 86 at 100% original resolution. Cuts up to 75–90% file size with clean screentones and text."
    MangaCompressionPreset.LOSSLESS -> "Preserves every pixel bit-for-bit (ideal for PNG or BMP). Keeps existing compact JPEGs untouched."
}

fun VideoCompressionPreset.localizedLabel(s: KuroStrings): String = if (!s.isEnglish) labelEs else when (this) {
    VideoCompressionPreset.HIGH_FIDELITY -> "High fidelity · Visually lossless"
    VideoCompressionPreset.BALANCED -> "Max savings · Very high quality"
    VideoCompressionPreset.LOSSLESS -> "Visually lossless (Heavy videos only)"
}

fun VideoCompressionPreset.localizedShortLabel(s: KuroStrings): String = if (!s.isEnglish) shortLabelEs else when (this) {
    VideoCompressionPreset.HIGH_FIDELITY -> "High fidelity (92%)"
    VideoCompressionPreset.BALANCED -> "Max savings (86%)"
    VideoCompressionPreset.LOSSLESS -> "Lossless (100%)"
}

fun VideoCompressionPreset.localizedDesc(s: KuroStrings): String = if (!s.isEnglish) descriptionEs else when (this) {
    VideoCompressionPreset.HIGH_FIDELITY -> "Re-encodes to H.265 (or H.264 fallback) at 100% original resolution. Cuts 35–65% file size preserving crisp detail and motion."
    VideoCompressionPreset.BALANCED -> "Re-encodes to efficient H.265 at 100% original resolution. Cuts 55–80% file size with clean video and AAC audio."
    VideoCompressionPreset.LOSSLESS -> "Only recompresses high-bitrate or older-codec videos to transparent H.265. Already efficient videos stay untouched."
}

fun KuroErrorCategory.localizedLabel(s: KuroStrings): String = if (!s.isEnglish) labelEs else when (this) {
    KuroErrorCategory.NETWORK -> "Network"
    KuroErrorCategory.DOWNLOAD -> "Download"
    KuroErrorCategory.STORAGE -> "Storage"
    KuroErrorCategory.MEMORY -> "Memory"
    KuroErrorCategory.PARSE -> "Structure"
    KuroErrorCategory.TRANSLATION -> "Translation"
    KuroErrorCategory.READER -> "Reader"
    KuroErrorCategory.SECURITY -> "Security"
    KuroErrorCategory.UNKNOWN -> "General"
}

fun Collection.localizedName(s: KuroStrings): String = if (!s.isEnglish) name else when (id) {
    "manga" -> "Manga"
    "manhwa" -> "Manhwa / Webtoons"
    "comics" -> "Western Comics"
    "favorites" -> "Favorites"
    "reading" -> "Currently Reading"
    "completed" -> "Completed"
    else -> name
}

fun Collection.localizedDescription(s: KuroStrings): String = if (!s.isEnglish) description else when (id) {
    "manga" -> "Traditional Japanese reads"
    "manhwa" -> "Full-color Korean webcomics"
    "comics" -> "American & European comics"
    "favorites" -> "Your favorite titles"
    "reading" -> "In progress"
    "completed" -> "Finished manga & books"
    else -> description
}

fun WebBookmark.localizedFolder(s: KuroStrings): String = if (!s.isEnglish) folder else when (folder) {
    "Novelas" -> "Novels"
    "Archivo" -> "Archive"
    "Buscadores" -> "Search Engines"
    "General" -> "General"
    else -> folder
}

fun KuroMusicTab.localizedLabel(s: KuroStrings): String = if (!s.isEnglish) labelEs else when (this) {
    KuroMusicTab.HOME -> "Home"
    KuroMusicTab.EXPLORE -> "Explore"
    KuroMusicTab.SEARCH -> "Search"
    KuroMusicTab.LIBRARY -> "Library"
    KuroMusicTab.VIDEOS -> "Videos"
}

fun KuroMusicSearchFilter.localizedLabel(s: KuroStrings): String = if (!s.isEnglish) labelEs else when (this) {
    KuroMusicSearchFilter.ALL -> "All"
    KuroMusicSearchFilter.SONGS -> "Songs"
    KuroMusicSearchFilter.ALBUMS -> "Albums"
    KuroMusicSearchFilter.ARTISTS -> "Artists"
    KuroMusicSearchFilter.PLAYLISTS -> "Playlists"
    KuroMusicSearchFilter.VIDEOS -> "Videos"
}

fun KuroMusicEqualizerPreset.localizedLabel(s: KuroStrings): String = if (!s.isEnglish) labelEs else when (this) {
    KuroMusicEqualizerPreset.FLAT -> "Flat"
    KuroMusicEqualizerPreset.BASS_BOOST -> "Bass Boost"
    KuroMusicEqualizerPreset.VOCAL -> "Vocal"
    KuroMusicEqualizerPreset.POP -> "Pop"
    KuroMusicEqualizerPreset.ROCK -> "Rock"
    KuroMusicEqualizerPreset.LATE_NIGHT -> "Late Night"
}

fun AiDeviceCompatibilityGrade.localizedLabel(s: KuroStrings): String = if (!s.isEnglish) labelEs else when (this) {
    AiDeviceCompatibilityGrade.EXCELENTE -> "Excellent"
    AiDeviceCompatibilityGrade.BUENA -> "Good"
    AiDeviceCompatibilityGrade.LIMITADA -> "Limited"
    AiDeviceCompatibilityGrade.NO_RECOMENDADA -> "Not recommended"
    AiDeviceCompatibilityGrade.INCOMPATIBLE -> "Incompatible"
}

fun com.example.ui.editor.EditorToolTab.localizedLabel(s: KuroStrings): String = if (!s.isEnglish) label else when (this) {
    com.example.ui.editor.EditorToolTab.CLIP -> "Clip"
    com.example.ui.editor.EditorToolTab.TRANSFORM -> "Transform"
    com.example.ui.editor.EditorToolTab.COLOR -> "Pro Color"
    com.example.ui.editor.EditorToolTab.EFFECTS -> "FX & Transition"
    com.example.ui.editor.EditorToolTab.TEXT -> "Text & Sub"
    com.example.ui.editor.EditorToolTab.GRAPHICS -> "Shapes"
    com.example.ui.editor.EditorToolTab.AUDIO -> "Audio & Voice"
    com.example.ui.editor.EditorToolTab.CANVAS -> "Canvas"
}

fun com.example.data.editor.EditorAspectRatio.localizedLabel(s: KuroStrings): String = if (!s.isEnglish) label else when (this) {
    com.example.data.editor.EditorAspectRatio.RATIO_16_9 -> "16:9"
    com.example.data.editor.EditorAspectRatio.RATIO_9_16 -> "9:16"
    com.example.data.editor.EditorAspectRatio.RATIO_1_1 -> "1:1"
    com.example.data.editor.EditorAspectRatio.RATIO_4_5 -> "4:5"
    com.example.data.editor.EditorAspectRatio.RATIO_4_3 -> "4:3"
    com.example.data.editor.EditorAspectRatio.RATIO_21_9 -> "21:9"
}

fun com.example.data.editor.EditorAspectRatio.localizedDesc(s: KuroStrings): String = if (!s.isEnglish) shortDesc else when (this) {
    com.example.data.editor.EditorAspectRatio.RATIO_16_9 -> "YouTube / Horizontal"
    com.example.data.editor.EditorAspectRatio.RATIO_9_16 -> "Reels / TikTok / Shorts"
    com.example.data.editor.EditorAspectRatio.RATIO_1_1 -> "Square"
    com.example.data.editor.EditorAspectRatio.RATIO_4_5 -> "Instagram Feed"
    com.example.data.editor.EditorAspectRatio.RATIO_4_3 -> "Classic"
    com.example.data.editor.EditorAspectRatio.RATIO_21_9 -> "Cinematic"
}

fun com.example.data.editor.EditorTrackType.localizedDefaultTitle(s: KuroStrings): String = if (!s.isEnglish) defaultTitle else when (this) {
    com.example.data.editor.EditorTrackType.MAIN_VIDEO -> "V1 · Main Video"
    com.example.data.editor.EditorTrackType.OVERLAY_PIP -> "V2 · Overlay / PiP"
    com.example.data.editor.EditorTrackType.AUDIO -> "A1 · Audio & Voice"
    com.example.data.editor.EditorTrackType.TEXT_SUBTITLE -> "T1 · Text & Subtitles"
    com.example.data.editor.EditorTrackType.GRAPHICS -> "G1 · Shapes & Stickers"
}

fun com.example.data.editor.EditorTransitionType.localizedLabel(s: KuroStrings): String = if (!s.isEnglish) label else when (this) {
    com.example.data.editor.EditorTransitionType.NONE -> "None"
    com.example.data.editor.EditorTransitionType.CROSSFADE -> "Crossfade"
    com.example.data.editor.EditorTransitionType.DIP_BLACK -> "Dip to Black"
    com.example.data.editor.EditorTransitionType.DIP_WHITE -> "Dip to White"
    com.example.data.editor.EditorTransitionType.WIPE_LEFT -> "Wipe Left"
    com.example.data.editor.EditorTransitionType.WIPE_RIGHT -> "Wipe Right"
    com.example.data.editor.EditorTransitionType.SLIDE_LEFT -> "Slide Left"
    com.example.data.editor.EditorTransitionType.SLIDE_UP -> "Slide Up"
    com.example.data.editor.EditorTransitionType.ZOOM_IN -> "Zoom In"
}

fun com.example.data.editor.EditorBlendMode.localizedLabel(s: KuroStrings): String = if (!s.isEnglish) label else when (this) {
    com.example.data.editor.EditorBlendMode.NORMAL -> "Normal"
    com.example.data.editor.EditorBlendMode.MULTIPLY -> "Multiply"
    com.example.data.editor.EditorBlendMode.SCREEN -> "Screen"
    com.example.data.editor.EditorBlendMode.OVERLAY -> "Overlay"
    com.example.data.editor.EditorBlendMode.ADD -> "Add"
    com.example.data.editor.EditorBlendMode.SUBTRACT -> "Subtract"
}

fun com.example.data.editor.EditorMaskType.localizedLabel(s: KuroStrings): String = if (!s.isEnglish) label else when (this) {
    com.example.data.editor.EditorMaskType.NONE -> "No Mask"
    com.example.data.editor.EditorMaskType.RECTANGLE -> "Rectangle"
    com.example.data.editor.EditorMaskType.CIRCLE -> "Circle"
    com.example.data.editor.EditorMaskType.ROUNDED -> "Rounded"
    com.example.data.editor.EditorMaskType.LINEAR_SPLIT -> "Linear Split"
    com.example.data.editor.EditorMaskType.RADIAL_SPOT -> "Radial Spot"
}

fun com.example.data.editor.EditorSpeedCurvePreset.localizedLabel(s: KuroStrings): String = if (!s.isEnglish) label else when (this) {
    com.example.data.editor.EditorSpeedCurvePreset.CONSTANT -> "Constant"
    com.example.data.editor.EditorSpeedCurvePreset.HERO -> "Hero (Smooth-Fast-Smooth)"
    com.example.data.editor.EditorSpeedCurvePreset.BULLET -> "Bullet (Fast-Slow-Fast)"
    com.example.data.editor.EditorSpeedCurvePreset.JUMP_CUT -> "Jump Cut"
    com.example.data.editor.EditorSpeedCurvePreset.MONTAGE -> "Increasing Montage"
}

fun com.example.data.editor.EditorBackgroundPattern.localizedLabel(s: KuroStrings): String = if (!s.isEnglish) label else when (this) {
    com.example.data.editor.EditorBackgroundPattern.SOLID -> "Solid"
    com.example.data.editor.EditorBackgroundPattern.LINEAR_GRADIENT -> "Linear Gradient"
    com.example.data.editor.EditorBackgroundPattern.RADIAL_MESH -> "Radial Mesh"
    com.example.data.editor.EditorBackgroundPattern.GRID -> "Grid"
    com.example.data.editor.EditorBackgroundPattern.DOTS -> "Dots"
    com.example.data.editor.EditorBackgroundPattern.STRIPES -> "Stripes"
}

fun com.example.data.editor.EditorLutPreset.localizedLabel(s: KuroStrings): String = if (!s.isEnglish) label else when (this) {
    com.example.data.editor.EditorLutPreset.NONE -> "Original"
    com.example.data.editor.EditorLutPreset.CINE_TEAL_ORANGE -> "Cine Teal & Orange"
    com.example.data.editor.EditorLutPreset.VINTAGE_WARM -> "Warm Vintage"
    com.example.data.editor.EditorLutPreset.NOIR_BW -> "Noir B&W"
    com.example.data.editor.EditorLutPreset.CYBERPUNK -> "Neon Cyberpunk"
    com.example.data.editor.EditorLutPreset.PASTEL -> "Soft Pastel"
    com.example.data.editor.EditorLutPreset.VIBRANT_POP -> "Vibrant Pop"
    com.example.data.editor.EditorLutPreset.SEPIA -> "Film Sepia"
    com.example.data.editor.EditorLutPreset.BLEACH_BYPASS -> "Bleach Bypass"
}

fun com.example.data.editor.EditorKeyframeEasing.localizedLabel(s: KuroStrings): String = if (!s.isEnglish) label else when (this) {
    com.example.data.editor.EditorKeyframeEasing.LINEAR -> "Linear"
    com.example.data.editor.EditorKeyframeEasing.EASE_IN_OUT -> "Smooth (Ease)"
    com.example.data.editor.EditorKeyframeEasing.SPRING -> "Spring Bounce"
}

fun com.example.data.editor.EditorTextFontStyle.localizedLabel(s: KuroStrings): String = if (!s.isEnglish) label else when (this) {
    com.example.data.editor.EditorTextFontStyle.SANS -> "Modern Sans"
    com.example.data.editor.EditorTextFontStyle.SERIF -> "Editorial Serif"
    com.example.data.editor.EditorTextFontStyle.MONO -> "Technical Mono"
    com.example.data.editor.EditorTextFontStyle.DISPLAY -> "Bold Impact"
}

fun com.example.data.editor.EditorTextAlign.localizedLabel(s: KuroStrings): String = if (!s.isEnglish) label else when (this) {
    com.example.data.editor.EditorTextAlign.LEFT -> "Left"
    com.example.data.editor.EditorTextAlign.CENTER -> "Center"
    com.example.data.editor.EditorTextAlign.RIGHT -> "Right"
}

fun com.example.data.editor.EditorTextAnimation.localizedLabel(s: KuroStrings): String = if (!s.isEnglish) label else when (this) {
    com.example.data.editor.EditorTextAnimation.NONE -> "None"
    com.example.data.editor.EditorTextAnimation.FADE -> "Fade"
    com.example.data.editor.EditorTextAnimation.TYPEWRITER -> "Typewriter"
    com.example.data.editor.EditorTextAnimation.SLIDE_UP -> "Slide Up"
    com.example.data.editor.EditorTextAnimation.SLIDE_DOWN -> "Slide Down"
    com.example.data.editor.EditorTextAnimation.SLIDE_LEFT -> "Enter Right"
    com.example.data.editor.EditorTextAnimation.SLIDE_RIGHT -> "Enter Left"
    com.example.data.editor.EditorTextAnimation.ZOOM_IN -> "Zoom In"
    com.example.data.editor.EditorTextAnimation.ZOOM_OUT -> "Zoom Out"
    com.example.data.editor.EditorTextAnimation.BOUNCE -> "Bounce"
    com.example.data.editor.EditorTextAnimation.POP -> "Pop"
    com.example.data.editor.EditorTextAnimation.ELASTIC -> "Elastic"
    com.example.data.editor.EditorTextAnimation.GLITCH -> "Glitch"
    com.example.data.editor.EditorTextAnimation.PULSE -> "Pulse"
    com.example.data.editor.EditorTextAnimation.FLOAT -> "Floating"
    com.example.data.editor.EditorTextAnimation.ROTATE_IN -> "Rotate In"
    com.example.data.editor.EditorTextAnimation.SPIN -> "360° Spin"
    com.example.data.editor.EditorTextAnimation.BLUR_IN -> "Soft Blur In"
    com.example.data.editor.EditorTextAnimation.SWING -> "Swing"
    com.example.data.editor.EditorTextAnimation.DROP -> "Drop"
    com.example.data.editor.EditorTextAnimation.KARAOKE_WAVE -> "Karaoke Wave"
}

fun com.example.data.editor.EditorShapeType.localizedLabel(s: KuroStrings): String = if (!s.isEnglish) label else when (this) {
    com.example.data.editor.EditorShapeType.RECTANGLE -> "Rectangle"
    com.example.data.editor.EditorShapeType.CIRCLE -> "Circle"
    com.example.data.editor.EditorShapeType.ARROW -> "Arrow"
    com.example.data.editor.EditorShapeType.STAR -> "Star"
    com.example.data.editor.EditorShapeType.TRIANGLE -> "Triangle"
    com.example.data.editor.EditorShapeType.POLYGON -> "Hexagon"
    com.example.data.editor.EditorShapeType.LINE -> "Line"
}

fun com.example.data.editor.EditorAudioEqPreset.localizedLabel(s: KuroStrings): String = if (!s.isEnglish) label else when (this) {
    com.example.data.editor.EditorAudioEqPreset.ORIGINAL -> "Original"
    com.example.data.editor.EditorAudioEqPreset.VOICE_BOOST -> "Clear Voice"
    com.example.data.editor.EditorAudioEqPreset.DEEP_BASS -> "Deep Bass"
    com.example.data.editor.EditorAudioEqPreset.RADIO_LOFI -> "Lo-Fi Radio"
    com.example.data.editor.EditorAudioEqPreset.STUDIO -> "Studio"
}

fun com.example.data.editor.EditorExportResolution.localizedLabel(s: KuroStrings): String = if (!s.isEnglish) label else when (this) {
    com.example.data.editor.EditorExportResolution.HD_720 -> "720p HD"
    com.example.data.editor.EditorExportResolution.FHD_1080 -> "1080p Full HD"
    com.example.data.editor.EditorExportResolution.UHD_4K -> "4K UHD"
}

fun com.example.data.editor.EditorExportFormat.localizedLabel(s: KuroStrings): String = if (!s.isEnglish) label else when (this) {
    com.example.data.editor.EditorExportFormat.MP4_H264 -> "MP4 (H.264)"
    com.example.data.editor.EditorExportFormat.MP4_HEVC -> "MP4 (HEVC / H.265)"
    com.example.data.editor.EditorExportFormat.WEBM_VP9 -> "WebM (VP9)"
    com.example.data.editor.EditorExportFormat.AUDIO_M4A -> "Audio Only (.m4a)"
    com.example.data.editor.EditorExportFormat.GIF_ANIMATED -> "Animated GIF (.gif)"
}

fun com.example.data.editor.EditorExportQuality.localizedLabel(s: KuroStrings): String = if (!s.isEnglish) label else when (this) {
    com.example.data.editor.EditorExportQuality.LIGHT -> "Light"
    com.example.data.editor.EditorExportQuality.STANDARD -> "Standard"
    com.example.data.editor.EditorExportQuality.HIGH -> "High Quality"
    com.example.data.editor.EditorExportQuality.MAX -> "Maximum"
}

fun com.example.data.editor.EditorProjectTemplate.localizedTitle(s: KuroStrings): String = if (!s.isEnglish) title else when (this) {
    com.example.data.editor.EditorProjectTemplate.REEL_TIKTOK_9_16 -> "Reel / TikTok 9:16"
    com.example.data.editor.EditorProjectTemplate.YOUTUBE_16_9 -> "YouTube 16:9"
    com.example.data.editor.EditorProjectTemplate.AUDIOGRAM_1_1 -> "Audiogram 1:1"
    com.example.data.editor.EditorProjectTemplate.VLOG_CINE_21_9 -> "Cine Vlog 21:9"
}

fun com.example.data.editor.EditorProjectTemplate.localizedSubtitle(s: KuroStrings): String = if (!s.isEnglish) subtitle else when (this) {
    com.example.data.editor.EditorProjectTemplate.REEL_TIKTOK_9_16 -> "Dynamic vertical with Pop title"
    com.example.data.editor.EditorProjectTemplate.YOUTUBE_16_9 -> "Horizontal Full HD with radial mesh"
    com.example.data.editor.EditorProjectTemplate.AUDIOGRAM_1_1 -> "Square with karaoke subtitles"
    com.example.data.editor.EditorProjectTemplate.VLOG_CINE_21_9 -> "Widescreen with subtle grid"
}

