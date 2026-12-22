package com.example.data.web

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Base64
import android.webkit.CookieManager
import android.webkit.WebView
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.coroutines.resume

/**
 * Prueba 1 auto — simple, direct, persistent WebView automation.
 *
 * Works just like manually opening each selected image in the live browser and saving it:
 *  1. Opens each selected image right inside the live WebView in exact selection order.
 *  2. Waits until the image finishes loading in the page.
 *  3. Downloads that exact original image straight to disk (`filesDir/kuro_auto1_session/pages/0001.ext`).
 *  4. Persists progress (`session.json`) immediately after every image so closing the app or
 *     hitting an error never loses already-saved images.
 *  5. Packs all saved images in exact order into a single `.cbz` and clears the saved session
 *     only once the `.cbz` is successfully saved into Kuro.
 */
object AutoWebPageCbzPilot {

    private const val SESSION_DIR_NAME = "kuro_auto1_session"
    private const val SESSION_FILE_NAME = "session.json"
    private const val PAGES_DIR_NAME = "pages"
    private const val MIN_VALID_IMAGE_BYTES = 512
    private const val PAGE_LOAD_WAIT_MS = 15_000L
    private const val POLL_INTERVAL_MS = 100L
    private const val B64_CHUNK_SIZE = 262_144

    private val directClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .callTimeout(35, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .retryOnConnectionFailure(true)
            .build()
    }

    data class SessionItem(
        val index: Int,
        val url: String,
        val highResUrl: String,
        val viewerPageUrl: String,
        val done: Boolean = false,
        val savedFileName: String = "",
        val ext: String = "jpg",
        val savedBytes: Long = 0L,
        val width: Int = 0,
        val height: Int = 0
    )

    data class SavedSession(
        val id: String,
        val title: String,
        val cbzName: String,
        val originalGalleryUrl: String,
        val items: List<SessionItem>,
        val lastError: String? = null
    ) {
        val totalCount: Int get() = items.size
        val savedCount: Int get() = items.count { it.done }
        val totalSavedBytes: Long get() = items.sumOf { if (it.done) it.savedBytes else 0L }
        val isComplete: Boolean get() = totalCount > 0 && savedCount >= totalCount
    }

    data class ProgressUpdate(
        val session: SavedSession,
        val currentIndex: Int,
        val phaseText: String,
        val resolutionText: String = ""
    )

    data class RunResult(
        val session: SavedSession,
        val savedCount: Int,
        val totalCount: Int,
        val elapsedMs: Long
    )

    data class PackResult(
        val savedCount: Int,
        val zipBytes: Long
    )

    private fun sessionRootDir(context: Context): File =
        File(context.applicationContext.filesDir, SESSION_DIR_NAME)

    private fun pagesDir(context: Context): File =
        File(sessionRootDir(context), PAGES_DIR_NAME)

    private fun sessionJsonFile(context: Context): File =
        File(sessionRootDir(context), SESSION_FILE_NAME)

    fun createSession(
        context: Context,
        selectedItems: List<InteractiveSelectedImageItem>,
        title: String,
        cbzName: String,
        originalGalleryUrl: String
    ): SavedSession {
        discardSession(context)
        pagesDir(context).mkdirs()
        val mapped = selectedItems.mapIndexed { idx, item ->
            SessionItem(
                index = idx,
                url = item.url.trim(),
                highResUrl = item.highResUrl?.trim().orEmpty(),
                viewerPageUrl = item.viewerPageUrl?.trim().orEmpty(),
                width = item.width,
                height = item.height
            )
        }
        val session = SavedSession(
            id = "auto1_${System.currentTimeMillis()}",
            title = title.ifBlank { "Manga Web" },
            cbzName = cbzName,
            originalGalleryUrl = originalGalleryUrl,
            items = mapped
        )
        persistSession(context, session)
        return session
    }

    fun loadActiveSession(context: Context): SavedSession? {
        val file = sessionJsonFile(context)
        if (!file.exists()) return null
        return runCatching {
            val obj = JSONObject(file.readText(Charsets.UTF_8))
            val arr = obj.optJSONArray("items") ?: return null
            val pDir = pagesDir(context)
            val items = ArrayList<SessionItem>(arr.length())
            for (i in 0 until arr.length()) {
                val it = arr.optJSONObject(i) ?: continue
                val savedName = it.optString("savedFileName", "")
                val diskFile = if (savedName.isNotBlank()) File(pDir, savedName) else null
                val existsOnDisk = diskFile != null && diskFile.exists() && diskFile.length() >= MIN_VALID_IMAGE_BYTES
                val flaggedDone = it.optBoolean("done", false) && existsOnDisk
                items.add(
                    SessionItem(
                        index = it.optInt("index", i),
                        url = it.optString("url", ""),
                        highResUrl = it.optString("highResUrl", ""),
                        viewerPageUrl = it.optString("viewerPageUrl", ""),
                        done = flaggedDone,
                        savedFileName = if (flaggedDone) savedName else "",
                        ext = it.optString("ext", "jpg").ifBlank { "jpg" },
                        savedBytes = if (flaggedDone) diskFile?.length() ?: 0L else 0L,
                        width = it.optInt("width", 0),
                        height = it.optInt("height", 0)
                    )
                )
            }
            if (items.isEmpty()) {
                discardSession(context)
                return null
            }
            SavedSession(
                id = obj.optString("id", "auto1"),
                title = obj.optString("title", "Manga Web"),
                cbzName = obj.optString("cbzName", "imagenes_kuro.cbz"),
                originalGalleryUrl = obj.optString("originalGalleryUrl", ""),
                items = items,
                lastError = obj.optString("lastError", "").takeIf { it.isNotBlank() }
            )
        }.getOrNull()
    }

    fun persistSession(context: Context, session: SavedSession) {
        runCatching {
            val root = sessionRootDir(context)
            root.mkdirs()
            val arr = JSONArray()
            session.items.forEach { item ->
                arr.put(JSONObject().apply {
                    put("index", item.index)
                    put("url", item.url)
                    put("highResUrl", item.highResUrl)
                    put("viewerPageUrl", item.viewerPageUrl)
                    put("done", item.done)
                    put("savedFileName", item.savedFileName)
                    put("ext", item.ext)
                    put("savedBytes", item.savedBytes)
                    put("width", item.width)
                    put("height", item.height)
                })
            }
            val rootObj = JSONObject().apply {
                put("id", session.id)
                put("title", session.title)
                put("cbzName", session.cbzName)
                put("originalGalleryUrl", session.originalGalleryUrl)
                put("lastError", session.lastError.orEmpty())
                put("items", arr)
            }
            val target = sessionJsonFile(context)
            val tmp = File(root, "$SESSION_FILE_NAME.tmp")
            tmp.writeText(rootObj.toString(), Charsets.UTF_8)
            if (target.exists()) target.delete()
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }
        }
    }

    fun discardSession(context: Context) {
        runCatching {
            val root = sessionRootDir(context)
            if (root.exists()) root.deleteRecursively()
        }
    }

    fun packSessionToCbz(context: Context, session: SavedSession, destZip: File): PackResult {
        val pDir = pagesDir(context)
        var writtenCount = 0
        ZipOutputStream(BufferedOutputStream(FileOutputStream(destZip), 256 * 1024)).use { zos ->
            session.items.forEachIndexed { idx, item ->
                if (!item.done || item.savedFileName.isBlank()) return@forEachIndexed
                val src = File(pDir, item.savedFileName)
                if (!src.exists() || src.length() < MIN_VALID_IMAGE_BYTES) return@forEachIndexed
                val bytes = src.readBytes()
                if (bytes.size < MIN_VALID_IMAGE_BYTES) return@forEachIndexed
                val cleanExt = item.ext.lowercase(Locale.ROOT)
                    .takeIf { it in setOf("jpg", "jpeg", "png", "webp", "gif", "avif", "bmp") }
                    ?.let { if (it == "jpeg") "jpg" else it }
                    ?: "jpg"
                val entryName = String.format(Locale.ROOT, "%04d.%s", idx + 1, cleanExt)
                val crc = CRC32().apply { update(bytes) }.value
                val entry = ZipEntry(entryName).apply {
                    method = ZipEntry.STORED
                    size = bytes.size.toLong()
                    compressedSize = bytes.size.toLong()
                    this.crc = crc
                }
                zos.putNextEntry(entry)
                zos.write(bytes)
                zos.closeEntry()
                writtenCount++
            }
            zos.flush()
        }
        return PackResult(
            savedCount = writtenCount,
            zipBytes = if (destZip.exists()) destZip.length() else 0L
        )
    }

    suspend fun runSession(
        context: Context,
        webView: WebView,
        initialSession: SavedSession,
        userAgent: String,
        onProgress: (ProgressUpdate) -> Unit,
        onPreviewBitmap: (bitmap: Bitmap, pageNumber: Int) -> Unit
    ): RunResult = withContext(Dispatchers.IO) {
        val startMs = SystemClock.elapsedRealtime()
        val mainHandler = Handler(Looper.getMainLooper())
        val pDir = pagesDir(context).apply { mkdirs() }
        val mutableItems = initialSession.items.toMutableList()
        var curSession = initialSession.copy(lastError = null)
        persistSession(context, curSession)

        val effectiveUa = userAgent.ifBlank {
            withContext(Dispatchers.Main) {
                runCatching { webView.settings.userAgentString.orEmpty() }.getOrDefault("")
            }
        }.ifBlank {
            "Mozilla/5.0 (Linux; Android 13; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36"
        }

        suspend fun evalJs(script: String, timeoutMs: Long = 4_000L): String? {
            return withTimeoutOrNull(timeoutMs) {
                suspendCancellableCoroutine { cont ->
                    mainHandler.post {
                        runCatching {
                            webView.evaluateJavascript(script) { value ->
                                if (cont.isActive) cont.resume(value)
                            }
                        }.onFailure {
                            if (cont.isActive) cont.resume(null)
                        }
                    }
                }
            }
        }

        suspend fun loadInWebView(url: String, referer: String) {
            withContext(Dispatchers.Main) {
                runCatching {
                    val hdrs = if (referer.startsWith("http", true)) mapOf("Referer" to referer) else emptyMap()
                    if (hdrs.isNotEmpty()) webView.loadUrl(url, hdrs) else webView.loadUrl(url)
                }
            }
        }

        suspend fun getWebViewUrl(): String = withContext(Dispatchers.Main) {
            runCatching { webView.url.orEmpty() }.getOrDefault("")
        }

        fun emitPreview(pageNum: Int, bytes: ByteArray) {
            runCatching {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                val maxDim = maxOf(bounds.outWidth, bounds.outHeight)
                var sample = 1
                while (maxDim / sample > 200) sample *= 2
                val bmp = BitmapFactory.decodeByteArray(
                    bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample }
                )
                if (bmp != null) mainHandler.post { onPreviewBitmap(bmp, pageNum) }
            }
        }

        /**
         * Opens a target URL in the live WebView and waits until the main image finishes loading.
         * Returns Pair(exactImgSrc, Pair(w, h)).
         */
        suspend fun openAndWaitForImage(targetUrl: String, referer: String, previousUrl: String): Pair<String, Pair<Int, Int>>? {
            loadInWebView(targetUrl, referer)
            val deadline = SystemClock.elapsedRealtime() + PAGE_LOAD_WAIT_MS
            val targetNorm = targetUrl.substringBefore('#').trimEnd('/')
            val prevNorm = previousUrl.substringBefore('#').trimEnd('/')
            var sawNavigation = (prevNorm == targetNorm)

            val probeJs = """
                (function() {
                  var href = location.href || '';
                  var imgs = Array.prototype.slice.call(document.querySelectorAll('img'));
                  var best = null;
                  var bestArea = 0;
                  for (var i = 0; i < imgs.length; i++) {
                    var im = imgs[i];
                    var src = im.currentSrc || im.src || '';
                    if (!src || src.indexOf('data:image/svg') === 0) continue;
                    var cls = ((im.className || '') + ' ' + (im.alt || '')).toLowerCase();
                    if (imgs.length > 1 && (cls.indexOf('avatar') !== -1 || cls.indexOf('logo') !== -1 || cls.indexOf('icon') !== -1)) continue;
                    var nw = im.naturalWidth || 0;
                    var nh = im.naturalHeight || 0;
                    if (nw <= 0 || nh <= 0) continue;
                    if (imgs.length > 1 && nw < 180 && nh < 180) continue;
                    var area = nw * nh;
                    if (im.complete && area > bestArea) {
                      bestArea = area;
                      best = im;
                    }
                  }
                  if (best) {
                    try {
                      best.style.outline = '4px solid #7C4DFF';
                      best.style.outlineOffset = '-4px';
                      best.scrollIntoView({ behavior: 'auto', block: 'center' });
                    } catch (e) {}
                    return JSON.stringify({
                      ok: true,
                      href: href,
                      src: best.currentSrc || best.src || '',
                      w: best.naturalWidth || 0,
                      h: best.naturalHeight || 0
                    });
                  }
                  return JSON.stringify({ ok: false, href: href });
                })();
            """.trimIndent()

            while (SystemClock.elapsedRealtime() < deadline) {
                if (!isActive) throw CancellationException()
                val raw = decodeJsString(evalJs(probeJs, 2_500L))
                if (raw.startsWith("{")) {
                    val obj = runCatching { JSONObject(raw) }.getOrNull()
                    if (obj != null) {
                        val curNorm = obj.optString("href").substringBefore('#').trimEnd('/')
                        if (!sawNavigation && curNorm.isNotBlank() && curNorm != prevNorm) {
                            sawNavigation = true
                        }
                        if (sawNavigation && obj.optBoolean("ok")) {
                            val src = obj.optString("src").trim()
                            if (src.isNotBlank()) {
                                return src to (obj.optInt("w", 0) to obj.optInt("h", 0))
                            }
                        }
                    }
                }
                delay(POLL_INTERVAL_MS)
            }
            return null
        }

        /**
         * Simple direct image download — equivalent to long-pressing an image in Chrome and
         * tapping "Download image" with the active page's cookies, Referer, and User-Agent.
         */
        fun downloadDirectWithCookies(imgUrl: String, referer: String): Pair<ByteArray, String>? {
            if (!imgUrl.startsWith("http", true)) return null
            return runCatching {
                val ck1 = runCatching { CookieManager.getInstance().getCookie(imgUrl).orEmpty() }.getOrDefault("")
                val ck2 = if (referer.startsWith("http", true)) {
                    runCatching { CookieManager.getInstance().getCookie(referer).orEmpty() }.getOrDefault("")
                } else ""
                val cookie = when {
                    ck1.isBlank() -> ck2
                    ck2.isBlank() || ck1 == ck2 -> ck1
                    else -> "$ck1; $ck2"
                }
                val reqBuilder = Request.Builder()
                    .url(imgUrl)
                    .get()
                    .header("User-Agent", effectiveUa)
                    .header("Accept", "image/avif,image/webp,image/apng,image/*,*/*;q=0.8")
                if (referer.startsWith("http", true)) reqBuilder.header("Referer", referer)
                if (cookie.isNotBlank()) reqBuilder.header("Cookie", cookie)

                directClient.newCall(reqBuilder.build()).execute().use { resp ->
                    if (!resp.isSuccessful) return@use null
                    val mime = resp.header("Content-Type").orEmpty()
                    val body = resp.body?.bytes() ?: return@use null
                    if (isValidImage(body, mime)) body to mime else null
                }
            }.getOrNull()
        }

        /**
         * Reads the already-loaded image directly from inside the live WebView via
         * `fetch` -> `FileReader.readAsDataURL` in safe 256 KB chunks (zero loopback server).
         */
        suspend fun downloadViaWebViewFetch(imgUrl: String): Pair<ByteArray, String>? {
            val startJs = """
                (function() {
                  window.__kuroA1State = 'loading';
                  window.__kuroA1B64 = '';
                  window.__kuroA1Mime = '';
                  fetch(${JSONObject.quote(imgUrl)}, { credentials: 'include', cache: 'force-cache' })
                    .then(function(r) {
                      if (!r.ok) { window.__kuroA1State = 'err:' + r.status; return null; }
                      window.__kuroA1Mime = r.headers.get('content-type') || '';
                      return r.blob();
                    })
                    .then(function(b) {
                      if (!b) return;
                      if (!window.__kuroA1Mime) window.__kuroA1Mime = b.type || '';
                      var fr = new FileReader();
                      fr.onloadend = function() {
                        var res = String(fr.result || '');
                        var comma = res.indexOf(',');
                        window.__kuroA1B64 = comma >= 0 ? res.slice(comma + 1) : res;
                        window.__kuroA1State = 'done';
                      };
                      fr.onerror = function() { window.__kuroA1State = 'err:fr'; };
                      fr.readAsDataURL(b);
                    })
                    .catch(function() { window.__kuroA1State = 'err:fetch'; });
                  return 'ok';
                })();
            """.trimIndent()
            if (evalJs(startJs, 2_500L) == null) return null

            val waitEnd = SystemClock.elapsedRealtime() + 12_000L
            var state = "loading"
            while (SystemClock.elapsedRealtime() < waitEnd) {
                if (!isActive) throw CancellationException()
                state = decodeJsString(evalJs("window.__kuroA1State || ''", 2_000L))
                if (state == "done" || state.startsWith("err:")) break
                delay(100L)
            }
            if (state != "done") {
                evalJs("window.__kuroA1B64='';window.__kuroA1State='';", 1_000L)
                return null
            }

            val metaRaw = decodeJsString(
                evalJs("JSON.stringify({len:(window.__kuroA1B64||'').length,mime:window.__kuroA1Mime||''})", 2_000L)
            )
            val meta = runCatching { JSONObject(metaRaw) }.getOrNull() ?: return null
            val totalLen = meta.optInt("len", 0)
            val mime = meta.optString("mime", "")
            if (totalLen <= 0 || totalLen > 45_000_000) {
                evalJs("window.__kuroA1B64='';window.__kuroA1State='';", 1_000L)
                return null
            }

            val sb = StringBuilder(totalLen)
            var offset = 0
            while (offset < totalLen) {
                if (!isActive) throw CancellationException()
                val end = (offset + B64_CHUNK_SIZE).coerceAtMost(totalLen)
                val chunk = decodeJsString(evalJs("(window.__kuroA1B64||'').slice($offset,$end)", 3_000L))
                if (chunk.isEmpty()) break
                sb.append(chunk)
                offset = end
            }
            evalJs("window.__kuroA1B64='';window.__kuroA1State='';", 1_000L)
            val bytes = runCatching { Base64.decode(sb.toString(), Base64.DEFAULT) }.getOrNull() ?: return null
            return if (isValidImage(bytes, mime)) bytes to mime else null
        }

        fun saveImageToDisk(idx: Int, bytes: ByteArray, ext: String): File? {
            val cleanExt = ext.lowercase(Locale.ROOT)
                .takeIf { it in setOf("jpg", "jpeg", "png", "webp", "gif", "avif", "bmp") }
                ?.let { if (it == "jpeg") "jpg" else it }
                ?: "jpg"
            val name = String.format(Locale.ROOT, "%04d.%s", idx + 1, cleanExt)
            val dest = File(pDir, name)
            val tmp = File(pDir, "$name.tmp")
            return runCatching {
                FileOutputStream(tmp).use { fos ->
                    fos.write(bytes)
                    fos.flush()
                }
                if (dest.exists()) dest.delete()
                if (!tmp.renameTo(dest)) {
                    tmp.copyTo(dest, overwrite = true)
                    tmp.delete()
                }
                dest
            }.getOrNull()
        }

        suspend fun processOne(idx: Int, isRetry: Boolean): Boolean {
            if (!isActive) throw CancellationException()
            val item = mutableItems[idx]
            if (item.done) return true

            val total = mutableItems.size
            val phaseOpen = if (isRetry) "Reintentando imagen ${idx + 1}/$total…" else "Abriendo imagen ${idx + 1}/$total…"
            onProgress(ProgressUpdate(curSession, idx + 1, phaseOpen))

            // Handle inline data URI immediately
            if (item.viewerPageUrl.isBlank() && item.url.startsWith("data:image/", true)) {
                val decoded = decodeDataUri(item.url)
                if (decoded != null && isValidImage(decoded.first, decoded.second)) {
                    val ext = extFromUrlOrMime("", decoded.second, decoded.first)
                    val savedFile = saveImageToDisk(idx, decoded.first, ext)
                    if (savedFile != null) {
                        val dims = probeDims(decoded.first)
                        mutableItems[idx] = item.copy(
                            done = true,
                            savedFileName = savedFile.name,
                            ext = ext,
                            savedBytes = savedFile.length(),
                            width = if (dims.first > 0) dims.first else item.width,
                            height = if (dims.second > 0) dims.second else item.height
                        )
                        curSession = curSession.copy(items = mutableItems.toList())
                        persistSession(context, curSession)
                        emitPreview(idx + 1, decoded.first)
                        onProgress(ProgressUpdate(curSession, idx + 1, "Guardada ${idx + 1}/$total", "${dims.first}×${dims.second}"))
                        return true
                    }
                }
            }

            // Always open the image page (or direct image URL) visibly inside the live WebView
            val openUrl = item.viewerPageUrl.ifBlank { item.highResUrl.ifBlank { item.url } }
            if (!openUrl.startsWith("http", true)) return false

            val prevUrl = getWebViewUrl()
            val opened = openAndWaitForImage(
                targetUrl = openUrl,
                referer = curSession.originalGalleryUrl,
                previousUrl = prevUrl
            )
            val exactImgUrl = opened?.first?.takeIf { it.isNotBlank() }
                ?: item.highResUrl.ifBlank { item.url }
            val domW = opened?.second?.first ?: item.width
            val domH = opened?.second?.second ?: item.height

            onProgress(ProgressUpdate(curSession, idx + 1, "Descargando imagen ${idx + 1}/$total…"))

            // 1. Direct download (like long-press "Descargar imagen") with live cookies & exact Referer
            var got: Pair<ByteArray, String>? = if (exactImgUrl.startsWith("data:image/", true)) {
                decodeDataUri(exactImgUrl)
            } else {
                downloadDirectWithCookies(exactImgUrl, openUrl)
                    ?: downloadDirectWithCookies(exactImgUrl, curSession.originalGalleryUrl)
            }

            // 2. Same live WebView cache grab via fetch -> FileReader if direct download was blocked
            if (got == null && (exactImgUrl.startsWith("http", true) || exactImgUrl.startsWith("blob:", true))) {
                got = downloadViaWebViewFetch(exactImgUrl)
            }

            // 3. If still blocked (e.g., cross-origin CORS on CDN), open the image URL directly and grab it
            if (got == null && exactImgUrl.startsWith("http", true) && exactImgUrl != openUrl) {
                val curAfterOpen = getWebViewUrl()
                openAndWaitForImage(exactImgUrl, openUrl, curAfterOpen)
                got = downloadViaWebViewFetch(exactImgUrl)
            }

            if (got != null) {
                val ext = extFromUrlOrMime(exactImgUrl, got.second, got.first)
                val savedFile = saveImageToDisk(idx, got.first, ext)
                if (savedFile != null) {
                    val dims = probeDims(got.first)
                    val w = if (dims.first > 0) dims.first else domW
                    val h = if (dims.second > 0) dims.second else domH
                    mutableItems[idx] = item.copy(
                        done = true,
                        savedFileName = savedFile.name,
                        ext = ext,
                        savedBytes = savedFile.length(),
                        width = w,
                        height = h
                    )
                    curSession = curSession.copy(items = mutableItems.toList(), lastError = null)
                    persistSession(context, curSession)
                    emitPreview(idx + 1, got.first)
                    val resTxt = if (w > 0 && h > 0) "${w}×${h}" else ""
                    onProgress(ProgressUpdate(curSession, idx + 1, "Guardada ${idx + 1}/$total", resTxt))
                    return true
                }
            }
            return false
        }

        try {
            // Pass 1: exact selection order, skipping any images already saved on disk from earlier run
            val missed = mutableListOf<Int>()
            for (i in mutableItems.indices) {
                if (mutableItems[i].done) continue
                val ok = processOne(i, isRetry = false)
                if (!ok) missed.add(i)
            }

            // Pass 2: one simple retry for missed images only
            if (missed.isNotEmpty() && isActive) {
                for (i in missed) {
                    processOne(i, isRetry = true)
                }
            }

            val remaining = mutableItems.count { !it.done }
            curSession = curSession.copy(
                items = mutableItems.toList(),
                lastError = if (remaining > 0) "Faltaron $remaining por descargar" else null
            )
            persistSession(context, curSession)
        } catch (ce: CancellationException) {
            curSession = curSession.copy(items = mutableItems.toList(), lastError = "Pausado")
            persistSession(context, curSession)
            throw ce
        } catch (e: Throwable) {
            curSession = curSession.copy(
                items = mutableItems.toList(),
                lastError = e.message ?: "Error al descargar"
            )
            persistSession(context, curSession)
        } finally {
            // Always return the live WebView to the original gallery page
            withContext(NonCancellable + Dispatchers.Main) {
                runCatching {
                    val orig = curSession.originalGalleryUrl.substringBefore('#').trimEnd('/')
                    val cur = webView.url.orEmpty().substringBefore('#').trimEnd('/')
                    if (orig.startsWith("http", true) && cur.isNotBlank() && cur != orig) {
                        webView.loadUrl(curSession.originalGalleryUrl)
                    }
                }
            }
        }

        val elapsed = (SystemClock.elapsedRealtime() - startMs).coerceAtLeast(1L)
        RunResult(
            session = curSession,
            savedCount = curSession.savedCount,
            totalCount = curSession.totalCount,
            elapsedMs = elapsed
        )
    }

    private fun decodeJsString(raw: String?): String {
        if (raw.isNullOrBlank() || raw == "null") return ""
        return runCatching {
            if (raw.startsWith("\"") && raw.endsWith("\"")) {
                JSONArray("[$raw]").getString(0)
            } else raw
        }.getOrDefault(raw.trim('"'))
    }

    private fun decodeDataUri(dataUri: String): Pair<ByteArray, String>? {
        return runCatching {
            val header = dataUri.substringBefore(',')
            val payload = dataUri.substringAfter(',', "")
            if (payload.isBlank() || !header.contains(";base64", true)) return null
            val bytes = Base64.decode(payload, Base64.DEFAULT)
            val mime = header.removePrefix("data:").substringBefore(';')
            if (bytes.isEmpty()) null else bytes to mime
        }.getOrNull()
    }

    private fun isValidImage(bytes: ByteArray, mime: String?): Boolean {
        if (bytes.size < MIN_VALID_IMAGE_BYTES) return false
        val m = mime.orEmpty().lowercase(Locale.ROOT)
        if (m.startsWith("text/") || m.contains("html") || m.contains("json")) return false
        if (sniffExt(bytes) != null) return true
        return m.startsWith("image/") && !m.contains("svg")
    }

    private fun sniffExt(bytes: ByteArray): String? {
        if (bytes.size < 12) return null
        val b0 = bytes[0].toInt() and 0xFF
        val b1 = bytes[1].toInt() and 0xFF
        val b2 = bytes[2].toInt() and 0xFF
        val b3 = bytes[3].toInt() and 0xFF
        if (b0 == 0xFF && b1 == 0xD8 && b2 == 0xFF) return "jpg"
        if (b0 == 0x89 && b1 == 0x50 && b2 == 0x4E && b3 == 0x47) return "png"
        if (b0 == 0x47 && b1 == 0x49 && b2 == 0x46 && b3 == 0x38) return "gif"
        if (b0 == 0x42 && b1 == 0x4D) return "bmp"
        if (b0 == 0x52 && b1 == 0x49 && b2 == 0x46 && b3 == 0x46 &&
            bytes[8] == 'W'.code.toByte() && bytes[9] == 'E'.code.toByte() &&
            bytes[10] == 'B'.code.toByte() && bytes[11] == 'P'.code.toByte()
        ) return "webp"
        if (bytes[4] == 'f'.code.toByte() && bytes[5] == 't'.code.toByte() &&
            bytes[6] == 'y'.code.toByte() && bytes[7] == 'p'.code.toByte()
        ) {
            val brand = String(bytes, 8, 4, Charsets.ISO_8859_1).lowercase(Locale.ROOT)
            if (brand.startsWith("avi") || brand.startsWith("hei") || brand.startsWith("mif")) return "avif"
        }
        return null
    }

    private fun extFromUrlOrMime(url: String, mime: String?, bytes: ByteArray): String {
        sniffExt(bytes)?.let { return it }
        val m = mime.orEmpty().lowercase(Locale.ROOT)
        when {
            m.contains("webp") -> return "webp"
            m.contains("png") -> return "png"
            m.contains("gif") -> return "gif"
            m.contains("avif") -> return "avif"
            m.contains("bmp") -> return "bmp"
            m.contains("jpeg") || m.contains("jpg") -> return "jpg"
        }
        val clean = url.substringBefore('?').substringBefore('#').lowercase(Locale.ROOT)
        val dot = clean.substringAfterLast('.', "")
        return if (dot in setOf("jpg", "jpeg", "png", "webp", "gif", "avif", "bmp")) {
            if (dot == "jpeg") "jpg" else dot
        } else "jpg"
    }

    private fun probeDims(bytes: ByteArray): Pair<Int, Int> {
        if (bytes.size < 32) return 0 to 0
        return runCatching {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
            opts.outWidth.coerceAtLeast(0) to opts.outHeight.coerceAtLeast(0)
        }.getOrDefault(0 to 0)
    }
}
