package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        PlaylistEntity::class,
        PlaylistTrackEntity::class,
        CachedTrackEntity::class
    ],
    version = 2,
    exportSchema = false
)
abstract class SonaDatabase : RoomDatabase() {
    abstract fun playlistDao(): PlaylistDao
    abstract fun cachedTrackDao(): CachedTrackDao

    companion object {
        @Volatile
        private var INSTANCE: SonaDatabase? = null

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `cached_tracks` (
                        `contentUriString` TEXT NOT NULL,
                        `mediaId` INTEGER NOT NULL,
                        `title` TEXT,
                        `artist` TEXT,
                        `album` TEXT,
                        `durationMs` INTEGER NOT NULL,
                        `albumId` INTEGER NOT NULL,
                        `fileName` TEXT NOT NULL,
                        `createdAtMs` INTEGER NOT NULL,
                        PRIMARY KEY(`contentUriString`)
                    )
                    """.trimIndent()
                )
            }
        }

        fun getInstance(context: Context): SonaDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    SonaDatabase::class.java,
                    "sona_playlists.db"
                )
                    .addMigrations(MIGRATION_1_2)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
