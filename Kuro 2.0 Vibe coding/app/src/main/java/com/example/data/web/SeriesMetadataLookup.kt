package com.example.data.web

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class SeriesLookupResult(
    val title: String,
    val author: String,
    val genre: String,
    val description: String,
    val coverUrl: String? = null,
    val source: String = ""
)

object SeriesMetadataLookup {

    private const val CONNECT_TIMEOUT_MS = 4500
    private const val READ_TIMEOUT_MS = 5500

    suspend fun searchSeriesMetadata(rawQuery: String): SeriesLookupResult? = withContext(Dispatchers.IO) {
        val query = rawQuery.trim()
        if (query.length < 3) return@withContext null

        queryJikan(query)?.let { return@withContext it }
        queryAniList(query)?.let { return@withContext it }
        null
    }

    private fun queryJikan(query: String): SeriesLookupResult? = runCatching {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val url = URL("https://api.jikan.moe/v4/manga?q=$encoded&limit=1&sfw=false")
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "KuroReader/1.0")
        }
        try {
            if (conn.responseCode !in 200..299) return@runCatching null
            val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val data = JSONObject(body).optJSONArray("data") ?: return@runCatching null
            if (data.length() == 0) return@runCatching null
            val item = data.getJSONObject(0)

            val title = item.optString("title").trim()
            val authorsArr = item.optJSONArray("authors")
            val authors = buildList {
                if (authorsArr != null) {
                    for (i in 0 until authorsArr.length()) {
                        val name = authorsArr.optJSONObject(i)?.optString("name")?.trim().orEmpty()
                        if (name.isNotBlank()) add(normalizePersonName(name))
                    }
                }
            }.distinct().take(2).joinToString(", ")

            val genres = buildList {
                val genresArr = item.optJSONArray("genres")
                if (genresArr != null) {
                    for (i in 0 until genresArr.length()) {
                        val g = genresArr.optJSONObject(i)?.optString("name")?.trim().orEmpty()
                        if (g.isNotBlank()) add(g)
                    }
                }
                val demoArr = item.optJSONArray("demographics")
                if (demoArr != null) {
                    for (i in 0 until demoArr.length()) {
                        val d = demoArr.optJSONObject(i)?.optString("name")?.trim().orEmpty()
                        if (d.isNotBlank()) add(d)
                    }
                }
            }.distinct().take(3).joinToString(", ")

            val synopsis = cleanSynopsis(item.optString("synopsis"))
            val coverUrl = item.optJSONObject("images")
                ?.optJSONObject("jpg")
                ?.let { jpg ->
                    jpg.optString("large_image_url").ifBlank { jpg.optString("image_url") }
                }
                ?.takeIf { it.startsWith("http") }

            if (title.isBlank() && authors.isBlank() && genres.isBlank() && synopsis.isBlank()) {
                return@runCatching null
            }

            SeriesLookupResult(
                title = title,
                author = authors,
                genre = genres,
                description = synopsis,
                coverUrl = coverUrl,
                source = "Jikan"
            )
        } finally {
            conn.disconnect()
        }
    }.getOrNull()

    private fun queryAniList(query: String): SeriesLookupResult? = runCatching {
        val url = URL("https://graphql.anilist.co")
        val gql = """
            query (${"$"}search: String) {
              Media(search: ${"$"}search, type: MANGA) {
                title { romaji english }
                description(asHtml: false)
                genres
                coverImage { large medium }
                staff(perPage: 4, sort: [RELEVANCE]) {
                  edges {
                    role
                    node { name { full } }
                  }
                }
              }
            }
        """.trimIndent()
        val payload = JSONObject()
            .put("query", gql)
            .put("variables", JSONObject().put("search", query))
            .toString()

        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "KuroReader/1.0")
        }
        try {
            conn.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
            if (conn.responseCode !in 200..299) return@runCatching null
            val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val media = JSONObject(body).optJSONObject("data")?.optJSONObject("Media")
                ?: return@runCatching null

            val titleObj = media.optJSONObject("title")
            val title = titleObj?.optString("english")?.ifBlank { titleObj.optString("romaji") }.orEmpty().trim()
            val genresArr = media.optJSONArray("genres")
            val genres = buildList {
                if (genresArr != null) {
                    for (i in 0 until genresArr.length()) {
                        val g = genresArr.optString(i).trim()
                        if (g.isNotBlank()) add(g)
                    }
                }
            }.distinct().take(3).joinToString(", ")

            val edges = media.optJSONObject("staff")?.optJSONArray("edges")
            val author = buildList {
                if (edges != null) {
                    for (i in 0 until edges.length()) {
                        val edge = edges.optJSONObject(i) ?: continue
                        val role = edge.optString("role").lowercase()
                        if (role.contains("story") || role.contains("art") || role.contains("author")) {
                            val name = edge.optJSONObject("node")?.optJSONObject("name")?.optString("full")?.trim().orEmpty()
                            if (name.isNotBlank()) add(name)
                        }
                    }
                }
            }.distinct().take(2).joinToString(", ")

            val desc = cleanSynopsis(media.optString("description"))
            val coverObj = media.optJSONObject("coverImage")
            val coverUrl = coverObj?.optString("large")?.ifBlank { coverObj.optString("medium") }
                ?.takeIf { it.startsWith("http") }

            if (title.isBlank() && author.isBlank() && genres.isBlank() && desc.isBlank()) {
                return@runCatching null
            }

            SeriesLookupResult(
                title = title,
                author = author,
                genre = genres,
                description = desc,
                coverUrl = coverUrl,
                source = "AniList"
            )
        } finally {
            conn.disconnect()
        }
    }.getOrNull()

    suspend fun downloadCoverToLocalFile(
        context: Context,
        seriesId: String,
        imageUrl: String
    ): String? = withContext(Dispatchers.IO) {
        if (!imageUrl.startsWith("http")) return@withContext null
        runCatching {
            val conn = (URL(imageUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 6000
                readTimeout = 8000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "KuroReader/1.0")
            }
            try {
                if (conn.responseCode !in 200..299) return@runCatching null
                val bytes = conn.inputStream.use { it.readBytes() }
                if (bytes.isEmpty() || bytes.size > 12 * 1024 * 1024) return@runCatching null
                val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return@runCatching null
                val coversDir = File(context.filesDir, "kuro_covers").apply { mkdirs() }
                val dest = File(coversDir, "${seriesId}_auto_${System.currentTimeMillis()}.jpg")
                FileOutputStream(dest).use { fos ->
                    bmp.compress(Bitmap.CompressFormat.JPEG, 92, fos)
                }
                bmp.recycle()
                dest.absolutePath
            } finally {
                conn.disconnect()
            }
        }.getOrNull()
    }

    private fun normalizePersonName(raw: String): String {
        val parts = raw.split(",").map { it.trim() }.filter { it.isNotBlank() }
        return if (parts.size == 2) "${parts[1]} ${parts[0]}" else raw
    }

    private fun cleanSynopsis(raw: String): String {
        return raw
            .replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), "\n")
            .replace(Regex("<[^>]+>"), "")
            .replace(Regex("\\[Written by[^]]*]", RegexOption.IGNORE_CASE), "")
            .replace(Regex("\\(Source:[^)]*\\)", RegexOption.IGNORE_CASE), "")
            .replace("&quot;", "\"")
            .replace("&#039;", "'")
            .replace("&amp;", "&")
            .replace(Regex("[ \\t]+"), " ")
            .replace(Regex("\\n{3,}"), "\n\n")
            .trim()
            .take(650)
    }
}
