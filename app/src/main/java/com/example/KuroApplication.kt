package com.example

import android.app.ActivityManager
import android.app.Application
import android.content.ComponentCallbacks2
import android.content.Context
import android.graphics.Bitmap
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import coil.request.CachePolicy
import com.example.data.music.bitchord.BitChordStreamResolver
import com.example.data.system.AdaptiveResourceManager
import com.example.data.system.KuroMemoryPressureRegistry
import com.example.data.web.HiddenWebViewHost
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import okhttp3.ConnectionPool
import okhttp3.OkHttpClient
import okhttp3.Protocol
import java.io.File
import java.util.concurrent.TimeUnit

class KuroApplication : Application(), ImageLoaderFactory {

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Volatile
    private var activeImageLoader: ImageLoader? = null

    override fun onCreate() {
        super.onCreate()
        BitChordStreamResolver.installEarly(this)
        appScope.launch {
            runCatching {
                AdaptiveResourceManager.purgeOrphanedTempFiles(this@KuroApplication, maxAgeMs = 90L * 60L * 1000L)
            }
        }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW ||
            level == ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN
        ) {
            runCatching { activeImageLoader?.memoryCache?.clear() }
            if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL ||
                level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND
            ) {
                KuroMemoryPressureRegistry.dispatchTrim()
            }
        }
    }

    override fun onLowMemory() {
        super.onLowMemory()
        runCatching { activeImageLoader?.memoryCache?.clear() }
        KuroMemoryPressureRegistry.dispatchTrim()
    }

    private fun mergeCookieHeaders(explicitCookie: String, liveCookie: String): String {
        if (explicitCookie.isBlank()) return liveCookie
        if (liveCookie.isBlank()) return explicitCookie
        val map = linkedMapOf<String, String>()
        fun ingest(raw: String) {
            raw.split(';').forEach { part ->
                val trimmed = part.trim()
                val eq = trimmed.indexOf('=')
                if (eq > 0) {
                    val k = trimmed.substring(0, eq).trim()
                    val v = trimmed.substring(eq + 1).trim()
                    if (k.isNotBlank()) map[k] = v
                }
            }
        }
        ingest(explicitCookie)
        ingest(liveCookie)
        return map.entries.joinToString("; ") { "${it.key}=${it.value}" }
    }

    override fun newImageLoader(): ImageLoader {
        val am = getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        val hasMemInfo = runCatching {
            am?.getMemoryInfo(memInfo)
            am != null
        }.getOrDefault(false)
        val totalRamMb = if (hasMemInfo) memInfo.totalMem / (1024L * 1024L) else 4096L
        val lowRam = runCatching { am?.isLowRamDevice == true }.getOrDefault(false) ||
            totalRamMb <= 2600L ||
            (Runtime.getRuntime().maxMemory() / (1024L * 1024L)) <= 200L

        val memPercent = if (lowRam) 0.14 else 0.25
        val diskBytes = if (lowRam) 64L * 1024L * 1024L else 256L * 1024L * 1024L

        val imageHttpClient = OkHttpClient.Builder()
            .connectionPool(ConnectionPool(20, 5, TimeUnit.MINUTES))
            .protocols(listOf(Protocol.HTTP_2, Protocol.HTTP_1_1))
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .callTimeout(35, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .addInterceptor { chain ->
                val orig = chain.request()
                val reqUrl = orig.url.toString()
                val reqBuilder = orig.newBuilder()

                if (orig.header("Accept").isNullOrBlank()) {
                    reqBuilder.header(
                        "Accept",
                        "image/avif,image/webp,image/png,image/jpeg,image/*;q=0.9,*/*;q=0.8"
                    )
                }
                if (orig.header("Accept-Language").isNullOrBlank()) {
                    reqBuilder.header("Accept-Language", "es-ES,es;q=0.9,en;q=0.8")
                }
                if (orig.header("Sec-Fetch-Dest").isNullOrBlank()) {
                    reqBuilder.header("Sec-Fetch-Dest", "image")
                }
                if (orig.header("Sec-Fetch-Mode").isNullOrBlank()) {
                    reqBuilder.header("Sec-Fetch-Mode", "no-cors")
                }

                val existingUa = orig.header("User-Agent")
                val cleanUa = HiddenWebViewHost.stripWebViewToken(existingUa)
                    .ifBlank { HiddenWebViewHost.resolveBrowserUserAgent(this@KuroApplication) }
                if (cleanUa.isNotBlank()) {
                    reqBuilder.header("User-Agent", cleanUa)
                }

                val liveCookies = HiddenWebViewHost.getCookiesForUrl(reqUrl)
                val mergedCookies = mergeCookieHeaders(orig.header("Cookie").orEmpty(), liveCookies)
                if (mergedCookies.isNotBlank()) {
                    reqBuilder.header("Cookie", mergedCookies)
                }

                chain.proceed(reqBuilder.build())
            }
            .build()

        return ImageLoader.Builder(this)
            .okHttpClient(imageHttpClient)
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(memPercent)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(File(cacheDir, "coil_image_cache"))
                    .maxSizeBytes(diskBytes)
                    .build()
            }
            .memoryCachePolicy(CachePolicy.ENABLED)
            .diskCachePolicy(CachePolicy.ENABLED)
            .allowHardware(true)
            .bitmapConfig(if (lowRam) Bitmap.Config.RGB_565 else Bitmap.Config.ARGB_8888)
            .crossfade(false)
            .respectCacheHeaders(false)
            .fetcherDispatcher(Dispatchers.IO.limitedParallelism(if (lowRam) 2 else 6))
            .decoderDispatcher(Dispatchers.Default.limitedParallelism(if (lowRam) 1 else 4))
            .build()
            .also { activeImageLoader = it }
    }
}
