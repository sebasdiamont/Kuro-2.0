package com.example.data.web

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.URL
import java.util.Locale

enum class VideoExtractionStrategy {
    DIRECT_PROBE,
    DIRECT_HTML,
    OFFSCREEN_WEBVIEW,
    YTDLP,
    WEB_DOWNLOADER_SITE
}

data class RememberedDownloaderSite(
    val url: String,
    val host: String,
    val successCount: Int = 1,
    val failCount: Int = 0,
    val lastSuccessAtMs: Long = System.currentTimeMillis()
)

data class VideoSiteMemoryRecord(
    val siteKey: String,
    val brandKey: String,
    val displayLabel: String,
    val preferredStrategy: VideoExtractionStrategy? = null,
    val strategySuccessCount: Int = 0,
    val strategyFailCount: Int = 0,
    val preferYtdlpDownload: Boolean = false,
    val downloaderSites: List<RememberedDownloaderSite> = emptyList(),
    val failedHosts: Map<String, Long> = emptyMap(),
    val lastUpdatedAtMs: Long = System.currentTimeMillis()
)

object VideoSiteStrategyMemory {

    private const val MEMORY_FILE_NAME = "kuro_video_site_memory.json"
    private const val MAX_RECORDS = 150
    private const val RECENT_FAILURE_COOLDOWN_MS = 3L * 24L * 3600L * 1000L

    private val lock = Any()

    @Volatile
    private var loaded = false

    private val recordsBySiteKey = LinkedHashMap<String, VideoSiteMemoryRecord>()

    fun extractHostKey(rawUrl: String?): String {
        val clean = OnlineVideoDownloaderService.normalizeInputUrl(rawUrl.orEmpty())
        if (clean.isBlank()) return ""
        val host = runCatching { URL(clean).host }.getOrNull().orEmpty()
            .lowercase(Locale.ROOT)
            .removePrefix("www.")
            .removePrefix("m.")
            .removePrefix("mobile.")
            .removePrefix("embed.")
        return host
    }

    fun extractBrandKey(rawUrl: String?): String {
        val host = extractHostKey(rawUrl)
        if (host.isBlank()) return ""
        return DynamicWebSearchVideoDownloader.extractCleanBrandName(host).lowercase(Locale.ROOT)
    }

    private fun ensureLoaded(context: Context) {
        if (loaded) return
        synchronized(lock) {
            if (loaded) return
            val f = File(context.applicationContext.filesDir, MEMORY_FILE_NAME)
            if (f.isFile) {
                runCatching {
                    val arr = JSONArray(f.readText(Charsets.UTF_8))
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val rec = decodeRecord(obj) ?: continue
                        recordsBySiteKey[rec.siteKey] = rec
                    }
                }
            }
            loaded = true
        }
    }

    private fun persistLocked(context: Context) {
        // Trim oldest records if exceeding limit
        if (recordsBySiteKey.size > MAX_RECORDS) {
            val sorted = recordsBySiteKey.values.sortedByDescending { it.lastUpdatedAtMs }.take(MAX_RECORDS)
            recordsBySiteKey.clear()
            sorted.forEach { recordsBySiteKey[it.siteKey] = it }
        }
        val arr = JSONArray()
        recordsBySiteKey.values.forEach { arr.put(encodeRecord(it)) }
        val f = File(context.applicationContext.filesDir, MEMORY_FILE_NAME)
        val tmp = File(f.parentFile, "${f.name}.tmp")
        runCatching {
            FileOutputStream(tmp).use { it.write(arr.toString().toByteArray(Charsets.UTF_8)) }
            if (!tmp.renameTo(f)) {
                tmp.copyTo(f, overwrite = true)
                tmp.delete()
            }
        }
    }

    /**
     * Returns the best matching memory record for a video URL: exact host match first,
     * falling back to brand match (e.g., vidmoly.to <-> vidmoly.net).
     */
    fun getRecordForUrl(context: Context, rawVideoUrl: String?): VideoSiteMemoryRecord? {
        val hostKey = extractHostKey(rawVideoUrl)
        if (hostKey.isBlank()) return null
        val brandKey = DynamicWebSearchVideoDownloader.extractCleanBrandName(hostKey).lowercase(Locale.ROOT)
        ensureLoaded(context)
        synchronized(lock) {
            recordsBySiteKey[hostKey]?.let { return it }
            if (brandKey.isNotBlank() && brandKey != "web") {
                return recordsBySiteKey.values
                    .filter { it.brandKey == brandKey }
                    .maxByOrNull { it.strategySuccessCount - it.strategyFailCount }
            }
            return null
        }
    }

    fun getRememberedDownloaderSites(context: Context, rawVideoUrl: String?): List<RememberedDownloaderSite> {
        val rec = getRecordForUrl(context, rawVideoUrl) ?: return emptyList()
        return rec.downloaderSites
            .filter { it.successCount > 0 && it.successCount >= it.failCount }
            .sortedWith(
                compareByDescending<RememberedDownloaderSite> { it.successCount - it.failCount }
                    .thenByDescending { it.lastSuccessAtMs }
            )
    }

    fun isHostRecentlyFailed(context: Context, rawVideoUrl: String?, downloaderHost: String): Boolean {
        val rec = getRecordForUrl(context, rawVideoUrl) ?: return false
        val cleanHost = downloaderHost.lowercase(Locale.ROOT).removePrefix("www.")
        val failedAt = rec.failedHosts[cleanHost] ?: return false
        return (System.currentTimeMillis() - failedAt) < RECENT_FAILURE_COOLDOWN_MS
    }

    fun clearMemoryForUrl(context: Context, rawVideoUrl: String?) {
        val hostKey = extractHostKey(rawVideoUrl)
        val brandKey = extractBrandKey(rawVideoUrl)
        if (hostKey.isBlank()) return
        ensureLoaded(context)
        synchronized(lock) {
            recordsBySiteKey.remove(hostKey)
            if (brandKey.isNotBlank() && brandKey != "web") {
                val keysToDrop = recordsBySiteKey.values.filter { it.brandKey == brandKey }.map { it.siteKey }
                keysToDrop.forEach { recordsBySiteKey.remove(it) }
            }
            persistLocked(context)
        }
    }

    fun recordStrategySuccess(
        context: Context,
        rawVideoUrl: String,
        strategy: VideoExtractionStrategy,
        downloaderPageUrl: String? = null,
        preferYtdlpDownload: Boolean = false
    ) {
        val hostKey = extractHostKey(rawVideoUrl)
        if (hostKey.isBlank()) return
        val brandKey = DynamicWebSearchVideoDownloader.extractCleanBrandName(hostKey).lowercase(Locale.ROOT)
        val displayLabel = DynamicWebSearchVideoDownloader.recognizePlatform(rawVideoUrl).label.ifBlank { hostKey }
        val now = System.currentTimeMillis()

        ensureLoaded(context)
        synchronized(lock) {
            val prev = recordsBySiteKey[hostKey] ?: VideoSiteMemoryRecord(
                siteKey = hostKey,
                brandKey = brandKey,
                displayLabel = displayLabel
            )

            val updatedSites = prev.downloaderSites.toMutableList()
            val updatedFailed = prev.failedHosts.toMutableMap()
            val cleanDlUrl = downloaderPageUrl?.trim().orEmpty()
            if (cleanDlUrl.startsWith("http://", true) || cleanDlUrl.startsWith("https://", true)) {
                val dlHost = runCatching { URL(cleanDlUrl).host }.getOrNull().orEmpty()
                    .lowercase(Locale.ROOT).removePrefix("www.")
                if (dlHost.isNotBlank()) {
                    updatedFailed.remove(dlHost)
                    val idx = updatedSites.indexOfFirst { it.host.equals(dlHost, ignoreCase = true) }
                    if (idx >= 0) {
                        val old = updatedSites[idx]
                        updatedSites[idx] = old.copy(
                            url = cleanDlUrl,
                            successCount = old.successCount + 1,
                            lastSuccessAtMs = now
                        )
                    } else {
                        updatedSites.add(
                            0,
                            RememberedDownloaderSite(
                                url = cleanDlUrl,
                                host = dlHost,
                                successCount = 1,
                                failCount = 0,
                                lastSuccessAtMs = now
                            )
                        )
                    }
                }
            }

            val nextSuccessCount = if (prev.preferredStrategy == strategy) prev.strategySuccessCount + 1 else 1
            val nextFailCount = if (prev.preferredStrategy == strategy) prev.strategyFailCount else 0

            recordsBySiteKey[hostKey] = prev.copy(
                brandKey = brandKey,
                displayLabel = displayLabel,
                preferredStrategy = strategy,
                strategySuccessCount = nextSuccessCount,
                strategyFailCount = nextFailCount,
                preferYtdlpDownload = preferYtdlpDownload,
                downloaderSites = updatedSites.take(6),
                failedHosts = updatedFailed,
                lastUpdatedAtMs = now
            )
            persistLocked(context)
        }
    }

    fun recordStrategyFailure(
        context: Context,
        rawVideoUrl: String,
        strategy: VideoExtractionStrategy,
        downloaderHost: String? = null
    ) {
        val hostKey = extractHostKey(rawVideoUrl)
        if (hostKey.isBlank()) return
        val now = System.currentTimeMillis()
        ensureLoaded(context)
        synchronized(lock) {
            val prev = recordsBySiteKey[hostKey] ?: return
            val updatedFailed = prev.failedHosts.toMutableMap()
            val updatedSites = prev.downloaderSites.toMutableList()
            val cleanDlHost = downloaderHost?.lowercase(Locale.ROOT)?.removePrefix("www.").orEmpty()
            if (cleanDlHost.isNotBlank()) {
                updatedFailed[cleanDlHost] = now
                val idx = updatedSites.indexOfFirst { it.host.equals(cleanDlHost, ignoreCase = true) }
                if (idx >= 0) {
                    val old = updatedSites[idx]
                    val nextFail = old.failCount + 1
                    if (nextFail > old.successCount + 1) {
                        updatedSites.removeAt(idx)
                    } else {
                        updatedSites[idx] = old.copy(failCount = nextFail)
                    }
                }
            }

            val nextPreferred = if (prev.preferredStrategy == strategy) {
                val newFails = prev.strategyFailCount + 1
                if (newFails >= 2 || (prev.strategySuccessCount <= 1 && newFails >= 1)) null else prev.preferredStrategy
            } else {
                prev.preferredStrategy
            }

            recordsBySiteKey[hostKey] = prev.copy(
                preferredStrategy = nextPreferred,
                strategyFailCount = if (prev.preferredStrategy == strategy) prev.strategyFailCount + 1 else prev.strategyFailCount,
                downloaderSites = updatedSites,
                failedHosts = updatedFailed,
                lastUpdatedAtMs = now
            )
            persistLocked(context)
        }
    }

    fun recordDownloadConfirmed(
        context: Context,
        rawVideoUrl: String,
        serviceUsedLabel: String,
        usedYtdlp: Boolean
    ) {
        val hostKey = extractHostKey(rawVideoUrl)
        if (hostKey.isBlank()) return
        val strategy = inferStrategyFromServiceLabel(serviceUsedLabel, usedYtdlp)
        val dlHostUrl = extractDownloaderUrlIfPresent(context, rawVideoUrl, serviceUsedLabel)
        recordStrategySuccess(
            context = context,
            rawVideoUrl = rawVideoUrl,
            strategy = strategy,
            downloaderPageUrl = dlHostUrl,
            preferYtdlpDownload = usedYtdlp
        )
    }

    fun recordDownloadFailed(
        context: Context,
        rawVideoUrl: String,
        serviceUsedLabel: String,
        usedYtdlp: Boolean
    ) {
        val hostKey = extractHostKey(rawVideoUrl)
        if (hostKey.isBlank()) return
        val strategy = inferStrategyFromServiceLabel(serviceUsedLabel, usedYtdlp)
        val dlHost = serviceUsedLabel
            .removePrefix("Manual:")
            .substringBefore(" (")
            .trim()
            .takeIf { it.contains('.') && !it.contains(' ') }
        recordStrategyFailure(context, rawVideoUrl, strategy, dlHost)
    }

    fun describeRecordShort(rec: VideoSiteMemoryRecord?): String {
        if (rec == null || rec.preferredStrategy == null) return ""
        val siteHost = rec.downloaderSites.firstOrNull { it.successCount >= it.failCount }?.host
        return when (rec.preferredStrategy) {
            VideoExtractionStrategy.WEB_DOWNLOADER_SITE ->
                if (!siteHost.isNullOrBlank()) "Página recordada: $siteHost" else "Servicio web recordado"
            VideoExtractionStrategy.YTDLP -> "Motor recordado: yt-dlp"
            VideoExtractionStrategy.OFFSCREEN_WEBVIEW -> "Motor recordado: Reproductor WebView"
            VideoExtractionStrategy.DIRECT_HTML -> "Motor recordado: Extracción directa"
            VideoExtractionStrategy.DIRECT_PROBE -> "Motor recordado: Enlace directo"
        }
    }

    private fun inferStrategyFromServiceLabel(label: String, usedYtdlp: Boolean): VideoExtractionStrategy {
        val low = label.lowercase(Locale.ROOT)
        return when {
            usedYtdlp || low.contains("yt-dlp") -> VideoExtractionStrategy.YTDLP
            low.contains("directa") || low.contains("enlace directo") -> VideoExtractionStrategy.DIRECT_PROBE
            low.contains("reproductor") || low.contains("webview") -> VideoExtractionStrategy.OFFSCREEN_WEBVIEW
            low.startsWith("manual:") || low.contains("recordado") || low.contains('.') -> VideoExtractionStrategy.WEB_DOWNLOADER_SITE
            else -> VideoExtractionStrategy.DIRECT_HTML
        }
    }

    private fun extractDownloaderUrlIfPresent(
        context: Context,
        rawVideoUrl: String,
        serviceUsedLabel: String
    ): String? {
        val rec = getRecordForUrl(context, rawVideoUrl)
        val cleaned = serviceUsedLabel
            .removePrefix("Manual:")
            .substringBefore(" (")
            .trim()
            .lowercase(Locale.ROOT)
        if (cleaned.contains('.') && !cleaned.contains(' ')) {
            rec?.downloaderSites?.firstOrNull { it.host.equals(cleaned, ignoreCase = true) }?.let {
                return it.url
            }
            return "https://$cleaned/"
        }
        return null
    }

    private fun encodeRecord(r: VideoSiteMemoryRecord): JSONObject {
        val obj = JSONObject()
        obj.put("siteKey", r.siteKey)
        obj.put("brandKey", r.brandKey)
        obj.put("displayLabel", r.displayLabel)
        obj.put("preferredStrategy", r.preferredStrategy?.name ?: "")
        obj.put("strategySuccessCount", r.strategySuccessCount)
        obj.put("strategyFailCount", r.strategyFailCount)
        obj.put("preferYtdlpDownload", r.preferYtdlpDownload)
        obj.put("lastUpdatedAtMs", r.lastUpdatedAtMs)

        val sitesArr = JSONArray()
        r.downloaderSites.forEach { s ->
            sitesArr.put(JSONObject().apply {
                put("url", s.url)
                put("host", s.host)
                put("successCount", s.successCount)
                put("failCount", s.failCount)
                put("lastSuccessAtMs", s.lastSuccessAtMs)
            })
        }
        obj.put("downloaderSites", sitesArr)

        val failObj = JSONObject()
        r.failedHosts.forEach { (h, ts) -> failObj.put(h, ts) }
        obj.put("failedHosts", failObj)
        return obj
    }

    private fun decodeRecord(obj: JSONObject): VideoSiteMemoryRecord? {
        val siteKey = obj.optString("siteKey").trim()
        if (siteKey.isBlank()) return null
        val stratName = obj.optString("preferredStrategy").trim()
        val strat = stratName.takeIf { it.isNotBlank() }?.let {
            runCatching { VideoExtractionStrategy.valueOf(it) }.getOrNull()
        }
        val sites = mutableListOf<RememberedDownloaderSite>()
        val arr = obj.optJSONArray("downloaderSites")
        if (arr != null) {
            for (i in 0 until arr.length()) {
                val so = arr.optJSONObject(i) ?: continue
                val u = so.optString("url")
                val h = so.optString("host")
                if (u.isNotBlank() && h.isNotBlank()) {
                    sites += RememberedDownloaderSite(
                        url = u,
                        host = h,
                        successCount = so.optInt("successCount", 1),
                        failCount = so.optInt("failCount", 0),
                        lastSuccessAtMs = so.optLong("lastSuccessAtMs", System.currentTimeMillis())
                    )
                }
            }
        }
        val failed = mutableMapOf<String, Long>()
        val fObj = obj.optJSONObject("failedHosts")
        if (fObj != null) {
            val keys = fObj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                failed[k] = fObj.optLong(k, 0L)
            }
        }
        return VideoSiteMemoryRecord(
            siteKey = siteKey,
            brandKey = obj.optString("brandKey", ""),
            displayLabel = obj.optString("displayLabel", siteKey),
            preferredStrategy = strat,
            strategySuccessCount = obj.optInt("strategySuccessCount", 0),
            strategyFailCount = obj.optInt("strategyFailCount", 0),
            preferYtdlpDownload = obj.optBoolean("preferYtdlpDownload", false),
            downloaderSites = sites,
            failedHosts = failed,
            lastUpdatedAtMs = obj.optLong("lastUpdatedAtMs", System.currentTimeMillis())
        )
    }
}
