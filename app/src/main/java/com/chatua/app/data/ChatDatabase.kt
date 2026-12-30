package com.chatua.app.data

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [
        ChatEntity::class, MessageEntity::class,
        MusicFavoriteEntity::class, MusicPlaylistEntity::class, MusicPlaylistTrackEntity::class, MusicHistoryEntity::class,
    ],
    version = 14,
    exportSchema = false,
)
abstract class ChatDatabase : RoomDatabase() {
    abstract fun chatDao(): ChatDao
    abstract fun musicDao(): MusicDao
}
