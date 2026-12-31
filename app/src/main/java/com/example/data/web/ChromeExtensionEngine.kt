package com.example.data.web

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import android.util.Log
import android.webkit.JavascriptInterface
import android.webkit.MimeTypeMap
import android.webkit.WebResourceResponse
import android.webkit.WebView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.lang.ref.WeakReference
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.zip.ZipInputStream

object ChromeExtensionEngine {

    private const val TAG = "ChromeExtEngine"
    const val EXT_VIRTUAL_HOST = "kuro-ext.local"
    const val JS_BRIDGE_NAME = "__kuroChromeExtBridge"

    private const val ROOT_DIR_NAME = "kuro_extensions"
    private const val INSTALLED_DIR_NAME = "installed"
    private const val STORAGE_DIR_NAME = "storage"
    private const val DNR_DIR_NAME = "dnr"
    private const val REGISTRY_FILE_NAME = "extensions.json"

    private const val MAX_ARCHIVE_BYTES = 75L * 1024L * 1024L
    private const val MAX_UNPACKED_BYTES = 120L * 1024L * 1024L
    private const val MAX_ARCHIVE_ENTRIES = 5000
    private const val MAX_DNR_RULES_PER_EXT = 12000

    private val STORE_ID_REGEX = Regex("([a-p]{32})")
    private val STORE_URL_DETAIL_REGEX = Regex(
        """https?://(?:chromewebstore\.google\.com|chrome\.google\.com/webstore)/(?:[a-zA-Z-]+/)?detail/(?:[^/?#]+/)?([a-p]{32})(?:[/?#]|$)""",
        RegexOption.IGNORE_CASE
    )
    private val MSG_PLACEHOLDER_REGEX = Regex("__MSG_([A-Za-z0-9_@.-]+)__")

    private val DESKTOP_ONLY_PERMISSIONS = linkedMapOf(
        "debugger" to "Chrome Debugger Protocol",
        "proxy" to "Control de proxy del sistema",
        "nativeMessaging" to "Mensajería nativa con apps de escritorio",
        "webRequestBlocking" to "Bloqueo síncrono webRequest (MV2 escritorio)",
        "offscreen" to "Documentos Offscreen MV3",
        "sidePanel" to "Panel lateral de Chromium escritorio",
        "desktopCapture" to "Captura de pantalla de escritorio",
        "tabCapture" to "Captura de pestaña Chromium",
        "vpnProvider" to "Proveedor VPN ChromeOS",
        "printerProvider" to "Impresoras de escritorio"
    )

    private val registryLock = Any()
    private val storageLock = Any()

    @Volatile
    private var initialized = false

    @Volatile
    private var cachedExtensions: List<InstalledChromeExtension> = emptyList()

    private val dnrRulesCache = ConcurrentHashMap<String, List<ChromeDnrRule>>()
    private val localeCache = ConcurrentHashMap<String, Map<String, String>>()

    private val _extensionsFlow = MutableStateFlow<List<InstalledChromeExtension>>(emptyList())
    val extensionsFlow: StateFlow<List<InstalledChromeExtension>> = _extensionsFlow.asStateFlow()

    private val mainHandler = Handler(Looper.getMainLooper())
    private val registeredPopups = ConcurrentHashMap<String, WeakReference<WebView>>()
    private val pendingReplies = ConcurrentHashMap<String, Pair<WeakReference<WebView>, String>>()

    @Volatile
    private var activeTabWebViewRef: WeakReference<WebView>? = null

    @Volatile
    private var activeTabUrl: String = ""

    @Volatile
    private var activeTabTitle: String = ""

    @Volatile
    private var backgroundHostWebViewRef: WeakReference<WebView>? = null

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(25, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    fun isExtensionHost(host: String?): Boolean {
        val h = host?.trim()?.lowercase(Locale.ROOT).orEmpty()
        return h == EXT_VIRTUAL_HOST || h.endsWith(".$EXT_VIRTUAL_HOST")
    }

    fun isExtensionPageUrl(url: String?): Boolean {
        val raw = url?.trim().orEmpty()
        if (raw.isEmpty()) return false
        val uri = runCatching { Uri.parse(raw) }.getOrNull() ?: return false
        if (uri.scheme.equals("chrome-extension", ignoreCase = true)) return true
        return isExtensionHost(uri.host)
    }

    fun extractExtensionIdFromUrl(url: String?): String? {
        val uri = runCatching { Uri.parse(url.orEmpty()) }.getOrNull() ?: return null
        val host = uri.host?.lowercase(Locale.ROOT).orEmpty()
        if (uri.scheme.equals("chrome-extension", ignoreCase = true)) {
            return host.takeIf { it.isNotBlank() }
        }
        if (host.endsWith(".$EXT_VIRTUAL_HOST")) {
            return host.removeSuffix(".$EXT_VIRTUAL_HOST").takeIf { it.isNotBlank() && it != "_kuro_bg_host" }
        }
        if (host == EXT_VIRTUAL_HOST) {
            return uri.pathSegments?.firstOrNull()?.takeIf { it.isNotBlank() && it != "_kuro_bg_host" }
        }
        return null
    }

    fun updateActiveTabInfo(url: String?, title: String? = null) {
        val cleanUrl = url?.trim().orEmpty()
        if (cleanUrl.isNotBlank() && !cleanUrl.equals("about:blank", ignoreCase = true) && !isExtensionPageUrl(cleanUrl)) {
            activeTabUrl = cleanUrl
        }
        val cleanTitle = title?.trim().orEmpty()
        if (cleanTitle.isNotBlank() && !isExtensionPageUrl(cleanUrl)) {
            activeTabTitle = cleanTitle
        }
    }

    fun registerActiveTabWebView(webView: WebView?) {
        activeTabWebViewRef = if (webView != null) WeakReference(webView) else null
    }

    fun registerBackgroundHostWebView(webView: WebView?) {
        backgroundHostWebViewRef = if (webView != null) WeakReference(webView) else null
    }

    fun registerPopupWebView(key: String, webView: WebView?) {
        if (webView == null) {
            registeredPopups.remove(key)
        } else {
            registeredPopups[key] = WeakReference(webView)
        }
    }

    fun unregisterWebView(webView: WebView?) {
        if (webView == null) return
        if (activeTabWebViewRef?.get() === webView) activeTabWebViewRef = null
        if (backgroundHostWebViewRef?.get() === webView) backgroundHostWebViewRef = null
        val iter = registeredPopups.entries.iterator()
        while (iter.hasNext()) {
            val e = iter.next()
            if (e.value.get() === webView || e.value.get() == null) {
                iter.remove()
            }
        }
    }

    fun ensureInitialized(context: Context) {
        if (initialized) return
        synchronized(registryLock) {
            if (initialized) return
            runCatching {
                val appCtx = context.applicationContext
                ensureDirectories(appCtx)
                val loaded = loadRegistryFromDisk(appCtx)
                cachedExtensions = loaded
                _extensionsFlow.value = loaded
                loaded.filter { it.enabled && it.dnrRuleCount > 0 }.forEach { ext ->
                    runCatching { loadDnrRulesForExtension(appCtx, ext.id) }
                }
            }
            initialized = true
        }
    }

    fun listExtensions(context: Context): List<InstalledChromeExtension> {
        ensureInitialized(context)
        return cachedExtensions
    }

    fun isChromeWebStoreDetailUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        return STORE_URL_DETAIL_REGEX.containsMatchIn(url.trim())
    }

    fun extractChromeStoreExtensionId(rawInput: String?): String? {
        val text = rawInput?.trim().orEmpty()
        if (text.isEmpty()) return null
        if (Regex("^[a-p]{32}$", RegexOption.IGNORE_CASE).matches(text)) {
            return text.lowercase(Locale.ROOT)
        }
        STORE_URL_DETAIL_REGEX.find(text)?.groupValues?.getOrNull(1)?.let { id ->
            return id.lowercase(Locale.ROOT)
        }
        if (text.contains("chromewebstore.google.com", ignoreCase = true) ||
            text.contains("chrome.google.com/webstore", ignoreCase = true) ||
            text.contains("clients2.google.com/service/update2/crx", ignoreCase = true)
        ) {
            val candidate = STORE_ID_REGEX.findAll(text.lowercase(Locale.ROOT)).lastOrNull()?.value
            if (!candidate.isNullOrBlank()) return candidate
        }
        return null
    }

    fun buildChromeWebStoreCrxUrl(extId: String, prodVersion: String = "131.0.6778.204"): String {
        val cleanId = extId.lowercase(Locale.ROOT)
        return "https://clients2.google.com/service/update2/crx" +
            "?response=redirect&acceptformat=crx2,crx3" +
            "&prodversion=$prodVersion&x=id%3D$cleanId%26uc"
    }

    fun getExtensionPageUrl(extId: String, relPath: String): String {
        val clean = relPath.trim().trimStart('/').replace('\\', '/')
        val cleanId = extId.trim().lowercase(Locale.ROOT)
        return "https://$cleanId.$EXT_VIRTUAL_HOST/$clean"
    }

    fun getBackgroundRunnerUrl(extId: String): String {
        val cleanId = extId.trim().lowercase(Locale.ROOT)
        return "https://$cleanId.$EXT_VIRTUAL_HOST/_kuro_background.html"
    }

    fun getAllBackgroundsHostUrl(): String {
        return "https://_kuro_bg_host.$EXT_VIRTUAL_HOST/index.html"
    }

    fun resolveIconFile(context: Context, ext: InstalledChromeExtension): File? {
        if (ext.iconRelPath.isBlank()) return null
        val root = getExtensionDir(context.applicationContext, ext.installDirName)
        return resolveSafeFile(root, ext.iconRelPath)
    }

    suspend fun installFromInput(
        context: Context,
        rawInput: String,
        onStatus: (String) -> Unit = {}
    ): Result<InstalledChromeExtension> = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext
        ensureInitialized(appCtx)
        val input = rawInput.trim()
        if (input.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("Ingresa una URL de Chrome Web Store, ID de 32 letras o enlace .crx/.zip."))
        }

        val storeId = extractChromeStoreExtensionId(input)
        if (storeId != null) {
            onStatus("Conectando con Chrome Web Store ($storeId)...")
            val candidateUrls = listOf(
                buildChromeWebStoreCrxUrl(storeId, "131.0.6778.204"),
                buildChromeWebStoreCrxUrl(storeId, "126.0.6478.127"),
                "https://clients2.google.com/service/update2/crx?response=redirect&os=linux&arch=x64&os_arch=x86_64&nacl_arch=x86-64&prod=chromecrx&prodchannel=unknown&prodversion=131.0.6778.204&acceptformat=crx2,crx3&x=id%3D$storeId%26uc"
            )
            var lastError = "No se pudo descargar el paquete CRX desde Chrome Web Store."
            for (url in candidateUrls) {
                val dl = downloadPackageBytes(url)
                if (dl.isSuccess) {
                    val bytes = dl.getOrThrow()
                    onStatus("Desempaquetando extensión...")
                    return@withContext installPackageBytes(
                        context = appCtx,
                        rawBytes = bytes,
                        preferredId = storeId,
                        sourceLabel = "Chrome Web Store",
                        installUrl = if (input.startsWith("http", true)) input else "https://chromewebstore.google.com/detail/$storeId"
                    )
                } else {
                    lastError = dl.exceptionOrNull()?.message ?: lastError
                }
            }
            return@withContext Result.failure(IllegalStateException(lastError))
        }

        if (input.startsWith("http://", ignoreCase = true) || input.startsWith("https://", ignoreCase = true)) {
            onStatus("Descargando paquete .crx / .zip...")
            val dl = downloadPackageBytes(input)
            if (dl.isFailure) {
                return@withContext Result.failure(dl.exceptionOrNull() ?: IllegalStateException("Error al descargar el paquete."))
            }
            onStatus("Desempaquetando extensión...")
            return@withContext installPackageBytes(
                context = appCtx,
                rawBytes = dl.getOrThrow(),
                preferredId = null,
                sourceLabel = "URL Directa",
                installUrl = input
            )
        }

        Result.failure(
            IllegalArgumentException(
                "Formato no reconocido. Usa un enlace de Chrome Web Store, un ID de 32 caracteres (ej. cjpalhdlnbpafiamejdnhcphjbkeiagm) o una URL .crx/.zip."
            )
        )
    }

    suspend fun installFromUri(
        context: Context,
        uri: Uri,
        onStatus: (String) -> Unit = {}
    ): Result<InstalledChromeExtension> = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext
        ensureInitialized(appCtx)
        val displayName = queryDisplayName(appCtx, uri).ifBlank { "extension_local.crx" }
        onStatus("Leyendo $displayName...")
        val bytes = runCatching {
            appCtx.contentResolver.openInputStream(uri)?.use { input ->
                readBoundedStream(input, MAX_ARCHIVE_BYTES)
            } ?: throw IllegalStateException("No se pudo abrir el archivo seleccionado.")
        }.getOrElse { err ->
            return@withContext Result.failure(err)
        }
        onStatus("Verificando manifiesto CRX/ZIP...")
        val label = if (displayName.endsWith(".zip", ignoreCase = true)) "ZIP Local" else "CRX Local"
        installPackageBytes(
            context = appCtx,
            rawBytes = bytes,
            preferredId = null,
            sourceLabel = label,
            installUrl = ""
        )
    }

    private fun downloadPackageBytes(url: String): Result<ByteArray> = runCatching {
        val req = Request.Builder()
            .url(url)
            .header(
                "User-Agent",
                "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
            )
            .header("Accept", "*/*")
            .build()
        httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw IllegalStateException("El servidor respondió HTTP ${resp.code} (${resp.message}).")
            }
            val body = resp.body ?: throw IllegalStateException("Respuesta vacía del servidor.")
            val len = body.contentLength()
            if (len > MAX_ARCHIVE_BYTES) {
                throw IllegalStateException("El paquete supera el límite de ${MAX_ARCHIVE_BYTES / (1024 * 1024)} MB.")
            }
            val bytes = readBoundedStream(body.byteStream(), MAX_ARCHIVE_BYTES)
            if (bytes.size < 24) {
                throw IllegalStateException("El archivo descargado no contiene una extensión válida (respuesta vacía).")
            }
            // Reject HTML pages masquerading as CRX (e.g. removed / private store items)
            val headStr = bytes.take(128).toByteArray().toString(Charsets.UTF_8).trimStart()
            if (headStr.startsWith("<!DOCTYPE", ignoreCase = true) || headStr.startsWith("<html", ignoreCase = true)) {
                throw IllegalStateException("La extensión requiere sesión privada de Google o ya no está publicada como CRX directo. Puedes importarla como .crx o .zip local.")
            }
            bytes
        }
    }

    fun installPackageBytes(
        context: Context,
        rawBytes: ByteArray,
        preferredId: String?,
        sourceLabel: String,
        installUrl: String
    ): Result<InstalledChromeExtension> {
        val appCtx = context.applicationContext
        ensureDirectories(appCtx)

        val zipBytes = runCatching { unwrapCrxOrZipToZipBytes(rawBytes) }.getOrElse { err ->
            return Result.failure(err)
        }

        val stageDir = File(getRootDir(appCtx), "stage_${System.nanoTime()}").apply { mkdirs() }
        return try {
            unpackZipSafely(zipBytes, stageDir)
            normalizeExtensionRoot(stageDir)

            val manifestFile = File(stageDir, "manifest.json")
            if (!manifestFile.isFile) {
                throw IllegalStateException("No se encontró manifest.json dentro del paquete .crx / .zip.")
            }
            val manifestText = manifestFile.readText(Charsets.UTF_8)
            val manifest = JSONObject(manifestText)

            val defaultLocale = manifest.optString("default_locale", "").trim()
            val localeMap = loadBestLocaleMessages(stageDir, defaultLocale)

            val rawName = resolveI18nPlaceholder(manifest.optString("name", "Extensión Chrome"), localeMap)
            val rawDesc = resolveI18nPlaceholder(manifest.optString("description", ""), localeMap)
            val version = manifest.optString("version", "1.0").trim().ifBlank { "1.0" }
            val manifestVersion = manifest.optInt("manifest_version", 2)

            val extId = preferredId?.takeIf { it.isNotBlank() }
                ?: generateStableExtensionId(rawName, manifest.optString("key", ""), version)

            val permissions = parseStringList(manifest.optJSONArray("permissions"))
            val hostPermissions = parseStringList(manifest.optJSONArray("host_permissions"))
            val optionalPermissions = parseStringList(manifest.optJSONArray("optional_permissions"))

            val iconRelPath = resolveManifestIconPath(manifest, stageDir)
            val popupRelPath = resolveManifestPopupPath(manifest, stageDir)
            val optionsRelPath = resolveManifestOptionsPath(manifest, stageDir)
            val (bgWorker, bgModule, bgScripts, bgPage) = resolveManifestBackground(manifest, stageDir)
            val contentScripts = parseContentScripts(manifest.optJSONArray("content_scripts"), stageDir)
            val webAccessible = parseWebAccessibleResources(manifest.optJSONArray("web_accessible_resources"))
            val dnrRules = parseDeclarativeNetRequestRules(manifest, stageDir)

            val (compat, unsupportedApis, compatSummary) = evaluateCompatibility(
                permissions = permissions,
                contentScripts = contentScripts,
                popupRelPath = popupRelPath,
                optionsRelPath = optionsRelPath,
                dnrRuleCount = dnrRules.size,
                hasBackground = bgWorker.isNotBlank() || bgScripts.isNotEmpty() || bgPage.isNotBlank()
            )

            val finalDir = getExtensionDir(appCtx, extId)
            if (finalDir.exists()) {
                finalDir.deleteRecursively()
            }
            if (!stageDir.renameTo(finalDir)) {
                stageDir.copyRecursively(finalDir, overwrite = true)
                stageDir.deleteRecursively()
            }

            if (dnrRules.isNotEmpty()) {
                saveDnrRulesForExtension(appCtx, extId, dnrRules)
                dnrRulesCache[extId] = dnrRules
            } else {
                getDnrFile(appCtx, extId).delete()
                dnrRulesCache.remove(extId)
            }
            localeCache[extId] = localeMap

            val installed = InstalledChromeExtension(
                id = extId,
                name = rawName.ifBlank { extId },
                version = version,
                description = rawDesc,
                manifestVersion = manifestVersion,
                enabled = true,
                sourceLabel = sourceLabel,
                installUrl = installUrl,
                installedAtMs = System.currentTimeMillis(),
                installDirName = extId,
                iconRelPath = iconRelPath,
                popupRelPath = popupRelPath,
                optionsRelPath = optionsRelPath,
                backgroundScriptPath = bgWorker,
                backgroundModule = bgModule,
                backgroundScripts = bgScripts,
                backgroundPagePath = bgPage,
                defaultLocale = defaultLocale,
                permissions = permissions,
                hostPermissions = hostPermissions,
                optionalPermissions = optionalPermissions,
                contentScripts = contentScripts,
                webAccessibleResources = webAccessible,
                dnrRuleCount = dnrRules.size,
                compatibility = compat,
                unsupportedApis = unsupportedApis,
                compatibilitySummary = compatSummary,
                rawManifestJson = manifestText
            )

            synchronized(registryLock) {
                val updated = cachedExtensions.filterNot { it.id == extId } + installed
                saveRegistryToDisk(appCtx, updated)
                cachedExtensions = updated
                _extensionsFlow.value = updated
            }
            Result.success(installed)
        } catch (t: Throwable) {
            runCatching { stageDir.deleteRecursively() }
            Result.failure(t)
        }
    }

    fun setExtensionEnabled(context: Context, extId: String, enabled: Boolean) {
        val appCtx = context.applicationContext
        ensureInitialized(appCtx)
        synchronized(registryLock) {
            val updated = cachedExtensions.map { ext ->
                if (ext.id == extId) ext.copy(enabled = enabled) else ext
            }
            saveRegistryToDisk(appCtx, updated)
            cachedExtensions = updated
            _extensionsFlow.value = updated
            if (enabled) {
                val ext = updated.firstOrNull { it.id == extId }
                if (ext != null && ext.dnrRuleCount > 0) {
                    loadDnrRulesForExtension(appCtx, extId)
                }
            } else {
                dnrRulesCache.remove(extId)
            }
        }
    }

    fun uninstallExtension(context: Context, extId: String) {
        val appCtx = context.applicationContext
        ensureInitialized(appCtx)
        synchronized(registryLock) {
            val target = cachedExtensions.firstOrNull { it.id == extId }
            val updated = cachedExtensions.filterNot { it.id == extId }
            saveRegistryToDisk(appCtx, updated)
            cachedExtensions = updated
            _extensionsFlow.value = updated
            dnrRulesCache.remove(extId)
            localeCache.remove(extId)
            runCatching { getExtensionDir(appCtx, target?.installDirName ?: extId).deleteRecursively() }
            runCatching { getDnrFile(appCtx, extId).delete() }
            runCatching { getStorageFile(appCtx, extId).delete() }
        }
    }

    fun clearExtensionStorage(context: Context, extId: String) {
        val appCtx = context.applicationContext
        synchronized(storageLock) {
            runCatching { getStorageFile(appCtx, extId).delete() }
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Request Interception: Virtual Extension Assets + Declarative Net Request Filtering
    // ---------------------------------------------------------------------------------------------

    fun maybeInterceptRequest(
        context: Context,
        reqUrl: String,
        pageUrl: String,
        resourceType: String
    ): WebResourceResponse? {
        if (reqUrl.isBlank()) return null
        val uri = runCatching { Uri.parse(reqUrl) }.getOrNull() ?: return null
        val host = uri.host?.lowercase(Locale.ROOT).orEmpty()

        // 1. Virtual Extension Origin: https://<extId>.kuro-ext.local/<asset>, legacy path, or chrome-extension://
        if (uri.scheme.equals("chrome-extension", ignoreCase = true) ||
            host == EXT_VIRTUAL_HOST ||
            host.endsWith(".$EXT_VIRTUAL_HOST")
        ) {
            return serveVirtualExtensionAsset(context.applicationContext, uri)
        }

        // 2. Evaluate active DNR rules across enabled extensions for real HTTP/HTTPS traffic
        if (uri.scheme.equals("http", true) || uri.scheme.equals("https", true)) {
            val exts = cachedExtensions
            if (exts.isEmpty()) return null
            val pageHost = runCatching { Uri.parse(pageUrl).host?.lowercase(Locale.ROOT).orEmpty() }.getOrDefault("")
            for (ext in exts) {
                if (!ext.enabled || ext.dnrRuleCount <= 0) continue
                val rules = dnrRulesCache[ext.id] ?: loadDnrRulesForExtension(context.applicationContext, ext.id)
                for (rule in rules) {
                    if (ChromeExtensionMatchMatcher.matchesDnrRule(rule, reqUrl, host, pageHost, resourceType)) {
                        if (rule.actionType == "block") {
                            val mime = if (resourceType == "script") "application/javascript" else "text/plain"
                            return WebResourceResponse(mime, "utf-8", ByteArrayInputStream(ByteArray(0)))
                        }
                    }
                }
            }
        }
        return null
    }

    private fun serveVirtualExtensionAsset(appCtx: Context, uri: Uri): WebResourceResponse {
        ensureInitialized(appCtx)
        val segments = uri.pathSegments.orEmpty()
        val isChromeScheme = uri.scheme.equals("chrome-extension", ignoreCase = true)
        val host = uri.host?.lowercase(Locale.ROOT).orEmpty()
        val extId: String
        val rawRelPath: String
        when {
            isChromeScheme -> {
                extId = host
                rawRelPath = segments.joinToString("/").trimStart('/')
            }
            host.endsWith(".$EXT_VIRTUAL_HOST") -> {
                extId = host.removeSuffix(".$EXT_VIRTUAL_HOST")
                rawRelPath = segments.joinToString("/").trimStart('/')
            }
            else -> {
                if (segments.isEmpty()) {
                    return emptyTextResponse(404, "Missing extension id")
                }
                extId = segments.first()
                rawRelPath = segments.drop(1).joinToString("/").trimStart('/')
            }
        }
        if (extId.isBlank()) {
            return emptyTextResponse(404, "Missing extension id")
        }
        if (extId == "_kuro_bg_host") {
            val framesHtml = buildString {
                cachedExtensions.filter { it.enabled && it.hasBackground }.forEach { bgExt ->
                    append("<iframe data-ext-id=\"${bgExt.id}\" src=\"${getBackgroundRunnerUrl(bgExt.id)}\"></iframe>\n")
                }
            }
            val html = """
                <!doctype html>
                <html>
                <head>
                  <meta charset="utf-8" />
                  <script>
                    window.__kuroDispatchExtMessage = function(targetExtId, fromCtx, msgJson, msgId) {
                      var f = document.querySelector('iframe[data-ext-id="' + targetExtId + '"]');
                      try {
                        if (f && f.contentWindow && f.contentWindow.__kuroDispatchExtMessage) {
                          f.contentWindow.__kuroDispatchExtMessage(targetExtId, fromCtx, msgJson, msgId);
                        }
                      } catch(_){}
                    };
                    window.__kuroDispatchStorageChanged = function(targetExtId, area, changesJson) {
                      var f = document.querySelector('iframe[data-ext-id="' + targetExtId + '"]');
                      try {
                        if (f && f.contentWindow && f.contentWindow.__kuroDispatchStorageChanged) {
                          f.contentWindow.__kuroDispatchStorageChanged(targetExtId, area, changesJson);
                        }
                      } catch(_){}
                    };
                  </script>
                </head>
                <body>$framesHtml</body>
                </html>
            """.trimIndent()
            return WebResourceResponse(
                "text/html",
                "utf-8",
                200,
                "OK",
                virtualCorsHeaders(),
                ByteArrayInputStream(html.toByteArray(Charsets.UTF_8))
            )
        }
        val ext = cachedExtensions.firstOrNull { it.id.equals(extId, ignoreCase = true) }
            ?: return emptyTextResponse(404, "Unknown extension")

        val relPath = Uri.decode(rawRelPath.substringBefore('?').substringBefore('#')).trimStart('/')
        if (relPath == "_kuro_shim.js") {
            val ctxKind = uri.getQueryParameter("ctx")?.takeIf { it in setOf("popup", "options", "background", "content_script") }
                ?: "popup"
            val shimCode = buildChromeApiShimJs(appCtx, ext, ctxKind)
            return WebResourceResponse(
                "application/javascript",
                "utf-8",
                200,
                "OK",
                virtualCorsHeaders(),
                ByteArrayInputStream(shimCode.toByteArray(Charsets.UTF_8))
            )
        }
        if (relPath == "_kuro_background.html") {
            val html = buildBackgroundHostHtml(appCtx, ext)
            return WebResourceResponse(
                "text/html",
                "utf-8",
                200,
                "OK",
                virtualCorsHeaders(),
                ByteArrayInputStream(html.toByteArray(Charsets.UTF_8))
            )
        }

        val extDir = getExtensionDir(appCtx, ext.installDirName)
        val candidatePaths = buildList {
            if (relPath.isNotBlank()) {
                add(relPath)
                add(relPath.trimEnd('/') + "/index.html")
            } else {
                if (ext.popupRelPath.isNotBlank()) add(ext.popupRelPath.substringBefore('?').substringBefore('#').trimStart('/'))
                if (ext.optionsRelPath.isNotBlank()) add(ext.optionsRelPath.substringBefore('?').substringBefore('#').trimStart('/'))
                add("popup.html")
                add("index.html")
            }
        }.distinct()
        var resolvedRel = relPath
        var targetFile: File? = null
        for (cand in candidatePaths) {
            val f = resolveSafeFile(extDir, cand)
            if (f != null) {
                targetFile = f
                resolvedRel = cand
                break
            }
        }
        if (targetFile == null) {
            return emptyTextResponse(404, "Asset not found: $relPath")
        }

        val mime = guessMimeType(targetFile.name)
        val isHtmlPage = resolvedRel.endsWith(".html", ignoreCase = true) ||
            resolvedRel.endsWith(".htm", ignoreCase = true) ||
            mime == "text/html"

        if (isHtmlPage) {
            val rawHtml = runCatching { targetFile.readText(Charsets.UTF_8) }.getOrNull()
                ?: return emptyTextResponse(404, "Unreadable HTML")
            val contextType = if (ext.optionsRelPath.isNotBlank() &&
                resolvedRel.equals(ext.optionsRelPath.substringBefore('?').substringBefore('#').trimStart('/'), ignoreCase = true)
            ) {
                "options"
            } else {
                "popup"
            }
            val cleanedHtml = sanitizeAndRewriteExtensionHtml(rawHtml, ext.id)
            val shimTag = "<script src=\"/_kuro_shim.js?ctx=$contextType\"></script>"
            val injectedHtml = injectScriptIntoHtmlHead(cleanedHtml, shimTag)
            return WebResourceResponse(
                "text/html",
                "utf-8",
                200,
                "OK",
                virtualCorsHeaders(),
                ByteArrayInputStream(injectedHtml.toByteArray(Charsets.UTF_8))
            )
        }

        if (mime == "application/javascript" || mime == "text/css" || mime == "application/json") {
            val rawText = runCatching { targetFile.readText(Charsets.UTF_8) }.getOrNull()
                ?: return emptyTextResponse(404, "Unreadable asset")
            val rewritten = rewriteChromeExtensionUrls(rawText, ext.id)
            return WebResourceResponse(
                mime,
                "utf-8",
                200,
                "OK",
                virtualCorsHeaders(),
                ByteArrayInputStream(rewritten.toByteArray(Charsets.UTF_8))
            )
        }

        val bytes = runCatching { targetFile.readBytes() }.getOrNull()
            ?: return emptyTextResponse(404, "Unreadable asset")
        val encoding = if (mime.startsWith("text/") || mime.contains("javascript") || mime.contains("json") || mime.contains("svg")) {
            "utf-8"
        } else {
            null
        }
        return WebResourceResponse(
            mime,
            encoding,
            200,
            "OK",
            virtualCorsHeaders(),
            ByteArrayInputStream(bytes)
        )
    }

    private fun rewriteChromeExtensionUrls(text: String, defaultExtId: String): String {
        if (!text.contains("chrome-extension://", ignoreCase = true)) return text
        return text.replace(Regex("chrome-extension://([a-p]{32}|__MSG_@@extension_id__|[^/\"'`\\s)]+)/", RegexOption.IGNORE_CASE)) { m ->
            val captured = m.groupValues.getOrNull(1).orEmpty()
            val resolvedId = if (captured.length == 32 && captured.all { it in 'a'..'p' || it in 'A'..'P' }) {
                captured.lowercase(Locale.ROOT)
            } else {
                defaultExtId.lowercase(Locale.ROOT)
            }
            "https://$resolvedId.$EXT_VIRTUAL_HOST/"
        }
    }

    private fun sanitizeAndRewriteExtensionHtml(rawHtml: String, extId: String): String {
        var html = rewriteChromeExtensionUrls(rawHtml, extId)
        // Strip extension CSP meta tags that block virtual shim or inline UI scripts
        html = html.replace(
            Regex("<meta[^>]*http-equiv\\s*=\\s*[\"']?Content-Security-Policy[\"']?[^>]*>", RegexOption.IGNORE_CASE),
            ""
        )
        // Ensure a mobile-friendly viewport if the popup omitted one
        if (!html.contains("name=\"viewport\"", ignoreCase = true) && !html.contains("name='viewport'", ignoreCase = true)) {
            html = injectScriptIntoHtmlHead(html, "<meta name=\"viewport\" content=\"width=device-width, initial-scale=1.0\" />")
        }
        return html
    }

    private fun virtualCorsHeaders(): Map<String, String> = mapOf(
        "Access-Control-Allow-Origin" to "*",
        "Access-Control-Allow-Methods" to "GET, POST, OPTIONS",
        "Access-Control-Allow-Headers" to "*",
        "Cache-Control" to "no-cache"
    )

    private fun emptyTextResponse(code: Int, reason: String): WebResourceResponse {
        return WebResourceResponse("text/plain", "utf-8", code, reason, virtualCorsHeaders(), ByteArrayInputStream(ByteArray(0)))
    }

    private fun injectScriptIntoHtmlHead(html: String, scriptTag: String): String {
        val headRegex = Regex("<head[^>]*>", RegexOption.IGNORE_CASE)
        val match = headRegex.find(html)
        if (match != null) {
            val idx = match.range.last + 1
            return html.substring(0, idx) + "\n" + scriptTag + "\n" + html.substring(idx)
        }
        val htmlRegex = Regex("<html[^>]*>", RegexOption.IGNORE_CASE)
        val hMatch = htmlRegex.find(html)
        if (hMatch != null) {
            val idx = hMatch.range.last + 1
            return html.substring(0, idx) + "\n<head>$scriptTag</head>\n" + html.substring(idx)
        }
        return scriptTag + "\n" + html
    }

    // ---------------------------------------------------------------------------------------------
    // Content Script & CSS Injection for Web Pages
    // ---------------------------------------------------------------------------------------------

    fun buildPageInjectionJs(
        context: Context,
        pageUrl: String?,
        targetRunAtPhases: Set<String>
    ): String? {
        if (pageUrl.isNullOrBlank()) return null
        if (isExtensionPageUrl(pageUrl)) return null
        if (!pageUrl.startsWith("http://", true) && !pageUrl.startsWith("https://", true)) return null
        val appCtx = context.applicationContext
        ensureInitialized(appCtx)
        val exts = cachedExtensions
        if (exts.isEmpty()) return null

        val blocks = mutableListOf<String>()
        for (ext in exts) {
            if (!ext.enabled || ext.contentScripts.isEmpty()) continue
            val extDir = getExtensionDir(appCtx, ext.installDirName)
            if (!extDir.isDirectory) continue

            val matchedRules = ext.contentScripts.withIndex().filter { (_, rule) ->
                rule.runAt.lowercase(Locale.ROOT) in targetRunAtPhases &&
                    ChromeExtensionMatchMatcher.matchesContentScript(rule, pageUrl)
            }
            if (matchedRules.isEmpty()) continue

            val shimJs = buildChromeApiShimJs(appCtx, ext, "content_script")
            val perExtSb = StringBuilder()
            perExtSb.append("(function(){\n")
            perExtSb.append("  var __kuroDoc = document;\n")
            perExtSb.append("  var __kuroMark = __kuroDoc.__kuroExtDone || (__kuroDoc.__kuroExtDone = {});\n")

            var hasRunnableCode = false
            for ((idx, rule) in matchedRules) {
                val guardKey = "${ext.id}:cs:$idx:${rule.runAt}"
                val cssPayload = buildCssPayload(extDir, rule.cssFiles)
                val jsPayload = buildJsPayload(extDir, rule.jsFiles)
                if (cssPayload.isBlank() && jsPayload.isBlank()) continue
                hasRunnableCode = true

                perExtSb.append("  if (!__kuroMark[${JSONObject.quote(guardKey)}]) {\n")
                perExtSb.append("    __kuroMark[${JSONObject.quote(guardKey)}] = true;\n")
                if (cssPayload.isNotBlank()) {
                    perExtSb.append(
                        """
                        try {
                          var __st = document.createElement('style');
                          __st.setAttribute('data-kuro-ext', ${JSONObject.quote(ext.id)});
                          __st.textContent = ${JSONObject.quote(cssPayload)};
                          (document.head || document.documentElement).appendChild(__st);
                        } catch(__e){}
                        """.trimIndent()
                    ).append('\n')
                }
                if (jsPayload.isNotBlank()) {
                    val isMainWorld = rule.world.equals("MAIN", ignoreCase = true)
                    if (isMainWorld) {
                        perExtSb.append("    try {\n")
                        perExtSb.append(jsPayload).append('\n')
                        perExtSb.append("    } catch(__extErr){ console.warn('[KuroExt:${ext.id}]', __extErr); }\n")
                    } else {
                        perExtSb.append("    (function(chrome, browser){\n")
                        perExtSb.append("      try {\n")
                        perExtSb.append(jsPayload).append('\n')
                        perExtSb.append("      } catch(__extErr){ console.warn('[KuroExt:${ext.id}]', __extErr); }\n")
                        perExtSb.append("    })(__kuroExtApi, __kuroExtApi);\n")
                    }
                }
                perExtSb.append("  }\n")
            }

            if (hasRunnableCode && perExtSb.length <= 1_536_000) {
                val wrapped = """
                    (function(){
                      var __kuroExtApi = (function(){
                        $shimJs
                        return window.__kuroExtApis[${JSONObject.quote(ext.id)}];
                      })();
                      ${perExtSb}
                    })();
                """.trimIndent()
                blocks += wrapped
            }
        }
        return if (blocks.isEmpty()) null else blocks.joinToString("\n")
    }

    private fun buildCssPayload(extDir: File, cssFiles: List<String>): String {
        if (cssFiles.isEmpty()) return ""
        val maxFileBytes = 512L * 1024L
        val maxTotalChars = 512_000
        return buildString {
            cssFiles.forEach { rel ->
                if (length >= maxTotalChars) return@forEach
                val f = resolveSafeFile(extDir, rel) ?: return@forEach
                if (!f.isFile || f.length() > maxFileBytes) return@forEach
                val css = runCatching { f.readText(Charsets.UTF_8) }.getOrNull() ?: return@forEach
                if (length + css.length <= maxTotalChars) {
                    append(css).append('\n')
                }
            }
        }
    }

    private fun buildJsPayload(extDir: File, jsFiles: List<String>): String {
        if (jsFiles.isEmpty()) return ""
        val maxFileBytes = 1024L * 1024L
        val maxTotalChars = 1_200_000
        return buildString {
            jsFiles.forEach { rel ->
                if (length >= maxTotalChars) return@forEach
                val f = resolveSafeFile(extDir, rel) ?: return@forEach
                if (!f.isFile || f.length() > maxFileBytes) return@forEach
                val js = runCatching { f.readText(Charsets.UTF_8) }.getOrNull() ?: return@forEach
                if (length + js.length <= maxTotalChars) {
                    append("// --- ").append(rel).append(" ---\n")
                    append(js).append("\n;\n")
                }
            }
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Chrome / WebExtension JS Compatibility Shim & Background Host
    // ---------------------------------------------------------------------------------------------

    private fun buildBackgroundHostHtml(appCtx: Context, ext: InstalledChromeExtension): String {
        val bodyScripts = buildString {
            when {
                ext.backgroundPagePath.isNotBlank() -> {
                    val f = resolveSafeFile(getExtensionDir(appCtx, ext.installDirName), ext.backgroundPagePath)
                    val html = f?.let { runCatching { it.readText(Charsets.UTF_8) }.getOrNull() }.orEmpty()
                    if (html.isNotBlank()) {
                        val cleaned = sanitizeAndRewriteExtensionHtml(html, ext.id)
                        return injectScriptIntoHtmlHead(cleaned, "<script src=\"/_kuro_shim.js?ctx=background\"></script>")
                    }
                }
                ext.backgroundScriptPath.isNotBlank() -> {
                    val url = getExtensionPageUrl(ext.id, ext.backgroundScriptPath)
                    val typeAttr = if (ext.backgroundModule) " type=\"module\"" else ""
                    append("<script$typeAttr src=\"$url\"></script>")
                }
                ext.backgroundScripts.isNotEmpty() -> {
                    ext.backgroundScripts.forEach { rel ->
                        val url = getExtensionPageUrl(ext.id, rel)
                        append("<script src=\"$url\"></script>\n")
                    }
                }
            }
        }
        return """
            <!doctype html>
            <html>
            <head>
              <meta charset="utf-8" />
              <script src="/_kuro_shim.js?ctx=background"></script>
              <script>
                window.self = window;
                window.clients = window.clients || { matchAll: function(){ return Promise.resolve([]); }, openWindow: function(u){ return Promise.resolve(null); } };
                window.importScripts = function() {
                  for (var i = 0; i < arguments.length; i++) {
                    try {
                      var xhr = new XMLHttpRequest();
                      var src = String(arguments[i] || '');
                      if (src.indexOf('://') === -1) {
                        src = ${JSONObject.quote(getExtensionPageUrl(ext.id, ""))} + src.replace(/^\/+/, '');
                      }
                      xhr.open('GET', src, false);
                      xhr.send(null);
                      if (xhr.status >= 200 && xhr.status < 300) {
                        (0, eval)(xhr.responseText);
                      }
                    } catch(e) { console.warn('importScripts failed', e); }
                  }
                };
              </script>
            </head>
            <body>
              $bodyScripts
            </body>
            </html>
        """.trimIndent()
    }

    private fun buildChromeApiShimJs(
        appCtx: Context,
        ext: InstalledChromeExtension,
        contextKind: String
    ): String {
        val locales = localeCache[ext.id] ?: loadBestLocaleMessages(getExtensionDir(appCtx, ext.installDirName), ext.defaultLocale).also {
            localeCache[ext.id] = it
        }
        val localesJson = JSONObject(locales).toString()
        val manifestJson = runCatching {
            JSONObject(ext.rawManifestJson.ifBlank { "{}" }).toString()
        }.getOrDefault("{}")
        val extBaseUrl = "https://${ext.id.lowercase(Locale.ROOT)}.$EXT_VIRTUAL_HOST/"
        val uiLang = Locale.getDefault().toLanguageTag()

        return """
            (function(){
              var EXT_ID = ${JSONObject.quote(ext.id)};
              var EXT_BASE = ${JSONObject.quote(extBaseUrl)};
              var CTX_KIND = ${JSONObject.quote(contextKind)};
              var MANIFEST = $manifestJson;
              var LOCALES = $localesJson;
              var BRIDGE = window.${JS_BRIDGE_NAME} || null;

              window.__kuroExtApis = window.__kuroExtApis || {};
              window.__kuroExtMsgListeners = window.__kuroExtMsgListeners || {};
              window.__kuroExtStorageListeners = window.__kuroExtStorageListeners || {};
              window.__kuroExtReplyCallbacks = window.__kuroExtReplyCallbacks || {};

              if (!window.__kuroDispatchExtMessage) {
                window.__kuroDispatchExtMessage = function(targetExtId, fromCtx, msgJson, msgId) {
                  var list = (window.__kuroExtMsgListeners[targetExtId] || []).slice();
                  if (list.length === 0) return;
                  var parsedMsg = null;
                  try { parsedMsg = JSON.parse(msgJson); } catch(_) { parsedMsg = msgJson; }
                  var sender = { id: targetExtId, url: String(location.href || ''), origin: String(location.origin || ''), context: fromCtx, tab: { id: 1, active: true, url: String(location.href || ''), title: String(document.title || '') } };
                  var replied = false;
                  function sendResponse(resp) {
                    if (replied || !msgId || !BRIDGE) return;
                    replied = true;
                    try { BRIDGE.sendRuntimeReply(targetExtId, msgId, JSON.stringify(resp === undefined ? null : resp)); } catch(_){}
                  }
                  for (var i = 0; i < list.length; i++) {
                    try {
                      var res = list[i](parsedMsg, sender, sendResponse);
                      if (res && typeof res.then === 'function') {
                        res.then(function(v){ sendResponse(v); }).catch(function(){});
                      }
                    } catch(e) { console.warn('[KuroExtMsg]', e); }
                  }
                };
              }

              if (!window.__kuroDeliverExtReply) {
                window.__kuroDeliverExtReply = function(msgId, respJson) {
                  var cb = window.__kuroExtReplyCallbacks[msgId];
                  if (!cb) return;
                  delete window.__kuroExtReplyCallbacks[msgId];
                  try {
                    var v = respJson ? JSON.parse(respJson) : undefined;
                    cb(v);
                  } catch(_) { cb(undefined); }
                };
              }

              if (!window.__kuroDispatchStorageChanged) {
                window.__kuroDispatchStorageChanged = function(targetExtId, area, changesJson) {
                  var list = (window.__kuroExtStorageListeners[targetExtId] || []).slice();
                  if (list.length === 0) return;
                  var changes = {};
                  try { changes = JSON.parse(changesJson || '{}'); } catch(_){}
                  for (var i = 0; i < list.length; i++) {
                    try { list[i](changes, area); } catch(_){}
                  }
                };
              }

              function makeEvent(storeMap) {
                var arr = storeMap[EXT_ID] || (storeMap[EXT_ID] = []);
                return {
                  addListener: function(fn){ if (typeof fn === 'function' && arr.indexOf(fn) === -1) arr.push(fn); },
                  removeListener: function(fn){ var i = arr.indexOf(fn); if (i !== -1) arr.splice(i, 1); },
                  hasListener: function(fn){ return arr.indexOf(fn) !== -1; },
                  hasListeners: function(){ return arr.length > 0; }
                };
              }

              function makeNoopEvent() {
                var arr = [];
                return {
                  addListener: function(fn){ if (typeof fn === 'function') arr.push(fn); },
                  removeListener: function(fn){ var i = arr.indexOf(fn); if (i !== -1) arr.splice(i, 1); },
                  hasListener: function(fn){ return arr.indexOf(fn) !== -1; },
                  hasListeners: function(){ return arr.length > 0; }
                };
              }

              function wrapAsync(fn, cb) {
                var p = new Promise(function(resolve){
                  try { resolve(fn()); } catch(e){ console.warn('[KuroExtApi]', e); resolve(undefined); }
                });
                if (typeof cb === 'function') {
                  p.then(function(val){ try { cb(val); } catch(_){} });
                }
                return p;
              }

              function makeStorageArea(areaName) {
                return {
                  get: function(keys, cb) {
                    if (typeof keys === 'function') { cb = keys; keys = null; }
                    return wrapAsync(function(){
                      if (!BRIDGE) return {};
                      var raw = BRIDGE.storageGet(EXT_ID, areaName, keys == null ? '' : JSON.stringify(keys));
                      return JSON.parse(raw || '{}');
                    }, cb);
                  },
                  set: function(items, cb) {
                    return wrapAsync(function(){
                      if (BRIDGE && items) {
                        BRIDGE.storageSet(EXT_ID, areaName, JSON.stringify(items));
                      }
                      return undefined;
                    }, cb);
                  },
                  remove: function(keys, cb) {
                    return wrapAsync(function(){
                      if (BRIDGE && keys != null) {
                        BRIDGE.storageRemove(EXT_ID, areaName, JSON.stringify(Array.isArray(keys) ? keys : [keys]));
                      }
                      return undefined;
                    }, cb);
                  },
                  clear: function(cb) {
                    return wrapAsync(function(){
                      if (BRIDGE) BRIDGE.storageClear(EXT_ID, areaName);
                      return undefined;
                    }, cb);
                  },
                  getBytesInUse: function(keys, cb) {
                    if (typeof keys === 'function') { cb = keys; }
                    return wrapAsync(function(){ return 0; }, cb);
                  }
                };
              }

              var onMsgEvent = makeEvent(window.__kuroExtMsgListeners);
              var storageChangedEvent = makeEvent(window.__kuroExtStorageListeners);

              var api = {
                runtime: {
                  id: EXT_ID,
                  lastError: null,
                  getManifest: function(){ return MANIFEST; },
                  getURL: function(path){ return EXT_BASE + String(path || '').replace(/^\/+/, ''); },
                  getPlatformInfo: function(cb){ return wrapAsync(function(){ return { os: 'android', arch: 'arm', nacl_arch: 'arm' }; }, cb); },
                  sendMessage: function(extIdOrMsg, msgOrOpts, optsOrCb, maybeCb) {
                    var targetId = EXT_ID;
                    var msg = extIdOrMsg;
                    var cb = null;
                    if (typeof extIdOrMsg === 'string' && msgOrOpts !== undefined && typeof msgOrOpts !== 'function') {
                      targetId = extIdOrMsg;
                      msg = msgOrOpts;
                      cb = typeof optsOrCb === 'function' ? optsOrCb : (typeof maybeCb === 'function' ? maybeCb : null);
                    } else if (typeof msgOrOpts === 'function') {
                      cb = msgOrOpts;
                    } else if (typeof optsOrCb === 'function') {
                      cb = optsOrCb;
                    }
                    var p = new Promise(function(resolve){
                      var done = false;
                      var mid = EXT_ID + '_' + Date.now() + '_' + Math.floor(Math.random() * 1000000);
                      window.__kuroExtReplyCallbacks[mid] = function(resp){
                        if (done) return;
                        done = true;
                        resolve(resp);
                      };
                      setTimeout(function(){
                        if (!done) {
                          done = true;
                          delete window.__kuroExtReplyCallbacks[mid];
                          resolve(undefined);
                        }
                      }, 1500);
                      try {
                        if (BRIDGE) {
                          BRIDGE.sendRuntimeMessage(targetId, CTX_KIND, JSON.stringify(msg === undefined ? null : msg), mid);
                        } else {
                          resolve(undefined);
                        }
                      } catch(_){ resolve(undefined); }
                    });
                    if (typeof cb === 'function') p.then(function(r){ try{ cb(r); }catch(_){} });
                    return p;
                  },
                  connect: function(nameOrInfo) {
                    return {
                      name: (nameOrInfo && nameOrInfo.name) || '',
                      postMessage: function(){},
                      disconnect: function(){},
                      onMessage: makeNoopEvent(),
                      onDisconnect: makeNoopEvent()
                    };
                  },
                  openOptionsPage: function(cb) {
                    return wrapAsync(function(){
                      var opt = (MANIFEST.options_ui && MANIFEST.options_ui.page) || MANIFEST.options_page || '';
                      if (opt && BRIDGE) BRIDGE.openExtensionOptions(EXT_ID);
                      return undefined;
                    }, cb);
                  },
                  setUninstallURL: function(u, cb){ return wrapAsync(function(){ return undefined; }, cb); },
                  onMessage: onMsgEvent,
                  onConnect: makeNoopEvent(),
                  onInstalled: makeNoopEvent(),
                  onStartup: makeNoopEvent()
                },
                storage: {
                  local: makeStorageArea('local'),
                  sync: makeStorageArea('sync'),
                  session: makeStorageArea('session'),
                  managed: makeStorageArea('sync'),
                  onChanged: storageChangedEvent
                },
                i18n: {
                  getMessage: function(key, subs) {
                    var val = LOCALES[key];
                    if (!val) return '';
                    if (subs !== undefined) {
                      var arr = Array.isArray(subs) ? subs : [subs];
                      arr.forEach(function(sv, idx){
                        val = val.replace(new RegExp('\\$' + (idx + 1), 'g'), String(sv));
                      });
                    }
                    return val;
                  },
                  getUILanguage: function(){ return ${JSONObject.quote(uiLang)}; },
                  getAcceptLanguages: function(cb){ return wrapAsync(function(){ return [${JSONObject.quote(uiLang)}, 'es', 'en']; }, cb); }
                },
                tabs: {
                  query: function(queryInfo, cb) {
                    return wrapAsync(function(){
                      if (BRIDGE) {
                        var raw = BRIDGE.getActiveTabJson();
                        var t = JSON.parse(raw || '{}');
                        return t.url ? [t] : [{ id: 1, index: 0, windowId: 1, active: true, url: String(location.href || ''), title: String(document.title || '') }];
                      }
                      return [{ id: 1, index: 0, windowId: 1, active: true, url: String(location.href || ''), title: String(document.title || '') }];
                    }, cb);
                  },
                  getCurrent: function(cb) {
                    return wrapAsync(function(){
                      return { id: 1, index: 0, windowId: 1, active: true, url: String(location.href || ''), title: String(document.title || '') };
                    }, cb);
                  },
                  create: function(props, cb) {
                    return wrapAsync(function(){
                      var u = (props && props.url) || '';
                      if (u && u.indexOf('://') === -1) u = EXT_BASE + u.replace(/^\/+/, '');
                      if (u && BRIDGE) BRIDGE.openTab(u);
                      return { id: Date.now() % 100000, url: u, active: true };
                    }, cb);
                  },
                  update: function(tabId, props, cb) {
                    if (typeof tabId === 'object') { cb = props; props = tabId; }
                    return wrapAsync(function(){
                      if (props && props.url && BRIDGE) BRIDGE.navigateActiveTab(String(props.url));
                      return { id: 1, url: (props && props.url) || '' };
                    }, cb);
                  },
                  reload: function(tabId, cb) {
                    return wrapAsync(function(){ if (BRIDGE) BRIDGE.reloadActiveTab(); }, cb);
                  },
                  sendMessage: function(tabId, msg, optsOrCb, maybeCb) {
                    var cb = typeof optsOrCb === 'function' ? optsOrCb : (typeof maybeCb === 'function' ? maybeCb : null);
                    var p = new Promise(function(resolve){
                      var done = false;
                      var mid = EXT_ID + '_tab_' + Date.now() + '_' + Math.floor(Math.random() * 100000);
                      window.__kuroExtReplyCallbacks[mid] = function(resp){
                        if (done) return;
                        done = true;
                        resolve(resp);
                      };
                      setTimeout(function(){
                        if (!done) {
                          done = true;
                          delete window.__kuroExtReplyCallbacks[mid];
                          resolve(undefined);
                        }
                      }, 1500);
                      try {
                        if (BRIDGE) BRIDGE.sendTabMessage(EXT_ID, CTX_KIND, JSON.stringify(msg === undefined ? null : msg), mid);
                        else resolve(undefined);
                      } catch(_){ resolve(undefined); }
                    });
                    if (typeof cb === 'function') p.then(function(r){ try{ cb(r); }catch(_){} });
                    return p;
                  },
                  executeScript: function(tabIdOrDetails, detailsOrCb, maybeCb) {
                    var det = typeof tabIdOrDetails === 'object' ? tabIdOrDetails : detailsOrCb;
                    var cb = typeof detailsOrCb === 'function' ? detailsOrCb : (typeof maybeCb === 'function' ? maybeCb : null);
                    return wrapAsync(function(){
                      if (det && det.code && BRIDGE) BRIDGE.executeActiveTabScript(EXT_ID, String(det.code));
                      if (det && det.file && BRIDGE) BRIDGE.executeActiveTabFile(EXT_ID, String(det.file));
                      return [null];
                    }, cb);
                  },
                  insertCSS: function(tabIdOrDetails, detailsOrCb, maybeCb) {
                    var det = typeof tabIdOrDetails === 'object' ? tabIdOrDetails : detailsOrCb;
                    var cb = typeof detailsOrCb === 'function' ? detailsOrCb : (typeof maybeCb === 'function' ? maybeCb : null);
                    return wrapAsync(function(){
                      if (det && det.code && BRIDGE) BRIDGE.insertActiveTabCss(EXT_ID, String(det.code));
                      return undefined;
                    }, cb);
                  },
                  onUpdated: makeNoopEvent(),
                  onActivated: makeNoopEvent(),
                  onRemoved: makeNoopEvent(),
                  onCreated: makeNoopEvent()
                },
                scripting: {
                  executeScript: function(injection, cb) {
                    return wrapAsync(function(){
                      if (!injection || !BRIDGE) return [];
                      if (typeof injection.func === 'function') {
                        var argsJson = JSON.stringify(injection.args || []);
                        var code = '(' + injection.func.toString() + ').apply(null, ' + argsJson + ');';
                        BRIDGE.executeActiveTabScript(EXT_ID, code);
                      }
                      if (Array.isArray(injection.files)) {
                        injection.files.forEach(function(f){ BRIDGE.executeActiveTabFile(EXT_ID, String(f)); });
                      }
                      return [{ result: null }];
                    }, cb);
                  },
                  insertCSS: function(injection, cb) {
                    return wrapAsync(function(){
                      if (injection && injection.css && BRIDGE) BRIDGE.insertActiveTabCss(EXT_ID, String(injection.css));
                      return undefined;
                    }, cb);
                  },
                  removeCSS: function(injection, cb){ return wrapAsync(function(){ return undefined; }, cb); },
                  registerContentScripts: function(scripts, cb){ return wrapAsync(function(){ return undefined; }, cb); },
                  unregisterContentScripts: function(filter, cb){ return wrapAsync(function(){ return undefined; }, cb); }
                },
                extension: {
                  getURL: function(path){ return EXT_BASE + String(path || '').replace(/^\/+/, ''); },
                  getViews: function(){ return []; },
                  getBackgroundPage: function(){ return null; },
                  inIncognitoContext: false
                },
                action: {
                  setIcon: function(d, cb){ return wrapAsync(function(){}, cb); },
                  setBadgeText: function(d, cb){ return wrapAsync(function(){}, cb); },
                  setBadgeBackgroundColor: function(d, cb){ return wrapAsync(function(){}, cb); },
                  setTitle: function(d, cb){ return wrapAsync(function(){}, cb); },
                  onClicked: makeNoopEvent()
                },
                permissions: {
                  contains: function(p, cb){ return wrapAsync(function(){ return true; }, cb); },
                  request: function(p, cb){ return wrapAsync(function(){ return true; }, cb); },
                  getAll: function(cb){ return wrapAsync(function(){ return { permissions: MANIFEST.permissions || [], origins: MANIFEST.host_permissions || ['<all_urls>'] }; }, cb); },
                  remove: function(p, cb){ return wrapAsync(function(){ return true; }, cb); },
                  onAdded: makeNoopEvent(),
                  onRemoved: makeNoopEvent()
                },
                alarms: {
                  create: function(){},
                  clear: function(n, cb){ return wrapAsync(function(){ return true; }, cb); },
                  getAll: function(cb){ return wrapAsync(function(){ return []; }, cb); },
                  onAlarm: makeNoopEvent()
                },
                contextMenus: {
                  create: function(){ return 'menu_item'; },
                  update: function(id, u, cb){ return wrapAsync(function(){}, cb); },
                  remove: function(id, cb){ return wrapAsync(function(){}, cb); },
                  removeAll: function(cb){ return wrapAsync(function(){}, cb); },
                  onClicked: makeNoopEvent()
                },
                notifications: {
                  create: function(id, opts, cb){ return wrapAsync(function(){ return id || 'notif'; }, cb); },
                  clear: function(id, cb){ return wrapAsync(function(){ return true; }, cb); },
                  onClicked: makeNoopEvent(),
                  onClosed: makeNoopEvent()
                },
                declarativeNetRequest: {
                  updateDynamicRules: function(opts, cb){ return wrapAsync(function(){}, cb); },
                  updateEnabledRulesets: function(opts, cb){ return wrapAsync(function(){}, cb); },
                  getDynamicRules: function(cb){ return wrapAsync(function(){ return []; }, cb); },
                  getEnabledRulesets: function(cb){ return wrapAsync(function(){ return []; }, cb); }
                },
                webRequest: {
                  onBeforeRequest: makeNoopEvent(),
                  onBeforeSendHeaders: makeNoopEvent(),
                  onHeadersReceived: makeNoopEvent(),
                  onCompleted: makeNoopEvent()
                },
                webNavigation: {
                  onCommitted: makeNoopEvent(),
                  onCompleted: makeNoopEvent(),
                  onHistoryStateUpdated: makeNoopEvent()
                },
                windows: {
                  getCurrent: function(opts, cb){ if (typeof opts === 'function') cb = opts; return wrapAsync(function(){ return { id: 1, focused: true, type: 'normal' }; }, cb); },
                  getLastFocused: function(opts, cb){ if (typeof opts === 'function') cb = opts; return wrapAsync(function(){ return { id: 1, focused: true, type: 'normal' }; }, cb); },
                  create: function(info, cb){ return wrapAsync(function(){ if (info && info.url && BRIDGE) BRIDGE.openTab(String(info.url)); return { id: 2 }; }, cb); }
                },
                commands: { onCommand: makeNoopEvent(), getAll: function(cb){ return wrapAsync(function(){ return []; }, cb); } }
              };
              api.browserAction = api.action;

              window.__kuroExtApis[EXT_ID] = api;
              if (CTX_KIND === 'popup' || CTX_KIND === 'options' || CTX_KIND === 'background') {
                window.chrome = api;
                window.browser = api;
              }
            })();
        """.trimIndent()
    }

    fun createJavascriptBridge(
        context: Context,
        onOpenTab: (String) -> Unit,
        onNavigateActiveTab: (String) -> Unit,
        onReloadActiveTab: () -> Unit,
        onOpenExtensionOptions: (String) -> Unit
    ): Any {
        val appCtx = context.applicationContext
        return object {
            @JavascriptInterface
            fun storageGet(extId: String, area: String, keysJson: String): String {
                return readExtensionStorage(appCtx, extId, area, keysJson)
            }

            @JavascriptInterface
            fun storageSet(extId: String, area: String, itemsJson: String) {
                val changesJson = writeExtensionStorage(appCtx, extId, area, itemsJson)
                if (changesJson != "{}") {
                    broadcastStorageChange(extId, area, changesJson)
                }
            }

            @JavascriptInterface
            fun storageRemove(extId: String, area: String, keysArrayJson: String) {
                val changesJson = removeExtensionStorage(appCtx, extId, area, keysArrayJson)
                if (changesJson != "{}") {
                    broadcastStorageChange(extId, area, changesJson)
                }
            }

            @JavascriptInterface
            fun storageClear(extId: String, area: String) {
                val changesJson = clearExtensionStorageArea(appCtx, extId, area)
                if (changesJson != "{}") {
                    broadcastStorageChange(extId, area, changesJson)
                }
            }

            @JavascriptInterface
            fun sendRuntimeMessage(extId: String, fromCtx: String, messageJson: String, msgId: String) {
                val senderWv = when (fromCtx) {
                    "background" -> backgroundHostWebViewRef?.get()
                    "popup", "options" -> registeredPopups[extId]?.get()
                    else -> activeTabWebViewRef?.get()
                }
                if (senderWv != null && msgId.isNotBlank()) {
                    if (pendingReplies.size > 64) {
                        pendingReplies.entries.removeIf { it.value.first.get() == null }
                    }
                    pendingReplies[msgId] = WeakReference(senderWv) to extId
                }
                val dispatchJs = "window.__kuroDispatchExtMessage && window.__kuroDispatchExtMessage(" +
                    "${JSONObject.quote(extId)}, ${JSONObject.quote(fromCtx)}, ${JSONObject.quote(messageJson)}, ${JSONObject.quote(msgId)});"
                mainHandler.post {
                    if (fromCtx != "background") {
                        backgroundHostWebViewRef?.get()?.evaluateJavascript(dispatchJs, null)
                    }
                    if (fromCtx != "popup" && fromCtx != "options") {
                        registeredPopups[extId]?.get()?.evaluateJavascript(dispatchJs, null)
                    }
                    if (fromCtx != "content_script") {
                        activeTabWebViewRef?.get()?.evaluateJavascript(dispatchJs, null)
                    }
                }
            }

            @JavascriptInterface
            fun sendTabMessage(extId: String, fromCtx: String, messageJson: String, msgId: String) {
                val senderWv = if (fromCtx == "background") {
                    backgroundHostWebViewRef?.get()
                } else {
                    registeredPopups[extId]?.get()
                }
                if (senderWv != null && msgId.isNotBlank()) {
                    if (pendingReplies.size > 64) {
                        pendingReplies.entries.removeIf { it.value.first.get() == null }
                    }
                    pendingReplies[msgId] = WeakReference(senderWv) to extId
                }
                val dispatchJs = "window.__kuroDispatchExtMessage && window.__kuroDispatchExtMessage(" +
                    "${JSONObject.quote(extId)}, ${JSONObject.quote(fromCtx)}, ${JSONObject.quote(messageJson)}, ${JSONObject.quote(msgId)});"
                mainHandler.post {
                    activeTabWebViewRef?.get()?.evaluateJavascript(dispatchJs, null)
                }
            }

            @JavascriptInterface
            fun sendRuntimeReply(extId: String, msgId: String, respJson: String) {
                val target = pendingReplies.remove(msgId)?.first?.get() ?: return
                val js = "window.__kuroDeliverExtReply && window.__kuroDeliverExtReply(${JSONObject.quote(msgId)}, ${JSONObject.quote(respJson)});"
                mainHandler.post {
                    runCatching { target.evaluateJavascript(js, null) }
                }
            }

            @JavascriptInterface
            fun getActiveTabJson(): String {
                return runCatching {
                    var u = activeTabUrl
                    var t = activeTabTitle
                    if (u.isBlank()) {
                        val wv = activeTabWebViewRef?.get()
                        if (wv != null) {
                            if (Looper.myLooper() == Looper.getMainLooper()) {
                                val candidate = wv.url.orEmpty()
                                if (!isExtensionPageUrl(candidate)) {
                                    u = candidate
                                    t = wv.title.orEmpty()
                                }
                            } else {
                                val latch = java.util.concurrent.CountDownLatch(1)
                                mainHandler.post {
                                    try {
                                        val candidate = wv.url.orEmpty()
                                        if (!isExtensionPageUrl(candidate)) {
                                            u = candidate
                                            t = wv.title.orEmpty()
                                        }
                                    } finally {
                                        latch.countDown()
                                    }
                                }
                                latch.await(150L, TimeUnit.MILLISECONDS)
                            }
                        }
                    }
                    if (u.isBlank() || u.equals("about:blank", ignoreCase = true)) {
                        u = "https://kuro.browser/"
                        if (t.isBlank()) t = "Kuro Browser"
                    }
                    JSONObject().apply {
                        put("id", 1)
                        put("index", 0)
                        put("windowId", 1)
                        put("active", true)
                        put("highlighted", true)
                        put("status", "complete")
                        put("incognito", false)
                        put("url", u)
                        put("title", t)
                    }.toString()
                }.getOrDefault("{\"id\":1,\"index\":0,\"windowId\":1,\"active\":true,\"url\":\"https://kuro.browser/\",\"title\":\"Kuro Browser\"}")
            }

            @JavascriptInterface
            fun openTab(url: String) {
                val clean = url.trim()
                if (clean.startsWith("http://", true) || clean.startsWith("https://", true)) {
                    mainHandler.post { onOpenTab(clean) }
                }
            }

            @JavascriptInterface
            fun navigateActiveTab(url: String) {
                val clean = url.trim()
                if (clean.startsWith("http://", true) || clean.startsWith("https://", true)) {
                    mainHandler.post { onNavigateActiveTab(clean) }
                }
            }

            @JavascriptInterface
            fun reloadActiveTab() {
                mainHandler.post { onReloadActiveTab() }
            }

            @JavascriptInterface
            fun openExtensionOptions(extId: String) {
                mainHandler.post { onOpenExtensionOptions(extId) }
            }

            @JavascriptInterface
            fun executeActiveTabScript(extId: String, code: String) {
                val ext = cachedExtensions.firstOrNull { it.id == extId && it.enabled } ?: return
                val shim = buildChromeApiShimJs(appCtx, ext, "content_script")
                val wrapped = """
                    (function(){
                      $shim
                      var chrome = window.__kuroExtApis[${JSONObject.quote(extId)}];
                      var browser = chrome;
                      try { $code } catch(e) { console.warn('[KuroExtExec]', e); }
                    })();
                """.trimIndent()
                mainHandler.post {
                    activeTabWebViewRef?.get()?.evaluateJavascript(wrapped, null)
                }
            }

            @JavascriptInterface
            fun executeActiveTabFile(extId: String, relPath: String) {
                val ext = cachedExtensions.firstOrNull { it.id == extId && it.enabled } ?: return
                val f = resolveSafeFile(getExtensionDir(appCtx, ext.installDirName), relPath) ?: return
                val code = runCatching { f.readText(Charsets.UTF_8) }.getOrNull() ?: return
                executeActiveTabScript(extId, code)
            }

            @JavascriptInterface
            fun insertActiveTabCss(extId: String, css: String) {
                val js = """
                    (function(){
                      try {
                        var st = document.createElement('style');
                        st.setAttribute('data-kuro-ext-dyn', ${JSONObject.quote(extId)});
                        st.textContent = ${JSONObject.quote(css)};
                        (document.head || document.documentElement).appendChild(st);
                      } catch(_){}
                    })();
                """.trimIndent()
                mainHandler.post {
                    activeTabWebViewRef?.get()?.evaluateJavascript(js, null)
                }
            }
        }
    }

    private fun broadcastStorageChange(extId: String, area: String, changesJson: String) {
        val js = "window.__kuroDispatchStorageChanged && window.__kuroDispatchStorageChanged(" +
            "${JSONObject.quote(extId)}, ${JSONObject.quote(area)}, ${JSONObject.quote(changesJson)});"
        mainHandler.post {
            activeTabWebViewRef?.get()?.evaluateJavascript(js, null)
            registeredPopups[extId]?.get()?.evaluateJavascript(js, null)
            backgroundHostWebViewRef?.get()?.evaluateJavascript(js, null)
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Storage Operations (per-extension atomic JSON file)
    // ---------------------------------------------------------------------------------------------

    private fun readExtensionStorage(appCtx: Context, extId: String, area: String, keysJson: String): String {
        synchronized(storageLock) {
            val root = readStorageRootLocked(appCtx, extId)
            val areaObj = root.optJSONObject(area) ?: JSONObject()
            if (keysJson.isBlank() || keysJson == "null") {
                return areaObj.toString()
            }
            val out = JSONObject()
            val trimmed = keysJson.trim()
            when {
                trimmed.startsWith("\"") -> {
                    val key = JSONArray("[$trimmed]").optString(0)
                    if (areaObj.has(key)) out.put(key, areaObj.get(key))
                }
                trimmed.startsWith("[") -> {
                    val arr = runCatching { JSONArray(trimmed) }.getOrNull() ?: JSONArray()
                    for (i in 0 until arr.length()) {
                        val k = arr.optString(i)
                        if (k.isNotEmpty() && areaObj.has(k)) out.put(k, areaObj.get(k))
                    }
                }
                trimmed.startsWith("{") -> {
                    val defaults = runCatching { JSONObject(trimmed) }.getOrNull() ?: JSONObject()
                    val keys = defaults.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        out.put(k, if (areaObj.has(k)) areaObj.get(k) else defaults.get(k))
                    }
                }
            }
            return out.toString()
        }
    }

    private fun writeExtensionStorage(appCtx: Context, extId: String, area: String, itemsJson: String): String {
        synchronized(storageLock) {
            val items = runCatching { JSONObject(itemsJson) }.getOrNull() ?: return "{}"
            val root = readStorageRootLocked(appCtx, extId)
            val areaObj = root.optJSONObject(area) ?: JSONObject()
            val changes = JSONObject()
            val keys = items.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val newVal = items.get(k)
                val ch = JSONObject()
                if (areaObj.has(k)) ch.put("oldValue", areaObj.get(k))
                ch.put("newValue", newVal)
                changes.put(k, ch)
                areaObj.put(k, newVal)
            }
            root.put(area, areaObj)
            writeStorageRootLocked(appCtx, extId, root)
            return changes.toString()
        }
    }

    private fun removeExtensionStorage(appCtx: Context, extId: String, area: String, keysArrayJson: String): String {
        synchronized(storageLock) {
            val arr = runCatching { JSONArray(keysArrayJson) }.getOrNull() ?: return "{}"
            val root = readStorageRootLocked(appCtx, extId)
            val areaObj = root.optJSONObject(area) ?: return "{}"
            val changes = JSONObject()
            for (i in 0 until arr.length()) {
                val k = arr.optString(i)
                if (k.isNotEmpty() && areaObj.has(k)) {
                    val ch = JSONObject().put("oldValue", areaObj.get(k))
                    changes.put(k, ch)
                    areaObj.remove(k)
                }
            }
            root.put(area, areaObj)
            writeStorageRootLocked(appCtx, extId, root)
            return changes.toString()
        }
    }

    private fun clearExtensionStorageArea(appCtx: Context, extId: String, area: String): String {
        synchronized(storageLock) {
            val root = readStorageRootLocked(appCtx, extId)
            val areaObj = root.optJSONObject(area) ?: return "{}"
            val changes = JSONObject()
            val keys = areaObj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                changes.put(k, JSONObject().put("oldValue", areaObj.get(k)))
            }
            root.put(area, JSONObject())
            writeStorageRootLocked(appCtx, extId, root)
            return changes.toString()
        }
    }

    private fun readStorageRootLocked(appCtx: Context, extId: String): JSONObject {
        val f = getStorageFile(appCtx, extId)
        if (!f.isFile) return JSONObject()
        return runCatching { JSONObject(f.readText(Charsets.UTF_8)) }.getOrDefault(JSONObject())
    }

    private fun writeStorageRootLocked(appCtx: Context, extId: String, obj: JSONObject) {
        val f = getStorageFile(appCtx, extId)
        f.parentFile?.mkdirs()
        val tmp = File(f.parentFile, "${f.name}.tmp")
        FileOutputStream(tmp).use { it.write(obj.toString().toByteArray(Charsets.UTF_8)) }
        if (!tmp.renameTo(f)) {
            tmp.copyTo(f, overwrite = true)
            tmp.delete()
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Binary CRX2 / CRX3 & ZIP Unpacking
    // ---------------------------------------------------------------------------------------------

    private fun unwrapCrxOrZipToZipBytes(raw: ByteArray): ByteArray {
        if (raw.size >= 4 &&
            raw[0] == 'C'.code.toByte() &&
            raw[1] == 'r'.code.toByte() &&
            raw[2] == '2'.code.toByte() &&
            raw[3] == '4'.code.toByte()
        ) {
            if (raw.size < 16) throw IllegalStateException("Cabecera CRX truncada.")
            val version = readUint32LE(raw, 4)
            val expectedOffset: Long = when (version) {
                2L -> {
                    val pubLen = readUint32LE(raw, 8)
                    val sigLen = readUint32LE(raw, 12)
                    16L + pubLen + sigLen
                }
                3L -> {
                    val headerSize = readUint32LE(raw, 8)
                    12L + headerSize
                }
                else -> throw IllegalStateException("Versión CRX no soportada ($version).")
            }

            if (expectedOffset in 12L until (raw.size - 4).toLong()) {
                val off = expectedOffset.toInt()
                if (isZipMagicAt(raw, off)) {
                    return raw.copyOfRange(off, raw.size)
                }
            }

            // Fallback scan for ZIP local file signature within first 2 MB if header length varied
            val maxScan = minOf(raw.size - 4, 2 * 1024 * 1024)
            for (i in 12..maxScan) {
                if (isZipMagicAt(raw, i)) {
                    return raw.copyOfRange(i, raw.size)
                }
            }
            throw IllegalStateException("No se encontró el contenedor ZIP interno dentro del archivo CRX.")
        }

        if (raw.size >= 4 && isZipMagicAt(raw, 0)) {
            return raw
        }
        throw IllegalStateException("El archivo no tiene formato válido de extensión Chrome (.crx o .zip).")
    }

    private fun isZipMagicAt(bytes: ByteArray, offset: Int): Boolean {
        if (offset < 0 || offset + 4 > bytes.size) return false
        return bytes[offset] == 0x50.toByte() &&
            bytes[offset + 1] == 0x4B.toByte() &&
            ((bytes[offset + 2] == 0x03.toByte() && bytes[offset + 3] == 0x04.toByte()) ||
                (bytes[offset + 2] == 0x05.toByte() && bytes[offset + 3] == 0x06.toByte()))
    }

    private fun readUint32LE(b: ByteArray, offset: Int): Long {
        return (b[offset].toLong() and 0xFFL) or
            ((b[offset + 1].toLong() and 0xFFL) shl 8) or
            ((b[offset + 2].toLong() and 0xFFL) shl 16) or
            ((b[offset + 3].toLong() and 0xFFL) shl 24)
    }

    private fun unpackZipSafely(zipBytes: ByteArray, targetDir: File) {
        val canonicalRoot = targetDir.canonicalPath + File.separator
        var entryCount = 0
        var totalBytes = 0L
        val buffer = ByteArray(16 * 1024)

        ZipInputStream(ByteArrayInputStream(zipBytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                entryCount++
                if (entryCount > MAX_ARCHIVE_ENTRIES) {
                    throw IllegalStateException("La extensión supera el límite de $MAX_ARCHIVE_ENTRIES archivos.")
                }
                val entryName = entry.name.replace('\\', '/').trimStart('/')
                if (entryName.isNotEmpty()) {
                    val destFile = File(targetDir, entryName)
                    val destCanonical = destFile.canonicalPath
                    if (!destCanonical.startsWith(canonicalRoot)) {
                        throw SecurityException("Ruta inválida dentro del paquete (Zip Slip bloqueado): $entryName")
                    }
                    if (entry.isDirectory) {
                        destFile.mkdirs()
                    } else {
                        destFile.parentFile?.mkdirs()
                        FileOutputStream(destFile).use { fos ->
                            while (true) {
                                val n = zis.read(buffer)
                                if (n <= 0) break
                                totalBytes += n
                                if (totalBytes > MAX_UNPACKED_BYTES) {
                                    throw IllegalStateException("El contenido descomprimido supera el límite permitido.")
                                }
                                fos.write(buffer, 0, n)
                            }
                        }
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
    }

    private fun normalizeExtensionRoot(stageDir: File) {
        if (File(stageDir, "manifest.json").isFile) return
        val topDirs = stageDir.listFiles()?.filter { it.isDirectory && !it.name.startsWith("__MACOSX") }.orEmpty()
        if (topDirs.size == 1 && File(topDirs[0], "manifest.json").isFile) {
            val nested = topDirs[0]
            nested.listFiles()?.forEach { child ->
                val dest = File(stageDir, child.name)
                if (!child.renameTo(dest)) {
                    child.copyRecursively(dest, overwrite = true)
                    child.deleteRecursively()
                }
            }
            nested.deleteRecursively()
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Manifest / Locales / DNR Parsing & Compatibility Analysis
    // ---------------------------------------------------------------------------------------------

    private fun loadBestLocaleMessages(extDir: File, defaultLocale: String): Map<String, String> {
        val localesRoot = File(extDir, "_locales")
        if (!localesRoot.isDirectory) return emptyMap()

        val sysLang = Locale.getDefault().language.lowercase(Locale.ROOT)
        val sysTag = Locale.getDefault().toLanguageTag().replace('-', '_')
        val candidates = listOfNotNull(
            sysTag.takeIf { it.isNotBlank() },
            sysLang.takeIf { it.isNotBlank() },
            defaultLocale.takeIf { it.isNotBlank() },
            "es",
            "en",
            "en_US"
        ).distinct()

        val existingDirs = localesRoot.listFiles()?.filter { it.isDirectory }.orEmpty()
        var chosenFile: File? = null
        for (cand in candidates) {
            val dir = existingDirs.firstOrNull { it.name.equals(cand, ignoreCase = true) }
            val msgFile = dir?.let { File(it, "messages.json") }
            if (msgFile?.isFile == true) {
                chosenFile = msgFile
                break
            }
        }
        if (chosenFile == null) {
            chosenFile = existingDirs.firstNotNullOfOrNull { dir ->
                File(dir, "messages.json").takeIf { it.isFile }
            }
        }
        if (chosenFile == null) return emptyMap()

        return runCatching {
            val obj = JSONObject(chosenFile.readText(Charsets.UTF_8))
            val out = LinkedHashMap<String, String>(obj.length())
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val msg = obj.optJSONObject(k)?.optString("message", "").orEmpty()
                if (msg.isNotEmpty()) out[k] = msg
            }
            out
        }.getOrDefault(emptyMap())
    }

    private fun resolveI18nPlaceholder(raw: String, messages: Map<String, String>): String {
        if (!raw.contains("__MSG_")) return raw.trim()
        return MSG_PLACEHOLDER_REGEX.replace(raw) { m ->
            val key = m.groupValues[1]
            messages[key]
                ?: messages.entries.firstOrNull { it.key.equals(key, ignoreCase = true) }?.value
                ?: m.value
        }.trim()
    }

    private fun resolveManifestIconPath(manifest: JSONObject, extDir: File): String {
        val candidates = mutableListOf<String>()
        fun collectIconNode(node: Any?) {
            when (node) {
                is String -> if (node.isNotBlank()) candidates += node
                is JSONObject -> {
                    val ordered = node.keys().asSequence().toList()
                        .sortedByDescending { it.toIntOrNull() ?: 0 }
                    ordered.forEach { k ->
                        val v = node.optString(k)
                        if (v.isNotBlank()) candidates += v
                    }
                }
            }
        }
        collectIconNode(manifest.opt("icons"))
        collectIconNode(manifest.optJSONObject("action")?.opt("default_icon"))
        collectIconNode(manifest.optJSONObject("browser_action")?.opt("default_icon"))
        collectIconNode(manifest.optJSONObject("page_action")?.opt("default_icon"))
        return candidates.firstNotNullOfOrNull { rel ->
            val f = resolveSafeFile(extDir, rel)
            if (f != null && f.isFile) rel.trimStart('/') else null
        }.orEmpty()
    }

    private fun resolveManifestPopupPath(manifest: JSONObject, extDir: File): String {
        val raw = manifest.optJSONObject("action")?.optString("default_popup").orEmpty()
            .ifBlank { manifest.optJSONObject("browser_action")?.optString("default_popup").orEmpty() }
            .ifBlank { manifest.optJSONObject("page_action")?.optString("default_popup").orEmpty() }
            .trim()
        if (raw.isBlank()) return ""
        val clean = raw.substringBefore('?').substringBefore('#').trimStart('/')
        return if (resolveSafeFile(extDir, clean)?.isFile == true) raw.trimStart('/') else ""
    }

    private fun resolveManifestOptionsPath(manifest: JSONObject, extDir: File): String {
        val raw = manifest.optJSONObject("options_ui")?.optString("page").orEmpty()
            .ifBlank { manifest.optString("options_page", "") }
            .trim()
        if (raw.isBlank()) return ""
        val clean = raw.substringBefore('?').substringBefore('#').trimStart('/')
        return if (resolveSafeFile(extDir, clean)?.isFile == true) raw.trimStart('/') else ""
    }

    private data class BackgroundMeta(
        val workerPath: String,
        val isModule: Boolean,
        val scripts: List<String>,
        val pagePath: String
    )

    private fun resolveManifestBackground(manifest: JSONObject, extDir: File): BackgroundMeta {
        val bg = manifest.optJSONObject("background") ?: return BackgroundMeta("", false, emptyList(), "")
        val sw = bg.optString("service_worker", "").trim().trimStart('/')
        val isMod = bg.optString("type", "").equals("module", ignoreCase = true)
        val validSw = if (sw.isNotBlank() && resolveSafeFile(extDir, sw)?.isFile == true) sw else ""
        val scripts = parseStringList(bg.optJSONArray("scripts"))
            .map { it.trimStart('/') }
            .filter { resolveSafeFile(extDir, it)?.isFile == true }
        val page = bg.optString("page", "").trim().trimStart('/')
        val validPage = if (page.isNotBlank() && resolveSafeFile(extDir, page)?.isFile == true) page else ""
        return BackgroundMeta(validSw, isMod, scripts, validPage)
    }

    private fun parseContentScripts(arr: JSONArray?, extDir: File): List<ChromeContentScriptRule> {
        if (arr == null) return emptyList()
        val out = ArrayList<ChromeContentScriptRule>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val jsFiles = parseStringList(o.optJSONArray("js"))
                .map { it.trimStart('/') }
                .filter { resolveSafeFile(extDir, it)?.isFile == true }
            val cssFiles = parseStringList(o.optJSONArray("css"))
                .map { it.trimStart('/') }
                .filter { resolveSafeFile(extDir, it)?.isFile == true }
            val matches = parseStringList(o.optJSONArray("matches"))
            if (matches.isEmpty() || (jsFiles.isEmpty() && cssFiles.isEmpty())) continue
            out += ChromeContentScriptRule(
                matches = matches,
                excludeMatches = parseStringList(o.optJSONArray("exclude_matches")),
                includeGlobs = parseStringList(o.optJSONArray("include_globs")),
                excludeGlobs = parseStringList(o.optJSONArray("exclude_globs")),
                jsFiles = jsFiles,
                cssFiles = cssFiles,
                runAt = o.optString("run_at", "document_idle").ifBlank { "document_idle" },
                allFrames = o.optBoolean("all_frames", false),
                world = o.optString("world", "ISOLATED").ifBlank { "ISOLATED" }
            )
        }
        return out
    }

    private fun parseWebAccessibleResources(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        val out = mutableListOf<String>()
        for (i in 0 until arr.length()) {
            when (val item = arr.opt(i)) {
                is String -> if (item.isNotBlank()) out += item
                is JSONObject -> out += parseStringList(item.optJSONArray("resources"))
            }
        }
        return out.distinct()
    }

    private fun parseDeclarativeNetRequestRules(manifest: JSONObject, extDir: File): List<ChromeDnrRule> {
        val dnrObj = manifest.optJSONObject("declarative_net_request") ?: return emptyList()
        val resArr = dnrObj.optJSONArray("rule_resources") ?: return emptyList()
        val out = ArrayList<ChromeDnrRule>()

        for (i in 0 until resArr.length()) {
            val res = resArr.optJSONObject(i) ?: continue
            if (!res.optBoolean("enabled", true)) continue
            val relPath = res.optString("path", "").trim().trimStart('/')
            val ruleFile = resolveSafeFile(extDir, relPath) ?: continue
            if (!ruleFile.isFile || ruleFile.length() > 8L * 1024L * 1024L) continue

            val rulesArr = runCatching { JSONArray(ruleFile.readText(Charsets.UTF_8)) }.getOrNull() ?: continue
            for (j in 0 until rulesArr.length()) {
                if (out.size >= MAX_DNR_RULES_PER_EXT) break
                val r = rulesArr.optJSONObject(j) ?: continue
                val action = r.optJSONObject("action") ?: continue
                val actionType = action.optString("type", "").lowercase(Locale.ROOT)
                if (actionType != "block" && actionType != "redirect") continue
                val cond = r.optJSONObject("condition") ?: JSONObject()

                val rule = ChromeDnrRule(
                    id = r.optInt("id", out.size + 1),
                    priority = r.optInt("priority", 1),
                    actionType = actionType,
                    redirectUrl = action.optJSONObject("redirect")?.optString("url", "").orEmpty(),
                    urlFilter = cond.optString("urlFilter", ""),
                    regexFilter = cond.optString("regexFilter", ""),
                    requestDomains = parseStringList(cond.optJSONArray("requestDomains")),
                    excludedRequestDomains = parseStringList(cond.optJSONArray("excludedRequestDomains")),
                    initiatorDomains = parseStringList(cond.optJSONArray("initiatorDomains")),
                    excludedInitiatorDomains = parseStringList(cond.optJSONArray("excludedInitiatorDomains")),
                    resourceTypes = parseStringList(cond.optJSONArray("resourceTypes")),
                    isUrlFilterCaseSensitive = cond.optBoolean("isUrlFilterCaseSensitive", false)
                )
                if (rule.urlFilter.isNotBlank() ||
                    rule.regexFilter.isNotBlank() ||
                    rule.requestDomains.isNotEmpty()
                ) {
                    out += rule
                }
            }
            if (out.size >= MAX_DNR_RULES_PER_EXT) break
        }
        return out
    }

    private fun evaluateCompatibility(
        permissions: List<String>,
        contentScripts: List<ChromeContentScriptRule>,
        popupRelPath: String,
        optionsRelPath: String,
        dnrRuleCount: Int,
        hasBackground: Boolean
    ): Triple<ChromeExtensionCompatibility, List<String>, String> {
        val missing = permissions.mapNotNull { DESKTOP_ONLY_PERMISSIONS[it] }.distinct()
        val hasWebViewFeatures = contentScripts.isNotEmpty() || popupRelPath.isNotBlank() || optionsRelPath.isNotBlank() || dnrRuleCount > 0

        return when {
            missing.isEmpty() -> Triple(
                ChromeExtensionCompatibility.FULL,
                emptyList(),
                buildString {
                    append("Compatible en Kuro WebView")
                    if (contentScripts.isNotEmpty()) append(" · ${contentScripts.size} script(s) de contenido")
                    if (dnrRuleCount > 0) append(" · $dnrRuleCount regla(s) de red")
                    if (popupRelPath.isNotBlank()) append(" · Popup interactivo")
                }
            )
            hasWebViewFeatures -> Triple(
                ChromeExtensionCompatibility.PARTIAL,
                missing,
                "Ejecución parcial: scripts/UI activos en Kuro, pero algunas APIs nativas de Chrome escritorio (${missing.take(2).joinToString()}) no existen en Android WebView."
            )
            hasBackground -> Triple(
                ChromeExtensionCompatibility.LIMITED,
                missing,
                "Compatibilidad limitada: requiere APIs C++ de Chromium escritorio (${missing.joinToString()}) que Android WebView no expone."
            )
            else -> Triple(
                ChromeExtensionCompatibility.LIMITED,
                missing,
                "Compatibilidad limitada en Android WebView."
            )
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Filesystem & Registry Helpers
    // ---------------------------------------------------------------------------------------------

    private fun ensureDirectories(appCtx: Context) {
        getRootDir(appCtx).mkdirs()
        File(getRootDir(appCtx), INSTALLED_DIR_NAME).mkdirs()
        File(getRootDir(appCtx), STORAGE_DIR_NAME).mkdirs()
        File(getRootDir(appCtx), DNR_DIR_NAME).mkdirs()
    }

    private fun getRootDir(appCtx: Context): File = File(appCtx.filesDir, ROOT_DIR_NAME)

    private fun getExtensionDir(appCtx: Context, dirName: String): File =
        File(File(getRootDir(appCtx), INSTALLED_DIR_NAME), dirName)

    private fun getStorageFile(appCtx: Context, extId: String): File =
        File(File(getRootDir(appCtx), STORAGE_DIR_NAME), "$extId.json")

    private fun getDnrFile(appCtx: Context, extId: String): File =
        File(File(getRootDir(appCtx), DNR_DIR_NAME), "$extId.dnr.json")

    private fun getRegistryFile(appCtx: Context): File = File(getRootDir(appCtx), REGISTRY_FILE_NAME)

    private fun resolveSafeFile(baseDir: File, relPath: String): File? {
        val clean = relPath.trim().trimStart('/').replace('\\', '/')
        if (clean.isEmpty() || clean.contains('\u0000')) return null
        val rootCanon = runCatching { baseDir.canonicalPath }.getOrNull() ?: return null
        val target = File(baseDir, clean)
        val targetCanon = runCatching { target.canonicalPath }.getOrNull() ?: return null
        if (!targetCanon.startsWith(rootCanon + File.separator)) return null
        return target.takeIf { it.isFile }
    }

    private fun loadRegistryFromDisk(appCtx: Context): List<InstalledChromeExtension> {
        val f = getRegistryFile(appCtx)
        if (!f.isFile) return emptyList()
        return runCatching {
            val arr = JSONArray(f.readText(Charsets.UTF_8))
            val out = ArrayList<InstalledChromeExtension>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                ChromeExtensionJsonCodec.fromJson(obj)?.let { ext ->
                    if (getExtensionDir(appCtx, ext.installDirName).isDirectory) {
                        out += ext
                    }
                }
            }
            out
        }.getOrElse { err ->
            Log.w(TAG, "Failed loading extension registry", err)
            emptyList()
        }
    }

    private fun saveRegistryToDisk(appCtx: Context, items: List<InstalledChromeExtension>) {
        val arr = JSONArray()
        items.forEach { arr.put(ChromeExtensionJsonCodec.toJson(it)) }
        val f = getRegistryFile(appCtx)
        f.parentFile?.mkdirs()
        val tmp = File(f.parentFile, "${f.name}.tmp")
        FileOutputStream(tmp).use { it.write(arr.toString().toByteArray(Charsets.UTF_8)) }
        if (!tmp.renameTo(f)) {
            tmp.copyTo(f, overwrite = true)
            tmp.delete()
        }
    }

    private fun loadDnrRulesForExtension(appCtx: Context, extId: String): List<ChromeDnrRule> {
        dnrRulesCache[extId]?.let { return it }
        val f = getDnrFile(appCtx, extId)
        if (!f.isFile) {
            dnrRulesCache[extId] = emptyList()
            return emptyList()
        }
        val rules = ChromeExtensionJsonCodec.dnrRulesFromJsonString(runCatching { f.readText(Charsets.UTF_8) }.getOrDefault(""))
        dnrRulesCache[extId] = rules
        return rules
    }

    private fun saveDnrRulesForExtension(appCtx: Context, extId: String, rules: List<ChromeDnrRule>) {
        val f = getDnrFile(appCtx, extId)
        f.parentFile?.mkdirs()
        val json = ChromeExtensionJsonCodec.dnrRulesToJsonString(rules)
        FileOutputStream(f).use { it.write(json.toByteArray(Charsets.UTF_8)) }
    }

    private fun parseStringList(arr: JSONArray?): List<String> = ChromeExtensionJsonCodec.jsonArrayToStrings(arr)

    private fun generateStableExtensionId(name: String, manifestKey: String, version: String): String {
        val seed = manifestKey.ifBlank { "$name|$version|${System.nanoTime()}" }
        val digest = MessageDigest.getInstance("SHA-256").digest(seed.toByteArray(Charsets.UTF_8))
        // Convert first 16 bytes -> 32 chars in Chrome extension alphabet 'a'..'p'
        val sb = StringBuilder(32)
        for (i in 0 until 16) {
            val b = digest[i].toInt() and 0xFF
            sb.append(('a'.code + ((b ushr 4) and 0x0F)).toChar())
            sb.append(('a'.code + (b and 0x0F)).toChar())
        }
        return sb.toString()
    }

    private fun queryDisplayName(context: Context, uri: Uri): String {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0).orEmpty() else ""
            }.orEmpty()
        }.getOrDefault("")
    }

    private fun readBoundedStream(input: java.io.InputStream, maxBytes: Long): ByteArray {
        val baos = ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        var total = 0L
        while (true) {
            val n = input.read(buf)
            if (n <= 0) break
            total += n
            if (total > maxBytes) {
                throw IllegalStateException("El archivo supera el tamaño máximo permitido (${maxBytes / (1024 * 1024)} MB).")
            }
            baos.write(buf, 0, n)
        }
        return baos.toByteArray()
    }

    private fun guessMimeType(filename: String): String {
        val lower = filename.lowercase(Locale.ROOT)
        return when {
            lower.endsWith(".html") || lower.endsWith(".htm") -> "text/html"
            lower.endsWith(".js") || lower.endsWith(".mjs") -> "application/javascript"
            lower.endsWith(".css") -> "text/css"
            lower.endsWith(".json") -> "application/json"
            lower.endsWith(".svg") -> "image/svg+xml"
            lower.endsWith(".png") -> "image/png"
            lower.endsWith(".jpg") || lower.endsWith(".jpeg") -> "image/jpeg"
            lower.endsWith(".webp") -> "image/webp"
            lower.endsWith(".gif") -> "image/gif"
            lower.endsWith(".woff2") -> "font/woff2"
            lower.endsWith(".woff") -> "font/woff"
            lower.endsWith(".ttf") -> "font/ttf"
            lower.endsWith(".wasm") -> "application/wasm"
            else -> {
                val ext = lower.substringAfterLast('.', "")
                MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
            }
        }
    }
}
