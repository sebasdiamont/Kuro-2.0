package com.example

import android.app.ActivityManager
import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import coil.request.CachePolicy
import kotlinx.coroutines.Dispatchers
import java.io.File

class KuroApplication : Application(), ImageLoaderFactory {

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

        return ImageLoader.Builder(this)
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
    }
}
