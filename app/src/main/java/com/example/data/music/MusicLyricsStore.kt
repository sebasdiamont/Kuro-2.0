package com.example.data.music

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Offline persistent store & online lookup (LRCLIB) for per-song lyrics.
 * Stores lyrics JSON inside `filesDir/kuro_music_lyrics/{trackId}.json`.
 * Preserves manual edits cleanly and parses LRC timestamps `[mm:ss.xx]` for synchronized display.
 */
class MusicLyricsStore(context: Context) {

    private val appContext = context.applicationContext
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true; encodeDefaults = true }
    private val lyricsDir = File(appContext.filesDir, "kuro_music_lyrics").apply { mkdirs() }

    private val _lyricsTrackIds = MutableStateFlow<Set<String>>(emptySet())
    val lyricsTrackIds: StateFlow<Set<String>> = _lyricsTrackIds.asStateFlow()

    init {
        refreshIndexSync()
    }

    fun refreshIndexSync() {
        val ids = lyricsDir.listFiles()
            ?.filter { it.isFile && it.extension.equals("json", ignoreCase = true) && it.length() > 0L }
            ?.map { it.nameWithoutExtension }
            ?.toSet()
            ?: emptySet()
        _lyricsTrackIds.value = ids
    }

    private fun fileFor(trackId: String): File {
        val safe = trackId.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        return File(lyricsDir, "$safe.json")
    }

    suspend fun loadLyrics(trackId: String): MusicLyricsEntry? = withContext(Dispatchers.IO) {
        val f = fileFor(trackId)
        if (!f.exists() || f.length() <= 0L) return@withContext null
        runCatching { json.decodeFromString<MusicLyricsEntry>(f.readText()) }.getOrNull()
    }

    suspend fun saveLyrics(
        trackId: String,
        rawTextOrLrc: String,
        isManualEdited: Boolean,
        sourceLabel: String = if (isManualEdited) "Manual" else "En línea",
        offsetMs: Long = 0L
    ): MusicLyricsEntry = withContext(Dispatchers.IO) {
        val trimmed = rawTextOrLrc.trim()
        val parsedLrc = parseLrcLines(trimmed)
        val plain = if (parsedLrc.isNotEmpty()) {
            parsedLrc.joinToString("\n") { it.text }
        } else {
            stripLrcTimestamps(trimmed)
        }
        val entry = MusicLyricsEntry(
            trackId = trackId,
            plainLyrics = plain,
            rawLrc = if (parsedLrc.isNotEmpty()) trimmed else "",
            syncedLines = parsedLrc,
            isManualEdited = isManualEdited,
            sourceLabel = sourceLabel,
            offsetMs = offsetMs,
            updatedAtMs = System.currentTimeMillis()
        )
        writeEntryLocked(entry)
        entry
    }

    suspend fun updateLyricsOffset(trackId: String, newOffsetMs: Long): MusicLyricsEntry? = withContext(Dispatchers.IO) {
        val current = loadLyrics(trackId) ?: return@withContext null
        val clamped = newOffsetMs.coerceIn(-15_000L, 15_000L)
        val updated = current.copy(offsetMs = clamped, updatedAtMs = System.currentTimeMillis())
        writeEntryLocked(updated)
        updated
    }

    private fun writeEntryLocked(entry: MusicLyricsEntry) {
        val target = fileFor(entry.trackId)
        val tmp = File(lyricsDir, "${target.name}.tmp")
        tmp.writeText(json.encodeToString(entry))
        if (!tmp.renameTo(target)) {
            tmp.copyTo(target, overwrite = true)
            tmp.delete()
        }
        refreshIndexSync()
    }

    suspend fun deleteLyrics(trackId: String) = withContext(Dispatchers.IO) {
        deleteLyricsSync(trackId)
    }

    fun deleteLyricsSync(trackId: String) {
        runCatching { fileFor(trackId).delete() }
        refreshIndexSync()
    }

    suspend fun searchOnlineLyrics(
        trackTitle: String,
        artistName: String,
        customQuery: String = "",
        videoId: String? = null,
        innertubeService: KuroMusicInnertubeService? = null
    ): Result<List<MusicLyricsSearchCandidate>> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanTitle = cleanTrackQuery(trackTitle)
            val cleanArtist = cleanArtistQuery(artistName)
            val queriesToTry = buildList {
                if (customQuery.isNotBlank()) {
                    add("https://lrclib.net/api/search?q=${urlEnc(customQuery.trim())}")
                } else {
                    if (cleanTitle.isNotBlank() && cleanArtist.isNotBlank() && !cleanArtist.equals("Artista desconocido", true)) {
                        add("https://lrclib.net/api/search?track_name=${urlEnc(cleanTitle)}&artist_name=${urlEnc(cleanArtist)}")
                    }
                    val combined = listOf(cleanArtist.takeIf { !it.equals("Artista desconocido", true) }, cleanTitle)
                        .filterNotNull()
                        .joinToString(" ")
                        .trim()
                    if (combined.isNotBlank()) {
                        add("https://lrclib.net/api/search?q=${urlEnc(combined)}")
                    }
                    if (cleanTitle.isNotBlank()) {
                        add("https://lrclib.net/api/search?q=${urlEnc(cleanTitle)}")
                    }
                }
            }.distinct()

            val collected = LinkedHashMap<String, MusicLyricsSearchCandidate>()
            for (endpoint in queriesToTry) {
                val body = httpGetJson(endpoint) ?: continue
                val arr = runCatching { json.parseToJsonElement(body) as? JsonArray }.getOrNull() ?: continue
                for (el in arr) {
                    val obj = el as? JsonObject ?: continue
                    val instrumental = obj["instrumental"]?.jsonPrimitive?.booleanOrNull ?: false
                    val plain = obj["plainLyrics"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                    val synced = obj["syncedLyrics"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                    if (plain.isBlank() && synced.isBlank() && !instrumental) continue
                    val id = obj["id"]?.jsonPrimitive?.contentOrNull ?: "${collected.size}"
                    val tName = obj["trackName"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                    val aName = obj["artistName"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                    val albName = obj["albumName"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                    val dur = obj["duration"]?.jsonPrimitive?.intOrNull
                        ?: obj["duration"]?.jsonPrimitive?.contentOrNull?.toDoubleOrNull()?.toInt()
                        ?: 0
                    val key = "${tName.lowercase()}|${aName.lowercase()}|${synced.isNotBlank()}"
                    if (!collected.containsKey(key)) {
                        collected[key] = MusicLyricsSearchCandidate(
                            id = id,
                            trackName = tName.ifBlank { trackTitle },
                            artistName = aName.ifBlank { artistName },
                            albumName = albName,
                            durationSec = dur,
                            plainLyrics = plain,
                            syncedLyrics = synced,
                            instrumental = instrumental
                        )
                    }
                }
                if (collected.size >= 8) break
            }

            if (!videoId.isNullOrBlank() && innertubeService != null) {
                val (ytmSynced, ytmPlain) = innertubeService.fetchSyncedYtMusicLyrics(videoId)
                val effectivePlain = ytmPlain?.takeIf { it.isNotBlank() }
                    ?: ytmSynced?.let { stripLrcTimestamps(it) }.orEmpty()
                if (!ytmSynced.isNullOrBlank() || effectivePlain.isNotBlank()) {
                    collected["ytm|$videoId"] = MusicLyricsSearchCandidate(
                        id = "ytm_$videoId",
                        trackName = trackTitle,
                        artistName = artistName,
                        albumName = "YouTube Music",
                        durationSec = 0,
                        plainLyrics = effectivePlain,
                        syncedLyrics = ytmSynced.orEmpty(),
                        instrumental = false,
                        sourceTag = "YouTube Music"
                    )
                }
            }

            collected.values.sortedByDescending { it.isSynced }.toList()
        }
    }

    private fun httpGetJson(targetUrl: String): String? = runCatching {
        val conn = (URL(targetUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 10_000
            readTimeout = 12_000
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "KuroLibrary/2.5 (Android)")
        }
        try {
            if (conn.responseCode !in 200..299) return@runCatching null
            conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }.getOrNull()

    private fun urlEnc(value: String): String =
        URLEncoder.encode(value, "UTF-8")

    private fun cleanTrackQuery(raw: String): String =
        raw.replace(Regex("""\s*\((?:official|audio|lyrics|video|hd|4k|visualizer|remaster|feat\.?[^)]*|ft\.?[^)]*)\)""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\s*\[(?:official|audio|lyrics|video|hd|4k|visualizer|mv)\]""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\s+-\s+(?:official|audio|lyrics).*""", RegexOption.IGNORE_CASE), "")
            .trim()

    private fun cleanArtistQuery(raw: String): String =
        raw.replace(Regex("""\s*-\s*Topic$""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""VEVO$""", RegexOption.IGNORE_CASE), "")
            .trim()

    companion object {
        private val LRC_LINE_REGEX = Regex("""\[(\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?]""")

        fun parseLrcLines(raw: String): List<SyncedLyricLine> {
            val out = ArrayList<SyncedLyricLine>()
            raw.lineSequence().forEach { line ->
                val matches = LRC_LINE_REGEX.findAll(line).toList()
                if (matches.isEmpty()) return@forEach
                val text = line.replace(LRC_LINE_REGEX, "").trim()
                matches.forEach { m ->
                    val min = m.groupValues[1].toLongOrNull() ?: 0L
                    val sec = m.groupValues[2].toLongOrNull() ?: 0L
                    val fracStr = m.groupValues[3]
                    val millis = when (fracStr.length) {
                        0 -> 0L
                        1 -> (fracStr.toLongOrNull() ?: 0L) * 100L
                        2 -> (fracStr.toLongOrNull() ?: 0L) * 10L
                        else -> fracStr.take(3).toLongOrNull() ?: 0L
                    }
                    val totalMs = min * 60_000L + sec * 1_000L + millis
                    if (text.isNotBlank()) {
                        out.add(SyncedLyricLine(timeMs = totalMs, text = text))
                    }
                }
            }
            return out.sortedBy { it.timeMs }
        }

        fun stripLrcTimestamps(raw: String): String =
            raw.lineSequence()
                .map { it.replace(LRC_LINE_REGEX, "").trimEnd() }
                .joinToString("\n")
                .trim()
    }
}
