package com.chatua.app.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/** Тип чата. */
object ChatKind {
    const val CONTACT = 0   // обычный собеседник (в демо отвечает бот)
    const val SAVED = 1     // «Избранное» — заметки самому себе
    const val CHANNEL = 2   // канал: только чтение
}

@Entity(tableName = "chats")
data class ChatEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val kind: Int = ChatKind.CONTACT,
    val isPinned: Boolean = false,
    val lastMessage: String = "",
    val lastTimestamp: Long = 0,
    val unread: Int = 0,
)

@Entity(
    tableName = "messages",
    foreignKeys = [
        ForeignKey(
            entity = ChatEntity::class,
            parentColumns = ["id"],
            childColumns = ["chatId"],
            onDelete = ForeignKey.CASCADE,
        )
    ],
    indices = [Index("chatId")],
)
data class MessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val chatId: Long,
    val text: String,
    val timestamp: Long,
    val isOutgoing: Boolean,
    val isRead: Boolean = false,
)
