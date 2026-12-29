package com.example.data.system

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.EOFException
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.URI
import java.net.UnknownHostException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.ZipException
import javax.net.ssl.SSLException

@Serializable
enum class KuroErrorCategory(val labelEs: String, val hintEs: String) {
    NETWORK("Red", "Revisa la conexión a internet o los bloqueos temporales del sitio."),
    DOWNLOAD("Descarga", "El sitio externo o el archivo remoto falló o llegó incompleto; reintenta o cambia de fuente."),
    STORAGE("Almacenamiento", "Verifica el espacio libre en disco o los permisos de escritura."),
    MEMORY("Memoria", "Reduce la concurrencia o cierra aplicaciones pesadas en segundo plano."),
    PARSE("Estructura", "El formato de la página o archivo cambió o está dañado."),
    TRANSLATION("Traducción", "El servicio de traducción devolvió un lote incompleto, captcha o límite."),
    READER("Lector", "No se pudo decodificar el códec, página, capítulo o voz TTS."),
    SECURITY("Seguridad", "Error de bloqueo, contraseña incorrecta o integridad criptográfica del baúl privado."),
    UNKNOWN("General", "Error inesperado controlado internamente.")
}

@Serializable
enum class DiagnosticSeverity {
    INFO,
    WARN,
    ERROR
}

@Serializable
data class DiagnosticEvent(
    val id: String = UUID.randomUUID().toString(),
    val timestampMs: Long = System.currentTimeMillis(),
    val operation: String,
    val stage: String,
    val durationMs: Long? = null,
    val severity: DiagnosticSeverity = DiagnosticSeverity.INFO,
    val category: KuroErrorCategory? = null,
    val message: String
)

data class CategorizedError(
    val category: KuroErrorCategory,
    val userMessage: String,
    val safeSummary: String
)

object KuroDiagnostics {

    private const val MAX_EVENTS = 250
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val lock = Any()
    private val eventsBuffer = ArrayDeque<DiagnosticEvent>(MAX_EVENTS + 4)
    private val activeOperations = ConcurrentHashMap<String, Long>()
    private val duplicateGuardHits = ConcurrentHashMap<String, Int>()
    private var persistenceFile: File? = null
    private var lastFlushMs = 0L

    private val _eventsFlow = MutableStateFlow<List<DiagnosticEvent>>(emptyList())
    val eventsFlow: StateFlow<List<DiagnosticEvent>> = _eventsFlow.asStateFlow()

    fun init(context: Context) {
        val dir = File(context.filesDir, "kuro_diagnostics").apply { mkdirs() }
        val file = File(dir, "events.json")
        synchronized(lock) {
            if (persistenceFile == null) {
                persistenceFile = file
                if (file.exists()) {
                    val loaded = runCatching {
                        json.decodeFromString<List<DiagnosticEvent>>(file.readText())
                    }.getOrNull().orEmpty()
                    eventsBuffer.clear()
                    loaded.takeLast(MAX_EVENTS).forEach { eventsBuffer.addLast(it) }
                    _eventsFlow.value = eventsBuffer.toList().asReversed()
                }
            }
        }
    }

    fun sanitizeUrl(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        return runCatching {
            val uri = URI(raw.trim())
            val scheme = uri.scheme ?: "https"
            val host = uri.host ?: return@runCatching raw.substringBefore('?').take(90)
            val path = uri.rawPath.orEmpty().take(72)
            "$scheme://$host$path"
        }.getOrElse {
            raw.substringBefore('?').substringBefore('#').take(90)
        }
    }

    fun sanitizeText(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        return raw
            .replace(Regex("""https?://[^\s"'<>]+""")) { m -> sanitizeUrl(m.value) }
            .replace(Regex("""(?i)(cookie|set-cookie|authorization|bearer|token|session|sid|key|password|pin|passphrase|secret)=[^\s;,&"']+"""), "$1=[REDACTED]")
            .replace(Regex("""(?i)(cookie|set-cookie|authorization|password|pin)\s*:\s*[^\r\n]+"""), "$1: [REDACTED]")
            .replace(Regex("""\s+"""), " ")
            .trim()
            .take(240)
    }

    fun classifyError(t: Throwable): CategorizedError {
        val rawMsg = sanitizeText(t.message ?: t::class.java.simpleName)
        val lower = rawMsg.lowercase(Locale.ROOT)
        return when {
            t is OutOfMemoryError || lower.contains("outofmemory") || lower.contains("oom") -> {
                CategorizedError(
                    category = KuroErrorCategory.MEMORY,
                    userMessage = "Memoria insuficiente para completar la operación. Se liberará caché automáticamente.",
                    safeSummary = "OOM: $rawMsg"
                )
            }
            t is javax.crypto.AEADBadTagException || t is java.security.GeneralSecurityException ||
                lower.contains("vault") || lower.contains("baúl") || lower.contains("contraseña") ||
                lower.contains("password") || lower.contains("decrypt") || lower.contains("cipher") -> {
                CategorizedError(
                    category = KuroErrorCategory.SECURITY,
                    userMessage = "No se pudo verificar la clave o la integridad cifrada del baúl privado.",
                    safeSummary = "SEC: $rawMsg"
                )
            }
            lower.contains("abre esta url primero en el navegador interno de kuro") ||
                (lower.contains("cloudflare") && lower.contains("anti-bot")) -> {
                CategorizedError(
                    category = KuroErrorCategory.DOWNLOAD,
                    userMessage = t.message?.trim()?.takeIf { it.isNotBlank() } ?: rawMsg,
                    safeSummary = "CF: $rawMsg"
                )
            }
            t is SocketTimeoutException || t is UnknownHostException || t is ConnectException || t is SSLException ||
                lower.contains("timeout") || lower.contains("timed out") || lower.contains("unable to resolve host") ||
                lower.contains("connection reset") || lower.contains("http 429") || lower.contains("http 5") -> {
                CategorizedError(
                    category = KuroErrorCategory.NETWORK,
                    userMessage = if (lower.contains("wp downloader") || lower.contains("extractor nativo")) {
                        t.message?.trim()?.takeIf { it.isNotBlank() } ?: rawMsg
                    } else {
                        "Error de red o tiempo de espera agotado. Puedes reintentar sin perder el progreso."
                    },
                    safeSummary = "NET: $rawMsg"
                )
            }
            lower.contains("wpd") || lower.contains("wp downloader") || lower.contains("descarg") ||
                lower.contains("download") || lower.contains("cloudflare") || lower.contains("http 403") -> {
                CategorizedError(
                    category = KuroErrorCategory.DOWNLOAD,
                    userMessage = if (rawMsg.length > 24 && (lower.contains("wp downloader") || lower.contains("extractor nativo") || lower.contains("wpd.my"))) {
                        t.message?.trim()?.takeIf { it.isNotBlank() } ?: rawMsg
                    } else {
                        "La descarga externa falló o fue bloqueada temporalmente. Puedes reintentar o usar extractor nativo."
                    },
                    safeSummary = "DL: $rawMsg"
                )
            }
            lower.contains("tradu") || lower.contains("translat") || lower.contains("lote incompleto") ||
                lower.contains("marcador") || lower.contains("captcha") || lower.contains("docx") -> {
                CategorizedError(
                    category = KuroErrorCategory.TRANSLATION,
                    userMessage = "El servicio de traducción falló o requirió verificación. Los archivos originales se conservaron.",
                    safeSummary = "TRANS: $rawMsg"
                )
            }
            lower.contains("codec") || lower.contains("exo") || lower.contains("mediacodec") ||
                lower.contains("tts") || lower.contains("audiolibro") || lower.contains("subtitle") -> {
                CategorizedError(
                    category = KuroErrorCategory.READER,
                    userMessage = "No se pudo reproducir o decodificar el contenido multimedia o de lectura.",
                    safeSummary = "READER: $rawMsg"
                )
            }
            t is ZipException || t is EOFException || lower.contains("zip") || lower.contains("epub") ||
                lower.contains("cbz") || lower.contains("parse") || lower.contains("serializ") -> {
                CategorizedError(
                    category = KuroErrorCategory.PARSE,
                    userMessage = "No se pudo interpretar la estructura del archivo o capítulo.",
                    safeSummary = "PARSE: $rawMsg"
                )
            }
            t is FileNotFoundException || t is IOException && (
                lower.contains("enospc") || lower.contains("space") || lower.contains("espacio") ||
                    lower.contains("permission") || lower.contains("read-only") || lower.contains("respaldar")
                ) -> {
                CategorizedError(
                    category = KuroErrorCategory.STORAGE,
                    userMessage = "No se pudo guardar en almacenamiento local. Verifica el espacio disponible.",
                    safeSummary = "STORAGE: $rawMsg"
                )
            }
            t is IOException -> {
                CategorizedError(
                    category = KuroErrorCategory.NETWORK,
                    userMessage = "Interrupción de lectura o red: ${rawMsg.ifBlank { "error de entrada/salida" }}",
                    safeSummary = "IO: $rawMsg"
                )
            }
            else -> {
                CategorizedError(
                    category = KuroErrorCategory.UNKNOWN,
                    userMessage = rawMsg.ifBlank { "Error inesperado durante la operación." },
                    safeSummary = "ERR: $rawMsg"
                )
            }
        }
    }

    fun record(
        operation: String,
        stage: String,
        message: String,
        durationMs: Long? = null,
        severity: DiagnosticSeverity = DiagnosticSeverity.INFO,
        category: KuroErrorCategory? = null,
        forceFlush: Boolean = false
    ) {
        val cleanEvent = DiagnosticEvent(
            operation = operation.take(48),
            stage = stage.take(40),
            durationMs = durationMs,
            severity = severity,
            category = category,
            message = sanitizeText(message)
        )
        val snapshotToSave: List<DiagnosticEvent>?
        synchronized(lock) {
            while (eventsBuffer.size >= MAX_EVENTS) {
                eventsBuffer.removeFirst()
            }
            eventsBuffer.addLast(cleanEvent)
            val reversed = eventsBuffer.toList().asReversed()
            _eventsFlow.value = reversed
            val now = System.currentTimeMillis()
            val shouldFlush = forceFlush || severity == DiagnosticSeverity.ERROR || (now - lastFlushMs > 4_000L)
            snapshotToSave = if (shouldFlush) {
                lastFlushMs = now
                eventsBuffer.toList()
            } else {
                null
            }
        }
        val file = persistenceFile
        if (file != null && snapshotToSave != null) {
            runCatching {
                AdaptiveResourceManager.writeAtomicText(file, json.encodeToString(snapshotToSave))
            }
        }
    }

    fun recordError(operation: String, stage: String, throwable: Throwable, contextNote: String = ""): CategorizedError {
        val categorized = classifyError(throwable)
        val msg = buildString {
            if (contextNote.isNotBlank()) {
                append(sanitizeText(contextNote))
                append(" | ")
            }
            append(categorized.safeSummary)
        }
        record(
            operation = operation,
            stage = stage,
            message = msg,
            severity = DiagnosticSeverity.ERROR,
            category = categorized.category,
            forceFlush = true
        )
        return categorized
    }

    fun tryAcquireOperation(key: String): Boolean {
        val now = System.currentTimeMillis()
        val prev = activeOperations.putIfAbsent(key, now)
        if (prev != null) {
            duplicateGuardHits[key] = (duplicateGuardHits[key] ?: 0) + 1
            record(
                operation = "dedupe_guard",
                stage = "BLOQUEO_DUPLICADO",
                message = "Solicitud duplicada evitada para clave=${sanitizeUrl(key)}",
                severity = DiagnosticSeverity.WARN
            )
            return false
        }
        return true
    }

    fun releaseOperation(key: String) {
        activeOperations.remove(key)
    }

    fun flushNow() {
        val file = persistenceFile ?: return
        val snapshot = synchronized(lock) { eventsBuffer.toList() }
        runCatching {
            AdaptiveResourceManager.writeAtomicText(file, json.encodeToString(snapshot))
        }
    }

    fun clear() {
        synchronized(lock) {
            eventsBuffer.clear()
            _eventsFlow.value = emptyList()
        }
        persistenceFile?.let { file ->
            runCatching {
                if (file.exists()) file.delete()
            }
        }
    }

    fun formatExportReport(): String {
        val formatter = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())
        val current = _eventsFlow.value
        val byCategory = current.mapNotNull { it.category }.groupingBy { it }.eachCount()
        return buildString {
            appendLine("=== Kuro Library 2.0 — Diagnóstico Interno (Sanitizado) ===")
            appendLine("Eventos registrados: ${current.size}")
            if (byCategory.isNotEmpty()) {
                appendLine("Errores por categoría: " + byCategory.entries.joinToString { "${it.key.labelEs}=${it.value}" })
            }
            if (duplicateGuardHits.isNotEmpty()) {
                appendLine("Bloqueos anti-duplicado: ${duplicateGuardHits.values.sum()}")
            }
            appendLine()
            current.forEach { ev ->
                val ts = formatter.format(Date(ev.timestampMs))
                val dur = ev.durationMs?.let { " [${it} ms]" } ?: ""
                val cat = ev.category?.let { " (${it.labelEs})" } ?: ""
                appendLine("[$ts] [${ev.severity}] ${ev.operation} :: ${ev.stage}$dur$cat -> ${ev.message}")
            }
        }
    }
}
