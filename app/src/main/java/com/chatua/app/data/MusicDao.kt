package com.chatua.app.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.chatua.app.media.Track
import kotlinx.coroutines.flow.Flow

@Dao
interface MusicDao {
    // ---------- Улюблене ----------
    @Query("SELECT * FROM music_favorites ORDER BY addedAt DESC")
    fun observeFavorites(): Flow<List<MusicFavoriteEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun addFavorite(entity: MusicFavoriteEntity)

    @Query("DELETE FROM music_favorites WHERE id = :id")
    suspend fun removeFavorite(id: String)

    // ---------- Плейлисти ----------
    @Query("SELECT * FROM music_playlists ORDER BY createdAt DESC")
    fun observePlaylists(): Flow<List<MusicPlaylistEntity>>

    @Insert
    suspend fun createPlaylist(entity: MusicPlaylistEntity): Long

    @Query("DELETE FROM music_playlists WHERE id = :id")
    suspend fun deletePlaylist(id: Long)

    @Query("DELETE FROM music_playlist_tracks WHERE playlistId = :id")
    suspend fun clearPlaylistTracks(id: Long)

    @Query("SELECT * FROM music_playlist_tracks WHERE playlistId = :playlistId ORDER BY addedAt DESC")
    fun observePlaylistTracks(playlistId: Long): Flow<List<MusicPlaylistTrackEntity>>

    @Query("SELECT COUNT(*) FROM music_playlist_tracks WHERE playlistId = :playlistId")
    suspend fun playlistTrackCount(playlistId: Long): Int

    @Query("SELECT playlistId FROM music_playlist_tracks WHERE trackId = :trackId")
    suspend fun playlistsContaining(trackId: String): List<Long>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addTrackToPlaylist(entity: MusicPlaylistTrackEntity)

    @Query("DELETE FROM music_playlist_tracks WHERE playlistId = :playlistId AND trackId = :trackId")
    suspend fun removeTrackFromPlaylist(playlistId: Long, trackId: String)

    // ---------- Історія прослуховувань ----------
    @Query("SELECT * FROM music_history ORDER BY playedAt DESC LIMIT 50")
    fun observeHistory(): Flow<List<MusicHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun recordHistory(entity: MusicHistoryEntity)

    @Query("DELETE FROM music_history")
    suspend fun clearHistory()
}

/** Позначити трек щойно прослуханим (додає/оновлює запис в історії). */
suspend fun MusicDao.recordPlay(t: Track) {
    recordHistory(
        MusicHistoryEntity(
            id = t.id,
            title = t.title,
            artist = t.artist,
            artworkUrl = t.artworkUrl,
            previewUrl = t.previewUrl,
            playedAt = System.currentTimeMillis(),
        ),
    )
}
