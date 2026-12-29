package com.example.data.editor

import java.util.UUID

object SrtSubtitleParser {
    private val TIMECODE_REGEX = Regex(
        """(\d{1,2}):(\d{2}):(\d{2})[,.](\d{1,3})\s*-->\s*(\d{1,2}):(\d{2}):(\d{2})[,.](\d{1,3})"""
    )

    fun parse(rawContent: String): List<EditorSubtitleCue> {
        val normalized = rawContent
            .replace("\uFEFF", "")
            .replace("\r\n", "\n")
            .replace("\r", "\n")
            .trim()
        if (normalized.isEmpty()) return emptyList()

        val blocks = normalized.split(Regex("""\n\s*\n+"""))
        val cues = mutableListOf<EditorSubtitleCue>()
        for (block in blocks) {
            val lines = block.lines().map { it.trim() }.filter { it.isNotEmpty() }
            if (lines.isEmpty()) continue
            val tcIndex = lines.indexOfFirst { TIMECODE_REGEX.containsMatchIn(it) }
            if (tcIndex < 0) continue
            val match = TIMECODE_REGEX.find(lines[tcIndex]) ?: continue
            val startMs = toMillis(
                match.groupValues[1].toLongOrNull() ?: 0L,
                match.groupValues[2].toLongOrNull() ?: 0L,
                match.groupValues[3].toLongOrNull() ?: 0L,
                match.groupValues[4]
            )
            val endMs = toMillis(
                match.groupValues[5].toLongOrNull() ?: 0L,
                match.groupValues[6].toLongOrNull() ?: 0L,
                match.groupValues[7].toLongOrNull() ?: 0L,
                match.groupValues[8]
            ).coerceAtLeast(startMs + 250L)

            val text = lines.drop(tcIndex + 1)
                .joinToString("\n")
                .replace(Regex("""<[^>]+>"""), "")
                .trim()
            if (text.isNotEmpty()) {
                cues.add(
                    EditorSubtitleCue(
                        id = "sub_${UUID.randomUUID().toString().take(8)}",
                        startMs = startMs,
                        endMs = endMs,
                        text = text
                    )
                )
            }
        }
        return cues.sortedBy { it.startMs }
    }

    private fun toMillis(h: Long, m: Long, s: Long, msDigits: String): Long {
        val padded = msDigits.padEnd(3, '0').take(3).toLongOrNull() ?: 0L
        return ((h * 3600L) + (m * 60L) + s) * 1000L + padded
    }
}
