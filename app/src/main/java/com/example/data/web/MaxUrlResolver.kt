package com.example.data.web

import java.net.URI
import java.net.URLDecoder
import java.util.Locale

/**
 * Pure-Kotlin adaptation of the core rule engine architecture from:
 * - qsniyg/maxurl (Image Max URL): recursive proxy unwrapping + domain-specific
 *   and generic CDN regex transform rules + per-host required request headers.
 * - mikf/gallery-dl: direct gallery JSON/manifest extraction script (e.g. nhentai
 *   media_id + per-page extension map + multi-edge CDN mirror distribution).
 */
object MaxUrlResolver {

    data class MaxUrlResult(
        val candidates: List<String>,
        val requiredHeaders: Map<String, String> = emptyMap(),
        val matchedRules: List<String> = emptyList(),
        val isOriginalVerified: Boolean = false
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

    private val NHENTAI_PATH_RE = Regex(
        """^(/galleries/(\d+))/(\d+)t?\.(jpe?g|png|webp|avif|gif)(?:\.(?:jpe?g|png|webp|avif|gif))?$""",
        RegexOption.IGNORE_CASE
    )
    private val NHENTAI_GALLERY_ID_RE = Regex("""/g/(\d+)(?:/|$|\?)""", RegexOption.IGNORE_CASE)
    private val NHENTAI_MIRRORS = listOf(
        "i1.nhentai.net",
        "i2.nhentai.net",
        "i3.nhentai.net",
        "i4.nhentai.net",
        "i.nhentai.net"
    )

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
        """/(\d+)t\.(jpe?g|png|webp|avif|gif)(?:\.(?:jpe?g|png|webp|avif|gif))?($|[?#])""",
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

    private val HARDCODED_RULES: List<RegexRule> = listOf(
        // nhentai: exact gallery-dl + maxurl mirror/extension rule
        RegexRule(
            name = "nhentai",
            hostRegex = Regex("""(?:^|\.)nhentai\.net$""", RegexOption.IGNORE_CASE),
            urlRegex = Regex("""^https?://([^/]+)(/galleries/(\d+)/(\d+)t?\.(jpe?g|png|webp|avif|gif)(?:\.(?:jpe?g|png|webp|avif|gif))?)""", RegexOption.IGNORE_CASE),
            replacements = emptyList(),
            requiredHeaders = { _, _ -> mapOf("Referer" to "https://nhentai.net/") },
            customTransform = { m, fullUrl ->
                val host = m.groupValues[1].lowercase(Locale.ROOT)
                val path = fullUrl.substringAfter("://$host").substringBefore('?').substringBefore('#')
                val pm = NHENTAI_PATH_RE.find(path)
                if (pm == null) {
                    emptyList()
                } else {
                    val basePath = pm.groupValues[1]
                    val pageNum = pm.groupValues[3]
                    val rawExt = pm.groupValues[4].lowercase(Locale.ROOT).let { if (it == "jpeg") "jpg" else it }
                    val pageIndex = pageNum.toIntOrNull() ?: 1
                    val primaryMirror = NHENTAI_MIRRORS[(pageIndex - 1).coerceAtLeast(0) % NHENTAI_MIRRORS.size]
                    val hostPref = if (host.startsWith("t")) "i" + host.substring(1) else host
                    val hosts = linkedSetOf(primaryMirror, hostPref).apply { addAll(NHENTAI_MIRRORS) }
                    val exts = linkedSetOf(rawExt, "webp", "jpg", "png", "gif")
                    buildList {
                        // First try exact ext across mirrors (round-robin load balancing like gallery-dl!)
                        for (h in hosts) add("https://$h$basePath/$pageNum.$rawExt")
                        // Then try alternate extensions on primary mirror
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

    /**
     * Resolve required HTTP headers for a given target URL (maxurl-style header hooks).
     */
    fun getRequiredHeaders(targetUrl: String, defaultReferer: String): Map<String, String> {
        val host = hostOf(targetUrl)
        val out = LinkedHashMap<String, String>()
        if (defaultReferer.isNotBlank()) out["Referer"] = defaultReferer
        if (host.endsWith("pximg.net")) {
            out["Referer"] = "https://www.pixiv.net/"
        } else if (host.endsWith("nhentai.net")) {
            out["Referer"] = "https://nhentai.net/"
        } else if (host.endsWith("zerochan.net")) {
            out["Referer"] = "https://www.zerochan.net/"
        } else if (host.endsWith("sinaimg.cn")) {
            out["Referer"] = "https://weibo.com/"
        } else if (host.endsWith("sankakucomplex.com")) {
            out["Referer"] = "https://chan.sankakucomplex.com/"
        }
        return out
    }

    /**
     * Core qsniyg/maxurl-style recursive resolver.
     * Unwraps image proxies, applies hardcoded domain rules, applies generic CDN/CMS
     * rules, strips resize parameters (preserving signed tokens), and returns ordered
     * full-resolution candidates with thumbnails strictly last.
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
            if (GENERIC_NUM_THUMB_RE.containsMatchIn(url) && !host.endsWith("nhentai.net")) {
                matched.add("generic_num_t")
                val upgraded = GENERIC_NUM_THUMB_RE.replace(url, "/$1.$2$3")
                addValid(upgraded)
                if (host.startsWith("t.") || host.startsWith("thumb.") || host.startsWith("thumbs.")) {
                    val iHost = host.replaceFirst(Regex("""^(t|thumbs?)\."""), "i.")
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
     * Builds a gallery-dl–style authenticated WebView JS extractor for sites with a direct
     * JSON API / inline page manifest (returns null if the site has no known direct API).
     * For nhentai: queries /api/gallery/{id} (and falls back to inline script media_id/pages),
     * returning exact full-resolution URLs distributed round-robin across i1..i4.nhentai.net.
     */
    fun buildGalleryDlManifestJs(pageUrl: String): String? {
        val host = hostOf(pageUrl)
        if (host.contains("nhentai.net")) {
            val idMatch = NHENTAI_GALLERY_ID_RE.find(pageUrl) ?: return null
            val gid = idMatch.groupValues[1]
            return """
                (async function(){
                  try {
                    var extMap = { j: 'jpg', p: 'png', g: 'gif', w: 'webp', a: 'avif' };
                    var mirrors = ['i1.nhentai.net', 'i2.nhentai.net', 'i3.nhentai.net', 'i4.nhentai.net'];
                    var title = (document.querySelector('h1.title .pretty') || document.querySelector('h1.title') || {}).textContent || document.title || 'nhentai_$gid';
                    var mediaId = '';
                    var pages = null;
                    try {
                      var r = await fetch('/api/gallery/$gid', { credentials: 'include' });
                      if (r && r.ok) {
                        var data = await r.json();
                        if (data && data.media_id && data.images && Array.isArray(data.images.pages)) {
                          mediaId = String(data.media_id);
                          pages = data.images.pages;
                        }
                      }
                    } catch(_) {}
                    if (!pages) {
                      var scripts = document.querySelectorAll('script');
                      for (var s = 0; s < scripts.length; s++) {
                        var raw = scripts[s].textContent || '';
                        if (raw.indexOf('media_id') !== -1 && raw.indexOf('pages') !== -1) {
                          var txt = raw.indexOf('\\"media_id\\"') !== -1 ? raw.replace(/\\"/g, '"') : raw;
                          var mm = txt.match(/["']?media_id["']?\s*[:=]\s*["']?(\d{3,14})["']?/);
                          var pm = txt.match(/["']pages["']\s*:\s*(\[\s*\{[\s\S]*?\}\s*\])/);
                          if (mm && pm) {
                            mediaId = mm[1];
                            try { pages = JSON.parse(pm[1]); } catch(_) {}
                            if (pages) break;
                          }
                        }
                      }
                    }
                    if (!mediaId || !pages || !pages.length) return JSON.stringify({ ok: false });
                    var chains = [];
                    for (var i = 0; i < pages.length; i++) {
                      var pNum = i + 1;
                      var t = (pages[i] && pages[i].t) ? String(pages[i].t).toLowerCase() : 'j';
                      var ext = extMap[t] || 'jpg';
                      var m0 = mirrors[i % mirrors.length];
                      var c = ['https://' + m0 + '/galleries/' + mediaId + '/' + pNum + '.' + ext];
                      for (var k = 0; k < mirrors.length; k++) {
                        if (mirrors[k] !== m0) c.push('https://' + mirrors[k] + '/galleries/' + mediaId + '/' + pNum + '.' + ext);
                      }
                      c.push('https://i.nhentai.net/galleries/' + mediaId + '/' + pNum + '.' + ext);
                      chains.push(c);
                    }
                    return JSON.stringify({ ok: true, title: String(title).trim(), chains: chains });
                  } catch(e) {
                    return JSON.stringify({ ok: false });
                  }
                })();
            """.trimIndent()
        }
        return null
    }

    /**
     * Synchronous gallery-dl–style inline manifest extractor for WebView.evaluateJavascript.
     * Reads embedded media_id + pages JSON directly from page scripts (zero extra HTTP call,
     * zero Promise serialization issue), returning exact per-page full-res mirror chains.
     */
    fun buildInlineGalleryDlManifestJs(pageUrl: String): String? {
        val host = hostOf(pageUrl)
        if (!host.contains("nhentai.net")) return null
        val idMatch = NHENTAI_GALLERY_ID_RE.find(pageUrl) ?: return null
        val gid = idMatch.groupValues[1]
        return """
            (function(){
              try {
                var extMap = { j: 'jpg', p: 'png', g: 'gif', w: 'webp', a: 'avif' };
                var mirrors = ['i1.nhentai.net', 'i2.nhentai.net', 'i3.nhentai.net', 'i4.nhentai.net'];
                var title = ((document.querySelector('h1.title .pretty') || document.querySelector('h1.title') || {}).textContent || document.title || 'nhentai_$gid').trim();
                var mediaId = '';
                var pages = null;
                var scripts = document.querySelectorAll('script');
                for (var s = 0; s < scripts.length; s++) {
                  var raw = scripts[s].textContent || '';
                  if (raw.indexOf('media_id') !== -1 && raw.indexOf('pages') !== -1) {
                    var txt = raw.indexOf('\\"media_id\\"') !== -1 ? raw.replace(/\\"/g, '"') : raw;
                    var mm = txt.match(/["']?media_id["']?\s*[:=]\s*["']?(\d{3,14})["']?/);
                    var pm = txt.match(/["']pages["']\s*:\s*(\[\s*\{[\s\S]*?\}\s*\])/);
                    if (mm && pm) {
                      mediaId = mm[1];
                      try { pages = JSON.parse(pm[1]); } catch(_) {}
                      if (pages) break;
                    }
                  }
                }
                if (!mediaId || !pages || !pages.length) return JSON.stringify({ ok: false });
                var map = {};
                var chains = [];
                for (var i = 0; i < pages.length; i++) {
                  var pNum = i + 1;
                  var t = (pages[i] && pages[i].t) ? String(pages[i].t).toLowerCase() : 'j';
                  var ext = extMap[t] || 'jpg';
                  var m0 = mirrors[i % mirrors.length];
                  var c = ['https://' + m0 + '/galleries/' + mediaId + '/' + pNum + '.' + ext];
                  for (var k = 0; k < mirrors.length; k++) {
                    if (mirrors[k] !== m0) c.push('https://' + mirrors[k] + '/galleries/' + mediaId + '/' + pNum + '.' + ext);
                  }
                  c.push('https://i.nhentai.net/galleries/' + mediaId + '/' + pNum + '.' + ext);
                  map[String(pNum)] = c;
                  chains.push(c);
                }
                return JSON.stringify({ ok: true, title: title, byPage: map, chains: chains });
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

    private fun hostOf(urlStr: String): String {
        return runCatching { URI(urlStr).host.orEmpty().lowercase(Locale.ROOT) }.getOrDefault("")
    }
}
