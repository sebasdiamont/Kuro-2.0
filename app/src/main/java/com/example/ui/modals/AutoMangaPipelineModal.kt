package com.example.ui.modals

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Flip
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.NavigateNext
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RemoveDone
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.AppSettings
import com.example.data.model.CrawlTargetType
import com.example.data.model.DiscoveredChapterLink
import com.example.data.model.ReadingDirection
import com.example.data.model.Series
import com.example.data.model.WebSeriesCrawlDraft
import com.example.data.system.KuroDiagnostics
import com.example.data.web.DynamicWebSearchMangaService
import com.example.data.web.OnlineVideoDownloaderService
import com.example.data.web.WebSeriesCrawler
import com.example.ui.theme.KuroMonoFont
import com.example.ui.theme.LocalKuroColors
import kotlinx.coroutines.launch

private enum class AutoMangaPhase {
    INPUT,
    ANALYZING,
    SELECTING,
    FAILED
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AutoMangaPipelineModal(
    initialUrl: String,
    settings: AppSettings,
    seriesList: List<Series>,
    onStartAutoMangaCrawl: (
        draft: WebSeriesCrawlDraft,
        title: String,
        author: String,
        selectedLinks: List<DiscoveredChapterLink>,
        readingDirection: ReadingDirection,
        seriesId: String?
    ) -> Unit,
    onOpenInBrowser: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val kuro = LocalKuroColors.current
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()

    var mangaUrl by remember { mutableStateOf(initialUrl.trim()) }
    var manualMangaPageUrl by remember { mutableStateOf("") }
    var phase by remember { mutableStateOf(AutoMangaPhase.INPUT) }
    var statusText by remember { mutableStateOf("") }
    var errorText by remember { mutableStateOf<String?>(null) }

    var discoveredDraft by remember { mutableStateOf<WebSeriesCrawlDraft?>(null) }
    var title by remember { mutableStateOf("") }
    var author by remember { mutableStateOf("") }
    var direction by remember { mutableStateOf(settings.defaultReadingDirection) }
    var selectedSeriesId by remember { mutableStateOf<String?>(null) }
    var selectedKeys by remember { mutableStateOf<Set<String>>(emptySet()) }
    var chapterFilterQuery by remember { mutableStateOf("") }
    var reverseOrder by remember { mutableStateOf(false) }
    var rangeFrom by remember { mutableStateOf("") }
    var rangeTo by remember { mutableStateOf("") }
    var isLoadingMorePages by remember { mutableStateOf(false) }

    fun normalizeUrlInput(raw: String): String {
        val clean = OnlineVideoDownloaderService.normalizeInputUrl(raw)
        if (clean.isNotBlank()) return clean
        val trimmed = raw.trim()
        return if (trimmed.startsWith("http://", true) || trimmed.startsWith("https://", true)) {
            trimmed
        } else {
            "https://$trimmed"
        }
    }

    fun applyDiscoveredDraft(draft: WebSeriesCrawlDraft) {
        discoveredDraft = draft
        title = draft.seriesTitle.ifBlank { "Manga Web" }
        author = draft.author.ifBlank { draft.siteName }
        selectedKeys = draft.chapters.filter { !it.isLocked }.map { it.canonicalUrl }.toSet()
        chapterFilterQuery = ""
        reverseOrder = false
        rangeFrom = "1"
        rangeTo = draft.chapters.size.toString()
        phase = AutoMangaPhase.SELECTING
    }

    fun analyzeUrl() {
        val raw = mangaUrl.trim()
        if (raw.isBlank() || (!raw.contains('.') && !raw.startsWith("http", ignoreCase = true))) {
            errorText = "Introduce un enlace válido de la serie o capítulo (por ejemplo: https://sitio.com/manga/...)"
            return
        }
        val cleanUrl = normalizeUrlInput(raw)
        mangaUrl = cleanUrl
        errorText = null
        phase = AutoMangaPhase.ANALYZING
        statusText = "Conectando con el sitio y escaneando lista de capítulos..."

        scope.launch {
            try {
                val draft = WebSeriesCrawler.discoverChaptersFromUrlOffscreen(
                    context = context,
                    url = cleanUrl,
                    adGuardEnabled = settings.adGuardDnsEnabled,
                    onStatus = { detail -> statusText = detail }
                )?.copy(suggestedType = CrawlTargetType.MANGA)

                if (draft == null || draft.chapters.isEmpty()) {
                    errorText = draft?.warningMessage?.takeIf { it.isNotBlank() }
                        ?: "No se detectaron capítulos automáticamente en esa URL. Puedes pegar otra página manualmente abajo o pulsar «Descargar en la web»."
                    phase = AutoMangaPhase.INPUT
                    return@launch
                }

                applyDiscoveredDraft(draft)
            } catch (t: Throwable) {
                val cat = KuroDiagnostics.recordError("auto_manga_pipeline", "DISCOVER", t)
                errorText = t.message?.takeIf { it.isNotBlank() } ?: cat.userMessage
                phase = AutoMangaPhase.INPUT
            }
        }
    }

    fun analyzeManualMangaPage() {
        val cleanManual = manualMangaPageUrl.trim()
        if (cleanManual.isBlank()) {
            errorText = "Pega el enlace de la página que quieres usar para descargar."
            return
        }
        val normalizedManual = normalizeUrlInput(cleanManual)
        manualMangaPageUrl = normalizedManual
        errorText = null
        phase = AutoMangaPhase.ANALYZING
        statusText = "Conectando con la página manual…"

        scope.launch {
            val result = DynamicWebSearchMangaService.resolveManualMangaPage(
                context = context,
                rawMangaUrl = mangaUrl,
                rawManualPageUrl = normalizedManual,
                adGuardEnabled = settings.adGuardDnsEnabled,
                onStatus = { detail -> statusText = detail }
            )
            result.onSuccess { draft ->
                applyDiscoveredDraft(draft)
            }.onFailure { err ->
                errorText = err.message ?: "No se pudieron detectar capítulos desde esa página manual."
                phase = AutoMangaPhase.INPUT
            }
        }
    }

    fun loadNextChapterPage(nextUrl: String) {
        val cur = discoveredDraft ?: return
        if (isLoadingMorePages) return
        isLoadingMorePages = true
        scope.launch {
            runCatching {
                WebSeriesCrawler.discoverChaptersFromUrlOffscreen(
                    context = context,
                    url = nextUrl,
                    adGuardEnabled = settings.adGuardDnsEnabled
                )
            }.onSuccess { nextDraft ->
                if (nextDraft != null && nextDraft.chapters.isNotEmpty()) {
                    val existingUrls = cur.chapters.map { it.canonicalUrl }.toHashSet()
                    val fresh = nextDraft.chapters.filter { it.canonicalUrl !in existingUrls }
                    val merged = (cur.chapters + fresh).mapIndexed { idx, ch ->
                        ch.copy(index = idx + 1, discoveryOrder = idx + 1)
                    }
                    discoveredDraft = cur.copy(
                        chapters = merged,
                        nextPageUrl = nextDraft.nextPageUrl?.takeIf { it != nextUrl }
                    )
                    selectedKeys = selectedKeys + fresh.filter { !it.isLocked }.map { it.canonicalUrl }
                    rangeTo = merged.size.toString()
                } else {
                    discoveredDraft = cur.copy(nextPageUrl = null)
                }
            }.onFailure {
                errorText = "No se pudo cargar la página siguiente de capítulos."
            }
            isLoadingMorePages = false
        }
    }

    Dialog(
        onDismissRequest = {
            if (phase != AutoMangaPhase.ANALYZING && !isLoadingMorePages) onDismiss()
        },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = kuro.bgSurface,
            shape = RoundedCornerShape(22.dp),
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(10.dp)
                .border(1.dp, kuro.border, RoundedCornerShape(22.dp))
                .testTag("auto_manga_pipeline_dialog")
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Header
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(kuro.accentSubtle)
                    ) {
                        Icon(Icons.Default.Collections, contentDescription = null, tint = kuro.accent)
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Manga Automático por Enlace",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = kuro.textPrimary
                        )
                        Text(
                            text = "Detecta capítulos, elige cuáles bajar y captura imágenes automáticamente",
                            style = MaterialTheme.typography.labelSmall,
                            color = kuro.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        enabled = phase != AutoMangaPhase.ANALYZING,
                        modifier = Modifier
                            .defaultMinSize(48.dp, 48.dp)
                            .testTag("auto_manga_close_btn")
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "Cerrar", tint = kuro.textMuted)
                    }
                }
                HorizontalDivider(color = kuro.border)

                when (phase) {
                    AutoMangaPhase.INPUT -> {
                        var showManualMangaOverride by remember {
                            mutableStateOf(!errorText.isNullOrBlank() || manualMangaPageUrl.isNotBlank())
                        }
                        LaunchedEffect(errorText) {
                            if (!errorText.isNullOrBlank()) {
                                showManualMangaOverride = true
                            }
                        }

                        Column(
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .verticalScroll(rememberScrollState())
                                .padding(16.dp)
                        ) {
                            OutlinedTextField(
                                value = mangaUrl,
                                onValueChange = { mangaUrl = it; errorText = null },
                                label = { Text("URL de la serie o capítulo de manga (cualquier dominio)") },
                                placeholder = { Text("https://sitio.com/manga/nombre-obra") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                keyboardActions = KeyboardActions(onSearch = { analyzeUrl() }),
                                trailingIcon = {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        if (mangaUrl.isNotEmpty()) {
                                            IconButton(
                                                onClick = { mangaUrl = ""; errorText = null },
                                                modifier = Modifier.size(48.dp)
                                            ) {
                                                Icon(Icons.Default.Close, "Limpiar", tint = kuro.textMuted)
                                            }
                                        }
                                        IconButton(
                                            onClick = {
                                                val clip = runCatching { clipboard.getText()?.text?.trim().orEmpty() }.getOrDefault("")
                                                if (clip.isNotBlank()) {
                                                    mangaUrl = clip
                                                    errorText = null
                                                }
                                            },
                                            modifier = Modifier
                                                .size(48.dp)
                                                .testTag("auto_manga_paste_btn")
                                        ) {
                                            Icon(Icons.Default.ContentPaste, "Pegar", tint = kuro.accent)
                                        }
                                    }
                                },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("auto_manga_url_input")
                            )

                            Button(
                                onClick = ::analyzeUrl,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = kuro.accent,
                                    contentColor = Color.White
                                ),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("auto_manga_analyze_btn")
                            ) {
                                Icon(Icons.Default.Search, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text("Detectar capítulos automáticamente", fontWeight = FontWeight.Bold)
                            }

                            if (!errorText.isNullOrBlank()) {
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
                                            text = errorText!!,
                                            color = kuro.danger,
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                        val fallbackOpenTarget = manualMangaPageUrl.trim()
                                            .takeIf { it.startsWith("http://", true) || it.startsWith("https://", true) }
                                            ?: mangaUrl.trim().takeIf { it.contains('.') || it.startsWith("http", true) }
                                        if (fallbackOpenTarget != null) {
                                            OutlinedButton(
                                                onClick = {
                                                    val target = normalizeUrlInput(fallbackOpenTarget)
                                                    onDismiss()
                                                    onOpenInBrowser(target)
                                                },
                                                shape = RoundedCornerShape(10.dp),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .heightIn(min = 48.dp)
                                                    .testTag("auto_manga_open_browser_btn")
                                            ) {
                                                Icon(Icons.Default.Language, null, tint = kuro.accent)
                                                Spacer(Modifier.width(8.dp))
                                                Text("Abrir en Navegador Web Kuro", color = kuro.textPrimary)
                                            }
                                        }
                                    }
                                }
                            }

                            if (!showManualMangaOverride) {
                                TextButton(
                                    onClick = { showManualMangaOverride = true },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("toggle_manual_manga_page_btn")
                                ) {
                                    Icon(Icons.Default.OpenInNew, null, modifier = Modifier.size(16.dp), tint = kuro.textSecondary)
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = "¿Prefieres poner el link de otra página de descarga manualmente?",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = kuro.textSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            AnimatedVisibility(visible = showManualMangaOverride) {
                                Surface(
                                    color = kuro.bgElevated,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .border(
                                            1.dp,
                                            if (!errorText.isNullOrBlank()) kuro.accent.copy(alpha = 0.55f) else kuro.border,
                                            RoundedCornerShape(14.dp)
                                        )
                                ) {
                                    Column(
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.padding(12.dp)
                                    ) {
                                        Text(
                                            text = if (!errorText.isNullOrBlank()) {
                                                "¿No encontró nada? Pega una página de descarga manualmente"
                                            } else {
                                                "Usar página de descarga o lectura manual"
                                            },
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = kuro.textPrimary
                                        )
                                        Text(
                                            text = "Pega cualquier web alternativa, mirror o descargador de manga y Kuro detectará los capítulos automáticamente.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = kuro.textSecondary
                                        )
                                        OutlinedTextField(
                                            value = manualMangaPageUrl,
                                            onValueChange = { manualMangaPageUrl = it; errorText = null },
                                            label = { Text("Link de página de descarga") },
                                            placeholder = { Text("https://...") },
                                            singleLine = true,
                                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                                            keyboardActions = KeyboardActions(onGo = { analyzeManualMangaPage() }),
                                            trailingIcon = {
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    if (manualMangaPageUrl.isNotBlank()) {
                                                        IconButton(
                                                            onClick = { manualMangaPageUrl = "" },
                                                            modifier = Modifier.size(48.dp)
                                                        ) {
                                                            Icon(Icons.Default.Close, "Limpiar página", tint = kuro.textMuted)
                                                        }
                                                    }
                                                    IconButton(
                                                        onClick = {
                                                            val pasted = runCatching { clipboard.getText()?.text?.trim().orEmpty() }.getOrDefault("")
                                                            if (pasted.isNotBlank()) manualMangaPageUrl = pasted
                                                        },
                                                        modifier = Modifier
                                                            .size(48.dp)
                                                            .testTag("manual_manga_page_paste_btn")
                                                    ) {
                                                        Icon(Icons.Default.ContentPaste, "Pegar página", tint = kuro.accent)
                                                    }
                                                }
                                            },
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("manual_manga_page_input")
                                        )
                                        Button(
                                            enabled = manualMangaPageUrl.trim().isNotBlank(),
                                            onClick = ::analyzeManualMangaPage,
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = kuro.accent,
                                                contentColor = Color.White,
                                                disabledContainerColor = kuro.bgCard,
                                                disabledContentColor = kuro.textMuted
                                            ),
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(min = 48.dp)
                                                .testTag("manual_manga_page_resolve_btn")
                                        ) {
                                            Icon(Icons.Default.CloudDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.width(8.dp))
                                            Text("Usar esta página para descargar", fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                            }

                            val previewMangaQuery = remember(mangaUrl) {
                                DynamicWebSearchMangaService.buildMangaWebSearchQuery(mangaUrl)
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                OutlinedButton(
                                    onClick = {
                                        val cleanManga = OnlineVideoDownloaderService.normalizeInputUrl(mangaUrl)
                                        if (cleanManga.isNotBlank()) {
                                            runCatching { clipboard.setText(AnnotatedString(cleanManga)) }
                                        }
                                        val searchUrl = DynamicWebSearchMangaService.buildMangaWebSearchUrl(
                                            rawMangaUrl = mangaUrl,
                                            searchEngine = settings.webSearchEngine
                                        )
                                        onDismiss()
                                        onOpenInBrowser(searchUrl)
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("manga_download_on_web_btn")
                                ) {
                                    Icon(Icons.Default.Language, contentDescription = null, tint = kuro.accent)
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = "Descargar en la web",
                                        fontWeight = FontWeight.Bold,
                                        color = kuro.textPrimary
                                    )
                                }
                                Text(
                                    text = "Busca directo en el navegador: «$previewMangaQuery»",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = kuro.textMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 4.dp)
                                )
                            }

                            Surface(
                                color = kuro.bgCard,
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(1.dp, kuro.border, RoundedCornerShape(16.dp))
                            ) {
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.padding(14.dp)
                                ) {
                                    Text(
                                        text = "Formato de lectura predeterminado",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        color = kuro.textPrimary
                                    )
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        ReadingDirection.entries.forEach { dir ->
                                            val active = direction == dir
                                            Box(
                                                contentAlignment = Alignment.Center,
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .heightIn(min = 48.dp)
                                                    .clip(RoundedCornerShape(12.dp))
                                                    .background(if (active) kuro.accentSubtle else kuro.bgElevated)
                                                    .border(
                                                        1.dp,
                                                        if (active) kuro.accent else kuro.border,
                                                        RoundedCornerShape(12.dp)
                                                    )
                                                    .clickable { direction = dir }
                                                    .padding(horizontal = 8.dp, vertical = 8.dp)
                                            ) {
                                                Text(
                                                    text = dir.label,
                                                    style = MaterialTheme.typography.labelMedium,
                                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                                    color = if (active) kuro.accent else kuro.textSecondary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp)
                        ) {
                            OutlinedButton(
                                onClick = onDismiss,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            ) {
                                Text("Cerrar", maxLines = 1, softWrap = false)
                            }
                        }
                    }

                    AutoMangaPhase.ANALYZING -> {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .padding(24.dp)
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(16.dp)
                            ) {
                                CircularProgressIndicator(color = kuro.accent, modifier = Modifier.size(48.dp))
                                Text(
                                    text = statusText.ifBlank { "Analizando enlace..." },
                                    style = MaterialTheme.typography.titleSmall,
                                    color = kuro.textPrimary
                                )
                                LinearProgressIndicator(
                                    color = kuro.accent,
                                    trackColor = kuro.bgElevated,
                                    modifier = Modifier.fillMaxWidth(0.8f)
                                )
                            }
                        }
                    }

                    AutoMangaPhase.FAILED -> {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .padding(20.dp)
                        ) {
                            Spacer(Modifier.weight(0.5f))
                            Icon(
                                Icons.Default.ErrorOutline,
                                contentDescription = null,
                                tint = kuro.danger,
                                modifier = Modifier.size(54.dp)
                            )
                            Text(
                                text = "No se pudo leer el índice",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = kuro.textPrimary
                            )
                            Text(
                                text = errorText ?: "Verifica la URL o ábrela en el navegador integrado.",
                                style = MaterialTheme.typography.bodySmall,
                                color = kuro.textSecondary
                            )
                            Spacer(Modifier.weight(1f))
                            OutlinedButton(
                                onClick = {
                                    val target = normalizeUrlInput(mangaUrl)
                                    onDismiss()
                                    onOpenInBrowser(target)
                                },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("auto_manga_open_browser_btn")
                            ) {
                                Icon(Icons.Default.Language, contentDescription = null, tint = kuro.accent)
                                Spacer(Modifier.width(8.dp))
                                Text("Abrir enlace en Navegador Web")
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                                OutlinedButton(
                                    onClick = { phase = AutoMangaPhase.INPUT },
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                                ) {
                                    Text("Cambiar URL", maxLines = 1, softWrap = false)
                                }
                                Button(
                                    onClick = ::analyzeUrl,
                                    colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                                ) {
                                    Icon(Icons.Default.Refresh, contentDescription = null)
                                    Spacer(Modifier.width(6.dp))
                                    Text("Reintentar", maxLines = 1, softWrap = false)
                                }
                            }
                        }
                    }

                    AutoMangaPhase.SELECTING -> {
                        val draft = discoveredDraft!!
                        val orderedChapters = remember(draft.chapters, reverseOrder) {
                            if (reverseOrder) draft.chapters.asReversed() else draft.chapters
                        }
                        val filteredChapters = remember(orderedChapters, chapterFilterQuery) {
                            val q = chapterFilterQuery.trim().lowercase()
                            if (q.isEmpty()) orderedChapters
                            else orderedChapters.filter {
                                it.title.lowercase().contains(q) || it.discoveryOrder.toString() == q
                            }
                        }
                        val selectedOrdered = remember(orderedChapters, selectedKeys) {
                            orderedChapters.filter { !it.isLocked && it.canonicalUrl in selectedKeys }
                        }
                        val lockedCount = remember(draft.chapters) { draft.chapters.count { it.isLocked } }

                        LazyColumn(
                            contentPadding = PaddingValues(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            item {
                                Surface(
                                    color = kuro.bgCard,
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .border(1.dp, kuro.border, RoundedCornerShape(16.dp))
                                ) {
                                    Column(
                                        verticalArrangement = Arrangement.spacedBy(10.dp),
                                        modifier = Modifier.padding(12.dp)
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text(
                                                text = "${draft.siteName} · ${draft.chapters.size} cap. detectados",
                                                fontFamily = KuroMonoFont,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = kuro.accent
                                            )
                                            TextButton(onClick = { phase = AutoMangaPhase.INPUT }) {
                                                Text("Otra URL", color = kuro.accentSecondary)
                                            }
                                        }
                                        OutlinedTextField(
                                            value = title,
                                            onValueChange = { title = it },
                                            label = { Text("Título del manga") },
                                            singleLine = true,
                                            modifier = Modifier.fillMaxWidth().testTag("auto_manga_title_input")
                                        )
                                        OutlinedTextField(
                                            value = author,
                                            onValueChange = { author = it },
                                            label = { Text("Autor / Sitio") },
                                            singleLine = true,
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            modifier = Modifier.horizontalScroll(rememberScrollState())
                                        ) {
                                            ReadingDirection.entries.forEach { dir ->
                                                val active = direction == dir
                                                Box(
                                                    contentAlignment = Alignment.Center,
                                                    modifier = Modifier
                                                        .heightIn(min = 48.dp)
                                                        .clip(RoundedCornerShape(10.dp))
                                                        .background(if (active) kuro.accentSubtle else kuro.bgElevated)
                                                        .border(1.dp, if (active) kuro.accent else kuro.border, RoundedCornerShape(10.dp))
                                                        .clickable { direction = dir }
                                                        .padding(horizontal = 12.dp, vertical = 8.dp)
                                                ) {
                                                    Text(
                                                        text = dir.label,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = if (active) kuro.accent else kuro.textSecondary
                                                    )
                                                }
                                            }
                                        }
                                        if (seriesList.isNotEmpty()) {
                                            Row(
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                modifier = Modifier.horizontalScroll(rememberScrollState())
                                            ) {
                                                Text("Serie:", style = MaterialTheme.typography.labelSmall, color = kuro.textMuted)
                                                val indivActive = selectedSeriesId == null
                                                Box(
                                                    contentAlignment = Alignment.Center,
                                                    modifier = Modifier
                                                        .heightIn(min = 40.dp)
                                                        .clip(RoundedCornerShape(8.dp))
                                                        .background(if (indivActive) kuro.accentSubtle else kuro.bgElevated)
                                                        .border(1.dp, if (indivActive) kuro.accent else kuro.border, RoundedCornerShape(8.dp))
                                                        .clickable { selectedSeriesId = null }
                                                        .padding(horizontal = 10.dp, vertical = 6.dp)
                                                ) {
                                                    Text("Individual", style = MaterialTheme.typography.labelSmall, color = if (indivActive) kuro.accent else kuro.textSecondary)
                                                }
                                                seriesList.forEach { ser ->
                                                    val serActive = selectedSeriesId == ser.id
                                                    Box(
                                                        contentAlignment = Alignment.Center,
                                                        modifier = Modifier
                                                            .heightIn(min = 40.dp)
                                                            .clip(RoundedCornerShape(8.dp))
                                                            .background(if (serActive) kuro.accentSubtle else kuro.bgElevated)
                                                            .border(1.dp, if (serActive) kuro.accent else kuro.border, RoundedCornerShape(8.dp))
                                                            .clickable { selectedSeriesId = ser.id }
                                                            .padding(horizontal = 10.dp, vertical = 6.dp)
                                                    ) {
                                                        Text(ser.title, style = MaterialTheme.typography.labelSmall, color = if (serActive) kuro.accent else kuro.textSecondary, maxLines = 1)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            item {
                                Surface(
                                    color = kuro.bgCard,
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .border(1.dp, kuro.border, RoundedCornerShape(16.dp))
                                ) {
                                    Column(
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.padding(12.dp)
                                    ) {
                                        OutlinedTextField(
                                            value = chapterFilterQuery,
                                            onValueChange = { chapterFilterQuery = it },
                                            placeholder = { Text("Buscar capítulo...") },
                                            leadingIcon = { Icon(Icons.Default.Search, null, tint = kuro.textMuted) },
                                            singleLine = true,
                                            modifier = Modifier.fillMaxWidth()
                                        )

                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            OutlinedButton(
                                                onClick = {
                                                    selectedKeys = draft.chapters.filter { !it.isLocked }.map { it.canonicalUrl }.toSet()
                                                },
                                                shape = RoundedCornerShape(10.dp),
                                                modifier = Modifier.heightIn(min = 48.dp)
                                            ) {
                                                Icon(Icons.Default.DoneAll, null, tint = kuro.accent, modifier = Modifier.size(16.dp))
                                                Spacer(Modifier.width(4.dp))
                                                Text("Todos", color = kuro.textPrimary)
                                            }
                                            OutlinedButton(
                                                onClick = { selectedKeys = emptySet() },
                                                shape = RoundedCornerShape(10.dp),
                                                modifier = Modifier.heightIn(min = 48.dp)
                                            ) {
                                                Icon(Icons.Default.RemoveDone, null, tint = kuro.textSecondary, modifier = Modifier.size(16.dp))
                                                Spacer(Modifier.width(4.dp))
                                                Text("Ninguno", color = kuro.textPrimary)
                                            }
                                            OutlinedButton(
                                                onClick = {
                                                    val allUnlocked = draft.chapters.filter { !it.isLocked }.map { it.canonicalUrl }.toSet()
                                                    selectedKeys = allUnlocked - selectedKeys
                                                },
                                                shape = RoundedCornerShape(10.dp),
                                                modifier = Modifier.heightIn(min = 48.dp)
                                            ) {
                                                Icon(Icons.Default.Flip, null, tint = kuro.infoAccent, modifier = Modifier.size(16.dp))
                                                Spacer(Modifier.width(4.dp))
                                                Text("Invertir", color = kuro.textPrimary)
                                            }
                                            OutlinedButton(
                                                onClick = { reverseOrder = !reverseOrder },
                                                shape = RoundedCornerShape(10.dp),
                                                modifier = Modifier.heightIn(min = 48.dp)
                                            ) {
                                                Icon(Icons.Default.SwapVert, null, tint = kuro.accentSecondary, modifier = Modifier.size(16.dp))
                                                Spacer(Modifier.width(4.dp))
                                                Text(if (reverseOrder) "1 → N" else "N → 1", color = kuro.textPrimary)
                                            }
                                        }

                                        // Quick Range Selector
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            OutlinedTextField(
                                                value = rangeFrom,
                                                onValueChange = { v -> rangeFrom = v.filter { it.isDigit() } },
                                                label = { Text("Desde #") },
                                                singleLine = true,
                                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                                modifier = Modifier.weight(1f)
                                            )
                                            OutlinedTextField(
                                                value = rangeTo,
                                                onValueChange = { v -> rangeTo = v.filter { it.isDigit() } },
                                                label = { Text("Hasta #") },
                                                singleLine = true,
                                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                                modifier = Modifier.weight(1f)
                                            )
                                            Button(
                                                onClick = {
                                                    val a = rangeFrom.toIntOrNull() ?: 1
                                                    val b = rangeTo.toIntOrNull() ?: draft.chapters.size
                                                    val lo = minOf(a, b)
                                                    val hi = maxOf(a, b)
                                                    selectedKeys = draft.chapters
                                                        .filter { !it.isLocked && it.discoveryOrder in lo..hi }
                                                        .map { it.canonicalUrl }
                                                        .toSet()
                                                },
                                                colors = ButtonDefaults.buttonColors(containerColor = kuro.bgElevated),
                                                shape = RoundedCornerShape(10.dp),
                                                modifier = Modifier.heightIn(min = 48.dp)
                                            ) {
                                                Icon(Icons.Default.CheckBox, null, tint = kuro.accent, modifier = Modifier.size(16.dp))
                                                Spacer(Modifier.width(4.dp))
                                                Text("Rango", color = kuro.accent)
                                            }
                                        }

                                        if (lockedCount > 0) {
                                            Text(
                                                text = "$lockedCount capítulo(s) bloqueado(s)/VIP se omitirán automáticamente.",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = kuro.warning
                                            )
                                        }
                                    }
                                }
                            }

                            items(filteredChapters, key = { it.canonicalUrl }) { ch ->
                                val isSelected = !ch.isLocked && ch.canonicalUrl in selectedKeys
                                Surface(
                                    color = when {
                                        ch.isLocked -> kuro.bgBase.copy(alpha = 0.6f)
                                        isSelected -> kuro.bgCard
                                        else -> kuro.bgSurface
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .border(
                                            1.dp,
                                            if (isSelected) kuro.accent.copy(alpha = 0.55f) else kuro.border,
                                            RoundedCornerShape(12.dp)
                                        )
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable(enabled = !ch.isLocked) {
                                            selectedKeys = if (isSelected) {
                                                selectedKeys - ch.canonicalUrl
                                            } else {
                                                selectedKeys + ch.canonicalUrl
                                            }
                                        }
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 52.dp)
                                            .padding(horizontal = 12.dp, vertical = 6.dp)
                                    ) {
                                        Text(
                                            text = "#${ch.discoveryOrder}",
                                            fontFamily = KuroMonoFont,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (isSelected) kuro.accent else kuro.textMuted,
                                            modifier = Modifier.width(42.dp)
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = ch.title,
                                                style = MaterialTheme.typography.bodySmall,
                                                fontWeight = FontWeight.Medium,
                                                color = if (ch.isLocked) kuro.textMuted else kuro.textPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = if (ch.isLocked) ch.lockReason.ifBlank { "VIP / Bloqueado" } else ch.canonicalUrl,
                                                fontFamily = KuroMonoFont,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = if (ch.isLocked) kuro.danger else kuro.textMuted,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        if (ch.isLocked) {
                                            Icon(Icons.Default.Lock, "Bloqueado", tint = kuro.danger, modifier = Modifier.size(18.dp))
                                        } else {
                                            Checkbox(
                                                checked = isSelected,
                                                onCheckedChange = { checked ->
                                                    selectedKeys = if (checked) {
                                                        selectedKeys + ch.canonicalUrl
                                                    } else {
                                                        selectedKeys - ch.canonicalUrl
                                                    }
                                                },
                                                colors = CheckboxDefaults.colors(checkedColor = kuro.accent),
                                                modifier = Modifier.testTag("auto_manga_ch_check_${ch.discoveryOrder}")
                                            )
                                        }
                                    }
                                }
                            }

                            if (!draft.nextPageUrl.isNullOrBlank()) {
                                item {
                                    OutlinedButton(
                                        enabled = !isLoadingMorePages,
                                        onClick = { loadNextChapterPage(draft.nextPageUrl!!) },
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                    ) {
                                        if (isLoadingMorePages) {
                                            CircularProgressIndicator(color = kuro.accent, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                                        } else {
                                            Icon(Icons.Default.NavigateNext, null, tint = kuro.accent)
                                        }
                                        Spacer(Modifier.width(6.dp))
                                        Text(if (isLoadingMorePages) "Cargando más capítulos..." else "Cargar más capítulos de la página siguiente")
                                    }
                                }
                            }
                        }

                        // Sticky bottom action bar
                        Surface(
                            color = kuro.bgCard,
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(0.5.dp, kuro.border)
                        ) {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.padding(14.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = "${selectedOrdered.size} de ${draft.chapters.size} capítulos seleccionados",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = if (selectedOrdered.isNotEmpty()) kuro.accent else kuro.textMuted
                                    )
                                    Text(
                                        text = "Captura automática por capítulo",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = kuro.textSecondary
                                    )
                                }
                                Button(
                                    enabled = selectedOrdered.isNotEmpty() && !isLoadingMorePages,
                                    onClick = {
                                        onStartAutoMangaCrawl(
                                            draft,
                                            title.trim().ifBlank { draft.seriesTitle },
                                            author.trim().ifBlank { draft.author },
                                            selectedOrdered,
                                            direction,
                                            selectedSeriesId
                                        )
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 50.dp)
                                        .testTag("auto_manga_start_download_btn")
                                ) {
                                    Icon(Icons.Default.PlayArrow, contentDescription = null)
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = "Descargar ${selectedOrdered.size} capítulo(s) automáticamente",
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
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
