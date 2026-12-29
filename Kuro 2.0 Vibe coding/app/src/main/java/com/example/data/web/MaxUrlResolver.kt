package com.example.data.web

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.net.URLDecoder
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.resume

/**
 * Pure-Kotlin adaptation of the core rule engine architecture from:
 * - qsniyg/maxurl (Image Max URL): recursive proxy unwrapping + domain-specific
 *   and generic CDN regex transform rules + per-host required request headers.
 * - mikf/gallery-dl: direct gallery JSON/API v2 + v1 manifest extraction (nhentai
 *   /api/v2/galleries/{id} + /api/v2/cdn dynamic image_servers, legacy /api/gallery/{id},
 *   and SvelteKit/inline script parsing supporting both `path` and `media_id`+`t`),
 *   plus sibling doujin/manga mirror distribution.
 */
object MaxUrlResolver {

    data class MaxUrlResult(
        val candidates: List<String>,
        val requiredHeaders: Map<String, String> = emptyMap(),
        val matchedRules: List<String> = emptyList(),
        val isOriginalVerified: Boolean = false
    )

    data class GalleryManifestResult(
        val title: String,
        val byPage: Map<String, List<String>>,
        val chains: List<List<String>>,
        val source: String
    )

    private data class RegexRule(
        val name: String,
        val hostRegex: Regex?,
        val urlRegex: Regex,
        val replacements: List<String>,
        val requiredHeaders: (url: String, pageUrl: String) -> Map<String, String> = { _, _ -> emptyMap() },
        val customTransform: ((MatchResult, String) -> List<String>)? = null
    )

    private const val MAX_RECURSE_DEPTH = 3
    private const val CDN_CACHE_TTL_MS = 10 * 60 * 1000L

    private val NHENTAI_PATH_RE = Regex(
        """^(/galleries/(\d+))/(\d+)t?\.(jpe?g|png|webp|avif|gif)(?:\.(?:jpe?g|png|webp|avif|gif))?$""",
        RegexOption.IGNORE_CASE
    )
    private val NHENTAI_GALLERY_ID_RE = Regex("""/g/(\d+)(?:/|$|\?)""", RegexOption.IGNORE_CASE)
    private val DEFAULT_NHENTAI_MIRRORS = listOf(
        "i1.nhentai.net",
        "i2.nhentai.net",
        "i3.nhentai.net",
        "i4.nhentai.net",
        "i5.nhentai.net",
        "i7.nhentai.net",
        "i9.nhentai.net",
        "i.nhentai.net"
    )
    private val NHENTAI_CLONE_HOSTS_RE = Regex("""(?:^|\.)nhentai\.(?:xxx|to|website|com)$""", RegexOption.IGNORE_CASE)
    private val IMHENTAI_PATH_RE = Regex(
        """^(/\d+/[A-Za-z0-9_-]+)/(\d+)t?\.(jpe?g|png|webp|avif|gif)(?:\.(?:jpe?g|png|webp|avif|gif))?$""",
        RegexOption.IGNORE_CASE
    )
    private val HENTAIFOX_PATH_RE = Regex(
        """^(/\d+/\d+)/(\d+)t?\.(jpe?g|png|webp|avif|gif)(?:\.(?:jpe?g|png|webp|avif|gif))?$""",
        RegexOption.IGNORE_CASE
    )
    private val ASMHENTAI_PATH_RE = Regex(
        """^(/galleries/\d+)/(\d+)t?\.(jpe?g|png|webp|avif|gif)(?:\.(?:jpe?g|png|webp|avif|gif))?$""",
        RegexOption.IGNORE_CASE
    )
    private val MANGADEX_DATA_SAVER_RE = Regex("""/data-saver/""", RegexOption.IGNORE_CASE)

    private val IMGUR_THUMB_RE = Regex(
        """^(https?://i\.imgur\.com/[A-Za-z0-9]{5,7})[sbtmlh]\.(jpe?g|png|webp|gif)(?:[?#].*)?$""",
        RegexOption.IGNORE_CASE
    )
    private val TWITTER_NAME_RE = Regex("""([?&])name=[^&]+""", RegexOption.IGNORE_CASE)
    private val TWITTER_COLON_RE = Regex(""":(small|medium|large|thumb|orig|\d+x\d+)$""", RegexOption.IGNORE_CASE)
    private val PIXIV_MASTER_RE = Regex(
        """^(https?://i\.pximg\.net)/c/[^/]+/img-master(/img/[^?#]+?)_(?:master|square|custom)\d+\.(jpe?g|png|webp|gif)(?:[?#].*)?$""",
        RegexOption.IGNORE_CASE
    )
    private val PINTEREST_RE = Regex(
        """^(https?://i\.pinimg\.com)/(?:\d+x(?:\d+)?|736x|564x|474x|236x|170x)/(.+)$""",
        RegexOption.IGNORE_CASE
    )
    private val WIKIMEDIA_THUMB_RE = Regex(
        """^(https?://upload\.wikimedia\.org/[^?#]+)/thumb/([^?#]+?)/\d+px-[^/?#]+(?:[?#].*)?$""",
        RegexOption.IGNORE_CASE
    )
    private val WIKIA_RE = Regex(
        """^(https?://static\.wikia\.nocookie\.net/[^?#]+?/revision/latest)(?:/scale-to-width-down/\d+|/window-crop/[^?#]+|/smart/[^?#]+)(?:[?#].*)?$""",
        RegexOption.IGNORE_CASE
    )
    private val TUMBLR_RE = Regex(
        """^(https?://\d+\.media\.tumblr\.com/[^?#]+?)_(?:75sq|100|250|400|500|500h|540|640|1280)\.(jpe?g|png|webp|gif|pnj)(?:[?#].*)?$""",
        RegexOption.IGNORE_CASE
    )
    private val ARTSTATION_RE = Regex(
        """^(https?://cdn[ab]?\.artstation\.com/p/assets/images/images/[^?#]+?)/(?:small|medium|large|smaller_square|micro_square)/([^?#]+)$""",
        RegexOption.IGNORE_CASE
    )
    private val DEVIANTART_WIXMP_RE = Regex(
        """^(https?://images-wixmp-[^/]+/f/[^?#]+?)/v1/(?:fill|fit)/[^/]+/([^?#]+)$""",
        RegexOption.IGNORE_CASE
    )
    private val SINAIMG_RE = Regex(
        """^(https?://w[sx]\d*\.sinaimg\.cn)/(?:thumb\d+|orj\d+|mw\d+|bmiddle|small|square|wap\d+)/([^?#]+)$""",
        RegexOption.IGNORE_CASE
    )
    private val BILIBILI_RE = Regex("""^(https?://[^?#]+?\.(?:jpe?g|png|webp|avif|gif))@[^?#]+$""", RegexOption.IGNORE_CASE)
    private val GOOGLE_SIZE_EQ_RE = Regex("""=(?:s|w|h)\d+(?:-[^?&#]*)?(?=$|[?&#])""", RegexOption.IGNORE_CASE)
    private val BLOGSPOT_SIZE_PATH_RE = Regex("""/(?:s|w|h)\d+(?:-[^/]+)?/([^/?#]+)$""", RegexOption.IGNORE_CASE)
    private val WP_SIZE_SUFFIX_RE = Regex("""-\d{2,4}x\d{2,4}(?=\.(?:jpe?g|png|webp|avif|gif)(?:[?#]|$))""", RegexOption.IGNORE_CASE)
    private val WP_PHOTON_RE = Regex("""^https?://i[0-2]\.wp\.com/(.+)$""", RegexOption.IGNORE_CASE)
    private val NEXT_IMAGE_RE = Regex("""/_next/image\?(?:.*&)?url=([^&]+)""", RegexOption.IGNORE_CASE)
    private val CF_IMAGE_PROXY_RE = Regex("""/cdn-cgi/image/[^/]+/(https?://.+)$""", RegexOption.IGNORE_CASE)
    private val WESERV_RE = Regex("""^https?://images\.weserv\.nl/\?(?:.*&)?url=([^&]+)""", RegexOption.IGNORE_CASE)
    private val SHOPIFY_SIZE_RE = Regex(
        """_(?:pico|icon|thumb|small|compact|medium|large|grande|\d+x\d*|\d*x\d+|master)(?:_crop_[a-z]+)?(?=\.(?:jpe?g|png|webp|gif)(?:[?#]|$))""",
        RegexOption.IGNORE_CASE
    )
    private val GENERIC_NUM_THUMB_RE = Regex(
        """/(\d+)(?:t|_thumb|_small|_low)\.(jpe?g|png|webp|avif|gif)(?:\.(?:jpe?g|png|webp|avif|gif))?($|[?#])""",
        RegexOption.IGNORE_CASE
    )
    private val GENERIC_THUMB_SEG_RE = Regex(
        """/(?:thumbs?|thumbnails?|small|mini|previews?|samples?)/""",
        RegexOption.IGNORE_CASE
    )
    private val GENERIC_SAMPLE_FILE_RE = Regex(
        """/sample-([A-Fa-f0-9]{16,})\.(jpe?g|png|webp|gif)""",
        RegexOption.IGNORE_CASE
    )
    private val GENERIC_RESIZE_QUERY_KEYS = hashSetOf(
        "w", "width", "h", "height", "size", "sz", "maxw", "maxwidth", "maxh", "maxheight",
        "resize", "fit", "quality", "q", "dpr", "crop", "thumb", "auto", "format", "fm", "s"
    )
    private val SIGNED_QUERY_KEYS = hashSetOf(
        "sig", "signature", "token", "auth", "expires", "exp", "hmac", "policy",
        "key-pair-id", "hdnea", "st", "hash", "x-amz-signature", "se", "sv", "sp", "sr"
    )

    private val PROXY_UNWRAPPERS = listOf(
        NEXT_IMAGE_RE,
        CF_IMAGE_PROXY_RE,
        WESERV_RE,
        WP_PHOTON_RE
    )

    private val cachedImageServersRef = AtomicReference<Pair<Long, List<String>>?>(null)
    private val manifestHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .protocols(listOf(Protocol.HTTP_2, Protocol.HTTP_1_1))
            .connectTimeout(2500, TimeUnit.MILLISECONDS)
            .readTimeout(3000, TimeUnit.MILLISECONDS)
            .callTimeout(3500, TimeUnit.MILLISECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }
    private val lastLearnedCdnHostByRoot = ConcurrentHashMap<String, String>()

    private fun currentNhentaiMirrors(): List<String> {
        val cached = cachedImageServersRef.get()
        if (cached != null && System.currentTimeMillis() - cached.first < CDN_CACHE_TTL_MS && cached.second.isNotEmpty()) {
            return cached.second
        }
        return DEFAULT_NHENTAI_MIRRORS
    }

    private fun safeRawPath(fullUrl: String): String {
        return runCatching { URI(fullUrl).rawPath.orEmpty() }
            .getOrElse { fullUrl.substringAfter("://", "").substringAfter('/', "").let { if (it.isBlank()) "" else "/$it" }.substringBefore('?').substringBefore('#') }
    }

    private val HARDCODED_RULES: List<RegexRule> = listOf(
        // nhentai.net: exact gallery-dl + maxurl mirror/extension rule (handles double ext like 1t.jpg.webp)
        RegexRule(
            name = "nhentai",
            hostRegex = Regex("""(?:^|\.)nhentai\.net$""", RegexOption.IGNORE_CASE),
            urlRegex = Regex("""^https?://([^/]+)/galleries/\d+/\d+t?\.(?:jpe?g|png|webp|avif|gif)""", RegexOption.IGNORE_CASE),
            replacements = emptyList(),
            requiredHeaders = { _, _ -> mapOf("Referer" to "https://nhentai.net/") },
            customTransform = { m, fullUrl ->
                val host = m.groupValues[1].lowercase(Locale.ROOT)
                val path = safeRawPath(fullUrl)
                val pm = NHENTAI_PATH_RE.find(path)
                if (pm == null) {
                    emptyList()
                } else {
                    val basePath = pm.groupValues[1]
                    val pageNum = pm.groupValues[3]
                    val rawExt = pm.groupValues[4].lowercase(Locale.ROOT).let { if (it == "jpeg") "jpg" else it }
                    val pageIndex = pageNum.toIntOrNull() ?: 1
                    val mirrors = currentNhentaiMirrors()
                    val primaryMirror = mirrors[(pageIndex - 1).coerceAtLeast(0) % mirrors.size]
                    val hostPref = if (host.startsWith("t")) "i" + host.substring(1) else host
                    val hosts = linkedSetOf(primaryMirror, hostPref).apply { addAll(mirrors) }
                    val exts = linkedSetOf(rawExt, "webp", "jpg", "png", "gif")
                    buildList {
                        // Round-robin exact ext across healthy mirrors (gallery-dl style)
                        for (h in hosts) add("https://$h$basePath/$pageNum.$rawExt")
                        // Alternate extensions strictly after primary mirrors
                        for (e in exts) {
                            if (e != rawExt) add("https://$primaryMirror$basePath/$pageNum.$e")
                        }
                        if (rawExt != "webp") add("https://i.nhentai.net$basePath/$pageNum.webp")
                        if (rawExt != "jpg") add("https://i.nhentai.net$basePath/$pageNum.jpg")
                        if (rawExt != "png") add("https://i.nhentai.net$basePath/$pageNum.png")
                    }
                }
            }
        ),
        // nhentai clones (nhentai.xxx, nhentai.to, nhentai.website, nhentai.com)
        RegexRule(
            name = "nhentai_clone",
            hostRegex = NHENTAI_CLONE_HOSTS_RE,
            urlRegex = Regex("""^https?://([^/]+)/galleries/\d+/\d+t?\.(?:jpe?g|png|webp|avif|gif)""", RegexOption.IGNORE_CASE),
            replacements = emptyList(),
            requiredHeaders = { u, pageUrl ->
                val root = rootDomainOf(hostOf(u)).ifBlank { hostOf(pageUrl) }
                if (root.isNotBlank()) mapOf("Referer" to "https://$root/") else emptyMap()
            },
            customTransform = { m, fullUrl ->
                val host = m.groupValues[1].lowercase(Locale.ROOT)
                val path = safeRawPath(fullUrl)
                val pm = NHENTAI_PATH_RE.find(path)
                if (pm == null) {
                    emptyList()
                } else {
                    val basePath = pm.groupValues[1]
                    val pageNum = pm.groupValues[3]
                    val rawExt = pm.groupValues[4].lowercase(Locale.ROOT).let { if (it == "jpeg") "jpg" else it }
                    val root = rootDomainOf(host)
                    val prefHost = if (host.startsWith("t")) "i" + host.substring(1) else host
                    val hosts = linkedSetOf(prefHost, "i.$root", "i1.$root", "i2.$root", "i3.$root", "i4.$root", "i5.$root")
                    buildList {
                        for (h in hosts) add("https://$h$basePath/$pageNum.$rawExt")
                        for (e in listOf("jpg", "webp", "png", "gif")) {
                            if (e != rawExt) add("https://$prefHost$basePath/$pageNum.$e")
                        }
                    }
                }
            }
        ),
        // imhentai.xxx (m1..m8 / t1..t8 subdomains)
        RegexRule(
            name = "imhentai",
            hostRegex = Regex("""(?:^|\.)imhentai\.xxx$""", RegexOption.IGNORE_CASE),
            urlRegex = Regex("""^https?://([^/]+)/\d+/[A-Za-z0-9_-]+/\d+t?\.(?:jpe?g|png|webp|avif|gif)""", RegexOption.IGNORE_CASE),
            replacements = emptyList(),
            requiredHeaders = { _, _ -> mapOf("Referer" to "https://imhentai.xxx/") },
            customTransform = { m, fullUrl ->
                val host = m.groupValues[1].lowercase(Locale.ROOT)
                val path = safeRawPath(fullUrl)
                val pm = IMHENTAI_PATH_RE.find(path)
                if (pm == null) {
                    emptyList()
                } else {
                    val baseDir = pm.groupValues[1]
                    val pageNum = pm.groupValues[2]
                    val rawExt = pm.groupValues[3].lowercase(Locale.ROOT).let { if (it == "jpeg") "jpg" else it }
                    val mappedHost = when {
                        host.startsWith("t") -> "m" + host.substring(1)
                        else -> host
                    }
                    val learned = lastLearnedCdnHostByRoot["imhentai.xxx"]
                    val hosts = linkedSetOf<String>().apply {
                        add(mappedHost)
                        if (!learned.isNullOrBlank()) add(learned)
                        addAll(listOf("m1", "m2", "m3", "m4", "m5", "m6", "m7", "m8", "m9").map { "$it.imhentai.xxx" })
                    }
                    buildList {
                        for (h in hosts) add("https://$h$baseDir/$pageNum.$rawExt")
                        for (e in listOf("jpg", "webp", "png", "gif")) {
                            if (e != rawExt) add("https://$mappedHost$baseDir/$pageNum.$e")
                        }
                    }
                }
            }
        ),
        // hentaifox.com
        RegexRule(
            name = "hentaifox",
            hostRegex = Regex("""(?:^|\.)hentaifox\.com$""", RegexOption.IGNORE_CASE),
            urlRegex = Regex("""^https?://([^/]+)/\d+/\d+/\d+t?\.(?:jpe?g|png|webp|avif|gif)""", RegexOption.IGNORE_CASE),
            replacements = emptyList(),
            requiredHeaders = { _, _ -> mapOf("Referer" to "https://hentaifox.com/") },
            customTransform = { m, fullUrl ->
                val host = m.groupValues[1].lowercase(Locale.ROOT)
                val path = safeRawPath(fullUrl)
                val pm = HENTAIFOX_PATH_RE.find(path)
                if (pm == null) {
                    emptyList()
                } else {
                    val baseDir = pm.groupValues[1]
                    val pageNum = pm.groupValues[2]
                    val rawExt = pm.groupValues[3].lowercase(Locale.ROOT).let { if (it == "jpeg") "jpg" else it }
                    val mappedHost = if (host.startsWith("t")) "i" + host.substring(1) else host
                    val hosts = linkedSetOf(mappedHost, "i.hentaifox.com", "i2.hentaifox.com", "i3.hentaifox.com")
                    buildList {
                        for (h in hosts) add("https://$h$baseDir/$pageNum.$rawExt")
                        for (e in listOf("jpg", "webp", "png", "gif")) {
                            if (e != rawExt) add("https://$mappedHost$baseDir/$pageNum.$e")
                        }
                    }
                }
            }
        ),
        // asmhentai.com
        RegexRule(
            name = "asmhentai",
            hostRegex = Regex("""(?:^|\.)asmhentai\.com$""", RegexOption.IGNORE_CASE),
            urlRegex = Regex("""^https?://([^/]+)/galleries/\d+/\d+t?\.(?:jpe?g|png|webp|avif|gif)""", RegexOption.IGNORE_CASE),
            replacements = emptyList(),
            requiredHeaders = { _, _ -> mapOf("Referer" to "https://asmhentai.com/") },
            customTransform = { m, fullUrl ->
                val host = m.groupValues[1].lowercase(Locale.ROOT)
                val path = safeRawPath(fullUrl)
                val pm = ASMHENTAI_PATH_RE.find(path)
                if (pm == null) {
                    emptyList()
                } else {
                    val baseDir = pm.groupValues[1]
                    val pageNum = pm.groupValues[2]
                    val rawExt = pm.groupValues[3].lowercase(Locale.ROOT).let { if (it == "jpeg") "jpg" else it }
                    val hosts = linkedSetOf("images.asmhentai.com", host)
                    buildList {
                        for (h in hosts) add("https://$h$baseDir/$pageNum.$rawExt")
                        for (e in listOf("jpg", "webp", "png")) {
                            if (e != rawExt) add("https://images.asmhentai.com$baseDir/$pageNum.$e")
                        }
                    }
                }
            }
        ),
        // MangaDex /data-saver/ -> /data/
        RegexRule(
            name = "mangadex",
            hostRegex = Regex("""(?:^|\.)mangadex\.(?:org|network)$""", RegexOption.IGNORE_CASE),
            urlRegex = MANGADEX_DATA_SAVER_RE,
            replacements = emptyList(),
            requiredHeaders = { _, _ -> mapOf("Referer" to "https://mangadex.org/") },
            customTransform = { _, fullUrl ->
                listOf(MANGADEX_DATA_SAVER_RE.replace(fullUrl, "/data/"))
            }
        ),
        // Twitter / X
        RegexRule(
            name = "twitter",
            hostRegex = Regex("""(?:^|\.)pbs\.twimg\.com$""", RegexOption.IGNORE_CASE),
            urlRegex = Regex("""^https?://pbs\.twimg\.com/media/[^?#]+""", RegexOption.IGNORE_CASE),
            replacements = emptyList(),
            customTransform = { _, fullUrl ->
                val noColon = TWITTER_COLON_RE.replace(fullUrl, "")
                val orig = when {
                    TWITTER_NAME_RE.containsMatchIn(noColon) -> TWITTER_NAME_RE.replace(noColon, "$1name=orig")
                    noColon.contains("?") -> "$noColon&name=orig"
                    else -> "$noColon?name=orig"
                }
                val large = TWITTER_NAME_RE.replace(orig, "$1name=large")
                listOf(orig, large)
            }
        ),
        // Pixiv (requires Referer: https://www.pixiv.net/)
        RegexRule(
            name = "pixiv",
            hostRegex = Regex("""(?:^|\.)pximg\.net$""", RegexOption.IGNORE_CASE),
            urlRegex = PIXIV_MASTER_RE,
            replacements = emptyList(),
            requiredHeaders = { _, _ -> mapOf("Referer" to "https://www.pixiv.net/") },
            customTransform = { m, _ ->
                val origin = m.groupValues[1]
                val inner = m.groupValues[2]
                val ext = m.groupValues[3].lowercase(Locale.ROOT)
                linkedSetOf(
                    "$origin/img-original$inner.png",
                    "$origin/img-original$inner.jpg",
                    "$origin/img-original$inner.webp",
                    "$origin/img-original$inner.gif",
                    "$origin/img-original$inner.$ext"
                ).toList()
            }
        ),
        // Reddit preview -> i.redd.it
        RegexRule(
            name = "reddit",
            hostRegex = Regex("""(?:^|\.)preview\.redd\.it$""", RegexOption.IGNORE_CASE),
            urlRegex = Regex("""^https?://preview\.redd\.it/([^?#]+)""", RegexOption.IGNORE_CASE),
            replacements = listOf("https://i.redd.it/$1")
        ),
        // Discord media proxy -> cdn.discordapp.com
        RegexRule(
            name = "discord",
            hostRegex = Regex("""(?:^|\.)media\.discordapp\.net$""", RegexOption.IGNORE_CASE),
            urlRegex = Regex("""^https?://media\.discordapp\.net/([^?#]+)""", RegexOption.IGNORE_CASE),
            replacements = listOf("https://cdn.discordapp.com/$1")
        ),
        // Imgur
        RegexRule(
            name = "imgur",
            hostRegex = Regex("""(?:^|\.)i\.imgur\.com$""", RegexOption.IGNORE_CASE),
            urlRegex = IMGUR_THUMB_RE,
            replacements = listOf("$1.$2")
        ),
        // Pinterest
        RegexRule(
            name = "pinterest",
            hostRegex = Regex("""(?:^|\.)i\.pinimg\.com$""", RegexOption.IGNORE_CASE),
            urlRegex = PINTEREST_RE,
            replacements = listOf("$1/originals/$2")
        ),
        // Wikimedia / Wikipedia
        RegexRule(
            name = "wikimedia",
            hostRegex = Regex("""(?:^|\.)upload\.wikimedia\.org$""", RegexOption.IGNORE_CASE),
            urlRegex = WIKIMEDIA_THUMB_RE,
            replacements = listOf("$1/$2")
        ),
        // Fandom / Wikia
        RegexRule(
            name = "wikia",
            hostRegex = Regex("""(?:^|\.)static\.wikia\.nocookie\.net$""", RegexOption.IGNORE_CASE),
            urlRegex = WIKIA_RE,
            replacements = listOf("$1")
        ),
        // Tumblr
        RegexRule(
            name = "tumblr",
            hostRegex = Regex("""(?:^|\.)media\.tumblr\.com$""", RegexOption.IGNORE_CASE),
            urlRegex = TUMBLR_RE,
            replacements = emptyList(),
            customTransform = { m, _ ->
                val base = m.groupValues[1]
                val ext = m.groupValues[2].lowercase(Locale.ROOT).let { if (it == "pnj") "png" else it }
                listOf("${base}_raw.$ext", "${base}_1280.$ext", "${base}_1280.jpg", "${base}_1280.png")
            }
        ),
        // ArtStation
        RegexRule(
            name = "artstation",
            hostRegex = Regex("""(?:^|\.)cdn[ab]?\.artstation\.com$""", RegexOption.IGNORE_CASE),
            urlRegex = ARTSTATION_RE,
            replacements = listOf("$1/4k/$2", "$1/large/$2")
        ),
        // DeviantArt wixmp
        RegexRule(
            name = "deviantart",
            hostRegex = Regex("""images-wixmp-""", RegexOption.IGNORE_CASE),
            urlRegex = DEVIANTART_WIXMP_RE,
            replacements = listOf("$1/$2")
        ),
        // Weibo / Sinaimg
        RegexRule(
            name = "sinaimg",
            hostRegex = Regex("""(?:^|\.)sinaimg\.cn$""", RegexOption.IGNORE_CASE),
            urlRegex = SINAIMG_RE,
            replacements = listOf("$1/large/$2"),
            requiredHeaders = { _, _ -> mapOf("Referer" to "https://weibo.com/") }
        ),
        // Bilibili CDN
        RegexRule(
            name = "bilibili",
            hostRegex = Regex("""(?:^|\.)(?:hdslb\.com|biliimg\.com)$""", RegexOption.IGNORE_CASE),
            urlRegex = BILIBILI_RE,
            replacements = listOf("$1")
        )
    )

    fun recordSuccessfulCdnHost(urlStr: String) {
        val h = hostOf(urlStr)
        if (h.endsWith("imhentai.xxx")) {
            lastLearnedCdnHostByRoot["imhentai.xxx"] = h
        }
    }

    /**
     * Resolve required HTTP headers for a given target URL (maxurl-style header hooks).
     */
    fun getRequiredHeaders(targetUrl: String, defaultReferer: String): Map<String, String> {
        val host = hostOf(targetUrl)
        val out = LinkedHashMap<String, String>()
        if (defaultReferer.isNotBlank()) out["Referer"] = defaultReferer
        when {
            host.endsWith("pximg.net") -> out["Referer"] = "https://www.pixiv.net/"
            host.endsWith("nhentai.net") -> out["Referer"] = "https://nhentai.net/"
            NHENTAI_CLONE_HOSTS_RE.containsMatchIn(host) -> {
                val root = rootDomainOf(host)
                if (root.isNotBlank()) out["Referer"] = "https://$root/"
            }
            host.endsWith("imhentai.xxx") -> out["Referer"] = "https://imhentai.xxx/"
            host.endsWith("hentaifox.com") -> out["Referer"] = "https://hentaifox.com/"
            host.endsWith("asmhentai.com") -> out["Referer"] = "https://asmhentai.com/"
            host.endsWith("3hentai.net") -> {
                val defHost = hostOf(defaultReferer)
                if (!defHost.endsWith("3hentai.net")) out["Referer"] = "https://3hentai.net/"
            }
            host.endsWith("mangadex.network") || host.endsWith("mangadex.org") -> out["Referer"] = "https://mangadex.org/"
            host.endsWith("zerochan.net") -> out["Referer"] = "https://www.zerochan.net/"
            host.endsWith("sinaimg.cn") -> out["Referer"] = "https://weibo.com/"
            host.endsWith("sankakucomplex.com") -> out["Referer"] = "https://chan.sankakucomplex.com/"
            host.endsWith("gold-usergeneratedcontent.net") || host.endsWith("hitomi.la") -> out["Referer"] = "https://hitomi.la/"
        }
        return out
    }

    /**
     * Core qsniyg/maxurl-style recursive resolver.
     */
    fun resolve(
        rawUrl: String,
        preferredHighResUrl: String? = null,
        existingCandidates: List<String> = emptyList(),
        pageUrl: String = ""
    ): MaxUrlResult {
        val candidates = LinkedHashSet<String>()
        val matched = LinkedHashSet<String>()
        val reqHeaders = LinkedHashMap<String, String>()

        fun addValid(u: String?) {
            val clean = u?.trim().orEmpty()
            if (clean.startsWith("http://", true) || clean.startsWith("https://", true) || clean.startsWith("data:image/", true)) {
                if (!clean.startsWith("data:image/svg", true)) candidates.add(clean)
            }
        }

        fun runMaxUrlPass(startUrl: String, depth: Int) {
            if (depth > MAX_RECURSE_DEPTH) return
            val url = startUrl.trim()
            if (!url.startsWith("http", true)) return
            val host = hostOf(url)

            // 1. Proxy unwrapping (Next.js / Cloudflare / Weserv / Jetpack Photon)
            for (proxyRe in PROXY_UNWRAPPERS) {
                val m = proxyRe.find(url) ?: continue
                val extracted = m.groupValues[1]
                val decoded = runCatching {
                    if (extracted.startsWith("http", true)) extracted
                    else URLDecoder.decode(extracted, "UTF-8")
                }.getOrDefault(extracted)
                val finalInner = if (decoded.startsWith("http", true)) decoded else "https://$decoded"
                if (finalInner != url && finalInner.startsWith("http", true)) {
                    matched.add("proxy_unwrap")
                    addValid(finalInner)
                    runMaxUrlPass(finalInner, depth + 1)
                }
            }

            // 2. Hardcoded site/CDN rules
            for (rule in HARDCODED_RULES) {
                if (rule.hostRegex != null && !rule.hostRegex.containsMatchIn(host)) continue
                val m = rule.urlRegex.find(url) ?: continue
                matched.add(rule.name)
                reqHeaders.putAll(rule.requiredHeaders(url, pageUrl))
                if (rule.customTransform != null) {
                    rule.customTransform.invoke(m, url).forEach(::addValid)
                } else {
                    for (tpl in rule.replacements) {
                        var out = tpl
                        for (g in 1..m.groupValues.lastIndex) {
                            out = out.replace("$$g", m.groupValues[g])
                        }
                        if (out != url) addValid(out)
                    }
                }
            }

            // 3. Googleusercontent / Blogger =s0 / /s0/
            if (host.contains("googleusercontent.com") || host.contains("blogspot.com") || host.contains("ggpht.com")) {
                if (GOOGLE_SIZE_EQ_RE.containsMatchIn(url)) {
                    matched.add("google_s0")
                    addValid(GOOGLE_SIZE_EQ_RE.replace(url, "=s0"))
                } else if (BLOGSPOT_SIZE_PATH_RE.containsMatchIn(url)) {
                    matched.add("blogspot_s0")
                    addValid(BLOGSPOT_SIZE_PATH_RE.replace(url, "/s0/$1"))
                }
            }

            // 4. Generic CMS / WordPress / Shopify / Booru / Manga gallery rules
            if (WP_SIZE_SUFFIX_RE.containsMatchIn(url)) {
                matched.add("wp_size_strip")
                addValid(WP_SIZE_SUFFIX_RE.replace(url, ""))
            }
            if (SHOPIFY_SIZE_RE.containsMatchIn(url)) {
                matched.add("shopify_size_strip")
                addValid(SHOPIFY_SIZE_RE.replace(url, ""))
            }
            if (GENERIC_SAMPLE_FILE_RE.containsMatchIn(url)) {
                matched.add("booru_sample")
                addValid(
                    url.replace("/sample/", "/images/")
                        .replace(GENERIC_SAMPLE_FILE_RE, "/$1.$2")
                )
            }
            val skipGenericNumT = host.endsWith("nhentai.net") ||
                NHENTAI_CLONE_HOSTS_RE.containsMatchIn(host) ||
                host.endsWith("imhentai.xxx") ||
                host.endsWith("hentaifox.com") ||
                host.endsWith("asmhentai.com")
            if (!skipGenericNumT && GENERIC_NUM_THUMB_RE.containsMatchIn(url)) {
                matched.add("generic_num_t")
                val upgraded = GENERIC_NUM_THUMB_RE.replace(url, "/$1.$2$3")
                addValid(upgraded)
                if (host.startsWith("t.") || host.startsWith("thumb.") || host.startsWith("thumbs.") || Regex("""^t\d+\.""").containsMatchIn(host)) {
                    val iHost = host.replaceFirst(Regex("""^(?:t\d*|thumbs?)\."""), "i.")
                    addValid(upgraded.replaceFirst("://$host", "://$iHost"))
                }
            }
            if (GENERIC_THUMB_SEG_RE.containsMatchIn(url)) {
                matched.add("generic_thumb_dir")
                listOf("/images/", "/original/", "/originals/", "/full/", "/").forEach { rep ->
                    addValid(GENERIC_THUMB_SEG_RE.replace(url, rep))
                }
            }

            // 5. Generic query resize stripping (preserving signed tokens!)
            stripResizeQueryParams(url)?.let { stripped ->
                if (stripped != url) {
                    matched.add("query_resize_strip")
                    addValid(stripped)
                }
            }

            // 6. Delegate also to Kuro's existing deriveFullResolutionCandidates for extra manga sites
            WebMangaCreator.deriveFullResolutionCandidates(url, includeSpeculative = false).forEach(::addValid)
        }

        val pref = preferredHighResUrl?.trim().orEmpty()
        val orig = rawUrl.trim()
        if (pref.isNotBlank()) runMaxUrlPass(pref, 0)
        if (orig.isNotBlank() && !orig.equals(pref, ignoreCase = true)) runMaxUrlPass(orig, 0)
        addValid(pref)
        existingCandidates.forEach(::addValid)
        addValid(orig)

        if (candidates.isEmpty()) {
            return MaxUrlResult(emptyList(), reqHeaders, matched.toList())
        }
        val nonThumb = candidates.filter { !WebPageImageScanner.isLikelyThumbnailUrl(it) }
        val thumbs = candidates.filter { WebPageImageScanner.isLikelyThumbnailUrl(it) }
        val ordered = (nonThumb + thumbs).distinct().take(16)
        return MaxUrlResult(
            candidates = ordered,
            requiredHeaders = reqHeaders,
            matchedRules = matched.toList(),
            isOriginalVerified = nonThumb.isNotEmpty() && matched.isNotEmpty()
        )
    }

    /**
     * Modern gallery-dl–style manifest fetcher:
     * 1. Queries nhentai API v2 (/api/v2/galleries/{id}) + cached dynamic /api/v2/cdn (or /api/v2/config)
     *    directly via OkHttp using live WebView cookies, User-Agent, and Referer.
     * 2. Falls back to legacy /api/gallery/{id} if v2 returns non-200/empty.
     * 3. Handles BOTH v2 `pages[i].path` (exact path + real ext: jpg/png/webp/avif/gif) AND legacy
     *    `images.pages[i].t` + `media_id`.
     */
    suspend fun fetchGalleryDlManifest(
        pageUrl: String,
        cookies: String,
        userAgent: String
    ): GalleryManifestResult? = withContext(Dispatchers.IO) {
        val host = hostOf(pageUrl)
        if (!host.contains("nhentai.net")) return@withContext null
        val gid = NHENTAI_GALLERY_ID_RE.find(pageUrl)?.groupValues?.getOrNull(1) ?: return@withContext null
        val ua = userAgent.ifBlank {
            "Mozilla/5.0 (Linux; Android 13; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
        }

        fun buildReq(url: String): Request = Request.Builder()
            .url(url)
            .header("User-Agent", ua)
            .header("Accept", "application/json, text/plain, */*")
            .header("Accept-Language", "es-ES,es;q=0.9,en-US;q=0.8,en;q=0.7")
            .header("Referer", pageUrl)
            .apply { if (cookies.isNotBlank()) header("Cookie", cookies) }
            .get()
            .build()

        // Step 1: refresh dynamic CDN image_servers (cached 10 min)
        val cached = cachedImageServersRef.get()
        if (cached == null || System.currentTimeMillis() - cached.first >= CDN_CACHE_TTL_MS) {
            runCatching {
                for (cfgUrl in listOf("https://nhentai.net/api/v2/cdn", "https://nhentai.net/api/v2/config")) {
                    manifestHttpClient.newCall(buildReq(cfgUrl)).execute().use { resp ->
                        if (resp.isSuccessful) {
                            val txt = resp.body?.string().orEmpty()
                            val servers = parseImageServersJson(txt)
                            if (servers.isNotEmpty()) {
                                cachedImageServersRef.set(System.currentTimeMillis() to servers)
                                return@runCatching
                            }
                        }
                    }
                }
            }
        }
        val mirrors = currentNhentaiMirrors()

        // Step 2: Try API v2 first (modern SvelteKit nhentai), then legacy API v1
        val endpoints = listOf(
            "api_v2" to "https://nhentai.net/api/v2/galleries/$gid",
            "api_v1" to "https://nhentai.net/api/gallery/$gid"
        )
        for ((srcName, endpoint) in endpoints) {
            val parsed = runCatching {
                manifestHttpClient.newCall(buildReq(endpoint)).execute().use { resp ->
                    if (!resp.isSuccessful) return@use null
                    val body = resp.body?.string().orEmpty()
                    if (body.isBlank() || !body.trimStart().startsWith("{")) return@use null
                    parseNhentaiGalleryJson(body, gid, mirrors, srcName)
                }
            }.getOrNull()
            if (parsed != null) return@withContext parsed
        }
        null
    }

    /**
     * Fallback manifest fetcher that runs directly inside the already-loaded live WebView
     * (reusing its real Cloudflare `cf_clearance`, cookies, and browser TLS/JA3 fingerprint)
     * WITHOUT reloading the page or adding permanent JavascriptInterfaces.
     * Step 1: synchronous inline script parsing (API v2 `path` or legacy `media_id`+`t`).
     * Step 2: async in-page `fetch('/api/v2/galleries/{id}')` polled via `window.__kuroDlManifest`.
     */
    suspend fun fetchGalleryDlManifestViaWebView(
        webView: android.webkit.WebView,
        pageUrl: String
    ): GalleryManifestResult? {
        val host = hostOf(pageUrl)
        if (!host.contains("nhentai.net") && !NHENTAI_CLONE_HOSTS_RE.containsMatchIn(host)) return null
        val gid = NHENTAI_GALLERY_ID_RE.find(pageUrl)?.groupValues?.getOrNull(1) ?: return null
        val mirrors = if (host.contains("nhentai.net")) currentNhentaiMirrors() else {
            val root = rootDomainOf(host)
            listOf("i1.$root", "i2.$root", "i3.$root", "i4.$root", "i.$root")
        }

        // Step 1: synchronous inline script manifest
        val inlineJs = buildInlineGalleryDlManifestJs(pageUrl)
        if (inlineJs != null) {
            val rawInline = evalJsSuspend(webView, inlineJs)
            val parsedInline = parseManifestBridgeJson(unwrapJsonString(rawInline), "inline")
            if (parsedInline != null) return parsedInline
        }

        // Step 2: only nhentai.net exposes /api/v2/galleries/{id} & /api/gallery/{id}
        if (!host.contains("nhentai.net")) return null
        val mirrorsJson = JSONArray().apply { mirrors.forEach { put(it) } }.toString()
        val kickJs = """
            (function(){
              window.__kuroDlManifest = { done: false, payload: '' };
              (async function(){
                try {
                  var extMap = { j: 'jpg', p: 'png', g: 'gif', w: 'webp', a: 'avif' };
                  var mirrors = $mirrorsJson;
                  var title = ((document.querySelector('h1.title .pretty') || document.querySelector('h1.title') || {}).textContent || document.title || 'nhentai_$gid').trim();
                  try {
                    var cr = await fetch('/api/v2/cdn', { credentials: 'include' });
                    if (cr && cr.ok) {
                      var cdata = await cr.json();
                      var list = cdata.image_servers || (cdata.config && cdata.config.image_servers);
                      if (Array.isArray(list) && list.length) {
                        var norm = list.map(function(s){ return String(s).replace(/^https?:\/\//,'').replace(/\/+$/,''); }).filter(Boolean);
                        if (norm.length) mirrors = norm;
                      }
                    }
                  } catch(_) {}
                  var data = null;
                  var urls = ['/api/v2/galleries/$gid', '/api/gallery/$gid'];
                  for (var u = 0; u < urls.length; u++) {
                    try {
                      var r = await fetch(urls[u], { credentials: 'include' });
                      if (r && r.ok) {
                        var j = await r.json();
                        if (j && (Array.isArray(j.pages) || (j.images && Array.isArray(j.images.pages)))) {
                          data = j;
                          break;
                        }
                      }
                    } catch(_) {}
                  }
                  if (!data) {
                    window.__kuroDlManifest = { done: true, payload: JSON.stringify({ ok: false }) };
                    return;
                  }
                  if (data.title && (data.title.pretty || data.title.english || data.title.japanese)) {
                    title = String(data.title.pretty || data.title.english || data.title.japanese).trim();
                  }
                  var mediaId = data.media_id ? String(data.media_id) : '';
                  var pages = Array.isArray(data.pages) ? data.pages : (data.images && Array.isArray(data.images.pages) ? data.images.pages : []);
                  var byPage = {};
                  var chains = [];
                  for (var i = 0; i < pages.length; i++) {
                    var pg = pages[i] || {};
                    var pNum = i + 1;
                    var rawPath = (typeof pg.path === 'string' && pg.path) ? pg.path.replace(/^\/+/, '') : '';
                    var relPath = '';
                    var ext = 'jpg';
                    if (rawPath) {
                      relPath = '/' + rawPath;
                      var dot = rawPath.lastIndexOf('.');
                      if (dot >= 0) ext = rawPath.slice(dot + 1).toLowerCase();
                      var pm = rawPath.match(/\/(\d+)\.[a-z0-9]+$/i);
                      if (pm) pNum = parseInt(pm[1], 10) || pNum;
                    } else if (mediaId) {
                      var t = pg.t ? String(pg.t).toLowerCase() : 'j';
                      ext = extMap[t] || 'jpg';
                      relPath = '/galleries/' + mediaId + '/' + pNum + '.' + ext;
                    } else {
                      continue;
                    }
                    var m0 = mirrors[i % mirrors.length];
                    var c = ['https://' + m0 + relPath];
                    for (var k = 0; k < mirrors.length; k++) {
                      if (mirrors[k] !== m0) c.push('https://' + mirrors[k] + relPath);
                    }
                    if (mirrors.indexOf('i.nhentai.net') === -1) c.push('https://i.nhentai.net' + relPath);
                    byPage[String(pNum)] = c;
                    chains.push(c);
                  }
                  window.__kuroDlManifest = {
                    done: true,
                    payload: JSON.stringify(chains.length ? { ok: true, title: title, byPage: byPage, chains: chains } : { ok: false })
                  };
                } catch(e) {
                  window.__kuroDlManifest = { done: true, payload: JSON.stringify({ ok: false }) };
                }
              })();
              return 'started';
            })();
        """.trimIndent()
        evalJsSuspend(webView, kickJs)

        return withTimeoutOrNull(2500L) {
            while (true) {
                delay(100L)
                val poll = unwrapJsonString(
                    evalJsSuspend(
                        webView,
                        "window.__kuroDlManifest && window.__kuroDlManifest.done ? window.__kuroDlManifest.payload : ''"
                    )
                )
                if (poll.isNotBlank()) {
                    return@withTimeoutOrNull parseManifestBridgeJson(poll, "webview_api_v2")
                }
            }
            @Suppress("UNREACHABLE_CODE")
            null
        }
    }

    private fun parseImageServersJson(raw: String): List<String> {
        return runCatching {
            val obj = JSONObject(raw)
            val arr = obj.optJSONArray("image_servers")
                ?: obj.optJSONObject("config")?.optJSONArray("image_servers")
                ?: return@runCatching emptyList()
            buildList {
                for (i in 0 until arr.length()) {
                    val s = arr.optString(i).trim()
                        .removePrefix("https://")
                        .removePrefix("http://")
                        .trimEnd('/')
                    if (s.isNotBlank() && s.contains(".")) add(s)
                }
            }.distinct()
        }.getOrDefault(emptyList())
    }

    internal fun parseNhentaiGalleryJson(
        rawJson: String,
        gid: String,
        mirrors: List<String>,
        source: String
    ): GalleryManifestResult? {
        return runCatching {
            val obj = JSONObject(rawJson)
            val titleObj = obj.optJSONObject("title")
            val title = titleObj?.optString("pretty").orEmpty()
                .ifBlank { titleObj?.optString("english").orEmpty() }
                .ifBlank { titleObj?.optString("japanese").orEmpty() }
                .ifBlank { "nhentai_$gid" }
                .trim()
            val mediaId = obj.optString("media_id", "").trim()
            val pages = obj.optJSONArray("pages")
                ?: obj.optJSONObject("images")?.optJSONArray("pages")
                ?: return@runCatching null
            if (pages.length() == 0) return@runCatching null
            val safeMirrors = mirrors.ifEmpty { DEFAULT_NHENTAI_MIRRORS }
            val byPage = HashMap<String, List<String>>()
            val chains = mutableListOf<List<String>>()
            for (i in 0 until pages.length()) {
                val pg = pages.optJSONObject(i) ?: continue
                var pageNum = i + 1
                val rawPath = pg.optString("path", "").trim().trimStart('/')
                val relPath: String
                if (rawPath.isNotBlank()) {
                    relPath = "/$rawPath"
                    val pm = Regex("""/(\d+)\.[A-Za-z0-9]+$""").find(rawPath)
                    if (pm != null) pageNum = pm.groupValues[1].toIntOrNull() ?: pageNum
                } else if (mediaId.isNotBlank()) {
                    val t = pg.optString("t", "j").lowercase(Locale.ROOT)
                    val ext = extFromNhentaiType(t)
                    relPath = "/galleries/$mediaId/$pageNum.$ext"
                } else {
                    continue
                }
                val m0 = safeMirrors[i % safeMirrors.size]
                val chain = LinkedHashSet<String>()
                chain.add("https://$m0$relPath")
                for (m in safeMirrors) chain.add("https://$m$relPath")
                chain.add("https://i.nhentai.net$relPath")
                val list = chain.toList()
                byPage[pageNum.toString()] = list
                chains.add(list)
            }
            if (chains.isEmpty()) null else GalleryManifestResult(title, byPage, chains, source)
        }.getOrNull()
    }

    private fun parseManifestBridgeJson(raw: String, source: String): GalleryManifestResult? {
        if (raw.isBlank() || raw == "null") return null
        return runCatching {
            val obj = JSONObject(raw)
            if (!obj.optBoolean("ok", false)) return@runCatching null
            val title = obj.optString("title", "").ifBlank { "imagenes_kuro" }
            val bp = obj.optJSONObject("byPage")
            val byPage = HashMap<String, List<String>>()
            if (bp != null) {
                val keys = bp.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val arr = bp.optJSONArray(k) ?: continue
                    val list = mutableListOf<String>()
                    for (i in 0 until arr.length()) {
                        val u = arr.optString(i).trim()
                        if (u.startsWith("http", true)) list.add(u)
                    }
                    if (list.isNotEmpty()) byPage[k] = list
                }
            }
            val arr = obj.optJSONArray("chains")
            val chains = mutableListOf<List<String>>()
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val sub = arr.optJSONArray(i) ?: continue
                    val c = mutableListOf<String>()
                    for (j in 0 until sub.length()) {
                        val u = sub.optString(j).trim()
                        if (u.startsWith("http", true)) c.add(u)
                    }
                    if (c.isNotEmpty()) chains.add(c)
                }
            }
            if (chains.isEmpty() && byPage.isEmpty()) null
            else GalleryManifestResult(title, byPage, chains, source)
        }.getOrNull()
    }

    /**
     * Synchronous gallery-dl–style inline manifest extractor for WebView.evaluateJavascript.
     * Supports BOTH modern SvelteKit/API v2 embedded `path` entries AND legacy `media_id`+`pages`.
     */
    fun buildInlineGalleryDlManifestJs(pageUrl: String): String? {
        val host = hostOf(pageUrl)
        val isMain = host.contains("nhentai.net")
        val isClone = NHENTAI_CLONE_HOSTS_RE.containsMatchIn(host)
        if (!isMain && !isClone) return null
        val gid = NHENTAI_GALLERY_ID_RE.find(pageUrl)?.groupValues?.getOrNull(1) ?: return null
        val root = rootDomainOf(host)
        val mirrors = if (isMain) currentNhentaiMirrors() else listOf("i1.$root", "i2.$root", "i3.$root", "i4.$root", "i.$root")
        val mirrorsJson = JSONArray().apply { mirrors.forEach { put(it) } }.toString()
        val fallbackHost = if (isMain) "i.nhentai.net" else "i.$root"
        return """
            (function(){
              try {
                var extMap = { j: 'jpg', p: 'png', g: 'gif', w: 'webp', a: 'avif' };
                var mirrors = $mirrorsJson;
                var title = ((document.querySelector('h1.title .pretty') || document.querySelector('h1.title') || {}).textContent || document.title || 'nhentai_$gid').trim();
                var mediaId = '';
                var pages = null;
                var scripts = document.querySelectorAll('script');
                for (var s = 0; s < scripts.length; s++) {
                  var raw = scripts[s].textContent || '';
                  if (raw.indexOf('pages') === -1 && raw.indexOf('galleries/') === -1) continue;
                  var txt = raw.indexOf('\\"') !== -1 ? raw.replace(/\\"/g, '"') : raw;
                  // 1. Modern API v2 / SvelteKit inline `pages: [{ path: "galleries/.../1.webp", ... }]`
                  var pmV2 = txt.match(/"pages"\s*:\s*(\[\s*\{[\s\S]*?"path"\s*:\s*"galleries\/[\s\S]*?\}\s*\])/);
                  if (pmV2) {
                    try {
                      var parsedV2 = JSON.parse(pmV2[1]);
                      if (Array.isArray(parsedV2) && parsedV2.length) { pages = parsedV2; break; }
                    } catch(_) {}
                  }
                  // 2. Legacy `media_id` + `pages: [{ t: "j", w: ..., h: ... }]`
                  if (txt.indexOf('media_id') !== -1 && txt.indexOf('pages') !== -1) {
                    var mm = txt.match(/["']?media_id["']?\s*[:=]\s*["']?(\d{3,14})["']?/);
                    var pm = txt.match(/["']pages["']\s*:\s*(\[\s*\{[\s\S]*?\}\s*\])/);
                    if (mm && pm) {
                      mediaId = mm[1];
                      try {
                        var parsedV1 = JSON.parse(pm[1]);
                        if (Array.isArray(parsedV1) && parsedV1.length) { pages = parsedV1; break; }
                      } catch(_) {}
                    }
                  }
                }
                if (!pages || !pages.length) return JSON.stringify({ ok: false });
                var map = {};
                var chains = [];
                for (var i = 0; i < pages.length; i++) {
                  var pg = pages[i] || {};
                  var pNum = i + 1;
                  var relPath = '';
                  if (typeof pg.path === 'string' && pg.path) {
                    var cleanPath = pg.path.replace(/^\/+/, '');
                    relPath = '/' + cleanPath;
                    var numMatch = cleanPath.match(/\/(\d+)\.[a-z0-9]+$/i);
                    if (numMatch) pNum = parseInt(numMatch[1], 10) || pNum;
                  } else if (mediaId) {
                    var t = pg.t ? String(pg.t).toLowerCase() : 'j';
                    var ext = extMap[t] || 'jpg';
                    relPath = '/galleries/' + mediaId + '/' + pNum + '.' + ext;
                  } else {
                    continue;
                  }
                  var m0 = mirrors[i % mirrors.length];
                  var c = ['https://' + m0 + relPath];
                  for (var k = 0; k < mirrors.length; k++) {
                    if (mirrors[k] !== m0) c.push('https://' + mirrors[k] + relPath);
                  }
                  if (mirrors.indexOf('$fallbackHost') === -1) c.push('https://$fallbackHost' + relPath);
                  map[String(pNum)] = c;
                  chains.push(c);
                }
                return chains.length ? JSON.stringify({ ok: true, title: title, byPage: map, chains: chains }) : JSON.stringify({ ok: false });
              } catch(e) {
                return JSON.stringify({ ok: false });
              }
            })();
        """.trimIndent()
    }

    /**
     * Extract page number from an nhentai-style gallery URL (e.g. .../galleries/123/42t.jpg -> "42").
     */
    fun extractGalleryPageNumber(urlStr: String): String? {
        val clean = urlStr.substringBefore('?').substringBefore('#')
        val m = Regex("""/galleries/\d+/(\d+)t?\.(?:jpe?g|png|webp|avif|gif)""", RegexOption.IGNORE_CASE).find(clean)
        return m?.groupValues?.getOrNull(1)
    }

    private fun extFromNhentaiType(t: String): String = when (t.lowercase(Locale.ROOT)) {
        "p" -> "png"
        "g" -> "gif"
        "w" -> "webp"
        "a" -> "avif"
        else -> "jpg"
    }

    private suspend fun evalJsSuspend(webView: android.webkit.WebView, script: String): String =
        withContext(Dispatchers.Main) {
            withTimeoutOrNull(3500L) {
                suspendCancellableCoroutine { cont ->
                    webView.evaluateJavascript(script) { value ->
                        if (cont.isActive) cont.resume(value ?: "")
                    }
                }
            } ?: ""
        }

    private fun unwrapJsonString(raw: String): String {
        if (raw.isBlank() || raw == "null") return ""
        val trimmed = raw.trim()
        if (trimmed.startsWith("\"") && trimmed.endsWith("\"")) {
            return runCatching { JSONArray("[$trimmed]").getString(0) }.getOrDefault(trimmed)
        }
        return trimmed
    }

    private fun stripResizeQueryParams(urlStr: String): String? {
        val qIdx = urlStr.indexOf('?')
        if (qIdx < 0) return null
        val hashIdx = urlStr.indexOf('#', qIdx)
        val base = urlStr.substring(0, qIdx)
        val query = if (hashIdx >= 0) urlStr.substring(qIdx + 1, hashIdx) else urlStr.substring(qIdx + 1)
        val hash = if (hashIdx >= 0) urlStr.substring(hashIdx) else ""
        val parts = query.split('&').filter { it.isNotBlank() }
        // Never strip params on signed URLs (modifying query invalidates HMAC signature!)
        val hasSignedKey = parts.any { p ->
            val k = p.substringBefore('=').lowercase(Locale.ROOT)
            k in SIGNED_QUERY_KEYS
        }
        if (hasSignedKey) return null
        val kept = parts.filterNot { p ->
            val k = p.substringBefore('=').lowercase(Locale.ROOT)
            k in GENERIC_RESIZE_QUERY_KEYS
        }
        if (kept.size == parts.size) return null
        return if (kept.isEmpty()) "$base$hash" else "$base?${kept.joinToString("&")}$hash"
    }

    private fun rootDomainOf(host: String): String {
        val parts = host.trim('.').lowercase(Locale.ROOT).split('.')
        return if (parts.size >= 2) parts.takeLast(2).joinToString(".") else host.lowercase(Locale.ROOT)
    }

    private fun hostOf(urlStr: String): String {
        return runCatching { URI(urlStr).host.orEmpty().lowercase(Locale.ROOT) }.getOrDefault("")
    }
}
