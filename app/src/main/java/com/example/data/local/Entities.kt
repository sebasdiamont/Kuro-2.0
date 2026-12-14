package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.data.model.Bookmark
import com.example.data.model.Collection
import com.example.data.model.MangaChapter
import com.example.data.model.MangaItem
import com.example.data.model.ReadingDirection
import com.example.data.model.ReadingStatus
import com.example.data.model.Series
import com.example.data.model.StorageType
import com.example.data.model.SupportedFormat
import kotlinx.serialization.json.Json

private val entityJson = Json { ignoreUnknownKeys = true; encodeDefaults = true }

private fun decodeStringList(raw: String): List<String> {
    if (raw.isBlank() || raw == "[]") return emptyList()
    return runCatching { entityJson.decodeFromString<List<String>>(raw) }.getOrDefault(emptyList())
}

private fun encodeStringList(list: List<String>): String {
    if (list.isEmpty()) return "[]"
    return entityJson.encodeToString(list)
}

private fun decodeChapters(raw: String): List<MangaChapter> {
    if (raw.isBlank() || raw == "[]") return emptyList()
    return runCatching { entityJson.decodeFromString<List<MangaChapter>>(raw) }.getOrDefault(emptyList())
}

private fun encodeChapters(list: List<MangaChapter>): String {
    if (list.isEmpty()) return "[]"
    return entityJson.encodeToString(list)
}

@Entity(tableName = "mangas")
data class MangaEntity(
    @PrimaryKey val id: String,
    val title: String,
    val originalFilename: String,
    val author: String,
    val description: String,
    val formatName: String,
    val coverPath: String,
    val pageCount: Int,
    val currentPage: Int,
    val scrollPosition: Int,
    val lastReadDate: Long,
    val addedDate: Long,
    val statusName: String,
    val collectionsJson: String,
    val tagsJson: String,
    val genre: String,
    val readingDirectionName: String,
    val fileSize: Long,
    val isFavorite: Boolean,
    val chaptersJson: String,
    val rating: Float?,
    val seriesId: String?,
    val volumeNumber: Int?,
    val volumeLabel: String?,
    val orderIndex: Int?,
    val storageTypeName: String,
    val isAvailable: Boolean,
    val fileUri: String?,
    val internalFilePath: String?,
    val language: String = ""
)

@Entity(tableName = "series")
data class SeriesEntity(
    @PrimaryKey val id: String,
    val title: String,
    val description: String,
    val author: String,
    val genre: String,
    val coverPath: String?,
    val tomeIdsJson: String,
    val sortBy: String,
    val createdAt: Long,
    val updatedAt: Long
)

@Entity(tableName = "collections")
data class CollectionEntity(
    @PrimaryKey val id: String,
    val name: String,
    val description: String,
    val color: String,
    val iconName: String,
    val isPinned: Boolean,
    val createdAt: Long
)

@Entity(tableName = "bookmarks")
data class BookmarkEntity(
    @PrimaryKey val id: String,
    val mangaId: String,
    val chapterId: String?,
    val pageNumber: Int,
    val note: String?,
    val createdAt: Long
)

fun MangaEntity.toDomain(): MangaItem {
    val collections = decodeStringList(collectionsJson)
    val tags = decodeStringList(tagsJson)
    val chapters = decodeChapters(chaptersJson)
    return MangaItem(
        id = id,
        title = title,
        originalFilename = originalFilename,
        author = author,
        description = description,
        format = SupportedFormat.entries.firstOrNull { it.name == formatName } ?: SupportedFormat.CBZ,
        coverPath = coverPath,
        pageCount = pageCount,
        currentPage = currentPage,
        scrollPosition = scrollPosition,
        lastReadDate = lastReadDate,
        addedDate = addedDate,
        status = ReadingStatus.entries.firstOrNull { it.name == statusName } ?: ReadingStatus.READING,
        collections = collections,
        tags = tags,
        genre = genre,
        readingDirection = ReadingDirection.entries.firstOrNull { it.name == readingDirectionName } ?: ReadingDirection.RTL,
        fileSize = fileSize,
        isFavorite = isFavorite,
        chapters = chapters,
        rating = rating,
        seriesId = seriesId,
        volumeNumber = volumeNumber,
        volumeLabel = volumeLabel,
        orderIndex = orderIndex,
        storageType = StorageType.entries.firstOrNull { it.name == storageTypeName } ?: StorageType.REFERENCE,
        isAvailable = isAvailable,
        fileUri = fileUri,
        internalFilePath = internalFilePath,
        language = language
    )
}

fun MangaItem.toEntity(): MangaEntity = MangaEntity(
    id = id,
    title = title,
    originalFilename = originalFilename,
    author = author,
    description = description,
    formatName = format.name,
    coverPath = coverPath,
    pageCount = pageCount,
    currentPage = currentPage,
    scrollPosition = scrollPosition,
    lastReadDate = lastReadDate,
    addedDate = addedDate,
    statusName = status.name,
    collectionsJson = encodeStringList(collections),
    tagsJson = encodeStringList(tags),
    genre = genre,
    readingDirectionName = readingDirection.name,
    fileSize = fileSize,
    isFavorite = isFavorite,
    chaptersJson = encodeChapters(chapters),
    rating = rating,
    seriesId = seriesId,
    volumeNumber = volumeNumber,
    volumeLabel = volumeLabel,
    orderIndex = orderIndex,
    storageTypeName = storageType.name,
    isAvailable = isAvailable,
    fileUri = fileUri,
    internalFilePath = internalFilePath,
    language = language
)

fun SeriesEntity.toDomain(): Series {
    val tomeIds = decodeStringList(tomeIdsJson)
    return Series(
        id = id,
        title = title,
        description = description,
        author = author,
        genre = genre,
        coverPath = coverPath,
        tomeIds = tomeIds,
        sortBy = sortBy,
        createdAt = createdAt,
        updatedAt = updatedAt
    )
}

fun Series.toEntity(): SeriesEntity = SeriesEntity(
    id = id,
    title = title,
    description = description,
    author = author,
    genre = genre,
    coverPath = coverPath,
    tomeIdsJson = encodeStringList(tomeIds),
    sortBy = sortBy,
    createdAt = createdAt,
    updatedAt = updatedAt
)

fun CollectionEntity.toDomain(): Collection = Collection(
    id = id,
    name = name,
    description = description,
    color = color,
    iconName = iconName,
    isPinned = isPinned,
    createdAt = createdAt
)

fun Collection.toEntity(): CollectionEntity = CollectionEntity(
    id = id,
    name = name,
    description = description,
    color = color,
    iconName = iconName,
    isPinned = isPinned,
    createdAt = createdAt
)

fun BookmarkEntity.toDomain(): Bookmark = Bookmark(
    id = id,
    mangaId = mangaId,
    chapterId = chapterId,
    pageNumber = pageNumber,
    note = note,
    createdAt = createdAt
)

fun Bookmark.toEntity(): BookmarkEntity = BookmarkEntity(
    id = id,
    mangaId = mangaId,
    chapterId = chapterId,
    pageNumber = pageNumber,
    note = note,
    createdAt = createdAt
)
