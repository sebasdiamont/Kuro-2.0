package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

data class MangaProgressMeta(
    val pageCount: Int,
    val statusName: String
)

@Dao
interface MangaDao {
    @Query("SELECT * FROM mangas ORDER BY addedDate DESC")
    fun observeAll(): Flow<List<MangaEntity>>

    @Query("SELECT * FROM mangas")
    suspend fun getAll(): List<MangaEntity>

    @Query("SELECT * FROM mangas WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): MangaEntity?

    @Query("SELECT pageCount, statusName FROM mangas WHERE id = :id LIMIT 1")
    suspend fun getProgressMeta(id: String): MangaProgressMeta?

    @Query("UPDATE mangas SET currentPage = :currentPage, scrollPosition = :scrollPosition, lastReadDate = :lastReadDate, statusName = :statusName WHERE id = :id")
    suspend fun updateProgressFields(
        id: String,
        currentPage: Int,
        scrollPosition: Int,
        lastReadDate: Long,
        statusName: String
    )

    @Query("UPDATE mangas SET isFavorite = :isFavorite WHERE id = :id")
    suspend fun updateFavorite(id: String, isFavorite: Boolean)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: MangaEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entities: List<MangaEntity>)

    @Query("DELETE FROM mangas WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM mangas")
    suspend fun clearAll()
}

@Dao
interface SeriesDao {
    @Query("SELECT * FROM series ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<SeriesEntity>>

    @Query("SELECT * FROM series")
    suspend fun getAll(): List<SeriesEntity>

    @Query("SELECT * FROM series WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): SeriesEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: SeriesEntity)

    @Query("DELETE FROM series WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM series")
    suspend fun clearAll()
}

@Dao
interface CollectionDao {
    @Query("SELECT * FROM collections ORDER BY isPinned DESC, createdAt ASC")
    fun observeAll(): Flow<List<CollectionEntity>>

    @Query("SELECT * FROM collections")
    suspend fun getAll(): List<CollectionEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: CollectionEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entities: List<CollectionEntity>)

    @Query("DELETE FROM collections WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM collections")
    suspend fun clearAll()
}

@Dao
interface BookmarkDao {
    @Query("SELECT * FROM bookmarks WHERE mangaId = :mangaId ORDER BY pageNumber ASC")
    fun observeForManga(mangaId: String): Flow<List<BookmarkEntity>>

    @Query("SELECT * FROM bookmarks")
    suspend fun getAll(): List<BookmarkEntity>

    @Query("SELECT * FROM bookmarks WHERE mangaId = :mangaId")
    suspend fun getForManga(mangaId: String): List<BookmarkEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: BookmarkEntity)

    @Query("DELETE FROM bookmarks WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM bookmarks WHERE mangaId = :mangaId")
    suspend fun deleteForManga(mangaId: String)

    @Query("DELETE FROM bookmarks")
    suspend fun clearAll()
}
