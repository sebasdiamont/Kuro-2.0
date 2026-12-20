package com.example.data.web

import android.content.Context
import android.webkit.CookieManager
import com.example.data.model.CrawlTargetType
import com.example.data.model.DiscoveredChapterLink
import com.example.data.model.DiscoveredChapterStatus
import com.example.data.model.ExtractedNovelChapter
import com.example.data.model.WebSeriesCrawlDraft
import com.example.data.system.AdaptiveResourceManager
import com.example.data.system.DiagnosticSeverity
import com.example.data.system.KuroDiagnostics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.zip.GZIPInputStream

/**
 * Motor universal de descarga de libros y novelas creado desde cero para Kuro Library.
 * Funciona exclusivamente con el enlace del libro o de cualquier capítulo (WebNovel, AO3,
 * Wattpad, RoyalRoad, ScribbleHub, FanFiction, NovelFull/NovelBin, LightNovelPub, Syosetu,
 * Kakuyomu, Gutenberg, Standard Ebooks y webs genéricas), sin depender de servicios externos.
 */
object KuroNovelEngine {

    private const val MAX_TOC_PAGES = 80
    private const val MAX_NEXT_CHAIN_CHAPTERS = 200
    private const val MAX_WATTPAD_PART_PAGES = 10

    private data class HttpResponsePayload(
        val finalUrl: String,
        val statusCode: Int,
        val body: String,
        val setCookies: List<String> = emptyList(),
        val headers: Map<String, String> = emptyMap()
    )

    suspend fun acquireNovelAsValidatedEpub(
        context: Context,
        novelUrl: String,
        adGuardEnabled: Boolean,
        expectedChapterCountHint: Int = 0,
        preferredSource: NovelAcquisitionSource = NovelAcquisitionSource.KURO_UNIVERSAL,
        onStatus: (String) -> Unit,
        onProgress: ((completed: Int, total: Int) -> Unit)? = null
    ): NovelEpubAcquisitionResult {
        val workDir = File(context.filesDir, "kuro_novel_pipeline").apply { mkdirs() }
        val normalizedUrl = KuroNovelParsers.normalizeInputUrl(novelUrl)
        if (normalizedUrl.isBlank()) {
            throw IllegalArgumentException("El enlace del libro no es válido.")
        }

        // 0. Unshorten short URLs (w.tt, bit.ly, etc.)
        onStatus("Analizando enlace del libro…")
        val resolvedInputUrl = withContext(Dispatchers.IO) {
            if (KuroNovelParsers.isShortenerHost(normalizedUrl)) {
                resolveRedirectsOnly(normalizedUrl, context) ?: normalizedUrl
            } else {
                normalizedUrl
            }
        }
        val platform = KuroNovelParsers.detectPlatform(resolvedInputUrl)
        KuroDiagnostics.record(
            operation = "kuro_novel_engine",
            stage = "INIT",
            message = "Iniciando descarga (${preferredSource.id}, ${platform.displayName}): ${KuroDiagnostics.sanitizeUrl(resolvedInputUrl)}"
        )

        // 1. Direct .epub URL fast-path
        val directEpub = withContext(Dispatchers.IO) {
            runCatching { tryDownloadDirectEpubUrl(resolvedInputUrl, workDir, onStatus) }.getOrNull()
        }
        if (directEpub != null) {
            onProgress?.invoke(1, 1)
            return directEpub
        }

        // 2. AO3 specialized pipeline (Official EPUB with 429 retry + ?view_full_work=true fallback)
        val ao3WorkId = KuroNovelParsers.extractAo3WorkId(resolvedInputUrl)
        if (preferredSource == NovelAcquisitionSource.AO3_OFFICIAL && ao3WorkId.isNullOrBlank()) {
            throw IllegalStateException("La fuente AO3 EPUB Oficial requiere un enlace válido de Archive of Our Own (/works/ID).")
        }
        if (!ao3WorkId.isNullOrBlank() && preferredSource != NovelAcquisitionSource.KURO_WEB_DEEP) {
            if (preferredSource == NovelAcquisitionSource.KURO_UNIVERSAL ||
                preferredSource == NovelAcquisitionSource.AO3_OFFICIAL
            ) {
                onStatus("Descargando EPUB oficial de AO3…")
                val ao3Official = tryAcquireAo3OfficialWithRetry(
                    context = context,
                    workId = ao3WorkId,
                    sourceUrl = resolvedInputUrl,
                    workDir = workDir,
                    onStatus = onStatus
                )
                if (ao3Official.isSuccess) {
                    onProgress?.invoke(1, 1)
                    return ao3Official.getOrThrow()
                }
                if (preferredSource == NovelAcquisitionSource.AO3_OFFICIAL) {
                    throw IllegalStateException(
                        "Falló AO3 EPUB Oficial: ${ao3Official.exceptionOrNull()?.message ?: "error de red"}. Prueba el Motor Universal Kuro."
                    )
                }
            }

            // Full-work single-shot HTML extraction for AO3 (fast + bypasses EPUB download throttles)
            onStatus("Extrayendo obra completa desde AO3…")
            val fullWorkResult = withContext(Dispatchers.IO) {
                runCatching { tryAcquireAo3FullWorkHtml(context, ao3WorkId, resolvedInputUrl, workDir) }.getOrNull()
            }
            if (fullWorkResult != null) {
                onProgress?.invoke(fullWorkResult.chapters.size, fullWorkResult.chapters.size)
                return fullWorkResult
            }
        }

        // 3. Embedded EPUB link discovery on open-library pages (Gutenberg / Standard Ebooks / etc.)
        if (platform == KuroNovelPlatform.GUTENBERG || platform == KuroNovelPlatform.STANDARD_EBOOKS) {
            onStatus("Buscando descarga EPUB directa en ${platform.displayName}…")
            val embeddedEpub = withContext(Dispatchers.IO) {
                runCatching {
                    val pageResp = httpGetWithHeaders(
                        targetUrl = resolvedInputUrl,
                        userAgent = HiddenWebViewHost.resolveBrowserUserAgent(context),
                        cookies = safeGetCookies(resolvedInputUrl),
                        referer = resolvedInputUrl
                    )
                    val epubHref = pageResp?.body?.let { KuroNovelParsers.findEmbeddedEpubUrl(it, pageResp.finalUrl) }
                    if (!epubHref.isNullOrBlank()) {
                        tryDownloadDirectEpubUrl(epubHref, workDir, onStatus)?.copy(
                            sourceUsed = "Kuro Universal (${platform.displayName} EPUB)"
                        )
                    } else null
                }.getOrNull()
            }
            if (embeddedEpub != null) {
                onProgress?.invoke(1, 1)
                return embeddedEpub
            }
        }

        // 4. Universal Book Resolution + Chapter Index Discovery
        val deepOnly = preferredSource == NovelAcquisitionSource.KURO_WEB_DEEP
        val fastOnly = preferredSource == NovelAcquisitionSource.KURO_HTTP_FAST

        onStatus("Resolviendo ficha e índice de capítulos (${platform.displayName})…")
        val preExtractedChapters = ConcurrentHashMap<String, ExtractedNovelChapter>()
        var discoveredViaBrowserEye = false
        var draft = if (!deepOnly) {
            withContext(Dispatchers.IO) {
                runCatching {
                    discoverBookChaptersViaHttp(
                        context = context,
                        inputUrl = resolvedInputUrl,
                        preExtractedChapters = preExtractedChapters,
                        onStatus = onStatus
                    )
                }.getOrNull()
            }
        } else null

        if ((draft == null || draft.chapters.isEmpty()) && !fastOnly) {
            discoveredViaBrowserEye = true
            onStatus("Activando Ojos Reales de Kuro (${platform.displayName})…")
            val targetForBrowser = KuroNovelParsers.inferParentBookUrl(resolvedInputUrl)
                ?.let { parent ->
                    if (platform == KuroNovelPlatform.WEBNOVEL) {
                        val bookId = KuroNovelParsers.extractWebNovelBookId(resolvedInputUrl)
                        val slug = KuroNovelParsers.extractWebNovelBookSlug(resolvedInputUrl).orEmpty()
                        when {
                            !bookId.isNullOrBlank() && slug.isNotBlank() -> "https://www.webnovel.com/book/${slug}_$bookId/catalog"
                            !bookId.isNullOrBlank() -> "https://www.webnovel.com/book/$bookId"
                            else -> parent
                        }
                    } else parent
                } ?: resolvedInputUrl

            draft = discoverBookChaptersViaOffscreenWebView(
                context = context,
                startUrl = targetForBrowser,
                adGuardEnabled = adGuardEnabled,
                onStatus = onStatus
            )
            if ((draft == null || draft.chapters.isEmpty()) && targetForBrowser != resolvedInputUrl) {
                draft = discoverBookChaptersViaOffscreenWebView(
                    context = context,
                    startUrl = resolvedInputUrl,
                    adGuardEnabled = adGuardEnabled,
                    onStatus = onStatus
                )
            }
        }

        if (draft == null) {
            throw IllegalStateException("No se pudo analizar el enlace proporcionado ($resolvedInputUrl).")
        }

        val unlocked = draft.chapters.filter { !it.isLocked }
        if (unlocked.isEmpty()) {
            if (draft.warningMessage == WebSeriesCrawler.CLOUDFLARE_ACTIONABLE_ERROR) {
                throw IllegalStateException(WebSeriesCrawler.CLOUDFLARE_ACTIONABLE_ERROR)
            }
            // Last-chance direct single-page extraction
            val single = extractChapterContent(
                context = context,
                link = DiscoveredChapterLink(
                    id = resolvedInputUrl,
                    index = 1,
                    title = draft.seriesTitle.ifBlank { "Capítulo 1" },
                    url = resolvedInputUrl
                ),
                adGuardEnabled = adGuardEnabled,
                allowHttp = !deepOnly,
                allowWebView = !fastOnly
            ).chapter
            if (single != null) {
                val cookies = safeGetCookies(resolvedInputUrl)
                val coverBytes = resolveCoverBytes(context, draft.coverUrl, resolvedInputUrl, cookies)
                val file = File(workDir, "kuro_single_${System.currentTimeMillis()}.epub")
                EpubBuilder.buildEpub(
                    outputFile = file,
                    title = draft.seriesTitle.ifBlank { single.title },
                    author = draft.author,
                    summary = draft.summary,
                    chapters = listOf(single.copy(chapterNumber = 1)),
                    coverBytes = coverBytes,
                    embedImages = true,
                    imageReferer = resolvedInputUrl,
                    imageCookies = cookies
                )
                val pkg = DocxConverter.extractPackageFromEpubFile(file)
                onProgress?.invoke(1, 1)
                return NovelEpubAcquisitionResult(
                    sourceUsed = "Motor Universal Kuro (lectura directa)",
                    epubFile = file,
                    title = pkg.title,
                    author = pkg.author,
                    summary = pkg.summary,
                    coverBytes = pkg.coverBytes ?: coverBytes,
                    chapters = pkg.chapters,
                    expectedChapterCount = pkg.chapters.size,
                    isComplete = true
                )
            }
            throw IllegalStateException(
                draft.warningMessage?.takeIf { it.isNotBlank() }
                    ?: "Todos los capítulos detectados están bloqueados/VIP o no hay contenido accesible."
            )
        }

        // 5. Turbo Parallel / Authenticated In-Browser Session Chapter Extraction
        val totalToExtract = unlocked.size
        val defaultConc = AdaptiveResourceManager.recommendAdaptiveNetConcurrency(context).coerceIn(6, 20)
        val effectiveConc = when (platform) {
            KuroNovelPlatform.AO3, KuroNovelPlatform.FANFICTION, KuroNovelPlatform.FICTIONPRESS -> defaultConc.coerceAtMost(4)
            KuroNovelPlatform.WATTPAD -> defaultConc.coerceAtMost(10)
            else -> defaultConc
        }.coerceAtMost(totalToExtract.coerceAtLeast(1))

        val resultsMap = ConcurrentHashMap<Int, ExtractedNovelChapter?>()
        val lastUiReportMs = AtomicLong(0L)
        onProgress?.invoke(0, totalToExtract)

        // Pre-fill cached chapters from Next-Chapter chain discovery
        val uncachedEntries = mutableListOf<Pair<Int, DiscoveredChapterLink>>()
        unlocked.forEachIndexed { idx, link ->
            val cached = preExtractedChapters[link.canonicalUrl]
                ?: preExtractedChapters[WebSeriesCrawler.normalizeChapterUrl(link.url)]
            if (cached != null) {
                resultsMap[idx] = cached.copy(chapterNumber = link.index, title = link.title.ifBlank { cached.title })
            } else {
                uncachedEntries.add(idx to link)
            }
        }

        // Phase 5A: Fast HTTP/API extraction when site allows direct HTTP (and not deep-only / browser-eye-protected)
        val remainingAfterHttp = mutableListOf<Pair<Int, DiscoveredChapterLink>>()
        if (!deepOnly && !discoveredViaBrowserEye && uncachedEntries.isNotEmpty()) {
            val httpChannel = Channel<Pair<Int, DiscoveredChapterLink>>(uncachedEntries.size)
            uncachedEntries.forEach { httpChannel.trySend(it) }
            httpChannel.close()
            val httpDone = AtomicInteger(resultsMap.size)
            val httpConc = effectiveConc.coerceAtMost(uncachedEntries.size)
            coroutineScope {
                repeat(httpConc) {
                    launch(Dispatchers.IO) {
                        for ((idx, link) in httpChannel) {
                            val res = runCatching { tryExtractChapterViaHttp(context, link) }.getOrNull()
                            if (res?.chapter != null) {
                                resultsMap[idx] = res.chapter
                            } else if (res?.skippedReason?.startsWith("LOCKED:") != true) {
                                synchronized(remainingAfterHttp) { remainingAfterHttp.add(idx to link) }
                            }
                            val done = httpDone.incrementAndGet()
                            val now = System.currentTimeMillis()
                            val prev = lastUiReportMs.get()
                            if (done == totalToExtract || (now - prev >= 180L && lastUiReportMs.compareAndSet(prev, now))) {
                                onProgress?.invoke(done, totalToExtract)
                                onStatus("Descargando (${platform.displayName}) $done/$totalToExtract: ${link.title}")
                            }
                        }
                    }
                }
            }
        } else {
            remainingAfterHttp.addAll(uncachedEntries)
        }

        // Phase 5B: Ultra-fast concurrent in-browser fetch() pool using ONE authenticated session
        val remainingAfterBatch = mutableListOf<Pair<Int, DiscoveredChapterLink>>()
        if (remainingAfterHttp.isNotEmpty() && !fastOnly) {
            remainingAfterHttp.sortBy { it.first }
            val batchLinks = remainingAfterHttp.map { it.second }
            val firstChapOrigin = batchLinks.firstOrNull()?.url?.let { KuroNovelParsers.extractOrigin(it) }?.takeIf { it.isNotBlank() }
            val draftOrigin = KuroNovelParsers.extractOrigin(draft.sourceUrl)
            val originAnchor = if (!firstChapOrigin.isNullOrBlank() && firstChapOrigin != draftOrigin) {
                firstChapOrigin
            } else {
                draft.sourceUrl.takeIf { it.startsWith("http", true) } ?: resolvedInputUrl
            }
            onStatus("Extracción turbo en sesión (${platform.displayName}): ${batchLinks.size} cap.…")
            val baseCompleted = resultsMap.size
            val batchResults = KuroBrowserEye.batchExtractChaptersInBrowserSession(
                context = context,
                originPageUrl = originAnchor,
                chapters = batchLinks,
                adGuardEnabled = adGuardEnabled,
                concurrency = effectiveConc.coerceIn(4, 24),
                onChapterReady = { batchDone, _, latestTitle ->
                    val doneTotal = (baseCompleted + batchDone).coerceAtMost(totalToExtract)
                    val now = System.currentTimeMillis()
                    val prev = lastUiReportMs.get()
                    if (doneTotal == totalToExtract || (now - prev >= 180L && lastUiReportMs.compareAndSet(prev, now))) {
                        onProgress?.invoke(doneTotal, totalToExtract)
                        onStatus("Leyendo (${platform.displayName}) $doneTotal/$totalToExtract: $latestTitle")
                    }
                }
            )
            remainingAfterHttp.forEachIndexed { batchPos, (origIdx, link) ->
                val res = batchResults[batchPos]
                if (res?.chapter != null) {
                    resultsMap[origIdx] = res.chapter
                } else if (res?.skippedReason?.startsWith("LOCKED:") != true) {
                    remainingAfterBatch.add(origIdx to link)
                }
            }
        }

        // Phase 5C: Full WebView DOM rendering fallback ONLY for chapters requiring client-side JS decryption
        if (remainingAfterBatch.isNotEmpty() && !fastOnly) {
            val domChannel = Channel<Pair<Int, DiscoveredChapterLink>>(remainingAfterBatch.size)
            remainingAfterBatch.forEach { domChannel.trySend(it) }
            domChannel.close()
            val domDone = AtomicInteger(resultsMap.size)
            val domConc = effectiveConc.coerceIn(1, 4).coerceAtMost(remainingAfterBatch.size)
            coroutineScope {
                repeat(domConc) {
                    launch(Dispatchers.IO) {
                        for ((idx, link) in domChannel) {
                            val res = WebSeriesCrawler.extractSingleNovelChapterFast(
                                context = context,
                                chapterLink = link,
                                adGuardEnabled = adGuardEnabled
                            )
                            resultsMap[idx] = res.chapter
                            val done = domDone.incrementAndGet().coerceAtMost(totalToExtract)
                            onProgress?.invoke(done, totalToExtract)
                            onStatus("Renderizando (${platform.displayName}) $done/$totalToExtract: ${link.title}")
                        }
                    }
                }
            }
        }
        onProgress?.invoke(totalToExtract, totalToExtract)

        val extractedChapters = mutableListOf<ExtractedNovelChapter>()
        var failedCount = 0
        for (idx in 0 until totalToExtract) {
            val ch = resultsMap[idx]
            if (ch != null) {
                extractedChapters.add(ch.copy(chapterNumber = extractedChapters.size + 1))
            } else {
                failedCount++
            }
        }

        if (extractedChapters.isEmpty()) {
            throw IllegalStateException("No se pudo extraer texto legible de ninguno de los $totalToExtract capítulos en ${platform.displayName}.")
        }

        onStatus("Empaquetando EPUB con portada e ilustraciones (${extractedChapters.size} cap.)…")
        val cookies = safeGetCookies(draft.sourceUrl)
        val coverBytes = resolveCoverBytes(context, draft.coverUrl, draft.sourceUrl, cookies)
        val builtFile = File(workDir, "kuro_novel_${System.currentTimeMillis()}.epub")
        EpubBuilder.buildEpub(
            outputFile = builtFile,
            title = draft.seriesTitle.ifBlank { "Novela Web" },
            author = draft.author,
            summary = draft.summary,
            chapters = extractedChapters,
            coverBytes = coverBytes,
            embedImages = true,
            imageReferer = draft.sourceUrl,
            imageCookies = cookies
        )

        val pkg = DocxConverter.extractPackageFromEpubFile(builtFile)
        val totalExpected = maxOf(draft.chapters.size, expectedChapterCountHint)
        val lockedCount = draft.chapters.count { it.isLocked }
        val complete = failedCount == 0 && lockedCount == 0
        val warning = if (!complete) {
            buildString {
                append("Se descargaron ${extractedChapters.size}/$totalExpected capítulos")
                if (lockedCount > 0) append(" ($lockedCount bloqueados/VIP)")
                if (failedCount > 0) append(" ($failedCount no accesibles)")
                append(".")
            }
        } else null

        KuroDiagnostics.record(
            operation = "kuro_novel_engine",
            stage = "COMPLETE",
            message = "EPUB generado (${platform.displayName}): ${extractedChapters.size}/$totalExpected cap., cover=${coverBytes != null}"
        )

        return NovelEpubAcquisitionResult(
            sourceUsed = "Motor Universal Kuro (${platform.displayName})",
            epubFile = builtFile,
            title = pkg.title,
            author = pkg.author,
            summary = pkg.summary,
            coverBytes = pkg.coverBytes ?: coverBytes,
            chapters = pkg.chapters,
            expectedChapterCount = totalExpected,
            isComplete = complete,
            warningMessage = warning
        )
    }

    // =========================================================================
    // BOOK / CHAPTER INDEX DISCOVERY (HTTP + APIs + PAGINATION + NEXT-CHAIN)
    // =========================================================================

    private suspend fun discoverBookChaptersViaHttp(
        context: Context,
        inputUrl: String,
        preExtractedChapters: MutableMap<String, ExtractedNovelChapter>,
        onStatus: (String) -> Unit
    ): WebSeriesCrawlDraft? {
        val ua = HiddenWebViewHost.resolveBrowserUserAgent(context)
        val cookies = safeGetCookies(inputUrl)
        val platform = KuroNovelParsers.detectPlatform(inputUrl)

        // A. WebNovel specialized HTTP discovery (PCM API + Catalog + Book page).
        // Never fall through to generic scraping on WebNovel (which would pick recommended books).
        if (platform == KuroNovelPlatform.WEBNOVEL) {
            return discoverWebNovelViaHttp(inputUrl, ua, cookies)
        }

        // B. Wattpad specialized HTTP discovery (Part -> Story API v3 + HTML prefetched fallback)
        if (platform == KuroNovelPlatform.WATTPAD) {
            discoverWattpadViaHttp(inputUrl, ua, cookies)?.let { return it }
        }

        // C. AO3 /navigate discovery fallback
        if (platform == KuroNovelPlatform.AO3) {
            val workId = KuroNovelParsers.extractAo3WorkId(inputUrl)
            if (!workId.isNullOrBlank()) {
                discoverAo3NavigateViaHttp(workId, inputUrl, ua, cookies)?.let { return it }
            }
        }

        // D. Parent Book URL resolution (chapter link -> book page)
        val initialBookUrl = KuroNovelParsers.inferParentBookUrl(inputUrl) ?: inputUrl
        var pageResp = httpGetWithHeaders(initialBookUrl, ua, safeGetCookies(initialBookUrl), initialBookUrl)
            ?: return null
        if (WebSeriesCrawler.isCloudflareChallengeText(pageResp.body)) return null

        // ScribbleHub AJAX list
        if (platform == KuroNovelPlatform.SCRIBBLEHUB) {
            val seriesId = Regex("""scribblehub\.com/series/(\d+)""", RegexOption.IGNORE_CASE)
                .find(pageResp.finalUrl)?.groupValues?.getOrNull(1)
            if (!seriesId.isNullOrBlank()) {
                val ajaxHtml = httpPostForm(
                    targetUrl = "https://www.scribblehub.com/wp-admin/admin-ajax.php",
                    formBody = "action=wi_getreleases_pagination&pagenum=-1&mypostid=$seriesId",
                    userAgent = ua,
                    cookies = cookies,
                    referer = pageResp.finalUrl
                )
                if (!ajaxHtml.isNullOrBlank()) {
                    val combined = "${pageResp.body}\n<div id=\"kuro-sh-ajax\">$ajaxHtml</div>"
                    val shDraft = KuroNovelParsers.parseGenericNovelHtml(combined, pageResp.finalUrl)
                    if (shDraft != null && shDraft.chapters.isNotEmpty()) {
                        return shDraft.copy(siteName = "ScribbleHub")
                    }
                }
            }
        }

        // WordPress Madara AJAX chapter list
        if (pageResp.body.contains("wp-manga", ignoreCase = true) ||
            pageResp.body.contains("manga-chapters-holder", ignoreCase = true)
        ) {
            val hasDirectChapters = Regex("""class=["'][^"']*wp-manga-chapter""", RegexOption.IGNORE_CASE)
                .containsMatchIn(pageResp.body)
            if (!hasDirectChapters) {
                val ajaxDirect = httpPostForm("${pageResp.finalUrl.trimEnd('/')}/ajax/chapters/", "", ua, cookies, pageResp.finalUrl)
                val ajaxHtml = if (!ajaxDirect.isNullOrBlank() && ajaxDirect.contains("wp-manga-chapter", true)) {
                    ajaxDirect
                } else {
                    val postId = Regex("""manga-chapters-holder[^>]+data-id=["'](\d+)["']""", RegexOption.IGNORE_CASE)
                        .find(pageResp.body)?.groupValues?.getOrNull(1)
                    val origin = KuroNovelParsers.extractOrigin(pageResp.finalUrl)
                    if (!postId.isNullOrBlank() && origin.isNotBlank()) {
                        httpPostForm("$origin/wp-admin/admin-ajax.php", "action=manga_get_chapters&manga=$postId", ua, cookies, pageResp.finalUrl)
                    } else null
                }
                if (!ajaxHtml.isNullOrBlank()) {
                    pageResp = pageResp.copy(body = "${pageResp.body}\n<div id=\"kuro-madara-ajax\">$ajaxHtml</div>")
                }
            }
        }

        var parsed = KuroNovelParsers.parsePaginatedNovelHtml(pageResp.body, pageResp.finalUrl)

        // Follow LightNovelPub / NovelFire /Catalog /Chapters dedicated subpage
        if ((parsed == null || parsed.draft.chapters.size <= 12) && !parsed?.catalogSubUrl.isNullOrBlank()) {
            val subUrl = parsed!!.catalogSubUrl!!
            val subResp = httpGetWithHeaders(subUrl, ua, safeGetCookies(subUrl), pageResp.finalUrl)
            if (subResp != null && !WebSeriesCrawler.isCloudflareChallengeText(subResp.body)) {
                val subParsed = KuroNovelParsers.parsePaginatedNovelHtml(subResp.body, subResp.finalUrl)
                if (subParsed != null && subParsed.draft.chapters.size > parsed.draft.chapters.size) {
                    pageResp = subResp
                    parsed = subParsed.copy(
                        draft = subParsed.draft.copy(
                            seriesTitle = parsed.draft.seriesTitle.ifBlank { subParsed.draft.seriesTitle },
                            author = parsed.draft.author.ifBlank { subParsed.draft.author },
                            summary = parsed.draft.summary.ifBlank { subParsed.draft.summary },
                            coverUrl = parsed.draft.coverUrl.ifBlank { subParsed.draft.coverUrl }
                        )
                    )
                }
            }
        }

        // Follow anchor-discovered Parent TOC URL once (if user pasted a generic chapter link)
        if ((parsed == null || parsed.draft.chapters.size <= 1) && !parsed?.parentBookUrl.isNullOrBlank()) {
            val parentUrl = parsed!!.parentBookUrl!!
            val parentResp = httpGetWithHeaders(parentUrl, ua, safeGetCookies(parentUrl), pageResp.finalUrl)
            if (parentResp != null && !WebSeriesCrawler.isCloudflareChallengeText(parentResp.body)) {
                val parentParsed = KuroNovelParsers.parsePaginatedNovelHtml(parentResp.body, parentResp.finalUrl)
                if (parentParsed != null && parentParsed.draft.chapters.size > 1) {
                    pageResp = parentResp
                    parsed = parentParsed
                }
            }
        }

        // Follow AJAX chapter list endpoint (NovelFull / NovelBin / NovelFire / NovelUpdates)
        if (parsed != null && !parsed.ajaxChaptersUrl.isNullOrBlank()) {
            val ajaxBodyText = if (!parsed.ajaxPostBody.isNullOrBlank()) {
                httpPostForm(parsed.ajaxChaptersUrl!!, parsed.ajaxPostBody!!, ua, cookies, pageResp.finalUrl)
            } else {
                httpGetWithHeaders(parsed.ajaxChaptersUrl!!, ua, cookies, pageResp.finalUrl)?.body
            }
            if (!ajaxBodyText.isNullOrBlank()) {
                val combined = "${pageResp.body}\n<div id=\"chapter-list\">$ajaxBodyText</div>"
                val ajaxParsed = KuroNovelParsers.parseGenericNovelHtml(combined, pageResp.finalUrl)
                if (ajaxParsed != null && ajaxParsed.chapters.size > parsed.draft.chapters.size) {
                    return ajaxParsed.copy(
                        seriesTitle = parsed.draft.seriesTitle.ifBlank { ajaxParsed.seriesTitle },
                        author = parsed.draft.author.ifBlank { ajaxParsed.author },
                        summary = parsed.draft.summary.ifBlank { ajaxParsed.summary },
                        coverUrl = parsed.draft.coverUrl.ifBlank { ajaxParsed.coverUrl },
                        siteName = platform.displayName
                    )
                }
            }
        }

        if (parsed == null) return null

        // Multi-page TOC pagination crawler (LightNovelPub / Syosetu / NovelUpdates / etc.)
        if (!parsed.nextTocPageUrl.isNullOrBlank() && parsed.draft.chapters.size >= 2) {
            val accumulated = parsed.draft.chapters.toMutableList()
            val seenCanon = accumulated.map { it.canonicalUrl }.toMutableSet()
            val visitedTocUrls = hashSetOf(WebSeriesCrawler.normalizeChapterUrl(pageResp.finalUrl))
            var nextUrl = parsed.nextTocPageUrl
            var pageNum = 2
            while (!nextUrl.isNullOrBlank() && pageNum <= MAX_TOC_PAGES) {
                val canonNext = WebSeriesCrawler.normalizeChapterUrl(nextUrl)
                if (!visitedTocUrls.add(canonNext)) break
                onStatus("Leyendo índice página $pageNum (${accumulated.size} cap.)…")
                val nextResp = httpGetWithHeaders(nextUrl, ua, cookies, pageResp.finalUrl) ?: break
                if (WebSeriesCrawler.isCloudflareChallengeText(nextResp.body)) break
                val nextPage = KuroNovelParsers.parsePaginatedNovelHtml(nextResp.body, nextResp.finalUrl) ?: break
                var addedHere = 0
                nextPage.draft.chapters.forEach { ch ->
                    if (seenCanon.add(ch.canonicalUrl)) {
                        val ord = accumulated.size + 1
                        accumulated.add(ch.copy(index = ord, discoveryOrder = ord))
                        addedHere++
                    }
                }
                if (addedHere == 0) break
                nextUrl = nextPage.nextTocPageUrl
                pageNum++
            }
            return parsed.draft.copy(
                siteName = if (platform != KuroNovelPlatform.GENERIC) platform.displayName else parsed.draft.siteName,
                chapters = accumulated
            )
        }

        // Next-Chapter chain crawler when no TOC exists (standalone webnovels / blogs)
        if (parsed.draft.chapters.size == 1 && !KuroNovelParsers.extractNextChapterUrl(pageResp.body, pageResp.finalUrl).isNullOrBlank()) {
            val chainLinks = mutableListOf<DiscoveredChapterLink>()
            val visited = hashSetOf<String>()
            var curUrl: String? = pageResp.finalUrl
            var curHtml: String? = pageResp.body
            var step = 1
            while (!curUrl.isNullOrBlank() && !curHtml.isNullOrBlank() && step <= MAX_NEXT_CHAIN_CHAPTERS) {
                val canon = WebSeriesCrawler.normalizeChapterUrl(curUrl)
                if (!visited.add(canon)) break
                val frag = KuroNovelParsers.extractReadableNovelFragment(curHtml)
                val chTitle = KuroNovelParsers.extractRegexText(curHtml, """<h[12][^>]*>(.*?)</h[12]>""")
                    .ifBlank { "Capítulo $step" }
                val ch = frag?.let {
                    KuroNovelParsers.buildChapterFromRawHtmlFragment(it, step, chTitle, minWords = 25, baseUrl = curUrl!!)
                }
                if (ch != null) {
                    preExtractedChapters[canon] = ch
                    chainLinks.add(
                        DiscoveredChapterLink(
                            id = canon,
                            index = step,
                            title = ch.title,
                            url = curUrl,
                            canonicalUrl = canon,
                            discoveryOrder = step,
                            selected = true,
                            status = DiscoveredChapterStatus.SELECTED
                        )
                    )
                    if (step % 5 == 0) {
                        onStatus("Rastreando cadena de capítulos ($step encontrados)…")
                    }
                }
                val nextUrl = KuroNovelParsers.extractNextChapterUrl(curHtml, curUrl) ?: break
                val nextResp = httpGetWithHeaders(nextUrl, ua, cookies, curUrl) ?: break
                if (WebSeriesCrawler.isCloudflareChallengeText(nextResp.body)) break
                curUrl = nextResp.finalUrl
                curHtml = nextResp.body
                step++
            }
            if (chainLinks.size > 1) {
                return parsed.draft.copy(
                    siteName = if (platform != KuroNovelPlatform.GENERIC) platform.displayName else parsed.draft.siteName,
                    chapters = chainLinks
                )
            }
        }

        return if (parsed.draft.chapters.isNotEmpty()) {
            parsed.draft.copy(
                siteName = if (platform != KuroNovelPlatform.GENERIC) platform.displayName else parsed.draft.siteName
            )
        } else null
    }

    private suspend fun discoverBookChaptersViaOffscreenWebView(
        context: Context,
        startUrl: String,
        adGuardEnabled: Boolean,
        onStatus: (String) -> Unit
    ): WebSeriesCrawlDraft? {
        // 1. Primary: Kuro Visual Browser Eye (XHR hook + overlay dismissal + tab clicks + in-browser fetch + interactive shield fallback)
        val eyeDraft = KuroBrowserEye.discoverChaptersWithVisualEye(
            context = context,
            startUrl = startUrl,
            adGuardEnabled = adGuardEnabled,
            onStatus = onStatus
        )
        if (eyeDraft != null && eyeDraft.chapters.isNotEmpty()) {
            return eyeDraft
        }
        if (eyeDraft?.warningMessage == WebSeriesCrawler.CLOUDFLARE_ACTIONABLE_ERROR) {
            return eyeDraft
        }

        // 2. Secondary fallback: generic offscreen crawler
        val firstDraft = WebSeriesCrawler.discoverChaptersFromUrlOffscreen(
            context = context,
            url = startUrl,
            adGuardEnabled = adGuardEnabled,
            onStatus = onStatus
        ) ?: return eyeDraft

        if (firstDraft.nextPageUrl.isNullOrBlank() || firstDraft.chapters.size < 2) {
            return firstDraft
        }

        val accumulated = firstDraft.chapters.toMutableList()
        val seen = accumulated.map { it.canonicalUrl }.toMutableSet()
        val visitedPages = hashSetOf(WebSeriesCrawler.normalizeChapterUrl(firstDraft.sourceUrl))
        var nextUrl = firstDraft.nextPageUrl
        var page = 2
        while (!nextUrl.isNullOrBlank() && page <= MAX_TOC_PAGES) {
            val canonPage = WebSeriesCrawler.normalizeChapterUrl(nextUrl)
            if (!visitedPages.add(canonPage)) break
            onStatus("Navegando índice página $page (${accumulated.size} cap.)…")
            val nextDraft = WebSeriesCrawler.discoverChaptersFromUrlOffscreen(
                context = context,
                url = nextUrl,
                adGuardEnabled = adGuardEnabled,
                onStatus = onStatus
            ) ?: break
            var added = 0
            nextDraft.chapters.forEach { ch ->
                if (seen.add(ch.canonicalUrl)) {
                    val ord = accumulated.size + 1
                    accumulated.add(ch.copy(index = ord, discoveryOrder = ord))
                    added++
                }
            }
            if (added == 0) break
            nextUrl = nextDraft.nextPageUrl
            page++
        }
        return firstDraft.copy(chapters = accumulated, nextPageUrl = null)
    }

    // =========================================================================
    // WEBNOVEL SPECIFIC HTTP ENGINE
    // =========================================================================

    private fun discoverWebNovelViaHttp(
        inputUrl: String,
        ua: String,
        cookies: String
    ): WebSeriesCrawlDraft? {
        val bookId = KuroNovelParsers.extractWebNovelBookId(inputUrl) ?: return null
        val initialSlug = KuroNovelParsers.extractWebNovelBookSlug(inputUrl).orEmpty()
        val initialPath = if (initialSlug.isNotBlank()) "${initialSlug}_$bookId" else bookId
        val bookUrl = "https://www.webnovel.com/book/$initialPath"
        val bookResp = httpGetWithHeaders(bookUrl, ua, cookies, inputUrl)
        val resolvedBookUrl = bookResp?.finalUrl?.takeIf { it.contains(bookId) } ?: bookUrl
        val resolvedSlug = KuroNovelParsers.extractWebNovelBookSlug(resolvedBookUrl).orEmpty().ifBlank { initialSlug }
        val resolvedPath = if (resolvedSlug.isNotBlank()) "${resolvedSlug}_$bookId" else bookId
        val canonicalBookUrl = "https://www.webnovel.com/book/$resolvedPath"

        var mergedCookies = mergeCookieHeaders(cookies, bookResp?.setCookies.orEmpty())
        var csrfToken = extractCookieValue(mergedCookies, "_csrfToken")
            ?: bookResp?.body?.let { KuroNovelParsers.extractWebNovelCsrfFromHtml(it) }

        // 1. Try __NEXT_DATA__ / inline JSON / book-scoped DOM on /book/$resolvedPath
        if (bookResp != null && !WebSeriesCrawler.isCloudflareChallengeText(bookResp.body)) {
            KuroNovelParsers.parseWebNovelBookHtml(bookResp.body, bookResp.finalUrl)?.let {
                if (it.chapters.size >= 2) return it
            }
        }

        // 2. Try /book/$resolvedPath/catalog directly (also picks up fresh _csrfToken cookies)
        val catalogUrl = "$canonicalBookUrl/catalog"
        val catalogResp = httpGetWithHeaders(catalogUrl, ua, mergedCookies, canonicalBookUrl)
        if (catalogResp != null) {
            mergedCookies = mergeCookieHeaders(mergedCookies, catalogResp.setCookies)
            if (csrfToken.isNullOrBlank()) {
                csrfToken = extractCookieValue(mergedCookies, "_csrfToken")
                    ?: KuroNovelParsers.extractWebNovelCsrfFromHtml(catalogResp.body)
            }
            if (!WebSeriesCrawler.isCloudflareChallengeText(catalogResp.body)) {
                KuroNovelParsers.parseWebNovelBookHtml(catalogResp.body, catalogResp.finalUrl)?.let {
                    if (it.chapters.isNotEmpty()) return it
                }
            }
        }

        // 3. Try /go/pcm/chapter/get-chapter-list JSON endpoint across pages
        if (!csrfToken.isNullOrBlank()) {
            for (endpoint in listOf("chapter/get-chapter-list", "book/get-chapter-list")) {
                var baseDraft: WebSeriesCrawlDraft? = null
                val allChapters = mutableListOf<DiscoveredChapterLink>()
                val seenIds = linkedSetOf<String>()
                for (pIdx in 0..30) {
                    val pcmUrl = "https://www.webnovel.com/go/pcm/$endpoint?_csrfToken=$csrfToken&bookId=$bookId&pageIndex=$pIdx"
                    val pcmResp = httpGetWithHeaders(
                        targetUrl = pcmUrl,
                        userAgent = ua,
                        cookies = mergedCookies,
                        referer = catalogUrl,
                        extraHeaders = mapOf("X-Requested-With" to "XMLHttpRequest", "Accept" to "application/json")
                    )
                    if (pcmResp == null || pcmResp.statusCode !in 200..299 || !pcmResp.body.contains("chapterItems", true)) break
                    val parsed = KuroNovelParsers.parseWebNovelPcmChapterListJson(pcmResp.body, bookId, bookSlug = resolvedSlug)
                        ?: break
                    if (baseDraft == null) baseDraft = parsed
                    var addedHere = 0
                    parsed.chapters.forEach { ch ->
                        if (seenIds.add(ch.canonicalUrl)) {
                            val ord = allChapters.size + 1
                            allChapters.add(ch.copy(index = ord, discoveryOrder = ord))
                            addedHere++
                        }
                    }
                    if (addedHere == 0 || (pIdx == 0 && pcmResp.body.contains("\"volumeItems\"", true))) break
                }
                if (baseDraft != null && allChapters.isNotEmpty()) {
                    return baseDraft.copy(chapters = allChapters)
                }
            }
        }

        return null
    }

    // =========================================================================
    // WATTPAD SPECIFIC HTTP ENGINE
    // =========================================================================

    private fun discoverWattpadViaHttp(
        inputUrl: String,
        ua: String,
        cookies: String
    ): WebSeriesCrawlDraft? {
        var storyId = KuroNovelParsers.extractWattpadStoryId(inputUrl)
        if (storyId.isNullOrBlank()) {
            val partId = KuroNovelParsers.extractWattpadPartId(inputUrl)
            if (!partId.isNullOrBlank()) {
                val partApi = httpGetWithHeaders(
                    "https://www.wattpad.com/api/v3/parts/$partId?fields=groupId",
                    ua,
                    cookies,
                    inputUrl
                )
                storyId = partApi?.body?.let { body ->
                    runCatching {
                        (KuroNovelParsers.jsonParser.parseToJsonElement(body) as? JsonObject)
                            ?.get("groupId")?.jsonPrimitive?.contentOrNull
                    }.getOrNull()
                }?.takeIf { it.isNotBlank() }

                if (storyId.isNullOrBlank()) {
                    val partHtml = httpGetWithHeaders(inputUrl, ua, cookies, inputUrl)?.body.orEmpty()
                    storyId = KuroNovelParsers.extractWattpadGroupIdFromHtml(partHtml)
                }
            }
        }

        if (!storyId.isNullOrBlank()) {
            val apiUrl = "https://www.wattpad.com/api/v3/stories/$storyId?fields=id,title,cover,description,user(name,username),parts(id,title,url,isPaywalled)"
            val storyResp = httpGetWithHeaders(apiUrl, ua, cookies, inputUrl)
            if (storyResp != null && storyResp.statusCode in 200..299 && storyResp.body.startsWith("{")) {
                KuroNovelParsers.parseWattpadStoryJson(storyResp.body, inputUrl)?.let {
                    if (it.chapters.isNotEmpty()) return it
                }
            }
            val storyPageUrl = "https://www.wattpad.com/story/$storyId"
            val htmlResp = httpGetWithHeaders(storyPageUrl, ua, cookies, inputUrl)
            if (htmlResp != null && !WebSeriesCrawler.isCloudflareChallengeText(htmlResp.body)) {
                KuroNovelParsers.parseWattpadPrefetchedHtml(htmlResp.body, storyPageUrl)?.let {
                    if (it.chapters.isNotEmpty()) return it
                }
                KuroNovelParsers.parseGenericNovelHtml(htmlResp.body, storyPageUrl)?.let {
                    if (it.chapters.size > 1) return it.copy(siteName = "Wattpad")
                }
            }
        }
        return null
    }

    // =========================================================================
    // AO3 SPECIFIC HTTP ENGINE (Official EPUB + 429 retry + Full Work HTML)
    // =========================================================================

    private suspend fun tryAcquireAo3OfficialWithRetry(
        context: Context,
        workId: String,
        sourceUrl: String,
        workDir: File,
        onStatus: (String) -> Unit
    ): Result<NovelEpubAcquisitionResult> = withContext(Dispatchers.IO) {
        val ua = HiddenWebViewHost.resolveBrowserUserAgent(context)
        val cookies = safeGetCookies(sourceUrl)
        var lastError: Throwable? = null
        for (attempt in 1..3) {
            val attemptRes = runCatching {
                val file = WebNovelExtractor.downloadAo3OfficialEpubToFile(
                    destDir = workDir,
                    workId = workId,
                    userAgent = ua,
                    cookies = cookies
                )
                val pkg = DocxConverter.extractPackageFromEpubFile(file)
                NovelEpubAcquisitionResult(
                    sourceUsed = "AO3 EPUB Oficial",
                    epubFile = file,
                    title = pkg.title,
                    author = pkg.author,
                    summary = pkg.summary,
                    coverBytes = pkg.coverBytes,
                    chapters = pkg.chapters,
                    expectedChapterCount = pkg.chapters.size,
                    isComplete = true
                )
            }
            if (attemptRes.isSuccess) return@withContext attemptRes
            lastError = attemptRes.exceptionOrNull()
            val msg = lastError?.message.orEmpty()
            if (msg.contains("429") && attempt < 3) {
                val waitMs = 3_000L * attempt
                onStatus("AO3 limitó peticiones temporalmente; reintentando en ${waitMs / 1000}s…")
                delay(waitMs)
            } else {
                break
            }
        }
        Result.failure(lastError ?: IllegalStateException("No se pudo descargar desde AO3"))
    }

    private suspend fun tryAcquireAo3FullWorkHtml(
        context: Context,
        workId: String,
        sourceUrl: String,
        workDir: File
    ): NovelEpubAcquisitionResult? {
        val ua = HiddenWebViewHost.resolveBrowserUserAgent(context)
        val host = KuroNovelParsers.extractHost(sourceUrl).ifBlank { "archiveofourown.org" }
        val baseCookies = safeGetCookies(sourceUrl)
        val ao3Cookie = listOf(baseCookies, "view_adult=true").filter { it.isNotBlank() }.joinToString("; ")
        val fullUrl = "https://$host/works/$workId?view_adult=true&view_full_work=true"
        val resp = withContext(Dispatchers.IO) {
            httpGetWithHeaders(fullUrl, ua, ao3Cookie, sourceUrl, readTimeoutMs = 28_000)
        } ?: return null
        if (resp.statusCode !in 200..299 || WebSeriesCrawler.isCloudflareChallengeText(resp.body)) return null

        val parsed = KuroNovelParsers.parseAo3FullWorkHtml(resp.body, workId) ?: return null
        val (draft, chapters) = parsed
        val file = File(workDir, "ao3_html_${workId}_${System.currentTimeMillis()}.epub")
        EpubBuilder.buildEpub(
            outputFile = file,
            title = draft.seriesTitle,
            author = draft.author,
            summary = draft.summary,
            chapters = chapters,
            embedImages = true,
            imageReferer = fullUrl,
            imageCookies = ao3Cookie
        )
        val pkg = withContext(Dispatchers.IO) {
            runCatching { DocxConverter.extractPackageFromEpubFile(file) }.getOrNull()
        } ?: return null
        return NovelEpubAcquisitionResult(
            sourceUsed = "Motor Universal Kuro (AO3 Completo)",
            epubFile = file,
            title = pkg.title,
            author = pkg.author,
            summary = pkg.summary,
            coverBytes = pkg.coverBytes,
            chapters = pkg.chapters,
            expectedChapterCount = pkg.chapters.size,
            isComplete = true
        )
    }

    private fun discoverAo3NavigateViaHttp(
        workId: String,
        sourceUrl: String,
        ua: String,
        cookies: String
    ): WebSeriesCrawlDraft? {
        val host = KuroNovelParsers.extractHost(sourceUrl).ifBlank { "archiveofourown.org" }
        val ao3Cookie = listOf(cookies, "view_adult=true").filter { it.isNotBlank() }.joinToString("; ")
        val navResp = httpGetWithHeaders("https://$host/works/$workId/navigate?view_adult=true", ua, ao3Cookie, sourceUrl)
            ?: return null
        if (WebSeriesCrawler.isCloudflareChallengeText(navResp.body)) return null

        val linkRe = Regex("""<a[^>]+href=["'](/works/$workId/chapters/(\d+)[^"']*)["'][^>]*>(.*?)</a>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        val chapters = mutableListOf<DiscoveredChapterLink>()
        val seen = linkedSetOf<String>()
        for (m in linkRe.findAll(navResp.body)) {
            val abs = "https://$host${m.groupValues[1].substringBefore('#')}"
            val canon = WebSeriesCrawler.normalizeChapterUrl(abs)
            if (seen.add(canon)) {
                val ord = chapters.size + 1
                chapters.add(
                    DiscoveredChapterLink(
                        id = canon,
                        index = ord,
                        title = KuroNovelParsers.stripHtmlText(m.groupValues[3]).ifBlank { "Capítulo $ord" }.take(120),
                        url = abs,
                        canonicalUrl = canon,
                        discoveryOrder = ord,
                        selected = true,
                        status = DiscoveredChapterStatus.SELECTED
                    )
                )
            }
        }
        if (chapters.isEmpty()) return null
        val title = KuroNovelParsers.extractTitleTag(navResp.body).substringBefore(" - Chapter").substringBefore(" - ").trim().ifBlank { "AO3 $workId" }
        return WebSeriesCrawlDraft(
            sourceUrl = sourceUrl,
            siteName = "AO3",
            seriesTitle = title,
            author = "AO3",
            ao3WorkId = workId,
            suggestedType = CrawlTargetType.NOVEL,
            chapters = chapters
        )
    }

    // =========================================================================
    // CHAPTER CONTENT EXTRACTION (HTTP / API -> OFFSCREEN WEBVIEW FALLBACK)
    // =========================================================================

    private suspend fun extractChapterContent(
        context: Context,
        link: DiscoveredChapterLink,
        adGuardEnabled: Boolean,
        allowHttp: Boolean,
        allowWebView: Boolean
    ): WebSeriesCrawler.CrawledChapterNovelResult {
        if (link.isLocked) {
            return WebSeriesCrawler.CrawledChapterNovelResult(null, link.lockReason.ifBlank { "Capítulo bloqueado/VIP" })
        }

        if (allowHttp) {
            val httpAttempt = withContext(Dispatchers.IO) {
                runCatching { tryExtractChapterViaHttp(context, link) }.getOrNull()
            }
            if (httpAttempt != null && (httpAttempt.chapter != null || httpAttempt.skippedReason?.startsWith("LOCKED:") == true)) {
                return httpAttempt.copy(skippedReason = httpAttempt.skippedReason?.removePrefix("LOCKED:"))
            }
        }

        if (allowWebView) {
            return WebSeriesCrawler.extractSingleNovelChapterFast(
                context = context,
                chapterLink = link,
                adGuardEnabled = adGuardEnabled
            )
        }
        return WebSeriesCrawler.CrawledChapterNovelResult(null, "Sin contenido accesible vía HTTP")
    }

    private suspend fun tryExtractChapterViaHttp(
        context: Context,
        link: DiscoveredChapterLink
    ): WebSeriesCrawler.CrawledChapterNovelResult? {
        val url = link.url.trim()
        val ua = HiddenWebViewHost.resolveBrowserUserAgent(context)
        val cookies = safeGetCookies(url)
        val platform = KuroNovelParsers.detectPlatform(url)

        // 1. Wattpad paginated storytext API
        if (platform == KuroNovelPlatform.WATTPAD) {
            val partId = KuroNovelParsers.extractWattpadPartId(url)
            if (!partId.isNullOrBlank()) {
                val combinedHtml = StringBuilder()
                var page = 1
                while (page <= MAX_WATTPAD_PART_PAGES) {
                    val textUrl = if (page == 1) {
                        "https://www.wattpad.com/apiv2/storytext?id=$partId"
                    } else {
                        "https://www.wattpad.com/apiv2/storytext?id=$partId&page=$page"
                    }
                    val resp = httpGetWithHeaders(textUrl, ua, cookies, url) ?: break
                    if (resp.statusCode == 429) {
                        delay(1_200L)
                        break
                    }
                    val body = resp.body
                    if (body.isBlank()) break
                    val lower = body.lowercase(Locale.ROOT)
                    if (lower.contains("coin-wall") || lower.contains("paid-story-badge") || lower.contains("part-locked")) {
                        return WebSeriesCrawler.CrawledChapterNovelResult(null, "LOCKED:Capítulo de pago en Wattpad.")
                    }
                    combinedHtml.append(body).append('\n')
                    val nextPageHeader = resp.headers["x-next-page"].orEmpty()
                    if (nextPageHeader.isBlank() || nextPageHeader == "0") break
                    page++
                }
                if (combinedHtml.isNotBlank()) {
                    val ch = KuroNovelParsers.buildChapterFromRawHtmlFragment(
                        fragmentHtml = combinedHtml.toString(),
                        chapterIndex = link.index,
                        chapterTitle = link.title,
                        minWords = 12,
                        baseUrl = url
                    )
                    if (ch != null) return WebSeriesCrawler.CrawledChapterNovelResult(chapter = ch)
                }
            }
        }

        // 2. HTML GET with polite 429 retry for AO3/FanFiction/WebNovel/all SSR sites
        val extraCookie = if (platform == KuroNovelPlatform.AO3 && !cookies.contains("view_adult=true")) {
            listOf(cookies, "view_adult=true").filter { it.isNotBlank() }.joinToString("; ")
        } else cookies

        var resp = httpGetWithHeaders(url, ua, extraCookie, url)
        if (resp != null && resp.statusCode == 429) {
            val retryAfterSec = resp.headers["retry-after"]?.toLongOrNull()?.coerceIn(1L, 8L) ?: 2L
            delay(retryAfterSec * 1000L)
            resp = httpGetWithHeaders(url, ua, extraCookie, url)
        }
        val html = resp?.body ?: return null
        if (resp.statusCode !in 200..299 || WebSeriesCrawler.isCloudflareChallengeText(html)) {
            return null
        }

        // 3. WebNovel chapter (__NEXT_DATA__ or .cha-words)
        if (platform == KuroNovelPlatform.WEBNOVEL) {
            return KuroNovelParsers.parseWebNovelChapterHtmlOrNextData(html, link.index, link.title, resp.finalUrl)
        }

        // 4. Wattpad paywall check in HTML
        if (platform == KuroNovelPlatform.WATTPAD) {
            val lower = html.lowercase(Locale.ROOT)
            if (lower.contains("paid-story-badge") || lower.contains("coin-wall")) {
                return WebSeriesCrawler.CrawledChapterNovelResult(null, "LOCKED:Capítulo de pago en Wattpad.")
            }
        }

        val pageTitle = KuroNovelParsers.extractRegexText(html, """<h[12][^>]*>(.*?)</h[12]>""")
            .ifBlank { KuroNovelParsers.extractTitleTag(html) }
        val fragment = KuroNovelParsers.extractReadableNovelFragment(html) ?: return null
        val ch = KuroNovelParsers.buildChapterFromRawHtmlFragment(
            fragmentHtml = fragment,
            chapterIndex = link.index,
            chapterTitle = link.title.ifBlank { pageTitle.ifBlank { "Capítulo ${link.index}" } },
            minWords = if (platform == KuroNovelPlatform.AO3) 5 else 20,
            baseUrl = resp.finalUrl
        ) ?: return null
        return WebSeriesCrawler.CrawledChapterNovelResult(chapter = ch)
    }

    // =========================================================================
    // DIRECT EPUB & COVER HELPERS
    // =========================================================================

    private fun tryDownloadDirectEpubUrl(
        novelUrl: String,
        workDir: File,
        onStatus: (String) -> Unit
    ): NovelEpubAcquisitionResult? {
        val pathLower = runCatching { URI(novelUrl).path?.lowercase(Locale.ROOT).orEmpty() }.getOrDefault("")
        val looksEpubExt = pathLower.endsWith(".epub") || pathLower.contains(".epub3.") || pathLower.contains(".epub.")
        var currentUrl = novelUrl
        if (!looksEpubExt) {
            val isDirectEpubHeader = runCatching {
                val conn = (URL(novelUrl).openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = true
                    requestMethod = "HEAD"
                    connectTimeout = 5_000
                    readTimeout = 5_000
                    setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/125.0 Mobile Safari/537.36")
                }
                try {
                    val ct = conn.contentType?.lowercase(Locale.ROOT).orEmpty()
                    val disp = conn.getHeaderField("Content-Disposition")?.lowercase(Locale.ROOT).orEmpty()
                    currentUrl = conn.url.toString()
                    conn.responseCode in 200..299 && (ct.contains("epub") || disp.contains(".epub"))
                } finally {
                    conn.disconnect()
                }
            }.getOrDefault(false)
            if (!isDirectEpubHeader) return null
        }

        onStatus("Descargando archivo EPUB directo…")
        val outFile = File(workDir, "direct_${System.currentTimeMillis()}.epub")
        val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = true
            connectTimeout = 10_000
            readTimeout = 30_000
            setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/125.0 Mobile Safari/537.36")
        }
        try {
            if (conn.responseCode !in 200..299) return null
            AdaptiveResourceManager.writeFileAtomically(outFile) { tmp ->
                conn.inputStream.use { input ->
                    FileOutputStream(tmp).use { output -> input.copyTo(output) }
                }
            }
        } finally {
            conn.disconnect()
        }
        if (!outFile.exists() || outFile.length() < 512L) {
            outFile.delete()
            return null
        }
        val pkg = runCatching { DocxConverter.extractPackageFromEpubFile(outFile) }.getOrNull()
        if (pkg == null || pkg.chapters.isEmpty()) {
            outFile.delete()
            return null
        }
        return NovelEpubAcquisitionResult(
            sourceUsed = "EPUB Directo",
            epubFile = outFile,
            title = pkg.title,
            author = pkg.author,
            summary = pkg.summary,
            coverBytes = pkg.coverBytes,
            chapters = pkg.chapters,
            expectedChapterCount = pkg.chapters.size,
            isComplete = true
        )
    }

    private suspend fun resolveCoverBytes(
        context: Context,
        coverUrl: String,
        referer: String,
        cookies: String
    ): ByteArray? = withContext(Dispatchers.IO) {
        if (coverUrl.isBlank()) return@withContext null
        val ua = HiddenWebViewHost.resolveBrowserUserAgent(context)
        EpubBuilder.downloadNovelImageBytes(coverUrl, referer, cookies, ua)?.first
    }

    private fun safeGetCookies(url: String): String =
        runCatching { CookieManager.getInstance().getCookie(url).orEmpty() }.getOrDefault("")

    // =========================================================================
    // LOW-LEVEL POLITE HTTP CLIENT
    // =========================================================================

    private fun resolveRedirectsOnly(startUrl: String, context: Context): String? {
        return runCatching {
            var current = startUrl
            val ua = HiddenWebViewHost.resolveBrowserUserAgent(context)
            repeat(6) {
                val urlObj = URL(current)
                val conn = (urlObj.openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = false
                    connectTimeout = 6_000
                    readTimeout = 8_000
                    requestMethod = "GET"
                    setRequestProperty("User-Agent", ua)
                }
                try {
                    val code = conn.responseCode
                    if (code in 300..399) {
                        val loc = conn.getHeaderField("Location") ?: return current
                        current = URL(urlObj, loc).toString()
                    } else {
                        return conn.url.toString()
                    }
                } finally {
                    conn.disconnect()
                }
            }
            current
        }.getOrNull()
    }

    private fun httpGetWithHeaders(
        targetUrl: String,
        userAgent: String,
        cookies: String,
        referer: String,
        extraHeaders: Map<String, String> = emptyMap(),
        readTimeoutMs: Int = 14_000
    ): HttpResponsePayload? {
        return runCatching {
            var current = targetUrl
            var activeCookies = cookies
            repeat(5) {
                val urlObj = URL(current)
                val conn = (urlObj.openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = false
                    connectTimeout = 8_000
                    readTimeout = readTimeoutMs
                    requestMethod = "GET"
                    setRequestProperty("User-Agent", userAgent)
                    setRequestProperty("Accept", "text/html,application/xhtml+xml,application/json;q=0.9,*/*;q=0.8")
                    setRequestProperty("Accept-Language", "es-ES,es;q=0.9,en-US;q=0.8,en;q=0.7")
                    setRequestProperty("Accept-Encoding", "gzip")
                    if (referer.isNotBlank()) setRequestProperty("Referer", referer)
                    if (activeCookies.isNotBlank()) setRequestProperty("Cookie", activeCookies)
                    extraHeaders.forEach { (k, v) -> setRequestProperty(k, v) }
                }
                try {
                    val code = conn.responseCode
                    val setCookies = conn.headerFields
                        .filterKeys { it.equals("Set-Cookie", ignoreCase = true) }
                        .values.flatten()
                    if (setCookies.isNotEmpty()) {
                        activeCookies = mergeCookieHeaders(activeCookies, setCookies)
                    }
                    if (code in 300..399) {
                        val loc = conn.getHeaderField("Location") ?: return@runCatching null
                        current = URL(urlObj, loc).toString()
                        return@repeat
                    }
                    val headers = linkedMapOf<String, String>()
                    conn.headerFields.forEach { (k, v) ->
                        if (!k.isNullOrBlank() && !v.isNullOrEmpty()) {
                            headers[k.lowercase(Locale.ROOT)] = v.firstOrNull().orEmpty()
                        }
                    }
                    val streamRaw = if (code in 200..299) conn.inputStream else conn.errorStream
                    val text = if (streamRaw != null) {
                        val s = if ("gzip".equals(conn.contentEncoding, ignoreCase = true)) {
                            GZIPInputStream(streamRaw)
                        } else streamRaw
                        s.bufferedReader(Charsets.UTF_8).use { it.readText() }
                    } else ""
                    return@runCatching HttpResponsePayload(
                        finalUrl = current,
                        statusCode = code,
                        body = text,
                        setCookies = setCookies,
                        headers = headers
                    )
                } finally {
                    conn.disconnect()
                }
            }
            null
        }.getOrNull()
    }

    private fun httpPostForm(
        targetUrl: String,
        formBody: String,
        userAgent: String,
        cookies: String,
        referer: String
    ): String? {
        return runCatching {
            val urlObj = URL(targetUrl)
            val conn = (urlObj.openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = true
                connectTimeout = 8_000
                readTimeout = 14_000
                requestMethod = "POST"
                doOutput = true
                setRequestProperty("User-Agent", userAgent)
                setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
                setRequestProperty("X-Requested-With", "XMLHttpRequest")
                setRequestProperty("Accept", "text/html,application/json,*/*;q=0.8")
                setRequestProperty("Accept-Encoding", "gzip")
                if (referer.isNotBlank()) {
                    setRequestProperty("Referer", referer)
                    KuroNovelParsers.extractOrigin(referer).takeIf { it.isNotBlank() }?.let { setRequestProperty("Origin", it) }
                }
                if (cookies.isNotBlank()) setRequestProperty("Cookie", cookies)
            }
            try {
                conn.outputStream.use { it.write(formBody.toByteArray(Charsets.UTF_8)) }
                if (conn.responseCode !in 200..299) return@runCatching null
                val rawStream = conn.inputStream
                val stream = if ("gzip".equals(conn.contentEncoding, ignoreCase = true)) GZIPInputStream(rawStream) else rawStream
                stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            } finally {
                conn.disconnect()
            }
        }.getOrNull()
    }

    private fun mergeCookieHeaders(existing: String, setCookies: List<String>): String {
        val map = linkedMapOf<String, String>()
        existing.split(';').forEach { seg ->
            val eq = seg.indexOf('=')
            if (eq > 0) map[seg.substring(0, eq).trim()] = seg.substring(eq + 1).trim()
        }
        setCookies.forEach { header ->
            val nv = header.substringBefore(';')
            val eq = nv.indexOf('=')
            if (eq > 0) map[nv.substring(0, eq).trim()] = nv.substring(eq + 1).trim()
        }
        return map.entries.joinToString("; ") { "${it.key}=${it.value}" }
    }

    private fun extractCookieValue(cookieHeader: String, key: String): String? {
        return cookieHeader.split(';')
            .map { it.trim() }
            .firstOrNull { it.startsWith("$key=") }
            ?.substringAfter('=')
            ?.trim()
            ?.takeIf { it.isNotBlank() }
    }
}
