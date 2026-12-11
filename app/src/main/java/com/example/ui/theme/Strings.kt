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
    val tabPrivate: String,
    val tabSeries: String,
    val tabCollections: String,
    val tabHistory: String,
    val tabSettings: String,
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
    val slide3Title: String,
    val slide3Subtitle: String,
    val slide3Body: String,
    val slide4Title: String,
    val slide4Subtitle: String,
    val slide4Body: String,
    val slide5Title: String,
    val slide5Subtitle: String,
    val slide5Body: String,
    // Web Browser & AdGuard DNS & Capture
    val webSearchPlaceholder: String,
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
    tabPrivate = "Privado",
    tabSeries = "Series",
    tabCollections = "Colecciones",
    tabHistory = "Historial",
    tabSettings = "Ajustes",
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
    emptyHomeDesc = "Importa tus propios CBZ, ZIP, PDF, EPUB o carpetas de imágenes desde el teléfono. 100% offline y privado.",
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
    emptyLibraryDesc = "Importa archivos CBZ, ZIP, PDF, EPUB o carpetas de imágenes.",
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
    aboutDesc = "Compatible con archivos CBZ, ZIP, PDF, EPUB, imágenes individuales y carpetas locales sin depender de conexión ni servicios externos.",
    resetLibraryBtn = "Restablecer biblioteca completa",
    skipBtn = "Saltar",
    continueBtn = "Continuar",
    startBtn = "Empezar",
    languageSelectHint = "Idioma detectado / elegir idioma",
    slide1Title = "Bienvenido a Kuro Library",
    slide1Subtitle = "讀 · BIBLIOTECA OFFLINE Y WEB",
    slide1Body = "Tu santuario de lectura privada para manga, cómics, novelas EPUB, PDF y vídeos. Importa archivos locales con Copia Interna o Referencia Directa, o navega en la pestaña Web con protección AdGuard DNS integrada.",
    slide2Title = "Crear Manga Capítulo por Capítulo",
    slide2Subtitle = "CAPTURA WEB · IMÁGENES POR CAPÍTULO",
    slide2Body = "1. Entra en la pestaña Web y abre el capítulo 1 del manga.\n2. Toca el botón flotante «Capturar página» → «Capturar Imágenes (Manga)».\n3. Filtra u ordena las páginas y pulsa «Confirmar Cap. 1 y + Añadir capítulo».\n4. Avanza al siguiente capítulo en la web y repite. Al terminar, toca «Crear manga» o «Finalizar manga».",
    slide3Title = "Crear Libros y Novelas (EPUB) por Capítulos",
    slide3Subtitle = "NOVELAS WEB · EPUB PASO A PASO",
    slide3Body = "1. Abre el primer capítulo en Web y toca «Capturar página» → «Capturar Novela / Libro (EPUB)» (o «Extraer y Editar Texto Largo»).\n2. Pulsa «+ Capítulo» para ir acumulando cada capítulo mientras avanzas.\n3. Cuando tengas todos los capítulos, toca «Crear EPUB» en la barra superior o «Guardar EPUB».",
    slide4Title = "Traductor Invisible, Lectores y Carpeta Privada",
    slide4Subtitle = "TRADUCTOR INTEGRADO · LECTORES · PRIVADO",
    slide4Body = "Traduce libros EPUB y PDF sin salir de la app usando Google Traductor (Documentos) o WordBridge: se descargan automáticamente dentro de Kuro. Disfruta lectores Cascada, RTL, LTR y EPUB con audiolibro TTS, y protege títulos nuevos o ya existentes en la Carpeta Privada cifrada.",
    slide5Title = "Series, Colecciones y Copias de Seguridad",
    slide5Subtitle = "SERIES · COLECCIONES · TEMAS AMOLED",
    slide5Body = "Organiza tomos en Series, agrupa Colecciones por color y revisa tu progreso en Historial. Exporta e importa respaldos en JSON, ZIP o .kurobackup y personaliza temas AMOLED, Carbón, Claro o tu paleta de 8 colores.",
    webSearchPlaceholder = "Buscar manga, cómics o escribir URL...",
    webStartTitle = "Explorador Web de Lectura",
    webStartSubtitle = "Busca sitios de manga, cómics, webtoons o novelas y captura capítulos completos a tu biblioteca.",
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
    tabPrivate = "Private",
    tabSeries = "Series",
    tabCollections = "Collections",
    tabHistory = "History",
    tabSettings = "Settings",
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
    emptyHomeDesc = "Import your own CBZ, ZIP, PDF, EPUB files or image folders directly from your phone. 100% offline & private.",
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
    emptyLibraryDesc = "Import CBZ, ZIP, PDF, EPUB files or image folders.",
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
    aboutDesc = "Supports CBZ, ZIP, PDF, EPUB, individual images, and local folders completely offline without external servers.",
    resetLibraryBtn = "Reset full library",
    skipBtn = "Skip",
    continueBtn = "Continue",
    startBtn = "Get started",
    languageSelectHint = "Detected language / choose language",
    slide1Title = "Welcome to Kuro Library",
    slide1Subtitle = "讀 · OFFLINE LIBRARY & WEB",
    slide1Body = "Your private reading sanctuary for manga, comics, EPUB novels, PDFs, and videos. Import local files via Internal Copy or Direct Reference, or browse in the Web tab with built-in AdGuard DNS protection.",
    slide2Title = "Create Manga Chapter by Chapter",
    slide2Subtitle = "WEB CAPTURE · CHAPTER BY CHAPTER",
    slide2Body = "1. Open the Web tab and go to chapter 1 of your manga.\n2. Tap the floating «Capture page» button → «Capturar Imágenes (Manga)».\n3. Filter or reorder pages and tap «Confirm Ch. 1 & + Add chapter».\n4. Navigate to the next chapter and repeat. When finished, tap «Create manga» or «Review & Finish».",
    slide3Title = "Create Books & Novels (EPUB) by Chapter",
    slide3Subtitle = "WEB NOVELS · STEP-BY-STEP EPUB",
    slide3Body = "1. Open the first chapter in Web and tap «Capture page» → «Capturar Novela / Libro (EPUB)» (or «Extraer y Editar Texto Largo»).\n2. Tap «+ Chapter» to queue each chapter as you navigate forward.\n3. Once all chapters are staged, tap «Build EPUB» in the top bar or «Save EPUB».",
    slide4Title = "Invisible Translator, Readers & Private Folder",
    slide4Subtitle = "IN-APP TRANSLATOR · READERS · PRIVATE",
    slide4Body = "Translate EPUB and PDF books invisibly inside Kuro via Google Translate (Documents) or WordBridge—downloaded straight into your library. Read in Webtoon, RTL, LTR, or EPUB with TTS audiobook support, and lock new or existing titles in your encrypted Private Folder.",
    slide5Title = "Series, Collections & Backups",
    slide5Subtitle = "SERIES · COLLECTIONS · AMOLED THEMES",
    slide5Body = "Organize volumes into Series, create color-coded Collections, and track reading stats in History. Export and restore JSON, ZIP, or .kurobackup archives and customize AMOLED, Charcoal, Light, or your own 8-color palette.",
    webSearchPlaceholder = "Search manga, comics, or enter URL...",
    webStartTitle = "Web Reading Explorer",
    webStartSubtitle = "Search manga, comics, webtoons, or any site and capture full pages directly into your local library.",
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
    NavTab.VIDEOS -> s.tabVideos
    NavTab.PRIVATE -> s.tabPrivate
    NavTab.SERIES -> s.tabSeries
    NavTab.COLLECTIONS -> s.tabCollections
    NavTab.HISTORY -> s.tabHistory
    NavTab.SETTINGS -> s.tabSettings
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
