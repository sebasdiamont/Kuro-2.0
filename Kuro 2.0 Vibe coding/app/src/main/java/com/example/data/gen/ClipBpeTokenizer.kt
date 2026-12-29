package com.example.data.gen

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File

/**
 * Pure Kotlin implementation of OpenAI CLIP byte-level BPE tokenizer.
 * Loads standard Hugging Face diffusers `vocab.json` + `merges.txt` offline.
 */
class ClipBpeTokenizer(
    private val encoder: Map<String, Int>,
    private val bpeRanks: Map<Pair<String, String>, Int>,
    val bosTokenId: Int = DEFAULT_BOS_ID,
    val eosTokenId: Int = DEFAULT_EOS_ID,
    val maxLength: Int = DEFAULT_MAX_LENGTH
) {
    private val byteEncoder: Map<Int, String> = buildBytesToUnicode()
    private val bpeCache = HashMap<String, List<String>>()

    fun encode(text: String, targetLength: Int = maxLength): IntArray {
        val out = IntArray(targetLength) { eosTokenId }
        out[0] = bosTokenId

        val cleaned = text
            .replace(WHITESPACE_REGEX, " ")
            .trim()
            .lowercase()

        if (cleaned.isEmpty()) {
            return out
        }

        val tokenIds = ArrayList<Int>(targetLength)
        for (match in TOKEN_REGEX.findAll(cleaned)) {
            val raw = match.value
            val bytes = raw.toByteArray(Charsets.UTF_8)
            val encodedWord = buildString(bytes.size) {
                for (b in bytes) {
                    append(byteEncoder[b.toInt() and 0xFF] ?: "")
                }
            }
            for (piece in bpe(encodedWord)) {
                val id = encoder[piece]
                if (id != null) {
                    tokenIds.add(id)
                }
            }
        }

        val maxContent = (targetLength - 2).coerceAtLeast(0)
        val count = minOf(tokenIds.size, maxContent)
        for (i in 0 until count) {
            out[i + 1] = tokenIds[i]
        }
        // Remaining indices [count + 1 .. targetLength - 1] stay eosTokenId as in HF CLIPTokenizer
        return out
    }

    private fun bpe(token: String): List<String> {
        bpeCache[token]?.let { return it }
        if (token.isEmpty()) return emptyList()

        var word = ArrayList<String>(token.length)
        for (i in 0 until token.length - 1) {
            word.add(token[i].toString())
        }
        word.add(token[token.length - 1].toString() + "</w>")

        while (word.size > 1) {
            var bestPair: Pair<String, String>? = null
            var bestRank = Int.MAX_VALUE
            for (i in 0 until word.size - 1) {
                val pair = word[i] to word[i + 1]
                val rank = bpeRanks[pair]
                if (rank != null && rank < bestRank) {
                    bestRank = rank
                    bestPair = pair
                }
            }
            if (bestPair == null) break

            val (first, second) = bestPair
            val nextWord = ArrayList<String>(word.size)
            var i = 0
            while (i < word.size) {
                if (i < word.size - 1 && word[i] == first && word[i + 1] == second) {
                    nextWord.add(first + second)
                    i += 2
                } else {
                    nextWord.add(word[i])
                    i += 1
                }
            }
            word = nextWord
        }

        bpeCache[token] = word
        return word
    }

    companion object {
        const val DEFAULT_BOS_ID = 49406
        const val DEFAULT_EOS_ID = 49407
        const val DEFAULT_MAX_LENGTH = 77

        private val WHITESPACE_REGEX = Regex("\\s+")
        private val TOKEN_REGEX = Regex(
            "<\\|startoftext\\|>|<\\|endoftext\\|>|'s|'t|'re|'ve|'m|'ll|'d|[\\p{L}]+|[\\p{N}]|[^\\s\\p{L}\\p{N}]+"
        )

        fun fromFiles(vocabFile: File, mergesFile: File): ClipBpeTokenizer {
            require(vocabFile.exists()) { "Falta tokenizer/vocab.json en ${vocabFile.parent}" }
            require(mergesFile.exists()) { "Falta tokenizer/merges.txt en ${mergesFile.parent}" }
            return fromText(vocabFile.readText(), mergesFile.readText())
        }

        fun fromText(vocabJsonText: String, mergesText: String): ClipBpeTokenizer {
            val jsonObj = Json.parseToJsonElement(vocabJsonText).jsonObject
            val encoder = HashMap<String, Int>(jsonObj.size)
            for ((k, v) in jsonObj) {
                encoder[k] = v.jsonPrimitive.int
            }

            val bpeRanks = HashMap<Pair<String, String>, Int>(50_000)
            var rank = 0
            mergesText.lineSequence().forEachIndexed { idx, rawLine ->
                val line = rawLine.trim()
                if (idx == 0 && line.startsWith("#version")) return@forEachIndexed
                if (line.isEmpty()) return@forEachIndexed
                val space = line.indexOf(' ')
                if (space > 0 && space < line.length - 1) {
                    val left = line.substring(0, space)
                    val right = line.substring(space + 1)
                    bpeRanks[left to right] = rank++
                }
            }

            val bos = encoder["<|startoftext|>"] ?: DEFAULT_BOS_ID
            val eos = encoder["<|endoftext|>"] ?: DEFAULT_EOS_ID
            return ClipBpeTokenizer(encoder, bpeRanks, bos, eos, DEFAULT_MAX_LENGTH)
        }

        private fun buildBytesToUnicode(): Map<Int, String> {
            val bs = ArrayList<Int>(256)
            for (c in '!'.code..'~'.code) bs.add(c)
            for (c in '¡'.code..'¬'.code) bs.add(c)
            for (c in '®'.code..'ÿ'.code) bs.add(c)

            val cs = bs.toMutableList()
            var n = 0
            for (b in 0..255) {
                if (b !in bs) {
                    bs.add(b)
                    cs.add(256 + n)
                    n++
                }
            }
            val map = HashMap<Int, String>(256)
            for (i in bs.indices) {
                map[bs[i]] = cs[i].toChar().toString()
            }
            return map
        }
    }
}
