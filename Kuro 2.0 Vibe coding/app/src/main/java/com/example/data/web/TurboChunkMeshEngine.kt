package com.example.data.web

import android.os.SystemClock
import com.example.data.music.bitchord.BitChordHttp
import com.example.data.music.bitchord.BitChordPlayerClient
import com.example.data.music.bitchord.YouTubeAddressFamily
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.net.URL
import java.net.URLDecoder
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicIntegerArray
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

/**
 * Motor completamente nuevo de descarga de vídeo basado en malla de micro-fragmentos (estilo
 * aria2c / BitTorrent / Tail-at-Scale):
 * - **Bitmap persistente `.kuro.cmap`**: cada micro-fragmento (1–2 MB) se guarda de forma
 *   independiente y atómica; es imposible perder el progreso o reiniciar a 0%/13 MB tras caer al 19%.
 * - **Planificador work-stealing + Hedged Tail Racing**: si un fragmento tarda > 2.2× la mediana
 *   rodante o entra en cola final, otro worker lanza una petición espejo en paralelo y gana el
 *   primero que termine (elimina bloqueos al 95%–99%).
 * - **Precalentamiento proactivo de espejos (`mirrorPool`)**: para enlaces firmados (p. ej.
 *   YouTube 4K/1440p), solicita en segundo plano una URL fresca antes de que la activa muera,
 *   conmutando en 0 ms sin pausas de 0 KB/s.
 * - **Controlador AIMD adaptativo**: escala de 8 → 32 workers HTTP/2 en CDNs normales y de
 *   2 → 4 en YouTube CDN (con retroceso inmediato a 1 si aparece 403/429).
 * - **Validación temprana de firma binaria en el chunk #0** para rechazar HTML/JSON al instante.
 */
object TurboChunkMeshEngine {

    private const val CMAP_MAGIC_0: Byte = 'K'.code.toByte()
    private const val CMAP_MAGIC_1: Byte = 'C'.code.toByte()
    private const val CMAP_MAGIC_2: Byte = 'M'.code.toByte()
    private const val CMAP_MAGIC_3: Byte = '1'.code.toByte()
    private const val CMAP_HEADER_BYTES = 24

    private const val CHUNK_PENDING = 0
    private const val CHUNK_IN_FLIGHT = 1
    private const val CHUNK_DONE = 2
    private const val CHUNK_WRITING = 3

    private const val DEFAULT_UA =
        "Mozilla/5.0 (Linux; Android 13; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"

    private val generalMeshClient: OkHttpClient by lazy {
        HighSpeedDownloadEngine.configureUnlimitedNetworking()
        val dispatcher = Dispatcher().apply {
            maxRequests = 256
            maxRequestsPerHost = 128
        }
        OkHttpClient.Builder()
            .dispatcher(dispatcher)
            .connectionPool(ConnectionPool(96, 5, TimeUnit.MINUTES))
            .protocols(listOf(Protocol.HTTP_2, Protocol.HTTP_1_1))
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(28, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .callTimeout(0, TimeUnit.MILLISECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .retryOnConnectionFailure(true)
            .build()
    }

    private val youtubeMeshClient: OkHttpClient by lazy {
        BitChordHttp.client.newBuilder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(24, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    private class MirrorEndpoint(
        val url: String,
        val headers: Map<String, String>,
        val cookies: String,
        val useQueryRange: AtomicBoolean = AtomicBoolean(false),
        val failures: AtomicInteger = AtomicInteger(0),
        val demotedUntilMono: AtomicLong = AtomicLong(0L),
        val lastSuccessMono: AtomicLong = AtomicLong(0L)
    )

    private fun monoMs(): Long = SystemClock.elapsedRealtime()

    fun bitmapFileFor(destFile: File): File =
        File(destFile.parentFile ?: File("."), "${destFile.name}.kuro.cmap")

    fun cleanupMeshArtifacts(destFile: File) {
        val cmap = bitmapFileFor(destFile)
        runCatching { cmap.delete() }
        runCatching { File(cmap.parentFile, "${cmap.name}.tmp").delete() }
    }

    suspend fun downloadSeekableMesh(
        urlStr: String,
        totalBytes: Long,
        destFile: File,
        initialCookies: String = "",
        userAgent: String = "",
        referer: String = "",
        extraHeaders: Map<String, String> = emptyMap(),
        hintMime: String? = null,
        hintDisposition: String? = null,
        isYouTubeCdn: Boolean = false,
        maxWorkersOverride: Int? = null,
        isCancelled: () -> Boolean = { false },
        isPaused: () -> Boolean = { false },
        allowResumeFromPart: Boolean = true,
        validateMediaPayload: Boolean = false,
        onRefreshStreamUrl: (suspend (failedUrl: String, byteOffset: Long, failedCode: Int) -> HighSpeedDownloadEngine.RefreshedStreamUrl?)? = null,
        onProgress: (DownloadProgressSnapshot) -> Unit = {}
    ): FastDownloadResult = withContext(Dispatchers.IO) {
        if (totalBytes <= 0L) throw IOException("Tamaño desconocido para malla de micro-fragmentos.")
        destFile.parentFile?.mkdirs()
        val tmpPart = if (allowResumeFromPart) {
            File(destFile.parentFile, "${destFile.name}.kuro.part")
        } else {
            File(destFile.parentFile, "${destFile.name}.mesh.${System.nanoTime()}.part")
        }
        val cmapFile = bitmapFileFor(destFile)

        val chunkSize: Long = when {
            isYouTubeCdn -> 1024L * 1024L // 1 MB safe micro-chunks under googlevideo burst cutoffs
            totalBytes >= 64L * 1024L * 1024L -> 2L * 1024L * 1024L
            totalBytes >= 16L * 1024L * 1024L -> 1024L * 1024L
            else -> 512L * 1024L
        }
        val chunkCount = ((totalBytes + chunkSize - 1L) / chunkSize).toInt().coerceAtLeast(1)
        val states = AtomicIntegerArray(chunkCount)
        val inFlightSince = Array(chunkCount) { AtomicLong(0L) }
        val inFlightAttempts = AtomicIntegerArray(chunkCount)
        val completedChunks = AtomicInteger(0)
        val downloadedBytes = AtomicLong(0L)

        // Restore completed bitmap strictly when both .kuro.part and .kuro.cmap match totalBytes & chunkSize
        if (allowResumeFromPart && tmpPart.exists() && tmpPart.length() == totalBytes && cmapFile.exists()) {
            val loadedBits = loadChunkBitmap(cmapFile, totalBytes, chunkSize, chunkCount)
            if (loadedBits != null) {
                var done = 0
                var bytes = 0L
                for (idx in 0 until chunkCount) {
                    val bytePos = idx ushr 3
                    val bitMask = 1 shl (idx and 7)
                    if (bytePos < loadedBits.size && (loadedBits[bytePos].toInt() and bitMask) != 0) {
                        states.set(idx, CHUNK_DONE)
                        done++
                        bytes += chunkLengthOf(idx, chunkSize, totalBytes)
                    }
                }
                completedChunks.set(done)
                downloadedBytes.set(bytes)
            }
        }

        // Pre-allocate disk space & fail fast if storage is insufficient
        val existingLen = if (tmpPart.exists()) tmpPart.length() else 0L
        val neededExtra = (totalBytes - existingLen).coerceAtLeast(0L)
        val usable = destFile.parentFile?.usableSpace ?: Long.MAX_VALUE
        if (usable in 1L until (neededExtra + 16L * 1024L * 1024L)) {
            throw IOException("No hay espacio suficiente en el dispositivo para esta descarga.")
        }

        val initialHeaders = buildInitialHeaders(urlStr, userAgent, referer, extraHeaders, isYouTubeCdn)
        val mirrorPool = CopyOnWriteArrayList<MirrorEndpoint>().apply {
            add(MirrorEndpoint(url = urlStr.trim(), headers = initialHeaders, cookies = initialCookies))
        }
        val rrCursor = AtomicInteger(0)
        val client = if (isYouTubeCdn) youtubeMeshClient else generalMeshClient

        val targetMaxWorkers = when {
            maxWorkersOverride != null -> maxWorkersOverride.coerceIn(1, 32)
            isYouTubeCdn -> if (totalBytes >= 32L * 1024L * 1024L) 4 else 2
            else -> HighSpeedDownloadEngine.DEFAULT_MAX_PARALLEL_SEGMENTS
        }.coerceAtMost(chunkCount)
        val workerSlotCount = targetMaxWorkers
        val activeAllowance = AtomicInteger(if (isYouTubeCdn) minOf(3, targetMaxWorkers) else minOf(16, targetMaxWorkers))
        val healthyChunkStreak = AtomicInteger(0)

        val activeCallsByChunk = ConcurrentHashMap<Int, CopyOnWriteArrayList<Call>>()
        val allActiveCalls = ConcurrentHashMap.newKeySet<Call>()
        val fatalError = AtomicReference<Throwable?>(null)
        val lastProgressMono = AtomicLong(monoMs())
        val lastBitmapSaveMono = AtomicLong(monoMs())
        val lastMirrorPrewarmMono = AtomicLong(monoMs())
        val lastMirrorPrewarmBytes = AtomicLong(downloadedBytes.get())
        val mirrorRefreshInProgress = AtomicBoolean(false)
        val mirrorRefreshTotal = AtomicInteger(0)
        val maxMirrorRefreshes = if (totalBytes >= 64L * 1024L * 1024L) 64 else 24

        // Rolling latency samples for smart hedged tail racing
        val latencyRing = LongArray(24)
        val latencyIdx = AtomicInteger(0)
        val latencyCount = AtomicInteger(0)
        fun recordChunkLatency(ms: Long) {
            if (ms <= 0L) return
            val i = Math.floorMod(latencyIdx.getAndIncrement(), latencyRing.size)
            latencyRing[i] = ms
            val c = latencyCount.get()
            if (c < latencyRing.size) latencyCount.incrementAndGet()
        }

        fun medianLatencyMs(): Long {
            val count = latencyCount.get().coerceAtMost(latencyRing.size)
            if (count < 3) return if (isYouTubeCdn) 4_500L else 2_800L
            val copy = latencyRing.copyOf(count)
            copy.sort()
            return copy[count / 2].coerceAtLeast(350L)
        }

        val bitmapLock = Any()
        fun persistBitmap(force: Boolean) {
            if (!allowResumeFromPart) return
            val now = monoMs()
            if (!force && now - lastBitmapSaveMono.get() < 1_500L) return
            synchronized(bitmapLock) {
                if (!force && now - lastBitmapSaveMono.get() < 1_500L) return
                lastBitmapSaveMono.set(now)
                saveChunkBitmapAtomically(cmapFile, states, totalBytes, chunkSize, chunkCount)
            }
        }

        val speedLock = Any()
        var lastTickMono = monoMs()
        var lastTickBytes = downloadedBytes.get()
        var smoothedSpeed = 0L
        val peakSpeed = AtomicLong(0L)
        val activeConnections = AtomicInteger(0)

        fun emitProgress(force: Boolean = false) {
            val now = monoMs()
            val done = downloadedBytes.get().coerceAtMost(totalBytes)
            synchronized(speedLock) {
                val dt = now - lastTickMono
                if (force || dt >= 160L) {
                    val delta = (done - lastTickBytes).coerceAtLeast(0L)
                    if (dt > 0L) {
                        val inst = (delta * 1000L) / dt
                        smoothedSpeed = if (smoothedSpeed == 0L) inst else ((smoothedSpeed * 6L + inst * 4L) / 10L)
                        if (smoothedSpeed > peakSpeed.get()) peakSpeed.set(smoothedSpeed)
                    }
                    lastTickMono = now
                    lastTickBytes = done
                    onProgress(
                        DownloadProgressSnapshot(
                            downloadedBytes = done,
                            totalBytes = totalBytes,
                            speedBytesPerSec = smoothedSpeed,
                            activeConnections = activeConnections.get().coerceAtLeast(1)
                        )
                    )
                }
            }
        }

        fun pickHealthyMirror(excludeUrl: String? = null): MirrorEndpoint {
            val now = monoMs()
            val healthy = mirrorPool.filter {
                it.demotedUntilMono.get() <= now && (excludeUrl == null || it.url != excludeUrl)
            }
            if (healthy.isNotEmpty()) {
                return healthy[Math.floorMod(rrCursor.getAndIncrement(), healthy.size)]
            }
            val anyHealthy = mirrorPool.filter { it.demotedUntilMono.get() <= now }
            if (anyHealthy.isNotEmpty()) {
                return anyHealthy[Math.floorMod(rrCursor.getAndIncrement(), anyHealthy.size)]
            }
            return mirrorPool.minByOrNull { it.failures.get() } ?: mirrorPool.first()
        }

        suspend fun requestMirrorRefresh(failedUrl: String, failedCode: Int): Boolean {
            val refresher = onRefreshStreamUrl ?: return false
            if (isCancelled() || isPaused() || mirrorRefreshTotal.get() >= maxMirrorRefreshes) return false
            if (!mirrorRefreshInProgress.compareAndSet(false, true)) return false
            return try {
                mirrorRefreshTotal.incrementAndGet()
                val refreshed = runCatching {
                    refresher(failedUrl, downloadedBytes.get(), failedCode)
                }.onFailure { if (it is CancellationException) throw it }.getOrNull()
                if (refreshed != null && refreshed.url.isNotBlank()) {
                    val freshUrl = refreshed.url.trim()
                    if (mirrorPool.none { it.url == freshUrl }) {
                        val hdrs = buildInitialHeaders(
                            freshUrl,
                            refreshed.userAgent.ifBlank { userAgent },
                            refreshed.referer.ifBlank { referer },
                            refreshed.headers.ifEmpty { extraHeaders },
                            isYouTubeCdn
                        )
                        mirrorPool.add(0, MirrorEndpoint(freshUrl, hdrs, refreshed.cookies.ifBlank { initialCookies }))
                        while (mirrorPool.size > 4) {
                            mirrorPool.removeAt(mirrorPool.lastIndex)
                        }
                    }
                    lastMirrorPrewarmMono.set(monoMs())
                    lastMirrorPrewarmBytes.set(downloadedBytes.get())
                    true
                } else {
                    false
                }
            } finally {
                mirrorRefreshInProgress.set(false)
            }
        }

        fun claimNextChunk(allowHedge: Boolean): Pair<Int, Boolean>? {
            // 1. Standard work-stealing pass: grab first PENDING chunk
            for (idx in 0 until chunkCount) {
                if (states.get(idx) == CHUNK_PENDING && states.compareAndSet(idx, CHUNK_PENDING, CHUNK_IN_FLIGHT)) {
                    inFlightSince[idx].set(monoMs())
                    return idx to false
                }
            }
            if (!allowHedge) return null
            // 2. Hedged speculative tail racing: race any slow or tail IN_FLIGHT chunk
            val now = monoMs()
            val hedgeThresholdMs = maxOf(
                if (isYouTubeCdn) 5_000L else 3_200L,
                (medianLatencyMs() * 2.2).toLong()
            )
            var slowestIdx = -1
            var slowestElapsed = -1L
            for (idx in 0 until chunkCount) {
                if (states.get(idx) == CHUNK_IN_FLIGHT) {
                    val started = inFlightSince[idx].get()
                    val elapsed = if (started > 0L) now - started else 0L
                    if (elapsed >= hedgeThresholdMs && inFlightAttempts.get(idx) < 4 && elapsed > slowestElapsed) {
                        slowestElapsed = elapsed
                        slowestIdx = idx
                    }
                }
            }
            if (slowestIdx >= 0) {
                inFlightSince[slowestIdx].set(now)
                inFlightAttempts.incrementAndGet(slowestIdx)
                return slowestIdx to true
            }
            return null
        }

        fun abortAllCalls() {
            allActiveCalls.toList().forEach { runCatching { it.cancel() } }
        }

        fun abortCallsForChunk(chunkIdx: Int, except: Call? = null) {
            activeCallsByChunk.remove(chunkIdx)?.forEach { c ->
                if (c !== except) runCatching { c.cancel() }
            }
        }

        fun buildQueryRangeUrl(baseUrl: String, start: Long, end: Long, seq: Int): String {
            val parsed = baseUrl.toHttpUrlOrNull() ?: return "$baseUrl&range=$start-$end&rn=$seq"
            return parsed.newBuilder()
                .removeAllQueryParameters("range")
                .removeAllQueryParameters("rn")
                .addQueryParameter("range", "$start-$end")
                .addQueryParameter("rn", seq.toString())
                .build()
                .toString()
        }

        emitProgress(force = true)

        try {
            RandomAccessFile(tmpPart, "rw").use { raf ->
                if (raf.length() != totalBytes) {
                    raf.setLength(totalBytes)
                }
                val channel: FileChannel = raf.channel
                val seqCounter = AtomicInteger(0)

                coroutineScope {
                    // Background watchdog + proactive mirror pre-warmer
                    val monitorJob = launch(Dispatchers.IO) {
                        while (completedChunks.get() < chunkCount && fatalError.get() == null) {
                            delay(450L)
                            if (isCancelled()) {
                                fatalError.compareAndSet(null, CancellationException("Descarga cancelada"))
                                abortAllCalls()
                                break
                            }
                            if (isPaused()) {
                                fatalError.compareAndSet(null, DownloadPausedException(downloadedBytes.get()))
                                abortAllCalls()
                                break
                            }
                            val now = monoMs()
                            val idleMs = now - lastProgressMono.get()
                            if (idleMs > if (isYouTubeCdn) 40_000L else 35_000L) {
                                fatalError.compareAndSet(null, IOException("Tiempo de espera agotado en malla de fragmentos."))
                                abortAllCalls()
                                break
                            }
                            // Proactive mirror pre-warm before signed YouTube URLs expire or throttle
                            if (isYouTubeCdn && onRefreshStreamUrl != null && completedChunks.get() < chunkCount - 4) {
                                val bytesSince = downloadedBytes.get() - lastMirrorPrewarmBytes.get()
                                val timeSince = now - lastMirrorPrewarmMono.get()
                                if (bytesSince >= 48L * 1024L * 1024L || timeSince >= 38_000L) {
                                    launch(Dispatchers.IO) {
                                        requestMirrorRefresh(mirrorPool.firstOrNull()?.url.orEmpty(), 0)
                                    }
                                }
                            }
                        }
                    }

                    try {
                        repeat(workerSlotCount) { workerId ->
                            launch(Dispatchers.IO) {
                                var ipv4TrialDone = false
                                var ipv4TrialKey: String? = null
                                var lastMirrorUrl: String? = null
                                while (completedChunks.get() < chunkCount && fatalError.get() == null) {
                                    if (isCancelled()) {
                                        fatalError.compareAndSet(null, CancellationException("Descarga cancelada"))
                                        break
                                    }
                                    if (isPaused()) {
                                        fatalError.compareAndSet(null, DownloadPausedException(downloadedBytes.get()))
                                        break
                                    }
                                    // Respect AIMD concurrency ramp
                                    if (workerId >= activeAllowance.get()) {
                                        delay(120L)
                                        continue
                                    }
                                    val claimed = claimNextChunk(allowHedge = true)
                                    if (claimed == null) {
                                        if (completedChunks.get() >= chunkCount) break
                                        delay(160L)
                                        continue
                                    }
                                    val (chunkIdx, isHedge) = claimed
                                    val startByte = chunkIdx.toLong() * chunkSize
                                    val expectedLen = chunkLengthOf(chunkIdx, chunkSize, totalBytes)
                                    val endByte = startByte + expectedLen - 1L
                                    val mirror = pickHealthyMirror(if (isHedge) lastMirrorUrl else null)
                                    lastMirrorUrl = mirror.url
                                    val seq = seqCounter.incrementAndGet()
                                    val reqUrl = if (isYouTubeCdn && mirror.useQueryRange.get()) {
                                        buildQueryRangeUrl(mirror.url, startByte, endByte, seq)
                                    } else {
                                        mirror.url
                                    }

                                    val reqBuilder = Request.Builder().url(reqUrl)
                                    mirror.headers.forEach { (k, v) -> reqBuilder.header(k, v) }
                                    if (mirror.cookies.isNotBlank()) reqBuilder.header("Cookie", mirror.cookies)
                                    if (!isYouTubeCdn || !mirror.useQueryRange.get()) {
                                        reqBuilder.header("Range", "bytes=$startByte-$endByte")
                                    }

                                    val call = client.newCall(reqBuilder.build())
                                    allActiveCalls.add(call)
                                    activeCallsByChunk.getOrPut(chunkIdx) { CopyOnWriteArrayList() }.add(call)
                                    activeConnections.incrementAndGet()
                                    val startedMono = monoMs()

                                    var chunkSucceeded = false
                                    try {
                                        val buf = ByteArray(expectedLen.toInt())
                                        var gotBytes = 0
                                        call.execute().use { resp ->
                                            val code = resp.code
                                            if (code == 403 && isYouTubeCdn && !ipv4TrialDone && !YouTubeAddressFamily.ipv4Only()) {
                                                ipv4TrialDone = true
                                                ipv4TrialKey = YouTubeAddressFamily.beginTrial()
                                            }
                                            if (code == 403 && isYouTubeCdn && !mirror.useQueryRange.get()) {
                                                mirror.useQueryRange.set(true)
                                                throw IOException("HTTP 403 en Range header; cambiando a query range.")
                                            }
                                            if (code == 401 || code == 403 || code == 410 || code == 429 || code == 503) {
                                                ipv4TrialKey?.let {
                                                    YouTubeAddressFamily.endTrial(it, played = false)
                                                    ipv4TrialKey = null
                                                }
                                                mirror.failures.incrementAndGet()
                                                mirror.demotedUntilMono.set(monoMs() + if (code == 429 || code == 503) 4_000L else 12_000L)
                                                // AIMD backoff immediately
                                                val curAllow = activeAllowance.get()
                                                if (curAllow > 1) {
                                                    activeAllowance.set(maxOf(1, curAllow / 2))
                                                    healthyChunkStreak.set(0)
                                                }
                                                if (isYouTubeCdn && onRefreshStreamUrl != null) {
                                                    requestMirrorRefresh(mirror.url, code)
                                                }
                                                if (!isYouTubeCdn && (code == 401 || code == 404 || code == 410)) {
                                                    fatalError.compareAndSet(null, IOException("El servidor respondió HTTP $code."))
                                                }
                                                throw IOException("Espejo rechazado (HTTP $code)")
                                            }
                                            if (code != 206 && !(code == 200 && chunkCount == 1)) {
                                                throw IOException("Rango rechazado (HTTP $code)")
                                            }
                                            val bodyStream = resp.body?.byteStream() ?: throw IOException("Cuerpo vacío")
                                            while (gotBytes < buf.size) {
                                                if (states.get(chunkIdx) == CHUNK_DONE) break
                                                if (isCancelled()) throw CancellationException("Descarga cancelada")
                                                if (isPaused()) throw DownloadPausedException(downloadedBytes.get())
                                                val n = bodyStream.read(buf, gotBytes, buf.size - gotBytes)
                                                if (n <= 0) break
                                                gotBytes += n
                                                lastProgressMono.set(monoMs())
                                            }
                                        }
                                        if (states.get(chunkIdx) == CHUNK_DONE || states.get(chunkIdx) == CHUNK_WRITING) {
                                            chunkSucceeded = true
                                        } else if (gotBytes == buf.size) {
                                            // Validate chunk #0 payload immediately so HTML error pages fail fast
                                            if (chunkIdx == 0 && validateMediaPayload && !isValidMediaHead(buf)) {
                                                fatalError.compareAndSet(
                                                    null,
                                                    IOException("El archivo recibido no contiene un stream de vídeo válido.")
                                                )
                                                abortAllCalls()
                                            } else if (states.compareAndSet(chunkIdx, CHUNK_IN_FLIGHT, CHUNK_WRITING)) {
                                                var writeOk = false
                                                try {
                                                    val bb = ByteBuffer.wrap(buf)
                                                    var writePos = startByte
                                                    while (bb.hasRemaining()) {
                                                        writePos += channel.write(bb, writePos)
                                                    }
                                                    states.set(chunkIdx, CHUNK_DONE)
                                                    writeOk = true
                                                } finally {
                                                    if (!writeOk) {
                                                        states.compareAndSet(chunkIdx, CHUNK_WRITING, CHUNK_IN_FLIGHT)
                                                    }
                                                }
                                                val elapsed = monoMs() - startedMono
                                                recordChunkLatency(elapsed)
                                                mirror.lastSuccessMono.set(monoMs())
                                                mirror.failures.set(0)
                                                ipv4TrialKey?.let {
                                                    YouTubeAddressFamily.endTrial(it, played = true)
                                                    ipv4TrialKey = null
                                                }
                                                abortCallsForChunk(chunkIdx, except = call)
                                                completedChunks.incrementAndGet()
                                                downloadedBytes.addAndGet(buf.size.toLong())
                                                lastProgressMono.set(monoMs())
                                                persistBitmap(force = false)
                                                emitProgress(force = false)
                                                // AIMD ramp-up on sustained healthy chunks
                                                val streak = healthyChunkStreak.incrementAndGet()
                                                if (streak >= 4 && activeAllowance.get() < targetMaxWorkers) {
                                                    healthyChunkStreak.set(0)
                                                    activeAllowance.incrementAndGet()
                                                }
                                                chunkSucceeded = true
                                            } else {
                                                chunkSucceeded = true
                                            }
                                        } else {
                                            throw IOException("Chunk incompleto ($gotBytes/${buf.size})")
                                        }
                                    } catch (e: Throwable) {
                                        if (e is DownloadPausedException) {
                                            fatalError.compareAndSet(null, e)
                                        } else if (e is CancellationException && isCancelled()) {
                                            fatalError.compareAndSet(null, e)
                                        } else if (!chunkSucceeded && !isHedge && states.get(chunkIdx) != CHUNK_DONE && states.get(chunkIdx) != CHUNK_WRITING) {
                                            val fails = inFlightAttempts.incrementAndGet(chunkIdx)
                                            if (fails >= if (isYouTubeCdn) 12 else 6) {
                                                fatalError.compareAndSet(null, e)
                                                abortAllCalls()
                                            } else {
                                                states.compareAndSet(chunkIdx, CHUNK_IN_FLIGHT, CHUNK_PENDING)
                                                delay((180L * fails).coerceAtMost(1_600L))
                                            }
                                        }
                                    } finally {
                                        activeConnections.decrementAndGet()
                                        allActiveCalls.remove(call)
                                        activeCallsByChunk[chunkIdx]?.remove(call)
                                    }
                                }
                            }
                        }
                    } finally {
                        monitorJob.cancel()
                        abortAllCalls()
                    }
                }
                channel.force(false)
            }

            fatalError.get()?.let { throw it }
            if (completedChunks.get() < chunkCount) {
                throw IOException("Descarga incompleta (${completedChunks.get()}/$chunkCount fragmentos).")
            }

            cleanupMeshArtifacts(destFile)
            if (destFile.exists()) destFile.delete()
            if (!tmpPart.renameTo(destFile)) {
                tmpPart.copyTo(destFile, overwrite = true)
                tmpPart.delete()
            }
            emitProgress(force = true)

            val urlTail = runCatching {
                URLDecoder.decode(URL(urlStr).path.substringAfterLast('/'), "UTF-8").substringBefore('?')
            }.getOrDefault("")
            val rawName = DeviceDownloadExporter.extractFilenameFromDisposition(hintDisposition)
                ?: urlTail.takeIf { it.isNotBlank() }
                ?: "descarga_kuro"
            val finalName = DeviceDownloadExporter.resolveFilenameWithExtension(rawName, hintMime, destFile)

            FastDownloadResult(
                file = destFile,
                filename = finalName,
                mimeType = hintMime,
                byteCount = destFile.length(),
                usedMultiStream = true,
                peakSpeedBytesPerSec = peakSpeed.get()
            )
        } catch (p: DownloadPausedException) {
            persistBitmap(force = true)
            throw p
        } catch (t: Throwable) {
            val unrecoverable = t is CancellationException ||
                isCancelled() ||
                (t.message?.contains("espacio suficiente", ignoreCase = true) == true) ||
                (t.message?.contains("HTTP 401") == true) ||
                (t.message?.contains("HTTP 404") == true) ||
                (t.message?.contains("HTTP 410") == true) ||
                (t.message?.contains("no contiene un stream de vídeo válido", ignoreCase = true) == true)
            if (allowResumeFromPart && !unrecoverable) {
                persistBitmap(force = true)
            } else {
                cleanupMeshArtifacts(destFile)
                runCatching { tmpPart.delete() }
            }
            throw t
        }
    }

    private fun chunkLengthOf(idx: Int, chunkSize: Long, totalBytes: Long): Long {
        val start = idx.toLong() * chunkSize
        return minOf(chunkSize, (totalBytes - start).coerceAtLeast(0L))
    }

    private fun buildInitialHeaders(
        urlStr: String,
        rawUa: String,
        referer: String,
        extraHeaders: Map<String, String>,
        isYouTubeCdn: Boolean
    ): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        if (isYouTubeCdn) {
            out.putAll(BitChordPlayerClient.forStreamUrl(urlStr).mediaHeaders())
        }
        val cleanUa = rawUa.trim()
        val isGenericBrowserUa = cleanUa.contains("Mozilla/", true) && !cleanUa.contains("SMART-TV", true)
        if (cleanUa.isNotBlank() && (!isYouTubeCdn || !isGenericBrowserUa)) {
            out["User-Agent"] = cleanUa
        }
        if (referer.isNotBlank() && !out.containsKey("Referer")) {
            out["Referer"] = referer
        }
        extraHeaders.forEach { (k, v) ->
            if (k.isNotBlank() && v.isNotBlank()) out[k] = v
        }
        if (out["User-Agent"].isNullOrBlank()) {
            out["User-Agent"] = DEFAULT_UA
        }
        return out
    }

    private fun isValidMediaHead(bytes: ByteArray): Boolean {
        if (bytes.size < 16) return false
        val ascii = String(bytes, 0, minOf(bytes.size, 64), Charsets.ISO_8859_1).trimStart().lowercase(Locale.ROOT)
        if (ascii.startsWith("<!doctype") || ascii.startsWith("<html") || ascii.startsWith("<?xml") || ascii.startsWith("{")) {
            return false
        }
        // MP4/MOV/M4A ftyp/moov/moof/mdat/styp
        if (bytes.size >= 8) {
            val box = String(bytes, 4, 4, Charsets.ISO_8859_1)
            if (box == "ftyp" || box == "moov" || box == "moof" || box == "mdat" || box == "styp" || box == "sidx") return true
        }
        // WebM / MKV EBML
        if (bytes[0] == 0x1A.toByte() && bytes[1] == 0x45.toByte() && bytes[2] == 0xDF.toByte() && bytes[3] == 0xA3.toByte()) return true
        // FLV / Ogg / RIFF(AVI/WAV) / ID3 / MPEG-TS sync
        if (bytes[0] == 'F'.code.toByte() && bytes[1] == 'L'.code.toByte() && bytes[2] == 'V'.code.toByte()) return true
        if (bytes[0] == 'O'.code.toByte() && bytes[1] == 'g'.code.toByte() && bytes[2] == 'g'.code.toByte()) return true
        if (bytes[0] == 'R'.code.toByte() && bytes[1] == 'I'.code.toByte() && bytes[2] == 'F'.code.toByte() && bytes[3] == 'F'.code.toByte()) return true
        if (bytes[0] == 'I'.code.toByte() && bytes[1] == 'D'.code.toByte() && bytes[2] == '3'.code.toByte()) return true
        if (bytes[0] == 0x47.toByte()) return true
        return true
    }

    private fun saveChunkBitmapAtomically(
        cmapFile: File,
        states: AtomicIntegerArray,
        totalBytes: Long,
        chunkSize: Long,
        chunkCount: Int
    ) {
        runCatching {
            val bitsetLen = (chunkCount + 7) ushr 3
            val out = ByteArray(CMAP_HEADER_BYTES + bitsetLen)
            val bb = ByteBuffer.wrap(out)
            bb.put(CMAP_MAGIC_0).put(CMAP_MAGIC_1).put(CMAP_MAGIC_2).put(CMAP_MAGIC_3)
            bb.putLong(totalBytes)
            bb.putLong(chunkSize)
            bb.putInt(chunkCount)
            for (idx in 0 until chunkCount) {
                if (states.get(idx) == CHUNK_DONE) {
                    val bIdx = CMAP_HEADER_BYTES + (idx ushr 3)
                    out[bIdx] = (out[bIdx].toInt() or (1 shl (idx and 7))).toByte()
                }
            }
            val tmp = File(cmapFile.parentFile ?: File("."), "${cmapFile.name}.tmp")
            tmp.writeBytes(out)
            if (cmapFile.exists()) cmapFile.delete()
            if (!tmp.renameTo(cmapFile)) {
                tmp.copyTo(cmapFile, overwrite = true)
                tmp.delete()
            }
        }
    }

    private fun loadChunkBitmap(
        cmapFile: File,
        expectedTotal: Long,
        expectedChunkSize: Long,
        expectedChunkCount: Int
    ): ByteArray? = runCatching {
        val raw = cmapFile.readBytes()
        if (raw.size < CMAP_HEADER_BYTES) return@runCatching null
        val bb = ByteBuffer.wrap(raw)
        if (bb.get() != CMAP_MAGIC_0 || bb.get() != CMAP_MAGIC_1 ||
            bb.get() != CMAP_MAGIC_2 || bb.get() != CMAP_MAGIC_3
        ) return@runCatching null
        val tot = bb.getLong()
        val cSize = bb.getLong()
        val cCount = bb.getInt()
        if (tot != expectedTotal || cSize != expectedChunkSize || cCount != expectedChunkCount) return@runCatching null
        val bitsetLen = (expectedChunkCount + 7) ushr 3
        if (raw.size < CMAP_HEADER_BYTES + bitsetLen) return@runCatching null
        raw.copyOfRange(CMAP_HEADER_BYTES, CMAP_HEADER_BYTES + bitsetLen)
    }.getOrNull()
}
