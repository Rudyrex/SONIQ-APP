package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface CachedTrackDao {
    @Query("SELECT * FROM cached_tracks")
    fun observeAll(): Flow<List<CachedTrackEntity>>

    @Query("SELECT COUNT(*) FROM cached_tracks")
    suspend fun count(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(tracks: List<CachedTrackEntity>)

    @Query("DELETE FROM cached_tracks")
    suspend fun clearAll()

    @Transaction
    suspend fun replaceAll(tracks: List<CachedTrackEntity>) {
        clearAll()
        if (tracks.isNotEmpty()) {
            insertAll(tracks)
        }
    }
}
