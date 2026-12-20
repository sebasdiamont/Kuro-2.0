package com.example.data.aichat

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

data class AiChatLocalApiServerStatus(
    val isRunning: Boolean = false,
    val port: Int = AI_CHAT_DEFAULT_LOCAL_API_PORT,
    val baseUrl: String = "",
    val requestsServed: Int = 0,
    val lastError: String? = null
)

const val AI_CHAT_DEFAULT_LOCAL_API_PORT = 11435

/**
 * Built-in loopback OpenAI-compatible HTTP server (`127.0.0.1:<port>`) backed directly
 * by [AiChatLocalModelEngine], exposing `/health`, `/v1/models`, and
 * `/v1/chat/completions` (JSON and Server-Sent Events streaming).
 *
 * Strictly binds to loopback (`127.0.0.1`) so the local model is never exposed
 * onto external networks, with optional constant-time Bearer token authentication.
 */
object AiChatLocalOpenAiServer {

    private const val MAX_REQUEST_HEADER_BYTES = 32 * 1024
    private const val MAX_REQUEST_BODY_BYTES = 2 * 1024 * 1024
    private const val SOCKET_TIMEOUT_MS = 180_000

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val running = AtomicBoolean(false)
    private val requestCounter = AtomicInteger(0)

    @Volatile
    private var serverSocket: ServerSocket? = null

    @Volatile
    private var acceptJob: Job? = null

    @Volatile
    private var appContextRef: Context? = null

    @Volatile
    private var modelProvider: () -> List<AiChatLocalModel> = { emptyList() }

    @Volatile
    private var defaultModelIdProvider: () -> String? = { null }

    @Volatile
    private var requiredToken: String = ""

    private val _status = MutableStateFlow(AiChatLocalApiServerStatus())
    val status: StateFlow<AiChatLocalApiServerStatus> = _status.asStateFlow()

    fun start(
        context: Context,
        port: Int,
        apiToken: String,
        modelsProvider: () -> List<AiChatLocalModel>,
        activeModelIdProvider: () -> String?
    ): Result<AiChatLocalApiServerStatus> {
        val safePort = port.coerceIn(1024, 65535)
        stop()

        return runCatching {
            appContextRef = context.applicationContext
            modelProvider = modelsProvider
            defaultModelIdProvider = activeModelIdProvider
            requiredToken = apiToken.trim()

            val socket = ServerSocket(safePort, 16, InetAddress.getByName("127.0.0.1"))
            serverSocket = socket
            running.set(true)

            val activeStatus = AiChatLocalApiServerStatus(
                isRunning = true,
                port = safePort,
                baseUrl = "http://127.0.0.1:$safePort/v1",
                requestsServed = requestCounter.get(),
                lastError = null
            )
            _status.value = activeStatus

            acceptJob = scope.launch {
                while (running.get()) {
                    val client = runCatching { socket.accept() }.getOrNull() ?: break
                    launch {
                        handleClient(client)
                    }
                }
            }
            activeStatus
        }.onFailure { err ->
            stop()
            _status.value = AiChatLocalApiServerStatus(
                isRunning = false,
                port = safePort,
                baseUrl = "",
                requestsServed = requestCounter.get(),
                lastError = err.message ?: "No se pudo iniciar el servidor local."
            )
        }
    }

    fun updateToken(apiToken: String) {
        requiredToken = apiToken.trim()
    }

    fun stop() {
        running.set(false)
        runCatching { acceptJob?.cancel() }
        acceptJob = null
        runCatching { serverSocket?.close() }
        serverSocket = null
        _status.value = AiChatLocalApiServerStatus(
            isRunning = false,
            port = _status.value.port,
            baseUrl = "",
            requestsServed = requestCounter.get(),
            lastError = null
        )
    }

    private suspend fun handleClient(socket: Socket) {
        socket.use { client ->
            runCatching { client.soTimeout = SOCKET_TIMEOUT_MS }
            val input = BufferedInputStream(client.getInputStream(), 16 * 1024)
            val output = BufferedOutputStream(client.getOutputStream(), 16 * 1024)

            val req = readHttpRequest(input) ?: return
            val pathOnly = req.path.substringBefore('?').trimEnd('/').ifEmpty { "/" }

            if (req.method.equals("OPTIONS", ignoreCase = true)) {
                writeResponse(output, 204, "No Content", "text/plain; charset=utf-8", ByteArray(0))
                return
            }

            if (pathOnly == "/health" && req.method.equals("GET", ignoreCase = true)) {
                val loadedId = AiChatLocalModelEngine.loadedModelId.value
                val metrics = AiChatLocalModelEngine.metrics.value
                val body = buildJsonObject {
                    put("status", "ok")
                    put("loaded_model_id", loadedId ?: "")
                    put("backend", AiChatLocalModelEngine.loadedBackendLabel.value)
                    put("tokens_per_second", metrics.tokensPerSecond)
                    put("requests_served", requestCounter.get())
                }.toString()
                writeJson(output, 200, "OK", body)
                return
            }

            if (!isAuthorized(req.headers)) {
                writeJsonError(output, 401, "Unauthorized: invalid or missing Bearer token.", "authentication_error")
                return
            }

            when {
                (pathOnly == "/v1/models" || pathOnly == "/models") && req.method.equals("GET", ignoreCase = true) -> {
                    val models = modelProvider()
                    val payload = buildJsonObject {
                        put("object", "list")
                        put(
                            "data",
                            buildJsonArray {
                                models.forEach { m ->
                                    add(
                                        buildJsonObject {
                                            put("id", m.id)
                                            put("object", "model")
                                            put("created", (m.importedAtMs / 1000L).coerceAtLeast(0L))
                                            put("owned_by", "kuro-local")
                                            put("name", m.displayName)
                                            put("format", m.resolvedFormatLabel())
                                            put("context_length", m.contextTokens)
                                        }
                                    )
                                }
                            }
                        )
                    }.toString()
                    writeJson(output, 200, "OK", payload)
                }

                (pathOnly == "/v1/chat/completions" || pathOnly == "/chat/completions") &&
                    req.method.equals("POST", ignoreCase = true) -> {
                    handleChatCompletions(output, req.bodyText)
                }

                else -> {
                    writeJsonError(output, 404, "Endpoint not found: $pathOnly", "not_found_error")
                }
            }
        }
    }

    private suspend fun handleChatCompletions(output: BufferedOutputStream, bodyText: String) {
        val ctx = appContextRef
        if (ctx == null) {
            writeJsonError(output, 503, "Local engine not initialized.", "server_error")
            return
        }
        val json = runCatching { AiChatJson.parseToJsonElement(bodyText).jsonObject }.getOrNull()
        if (json == null) {
            writeJsonError(output, 400, "Invalid JSON body.", "invalid_request_error")
            return
        }

        val models = modelProvider()
        if (models.isEmpty()) {
            writeJsonError(output, 404, "No local models installed in Kuro.", "model_not_found")
            return
        }

        val requestedModelId = json["model"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val chosenModel = models.firstOrNull {
            it.id.equals(requestedModelId, ignoreCase = true) ||
                it.displayName.equals(requestedModelId, ignoreCase = true) ||
                it.fileName.equals(requestedModelId, ignoreCase = true)
        } ?: defaultModelIdProvider()?.let { defId ->
            models.firstOrNull { it.id == defId }
        } ?: models.first()

        val rawMessages = json["messages"] as? JsonArray
        if (rawMessages == null || rawMessages.isEmpty()) {
            writeJsonError(output, 400, "Missing non-empty 'messages' array.", "invalid_request_error")
            return
        }

        val sysParts = mutableListOf<String>()
        val chatMessages = mutableListOf<AiChatPromptMessage>()
        for (el in rawMessages) {
            val obj = el as? JsonObject ?: continue
            val role = obj["role"]?.jsonPrimitive?.contentOrNull?.lowercase().orEmpty()
            val content = obj["content"]?.jsonPrimitive?.contentOrNull.orEmpty()
            if (content.isBlank()) continue
            when (role) {
                "system" -> sysParts += content
                "assistant" -> chatMessages += AiChatPromptMessage("assistant", content)
                else -> chatMessages += AiChatPromptMessage("user", content)
            }
        }
        if (chatMessages.isEmpty()) {
            writeJsonError(output, 400, "No usable messages found in request.", "invalid_request_error")
            return
        }

        val stream = json["stream"]?.jsonPrimitive?.contentOrNull?.equals("true", ignoreCase = true) == true
        val temperature = json["temperature"]?.jsonPrimitive?.floatOrNull ?: 0.8f
        val topP = json["top_p"]?.jsonPrimitive?.floatOrNull ?: 0.95f
        val topK = json["top_k"]?.jsonPrimitive?.intOrNull ?: 40
        val maxTokens = json["max_tokens"]?.jsonPrimitive?.intOrNull
            ?: json["max_completion_tokens"]?.jsonPrimitive?.intOrNull
            ?: 1024

        val params = AiChatGenerationParams(
            temperature = temperature,
            topP = topP,
            topK = topK,
            maxOutputTokens = maxTokens.coerceIn(32, 4096)
        )
        val builtPrompt = AiChatBuiltPrompt(
            systemPrompt = sysParts.joinToString("\n\n"),
            messages = chatMessages,
            omittedEarlierCount = 0
        )

        val servedCount = requestCounter.incrementAndGet()
        _status.value = _status.value.copy(requestsServed = servedCount)

        val completionId = "chatcmpl-${UUID.randomUUID().toString().replace("-", "").take(20)}"
        val createdSec = System.currentTimeMillis() / 1000L

        if (stream) {
            writeSseHeaders(output)
            val result = AiChatLocalModelEngine.generateStream(
                context = ctx,
                conversationId = "api_$completionId",
                model = chosenModel,
                prompt = builtPrompt,
                charName = "Assistant",
                userName = "User",
                params = params,
                stream = true,
                onDelta = { delta ->
                    if (delta.isNotEmpty()) {
                        val chunk = buildJsonObject {
                            put("id", completionId)
                            put("object", "chat.completion.chunk")
                            put("created", createdSec)
                            put("model", chosenModel.id)
                            put(
                                "choices",
                                buildJsonArray {
                                    add(
                                        buildJsonObject {
                                            put("index", 0)
                                            put(
                                                "delta",
                                                buildJsonObject { put("content", delta) }
                                            )
                                            put("finish_reason", JsonNull)
                                        }
                                    )
                                }
                            )
                        }.toString()
                        runCatching {
                            output.write("data: $chunk\n\n".toByteArray(Charsets.UTF_8))
                            output.flush()
                        }
                    }
                }
            )
            when (result) {
                is AiChatCompletionResult.Success -> {
                    val doneChunk = buildJsonObject {
                        put("id", completionId)
                        put("object", "chat.completion.chunk")
                        put("created", createdSec)
                        put("model", chosenModel.id)
                        put(
                            "choices",
                            buildJsonArray {
                                add(
                                    buildJsonObject {
                                        put("index", 0)
                                        put("delta", buildJsonObject {})
                                        put("finish_reason", "stop")
                                    }
                                )
                            }
                        )
                    }.toString()
                    runCatching {
                        output.write("data: $doneChunk\n\ndata: [DONE]\n\n".toByteArray(Charsets.UTF_8))
                        output.flush()
                    }
                }
                is AiChatCompletionResult.Cancelled -> {
                    runCatching {
                        output.write("data: [DONE]\n\n".toByteArray(Charsets.UTF_8))
                        output.flush()
                    }
                }
                is AiChatCompletionResult.Failure -> {
                    val errObj = buildJsonObject {
                        put(
                            "error",
                            buildJsonObject {
                                put("message", result.message)
                                put("type", "server_error")
                            }
                        )
                    }.toString()
                    runCatching {
                        output.write("data: $errObj\n\ndata: [DONE]\n\n".toByteArray(Charsets.UTF_8))
                        output.flush()
                    }
                }
            }
        } else {
            val result = AiChatLocalModelEngine.generateStream(
                context = ctx,
                conversationId = "api_$completionId",
                model = chosenModel,
                prompt = builtPrompt,
                charName = "Assistant",
                userName = "User",
                params = params,
                stream = false,
                onDelta = {}
            )
            when (result) {
                is AiChatCompletionResult.Success -> {
                    val metrics = AiChatLocalModelEngine.metrics.value
                    val promptTokens = AiChatLocalModelValidator.estimateTokens(builtPrompt.systemPrompt) +
                        builtPrompt.messages.sumOf { AiChatLocalModelValidator.estimateTokens(it.content) }
                    val completionTokens = if (metrics.generatedTokens > 0) {
                        metrics.generatedTokens
                    } else {
                        AiChatLocalModelValidator.estimateTokens(result.text)
                    }
                    val resp = buildJsonObject {
                        put("id", completionId)
                        put("object", "chat.completion")
                        put("created", createdSec)
                        put("model", chosenModel.id)
                        put(
                            "choices",
                            buildJsonArray {
                                add(
                                    buildJsonObject {
                                        put("index", 0)
                                        put(
                                            "message",
                                            buildJsonObject {
                                                put("role", "assistant")
                                                put("content", result.text)
                                            }
                                        )
                                        put("finish_reason", "stop")
                                    }
                                )
                            }
                        )
                        put(
                            "usage",
                            buildJsonObject {
                                put("prompt_tokens", promptTokens)
                                put("completion_tokens", completionTokens)
                                put("total_tokens", promptTokens + completionTokens)
                            }
                        )
                    }.toString()
                    writeJson(output, 200, "OK", resp)
                }
                is AiChatCompletionResult.Cancelled -> {
                    writeJsonError(output, 499, "Generation cancelled.", "cancelled")
                }
                is AiChatCompletionResult.Failure -> {
                    writeJsonError(output, 500, result.message, "server_error")
                }
            }
        }
    }

    private fun isAuthorized(headers: Map<String, String>): Boolean {
        val expected = requiredToken
        if (expected.isEmpty()) return true
        val auth = headers["authorization"].orEmpty()
        val supplied = if (auth.startsWith("Bearer ", ignoreCase = true)) {
            auth.substring(7).trim()
        } else {
            headers["x-api-key"].orEmpty().trim()
        }
        if (supplied.isEmpty()) return false
        return MessageDigest.isEqual(
            expected.toByteArray(Charsets.UTF_8),
            supplied.toByteArray(Charsets.UTF_8)
        )
    }

    private data class ParsedHttpRequest(
        val method: String,
        val path: String,
        val headers: Map<String, String>,
        val bodyText: String
    )

    private fun readHttpRequest(input: BufferedInputStream): ParsedHttpRequest? {
        val headerBuf = ByteArrayOutputStream()
        var matched = 0
        while (headerBuf.size() < MAX_REQUEST_HEADER_BYTES) {
            val b = input.read()
            if (b == -1) return null
            headerBuf.write(b)
            matched = when {
                (matched == 0 || matched == 2) && b == '\r'.code -> matched + 1
                (matched == 1 || matched == 3) && b == '\n'.code -> matched + 1
                b == '\r'.code -> 1
                else -> 0
            }
            if (matched == 4) break
        }
        val headerStr = headerBuf.toString(Charsets.UTF_8.name())
        val lines = headerStr.split("\r\n").filter { it.isNotEmpty() }
        if (lines.isEmpty()) return null
        val reqParts = lines.first().split(' ')
        if (reqParts.size < 2) return null
        val method = reqParts[0].trim()
        val path = reqParts[1].trim()
        val headers = linkedMapOf<String, String>()
        for (i in 1 until lines.size) {
            val line = lines[i]
            val idx = line.indexOf(':')
            if (idx > 0) {
                headers[line.substring(0, idx).trim().lowercase()] = line.substring(idx + 1).trim()
            }
        }
        val contentLength = headers["content-length"]?.toIntOrNull()?.coerceIn(0, MAX_REQUEST_BODY_BYTES) ?: 0
        val bodyBytes = if (contentLength > 0) {
            val buf = ByteArray(contentLength)
            var off = 0
            while (off < contentLength) {
                val n = input.read(buf, off, contentLength - off)
                if (n <= 0) break
                off += n
            }
            if (off == contentLength) buf else buf.copyOf(off)
        } else {
            ByteArray(0)
        }
        return ParsedHttpRequest(
            method = method,
            path = path,
            headers = headers,
            bodyText = String(bodyBytes, Charsets.UTF_8)
        )
    }

    private fun writeSseHeaders(output: OutputStream) {
        val header = buildString {
            append("HTTP/1.1 200 OK\r\n")
            append("Content-Type: text/event-stream; charset=utf-8\r\n")
            append("Cache-Control: no-cache\r\n")
            append("Connection: close\r\n")
            append("Access-Control-Allow-Origin: *\r\n")
            append("Access-Control-Allow-Headers: Content-Type, Authorization, X-API-Key\r\n")
            append("Access-Control-Allow-Methods: GET, POST, OPTIONS\r\n")
            append("\r\n")
        }
        output.write(header.toByteArray(Charsets.UTF_8))
        output.flush()
    }

    private fun writeJson(output: OutputStream, code: Int, reason: String, json: String) {
        writeResponse(output, code, reason, "application/json; charset=utf-8", json.toByteArray(Charsets.UTF_8))
    }

    private fun writeJsonError(output: OutputStream, code: Int, message: String, type: String) {
        val payload = buildJsonObject {
            put(
                "error",
                buildJsonObject {
                    put("message", message)
                    put("type", type)
                }
            )
        }.toString()
        val reason = when (code) {
            400 -> "Bad Request"
            401 -> "Unauthorized"
            404 -> "Not Found"
            499 -> "Client Closed Request"
            503 -> "Service Unavailable"
            else -> "Internal Server Error"
        }
        writeJson(output, code, reason, payload)
    }

    private fun writeResponse(
        output: OutputStream,
        code: Int,
        reason: String,
        contentType: String,
        bytes: ByteArray
    ) {
        val header = buildString {
            append("HTTP/1.1 $code $reason\r\n")
            append("Content-Type: $contentType\r\n")
            append("Content-Length: ${bytes.size}\r\n")
            append("Connection: close\r\n")
            append("Access-Control-Allow-Origin: *\r\n")
            append("Access-Control-Allow-Headers: Content-Type, Authorization, X-API-Key\r\n")
            append("Access-Control-Allow-Methods: GET, POST, OPTIONS\r\n")
            append("\r\n")
        }
        runCatching {
            output.write(header.toByteArray(Charsets.UTF_8))
            if (bytes.isNotEmpty()) output.write(bytes)
            output.flush()
        }
    }
}
