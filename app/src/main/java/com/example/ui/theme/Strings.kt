package com.example.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import com.example.data.model.AppThemeMode
import com.example.data.model.ReadingDirection
import com.example.data.model.ReadingStatus
import com.example.data.model.ScaleMode
import com.example.data.model.SortOption
import com.example.data.model.SwipeSensitivity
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

fun resolveKuroStrings(languagePref: String): KuroStrings {
    return if (resolveLanguageCode(languagePref) == "en") EnglishKuroStrings else SpanishKuroStrings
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
