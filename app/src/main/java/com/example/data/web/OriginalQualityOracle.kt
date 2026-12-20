package com.example.data.web

import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.max
import kotlin.math.min

/**
 * Adaptive, zero-latency original-quality oracle for web manga/gallery image capture.
 *
 * Pillars:
 * 1. Cross-page URL Transform Learning: whenever ANY image in a chapter discovers a better
 *    `(lowResUrl -> verifiedOriginalUrl)` pair (from srcset, DOM attrs, CDN probe, or viewer HTML),
 *    extracts reusable host/path/suffix/extension/query rules so every sibling page in the same
 *    gallery upgrades instantaneously in memory (~0.01 ms, zero extra HTML fetches).
 * 2. Chapter-wide Statistical Quality Baseline: detects outlier thumbnails, compressed previews,
 *    or downscaled fallbacks that slipped past per-image URL heuristics by comparing every page's
 *    pixel dimensions and byte density (bytes/megapixel) against its chapter peers.
 * 3. Strictly-Better Replacement Comparator: ensures rescue passes only swap a page when the new
 *    payload genuinely improves resolution or compression fidelity (never replacing crisp originals
 *    with blurry/upscaled junk).
 */
object OriginalQualityOracle {

    private const val MAX_RULES_PER_ROOT = 16
    private const val MAX_TRACKED_ROOTS = 64

    private val SIGNED_QUERY_KEYS = hashSetOf(
        "sig", "signature", "token", "auth", "expires", "exp",
        "hmac", "policy", "key-pair-id", "hdnea", "st", "hash"
    )

    private val RESIZE_QUERY_KEYS = hashSetOf(
        "w", "width", "h", "height", "resize", "fit",
        "quality", "q", "thumb", "crop", "dpr", "maxwidth", "maxheight", "size", "sz", "maxw"
    )

    private val THUMB_SUBDOMAIN_RE = Regex(
        """^(?:t\d*|thumb\d*|thumbs\d*|preview\d*|small\d*|mini\d*)\.""",
        RegexOption.IGNORE_CASE
    )

    sealed class UrlTransformRule {
        abstract val id: String
        abstract fun apply(urlStr: String): List<String>

        data class HostSwap(
            val fromHost: String,
            val toHost: String
        ) : UrlTransformRule() {
            override val id: String = "host:$fromHost->$toHost"
            override fun apply(urlStr: String): List<String> {
                val u = runCatching { URL(urlStr) }.getOrNull() ?: return emptyList()
                if (!u.host.equals(fromHost, ignoreCase = true)) return emptyList()
                val portPart = if (u.port != -1 && u.port != u.defaultPort) ":${u.port}" else ""
                val qPart = if (!u.query.isNullOrBlank()) "?${u.query}" else ""
                return listOf("${u.protocol}://$toHost$portPart${u.path}$qPart")
            }
        }

        data class PathReplace(
            val fromSegment: String,
            val toSegment: String,
            val targetHost: String? = null
        ) : UrlTransformRule() {
            override val id: String = "path:$fromSegment->$toSegment@${targetHost.orEmpty()}"
            override fun apply(urlStr: String): List<String> {
                val u = runCatching { URL(urlStr) }.getOrNull() ?: return emptyList()
                val p = u.path.orEmpty()
                if (!p.contains(fromSegment, ignoreCase = true)) return emptyList()
                val nextPath = replaceFirstIgnoreCase(p, fromSegment, toSegment)
                val nextHost = targetHost?.takeIf { it.isNotBlank() } ?: u.host
                val portPart = if (targetHost.isNullOrBlank() && u.port != -1 && u.port != u.defaultPort) ":${u.port}" else ""
                val qPart = if (!u.query.isNullOrBlank()) "?${u.query}" else ""
                return listOf("${u.protocol}://$nextHost$portPart$nextPath$qPart")
            }
        }

        data class FilenameSuffixSwap(
            val fromSuffix: String,
            val toSuffix: String,
            val targetHost: String? = null,
            val pathFrom: String? = null,
            val pathTo: String? = null,
            val preferredExts: List<String> = emptyList()
        ) : UrlTransformRule() {
            override val id: String =
                "sfx:$fromSuffix->$toSuffix|${pathFrom.orEmpty()}->${pathTo.orEmpty()}|${targetHost.orEmpty()}"

            override fun apply(urlStr: String): List<String> {
                val u = runCatching { URL(urlStr) }.getOrNull() ?: return emptyList()
                val rawPath = u.path.orEmpty()
                val slashIdx = rawPath.lastIndexOf('/')
                if (slashIdx < 0 || slashIdx + 1 >= rawPath.length) return emptyList()
                val dir = rawPath.substring(0, slashIdx)
                val fileName = rawPath.substring(slashIdx + 1)
                val dotIdx = fileName.lastIndexOf('.')
                if (dotIdx <= 0) return emptyList()
                val stem = fileName.substring(0, dotIdx)
                val origExt = fileName.substring(dotIdx + 1).lowercase()

                if (!stem.endsWith(fromSuffix, ignoreCase = true) || stem.length <= fromSuffix.length) {
                    return emptyList()
                }
                val newStem = stem.substring(0, stem.length - fromSuffix.length) + toSuffix
                val newDir = if (!pathFrom.isNullOrEmpty() && pathTo != null && dir.contains(pathFrom, ignoreCase = true)) {
                    replaceFirstIgnoreCase(dir, pathFrom, pathTo)
                } else {
                    dir
                }
                val nextHost = targetHost?.takeIf { it.isNotBlank() } ?: u.host
                val portPart = if (targetHost.isNullOrBlank() && u.port != -1 && u.port != u.defaultPort) ":${u.port}" else ""
                val qPart = if (!u.query.isNullOrBlank()) "?${u.query}" else ""
                val exts = (listOf(origExt) + preferredExts).distinct().take(4)
                return exts.map { ext ->
                    "${u.protocol}://$nextHost$portPart$newDir/$newStem.$ext$qPart"
                }
            }
        }

        data class FilenamePrefixSwap(
            val fromPrefix: String,
            val toPrefix: String,
            val targetHost: String? = null,
            val pathFrom: String? = null,
            val pathTo: String? = null,
            val preferredExts: List<String> = emptyList()
        ) : UrlTransformRule() {
            override val id: String =
                "pfx:$fromPrefix->$toPrefix|${pathFrom.orEmpty()}->${pathTo.orEmpty()}|${targetHost.orEmpty()}"

            override fun apply(urlStr: String): List<String> {
                val u = runCatching { URL(urlStr) }.getOrNull() ?: return emptyList()
                val rawPath = u.path.orEmpty()
                val slashIdx = rawPath.lastIndexOf('/')
                if (slashIdx < 0 || slashIdx + 1 >= rawPath.length) return emptyList()
                val dir = rawPath.substring(0, slashIdx)
                val fileName = rawPath.substring(slashIdx + 1)
                if (!fileName.startsWith(fromPrefix, ignoreCase = true) || fileName.length <= fromPrefix.length) {
                    return emptyList()
                }
                val newFileName = toPrefix + fileName.substring(fromPrefix.length)
                val dotIdx = newFileName.lastIndexOf('.')
                val newDir = if (!pathFrom.isNullOrEmpty() && pathTo != null && dir.contains(pathFrom, ignoreCase = true)) {
                    replaceFirstIgnoreCase(dir, pathFrom, pathTo)
                } else {
                    dir
                }
                val nextHost = targetHost?.takeIf { it.isNotBlank() } ?: u.host
                val portPart = if (targetHost.isNullOrBlank() && u.port != -1 && u.port != u.defaultPort) ":${u.port}" else ""
                val qPart = if (!u.query.isNullOrBlank()) "?${u.query}" else ""
                if (dotIdx > 0 && preferredExts.isNotEmpty()) {
                    val newStem = newFileName.substring(0, dotIdx)
                    val origExt = newFileName.substring(dotIdx + 1).lowercase()
                    val exts = (listOf(origExt) + preferredExts).distinct().take(4)
                    return exts.map { ext ->
                        "${u.protocol}://$nextHost$portPart$newDir/$newStem.$ext$qPart"
                    }
                }
                return listOf("${u.protocol}://$nextHost$portPart$newDir/$newFileName$qPart")
            }
        }
    }

    data class PageQualityMetric(
        val id: String,
        val width: Int,
        val height: Int,
        val byteSize: Long,
        val urlUsed: String,
        val isThumbnailFlagged: Boolean = false
    ) {
        val longSide: Int get() = max(width, height)
        val shortSide: Int get() = min(width, height)
        val area: Long get() = width.toLong() * height.toLong()
        val bytesPerMegapixel: Double
            get() {
                if (area <= 0L || byteSize <= 0L) return 0.0
                return byteSize.toDouble() / (area.toDouble() / 1_000_000.0)
            }
    }

    data class ChapterBaseline(
        val sampleCount: Int,
        val medianLongSide: Int,
        val medianShortSide: Int,
        val medianArea: Long,
        val medianFileSize: Long,
        val medianBytesPerMp: Double,
        val hasHighResConsensus: Boolean
    )

    data class PageQualityVerdict(
        val needsRescue: Boolean,
        val reason: String
    )

    // Keyed by registrable root domain (e.g. "3hentai.net", "example.com") -> ordered rule list
    private val learnedRulesByRoot = ConcurrentHashMap<String, MutableList<UrlTransformRule>>()
    private val learnedExtsByRoot = ConcurrentHashMap<String, MutableList<String>>()

    fun clearLearnedRules() {
        learnedRulesByRoot.clear()
        learnedExtsByRoot.clear()
    }

    internal fun extractRootDomain(host: String): String {
        val clean = host.trim().lowercase().removePrefix("www.")
        if (clean.isBlank()) return ""
        val parts = clean.split('.')
        if (parts.size <= 2) return clean
        val lastTwo = "${parts[parts.size - 2]}.${parts.last()}"
        val knownSecondLevel = hashSetOf("co.uk", "com.br", "com.mx", "co.jp", "org.uk", "net.au", "com.au")
        return if (parts.size >= 3 && lastTwo in knownSecondLevel) {
            "${parts[parts.size - 3]}.$lastTwo"
        } else {
            lastTwo
        }
    }

    /**
     * Records a verified `(lowResUrl -> verifiedOriginalUrl)` upgrade pair so the oracle
     * immediately generalizes the exact CDN pattern for every remaining image in the chapter.
     */
    fun recordVerifiedPair(lowResUrl: String, highResUrl: String) {
        val low = lowResUrl.trim()
        val high = highResUrl.trim()
        if (low.isBlank() || high.isBlank() || low.equals(high, ignoreCase = true)) return
        if (!low.startsWith("http", true) || !high.startsWith("http", true)) return
        val uLow = runCatching { URL(low) }.getOrNull() ?: return
        val uHigh = runCatching { URL(high) }.getOrNull() ?: return

        val hostLow = uLow.host.lowercase()
        val hostHigh = uHigh.host.lowercase()
        val rootLow = extractRootDomain(hostLow)
        val rootHigh = extractRootDomain(hostHigh)
        if (rootLow.isBlank() || rootLow != rootHigh) return // Keep cross-page rules safely scoped to same domain family

        val pLow = uLow.path.orEmpty()
        val pHigh = uHigh.path.orEmpty()
        val sLow = pLow.lastIndexOf('/')
        val sHigh = pHigh.lastIndexOf('/')
        if (sLow < 0 || sHigh < 0) return

        val dirLow = pLow.substring(0, sLow)
        val dirHigh = pHigh.substring(0, sHigh)
        val fileLow = pLow.substring(sLow + 1)
        val fileHigh = pHigh.substring(sHigh + 1)
        val dLow = fileLow.lastIndexOf('.')
        val dHigh = fileHigh.lastIndexOf('.')
        val stemLow = if (dLow > 0) fileLow.substring(0, dLow) else fileLow
        val stemHigh = if (dHigh > 0) fileHigh.substring(0, dHigh) else fileHigh
        val extHigh = if (dHigh > 0) fileHigh.substring(dHigh + 1).lowercase() else ""

        if (extHigh in setOf("jpg", "jpeg", "png", "webp", "avif")) {
            val extList = learnedExtsByRoot.computeIfAbsent(rootLow) { mutableListOf() }
            synchronized(extList) {
                extList.remove(extHigh)
                extList.add(0, extHigh)
                if (extList.size > 4) extList.subList(4, extList.size).clear()
            }
        }

        val targetHostDiff = if (hostLow != hostHigh) hostHigh else null
        val pathDiff = computePathTokenDiff(dirLow, dirHigh)
        val discovered = mutableListOf<UrlTransformRule>()

        // 1. Suffix swap on filename stem (e.g. "14t" -> "14", "14_m" -> "14", "14-thumb" -> "14")
        if (stemLow != stemHigh && stemLow.startsWith(stemHigh, ignoreCase = true)) {
            val strippedSuffix = stemLow.substring(stemHigh.length)
            if (strippedSuffix.length in 1..12 && strippedSuffix.none { it == '/' }) {
                val exts = learnedExtsByRoot[rootLow]?.let { synchronized(it) { it.toList() } } ?: listOfNotNull(extHigh.takeIf { it.isNotBlank() })
                discovered.add(
                    UrlTransformRule.FilenameSuffixSwap(
                        fromSuffix = strippedSuffix,
                        toSuffix = "",
                        targetHost = targetHostDiff,
                        pathFrom = pathDiff?.first,
                        pathTo = pathDiff?.second,
                        preferredExts = exts
                    )
                )
            }
        } else if (stemLow != stemHigh) {
            val commonPrefixLen = commonPrefixLength(stemLow, stemHigh)
            val commonSuffixLen = commonSuffixLength(stemLow, stemHigh)
            if (commonPrefixLen >= 1 && commonPrefixLen + commonSuffixLen < max(stemLow.length, stemHigh.length)) {
                val fromMid = stemLow.substring(commonPrefixLen, (stemLow.length - commonSuffixLen).coerceAtLeast(commonPrefixLen))
                val toMid = stemHigh.substring(commonPrefixLen, (stemHigh.length - commonSuffixLen).coerceAtLeast(commonPrefixLen))
                if (commonSuffixLen == 0 && fromMid.length in 1..12 && toMid.length <= 12) {
                    val exts = learnedExtsByRoot[rootLow]?.let { synchronized(it) { it.toList() } } ?: emptyList()
                    discovered.add(
                        UrlTransformRule.FilenameSuffixSwap(
                            fromSuffix = fromMid,
                            toSuffix = toMid,
                            targetHost = targetHostDiff,
                            pathFrom = pathDiff?.first,
                            pathTo = pathDiff?.second,
                            preferredExts = exts
                        )
                    )
                }
            } else if (stemLow.endsWith(stemHigh, ignoreCase = true) && stemLow.length > stemHigh.length) {
                // 2. Prefix strip (e.g. "sample_12345.jpg" -> "12345.png", "thumb-abc.png" -> "abc.png")
                val prefix = stemLow.substring(0, stemLow.length - stemHigh.length)
                if (prefix.length in 1..18 && !prefix.any { it.isDigit() && prefix.length > 4 }) {
                    val exts = learnedExtsByRoot[rootLow]?.let { synchronized(it) { it.toList() } } ?: listOfNotNull(extHigh.takeIf { it.isNotBlank() })
                    discovered.add(
                        UrlTransformRule.FilenamePrefixSwap(
                            fromPrefix = prefix,
                            toPrefix = "",
                            targetHost = targetHostDiff,
                            pathFrom = pathDiff?.first,
                            pathTo = pathDiff?.second,
                            preferredExts = exts
                        )
                    )
                }
            }
        }

        // 3. Directory segment swap (e.g. "/thumbs/" -> "/data/", "/sample/" -> "/images/")
        if (pathDiff != null) {
            discovered.add(
                UrlTransformRule.PathReplace(
                    fromSegment = pathDiff.first,
                    toSegment = pathDiff.second,
                    targetHost = targetHostDiff
                )
            )
        }

        // 4. Pure host swap (e.g. "t3.example.com" -> "i3.example.com")
        if (targetHostDiff != null) {
            discovered.add(UrlTransformRule.HostSwap(hostLow, targetHostDiff))
        }

        if (discovered.isEmpty()) return

        if (learnedRulesByRoot.size >= MAX_TRACKED_ROOTS && !learnedRulesByRoot.containsKey(rootLow)) {
            learnedRulesByRoot.keys.firstOrNull()?.let { learnedRulesByRoot.remove(it) }
        }
        val bucket = learnedRulesByRoot.computeIfAbsent(rootLow) { mutableListOf() }
        synchronized(bucket) {
            for (rule in discovered.asReversed()) {
                bucket.removeAll { it.id == rule.id }
                bucket.add(0, rule)
            }
            if (bucket.size > MAX_RULES_PER_ROOT) {
                bucket.subList(MAX_RULES_PER_ROOT, bucket.size).clear()
            }
        }
    }

    /**
     * Generates predicted original-resolution URLs using previously learned transforms
     * for the image's domain family. Zero network cost (~0.01 ms).
     */
    fun predictCandidates(rawUrl: String): List<String> {
        val clean = rawUrl.trim()
        if (!clean.startsWith("http://", true) && !clean.startsWith("https://", true)) {
            return emptyList()
        }
        val u = runCatching { URL(clean) }.getOrNull() ?: return emptyList()
        val root = extractRootDomain(u.host.orEmpty())
        val rules = learnedRulesByRoot[root]?.let { synchronized(it) { it.toList() } } ?: return emptyList()
        val out = linkedSetOf<String>()
        for (rule in rules) {
            for (cand in rule.apply(clean)) {
                if (cand != clean && cand.startsWith("http", true)) {
                    out.add(cand)
                }
            }
            if (out.size >= 8) break
        }
        return out.toList().take(8)
    }

    fun isSignedUrl(urlStr: String): Boolean {
        val q = runCatching { URL(urlStr).query.orEmpty() }.getOrDefault("")
        if (q.isBlank()) return false
        return q.split('&').any { param ->
            val key = param.substringBefore('=').lowercase()
            key in SIGNED_QUERY_KEYS || key.startsWith("x-amz-") || key.startsWith("x-goog-")
        }
    }

    fun hasResizeQueryParam(urlStr: String): Boolean {
        val q = runCatching { URL(urlStr).query.orEmpty() }.getOrDefault("")
        if (q.isBlank()) return false
        return q.split('&').any { param ->
            param.substringBefore('=').lowercase() in RESIZE_QUERY_KEYS
        }
    }

    fun isThumbSubdomainUrl(urlStr: String): Boolean {
        val host = runCatching { URL(urlStr).host.orEmpty().lowercase() }.getOrDefault("")
        return host.isNotBlank() && THUMB_SUBDOMAIN_RE.containsMatchIn(host)
    }

    /**
     * Computes chapter-wide peer quality baseline from successfully downloaded pages.
     * Uses median (robust against a few outlier thumbnails dragging the baseline down!).
     */
    fun computeChapterBaseline(metrics: List<PageQualityMetric>): ChapterBaseline {
        val valid = metrics.filter { it.width > 0 && it.height > 0 && it.byteSize > 0L }
        if (valid.isEmpty()) {
            return ChapterBaseline(0, 0, 0, 0L, 0L, 0.0, hasHighResConsensus = false)
        }
        val longSides = valid.map { it.longSide }.sorted()
        val shortSides = valid.map { it.shortSide }.sorted()
        val areas = valid.map { it.area }.sorted()
        val sizes = valid.map { it.byteSize }.sorted()
        val densities = valid.map { it.bytesPerMegapixel }.sorted()

        val medLong = medianInt(longSides)
        val medShort = medianInt(shortSides)
        val medArea = medianLong(areas)
        val medSize = medianLong(sizes)
        val medDensity = medianDouble(densities)

        val highResCount = valid.count { it.longSide >= 700 }
        val hasConsensus = valid.size >= 3 && (medLong >= 700 || highResCount >= 2)
        return ChapterBaseline(
            sampleCount = valid.size,
            medianLongSide = medLong,
            medianShortSide = medShort,
            medianArea = medArea,
            medianFileSize = medSize,
            medianBytesPerMp = medDensity,
            hasHighResConsensus = hasConsensus
        )
    }

    /**
     * Flags any page that is either intrinsically tiny, still coming from a thumbnail URL,
     * or statistically degraded compared to the rest of its chapter.
     */
    fun evaluatePageQuality(
        metric: PageQualityMetric,
        baseline: ChapterBaseline
    ): PageQualityVerdict {
        val isExplicitThumb = metric.isThumbnailFlagged ||
            WebPageImageScanner.isLikelyThumbnailUrl(metric.urlUsed) ||
            isThumbSubdomainUrl(metric.urlUsed)
        val isFullWidthStrip = !isExplicitThumb &&
            baseline.hasHighResConsensus &&
            metric.width >= 500 &&
            metric.height >= 180 &&
            metric.width >= (baseline.medianShortSide * 0.85f).toInt()

        if (!isFullWidthStrip && metric.longSide < 480) {
            return PageQualityVerdict(
                needsRescue = true,
                reason = "Resolución muy baja (${metric.width}x${metric.height})"
            )
        }
        if (isExplicitThumb && metric.longSide < 950) {
            return PageQualityVerdict(
                needsRescue = true,
                reason = "URL de miniatura/preview detectada (${metric.width}x${metric.height})"
            )
        }
        if (baseline.hasHighResConsensus) {
            if (!isFullWidthStrip && metric.longSide < (baseline.medianLongSide * 0.65f).toInt()) {
                return PageQualityVerdict(
                    needsRescue = true,
                    reason = "Inferior a mediana del capítulo (${metric.longSide}px vs ${baseline.medianLongSide}px)"
                )
            }
            if (!isFullWidthStrip && baseline.medianArea > 0L && metric.area < (baseline.medianArea * 0.42f).toLong()) {
                return PageQualityVerdict(
                    needsRescue = true,
                    reason = "Área inferior a la del capítulo (${metric.width}x${metric.height})"
                )
            }
            if (metric.byteSize < 14_000L && baseline.medianFileSize >= 45_000L) {
                return PageQualityVerdict(
                    needsRescue = true,
                    reason = "Peso anormalmente bajo (${metric.byteSize / 1024} KB vs ${baseline.medianFileSize / 1024} KB)"
                )
            }
            if (baseline.medianBytesPerMp > 18_000.0 &&
                metric.bytesPerMegapixel < baseline.medianBytesPerMp * 0.22 &&
                metric.byteSize < 48_000L
            ) {
                return PageQualityVerdict(
                    needsRescue = true,
                    reason = "Sobrecompresión detectada (${metric.byteSize / 1024} KB)"
                )
            }
        }
        return PageQualityVerdict(needsRescue = false, reason = "OK")
    }

    /**
     * Returns true ONLY if [candidate] is genuinely superior in resolution or visual fidelity.
     */
    fun isStrictlyBetterCandidate(
        candidate: PageQualityMetric,
        current: PageQualityMetric
    ): Boolean {
        if (candidate.area <= 0L || candidate.byteSize <= 0L) return false
        if (current.area <= 0L || current.byteSize <= 0L) return true

        val areaRatio = candidate.area.toDouble() / current.area.toDouble()
        val sizeRatio = candidate.byteSize.toDouble() / current.byteSize.toDouble()

        // Clear resolution jump (never accept a tiny empty placeholder claiming huge headers)
        if (areaRatio >= 1.10 && candidate.byteSize >= current.byteSize * 0.50) {
            return true
        }
        // Modest resolution upgrade that isn't worse compressed
        if (areaRatio > 1.0 && sizeRatio >= 0.90) {
            return true
        }
        // Same resolution (within 5%), noticeably richer/less compressed payload
        if (areaRatio >= 0.95 && sizeRatio >= 1.25) {
            return true
        }
        return false
    }

    private fun computePathTokenDiff(dirLow: String, dirHigh: String): Pair<String, String>? {
        if (dirLow.equals(dirHigh, ignoreCase = true)) return null
        val lowSegs = dirLow.split('/').filter { it.isNotEmpty() }
        val highSegs = dirHigh.split('/').filter { it.isNotEmpty() }
        if (lowSegs.size != highSegs.size || lowSegs.isEmpty()) return null
        var diffIdx = -1
        for (i in lowSegs.indices) {
            if (!lowSegs[i].equals(highSegs[i], ignoreCase = true)) {
                if (diffIdx != -1) return null // more than 1 segment differs; skip noisy rule
                diffIdx = i
            }
        }
        if (diffIdx == -1) return null
        val a = lowSegs[diffIdx]
        val b = highSegs[diffIdx]
        // Generalize dynamic numeric IDs (e.g. "d12345" -> "data12345" becomes "/d" -> "/data")
        val aMatch = Regex("""^([a-zA-Z_-]+)(\d+)$""").matchEntire(a)
        val bMatch = Regex("""^([a-zA-Z_-]+)(\d+)$""").matchEntire(b)
        if (aMatch != null && bMatch != null && aMatch.groupValues[2] == bMatch.groupValues[2]) {
            return "/${aMatch.groupValues[1]}" to "/${bMatch.groupValues[1]}"
        }
        if (a.any { it.isDigit() } && b.any { it.isDigit() }) {
            return null // avoid baking gallery-specific IDs across unrelated galleries
        }
        return "/$a/" to "/$b/"
    }

    private fun replaceFirstIgnoreCase(input: String, target: String, replacement: String): String {
        val idx = input.indexOf(target, ignoreCase = true)
        if (idx < 0) return input
        return input.substring(0, idx) + replacement + input.substring(idx + target.length)
    }

    private fun commonPrefixLength(a: String, b: String): Int {
        val n = min(a.length, b.length)
        var i = 0
        while (i < n && a[i].equals(b[i], ignoreCase = true)) i++
        return i
    }

    private fun commonSuffixLength(a: String, b: String): Int {
        val n = min(a.length, b.length)
        var i = 0
        while (i < n && a[a.length - 1 - i].equals(b[b.length - 1 - i], ignoreCase = true)) i++
        return i
    }

    private fun medianInt(sorted: List<Int>): Int {
        val n = sorted.size
        if (n == 0) return 0
        return if (n % 2 == 1) sorted[n / 2] else (sorted[n / 2 - 1] + sorted[n / 2]) / 2
    }

    private fun medianLong(sorted: List<Long>): Long {
        val n = sorted.size
        if (n == 0) return 0L
        return if (n % 2 == 1) sorted[n / 2] else (sorted[n / 2 - 1] + sorted[n / 2]) / 2L
    }

    private fun medianDouble(sorted: List<Double>): Double {
        val n = sorted.size
        if (n == 0) return 0.0
        return if (n % 2 == 1) sorted[n / 2] else (sorted[n / 2 - 1] + sorted[n / 2]) / 2.0
    }
}
