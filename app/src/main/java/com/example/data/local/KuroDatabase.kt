package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        MangaEntity::class,
        SeriesEntity::class,
        CollectionEntity::class,
        BookmarkEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class KuroDatabase : RoomDatabase() {
    abstract fun mangaDao(): MangaDao
    abstract fun seriesDao(): SeriesDao
    abstract fun collectionDao(): CollectionDao
    abstract fun bookmarkDao(): BookmarkDao

    companion object {
        @Volatile
        private var INSTANCE: KuroDatabase? = null

        fun getInstance(context: Context): KuroDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    KuroDatabase::class.java,
                    "kuro_library_db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}
