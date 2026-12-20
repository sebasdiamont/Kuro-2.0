package com.example.data.aichat

import java.io.BufferedInputStream
import java.io.DataInputStream
import java.io.EOFException
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Pure-Kotlin binary GGUF (v2/v3) header parser.
 * Reads only metadata key/value entries at the beginning of a `.gguf` file without
 * loading tensor weights into memory, with strict size bounds so malformed files
 * never trigger OOM or long stalls.
 */
data class GgufMetadata(
    val version: Int,
    val tensorCount: Long,
    val kvCount: Long,
    val architecture: String = "",
    val name: String = "",
    val sizeLabel: String = "",
    val contextLength: Int? = null,
    val blockCount: Int? = null,
    val quantizationLabel: String = "",
    val hasChatTemplate: Boolean = false
) {
    val isValid: Boolean get() = version in 1..3 && tensorCount >= 0L
}

object GgufMetadataParser {

    private const val GGUF_MAGIC = 0x46554747 // "GGUF" in little-endian
    private const val MAX_METADATA_KEYS = 2048
    private const val MAX_STRING_BYTES = 256 * 1024
    private const val MAX_ARRAY_ELEMENTS_TO_SKIP = 100_000

    private const val TYPE_UINT8 = 0
    private const val TYPE_INT8 = 1
    private const val TYPE_UINT16 = 2
    private const val TYPE_INT16 = 3
    private const val TYPE_UINT32 = 4
    private const val TYPE_INT32 = 5
    private const val TYPE_FLOAT32 = 6
    private const val TYPE_BOOL = 7
    private const val TYPE_STRING = 8
    private const val TYPE_ARRAY = 9
    private const val TYPE_UINT64 = 10
    private const val TYPE_INT64 = 11
    private const val TYPE_FLOAT64 = 12

    fun isGgufFileName(fileName: String): Boolean =
        fileName.trim().endsWith(".gguf", ignoreCase = true)

    fun hasGgufMagic(file: File): Boolean {
        if (!file.isFile || file.length() < 4L) return false
        return runCatching {
            FileInputStream(file).use { inp ->
                val b = ByteArray(4)
                if (inp.read(b) != 4) return false
                readIntLe(b, 0) == GGUF_MAGIC
            }
        }.getOrDefault(false)
    }

    fun parse(file: File): GgufMetadata? {
        if (!file.isFile || file.length() < 24L) return null
        return runCatching {
            DataInputStream(BufferedInputStream(FileInputStream(file), 64 * 1024)).use { din ->
                val header = ByteArray(24)
                din.readFully(header)
                val magic = readIntLe(header, 0)
                if (magic != GGUF_MAGIC) return null

                val version = readIntLe(header, 4)
                if (version !in 2..3) {
                    return GgufMetadata(version = version, tensorCount = 0L, kvCount = 0L)
                }
                val tensorCount = readLongLe(header, 8)
                val kvCount = readLongLe(header, 16)
                if (tensorCount < 0L || kvCount < 0L) return null

                var arch = ""
                var modelName = ""
                var basename = ""
                var sizeLabel = ""
                var fileType: Int? = null
                var ctxLen: Int? = null
                var blockCount: Int? = null
                var hasChatTemplate = false

                val keysToRead = kvCount.coerceAtMost(MAX_METADATA_KEYS.toLong()).toInt()
                val scratch = ByteArray(8)

                for (i in 0 until keysToRead) {
                    val key = readGgufString(din, scratch) ?: break
                    val valueType = readUInt32Le(din, scratch)

                    when {
                        key == "general.architecture" && valueType == TYPE_STRING -> {
                            arch = readGgufString(din, scratch).orEmpty().take(64)
                        }
                        key == "general.name" && valueType == TYPE_STRING -> {
                            modelName = readGgufString(din, scratch).orEmpty().take(120)
                        }
                        key == "general.basename" && valueType == TYPE_STRING -> {
                            basename = readGgufString(din, scratch).orEmpty().take(80)
                        }
                        key == "general.size_label" && valueType == TYPE_STRING -> {
                            sizeLabel = readGgufString(din, scratch).orEmpty().take(32)
                        }
                        key == "general.file_type" && (valueType == TYPE_UINT32 || valueType == TYPE_INT32) -> {
                            fileType = readUInt32Le(din, scratch)
                        }
                        key == "tokenizer.chat_template" && valueType == TYPE_STRING -> {
                            hasChatTemplate = true
                            skipGgufString(din, scratch)
                        }
                        key.endsWith(".context_length") && (valueType == TYPE_UINT32 || valueType == TYPE_INT32 || valueType == TYPE_UINT64) -> {
                            val parsed = if (valueType == TYPE_UINT64) {
                                readUInt64Le(din, scratch).coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()
                            } else {
                                readUInt32Le(din, scratch)
                            }
                            if (parsed in 256..1_048_576) {
                                ctxLen = parsed
                            }
                        }
                        key.endsWith(".block_count") && (valueType == TYPE_UINT32 || valueType == TYPE_INT32) -> {
                            val parsed = readUInt32Le(din, scratch)
                            if (parsed in 1..1024) {
                                blockCount = parsed
                            }
                        }
                        else -> {
                            if (!skipValue(din, valueType, scratch)) break
                        }
                    }
                }

                val quantLabel = fileType?.let { mapFileTypeToQuantLabel(it) }
                    ?: inferQuantFromFileName(file.name)

                GgufMetadata(
                    version = version,
                    tensorCount = tensorCount,
                    kvCount = kvCount,
                    architecture = arch,
                    name = modelName.ifBlank { basename },
                    sizeLabel = sizeLabel,
                    contextLength = ctxLen,
                    blockCount = blockCount,
                    quantizationLabel = quantLabel,
                    hasChatTemplate = hasChatTemplate
                )
            }
        }.getOrNull()
    }

    fun inferQuantFromFileName(fileName: String): String {
        val match = Regex("""(?i)(IQ[1-4]_[A-Z0-9]+|Q[2-8]_[A-Z0-9]+|F16|BF16|F32)""").find(fileName)
        return match?.value?.uppercase().orEmpty()
    }

    private fun mapFileTypeToQuantLabel(fileType: Int): String = when (fileType) {
        0 -> "F32"
        1 -> "F16"
        2 -> "Q4_0"
        3 -> "Q4_1"
        7 -> "Q8_0"
        8 -> "Q5_0"
        9 -> "Q5_1"
        10 -> "Q2_K"
        11 -> "Q3_K_S"
        12 -> "Q3_K_M"
        13 -> "Q3_K_L"
        14 -> "Q4_K_S"
        15 -> "Q4_K_M"
        16 -> "Q5_K_S"
        17 -> "Q5_K_M"
        18 -> "Q6_K"
        19 -> "IQ2_XXS"
        20 -> "IQ2_XS"
        21 -> "Q2_K_S"
        22 -> "IQ3_XS"
        23 -> "IQ3_XXS"
        24 -> "IQ1_S"
        25 -> "IQ4_NL"
        26 -> "IQ3_S"
        27 -> "IQ3_M"
        28 -> "IQ2_S"
        29 -> "IQ2_M"
        30 -> "IQ4_XS"
        31 -> "IQ1_M"
        32 -> "BF16"
        else -> ""
    }

    private fun readGgufString(din: DataInputStream, scratch: ByteArray): String? {
        val len = readUInt64Le(din, scratch)
        if (len < 0L || len > MAX_STRING_BYTES.toLong()) {
            if (len > 0L) skipFully(din, len)
            return null
        }
        if (len == 0L) return ""
        val buf = ByteArray(len.toInt())
        din.readFully(buf)
        return String(buf, Charsets.UTF_8)
    }

    private fun skipGgufString(din: DataInputStream, scratch: ByteArray): Boolean {
        val len = readUInt64Le(din, scratch)
        if (len < 0L) return false
        return skipFully(din, len)
    }

    private fun skipValue(din: DataInputStream, valueType: Int, scratch: ByteArray): Boolean = when (valueType) {
        TYPE_UINT8, TYPE_INT8, TYPE_BOOL -> skipFully(din, 1L)
        TYPE_UINT16, TYPE_INT16 -> skipFully(din, 2L)
        TYPE_UINT32, TYPE_INT32, TYPE_FLOAT32 -> skipFully(din, 4L)
        TYPE_UINT64, TYPE_INT64, TYPE_FLOAT64 -> skipFully(din, 8L)
        TYPE_STRING -> skipGgufString(din, scratch)
        TYPE_ARRAY -> {
            val elemType = readUInt32Le(din, scratch)
            val count = readUInt64Le(din, scratch)
            if (count < 0L || count > MAX_ARRAY_ELEMENTS_TO_SKIP.toLong()) return false
            val fixedSize = fixedTypeSize(elemType)
            if (fixedSize > 0) {
                skipFully(din, fixedSize * count)
            } else {
                var ok = true
                var idx = 0L
                while (idx < count) {
                    if (!skipValue(din, elemType, scratch)) {
                        ok = false
                        break
                    }
                    idx++
                }
                ok
            }
        }
        else -> false
    }

    private fun fixedTypeSize(type: Int): Int = when (type) {
        TYPE_UINT8, TYPE_INT8, TYPE_BOOL -> 1
        TYPE_UINT16, TYPE_INT16 -> 2
        TYPE_UINT32, TYPE_INT32, TYPE_FLOAT32 -> 4
        TYPE_UINT64, TYPE_INT64, TYPE_FLOAT64 -> 8
        else -> -1
    }

    private fun skipFully(inp: InputStream, bytes: Long): Boolean {
        var remaining = bytes
        while (remaining > 0L) {
            val skipped = inp.skip(remaining)
            if (skipped > 0L) {
                remaining -= skipped
            } else {
                if (inp.read() == -1) return false
                remaining--
            }
        }
        return true
    }

    private fun readUInt32Le(din: DataInputStream, scratch: ByteArray): Int {
        din.readFully(scratch, 0, 4)
        return readIntLe(scratch, 0)
    }

    private fun readUInt64Le(din: DataInputStream, scratch: ByteArray): Long {
        din.readFully(scratch, 0, 8)
        return readLongLe(scratch, 0)
    }

    private fun readIntLe(buf: ByteArray, offset: Int): Int =
        ByteBuffer.wrap(buf, offset, 4).order(ByteOrder.LITTLE_ENDIAN).int

    private fun readLongLe(buf: ByteArray, offset: Int): Long =
        ByteBuffer.wrap(buf, offset, 8).order(ByteOrder.LITTLE_ENDIAN).long
}
