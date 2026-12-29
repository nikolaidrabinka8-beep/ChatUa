package com.chatua.app.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface MusicDao {
    @Query("SELECT * FROM music_favorites ORDER BY addedAt DESC")
    fun observeFavorites(): Flow<List<MusicFavoriteEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun addFavorite(entity: MusicFavoriteEntity)

    @Query("DELETE FROM music_favorites WHERE id = :id")
    suspend fun removeFavorite(id: String)
}
