package com.chatua.app.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/** Тип чата. */
object ChatKind {
    const val CONTACT = 0   // обычный собеседник (в демо-режиме отвечает бот)
    const val SAVED = 1     // «Избранное» — заметки самому себе
    const val CHANNEL = 2   // канал: только чтение
}

object MediaType {
    const val TEXT = 0
    const val VOICE = 1
    const val VIDEO = 2
}

@Entity(tableName = "chats", indices = [Index(value = ["remoteId"], unique = true)])
data class ChatEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val kind: Int = ChatKind.CONTACT,
    val isPinned: Boolean = false,
    val lastMessage: String = "",
    val lastTimestamp: Long = 0,
    val unread: Int = 0,
    /** id документа в Firestore; null — чат только локальный (демо). */
    val remoteId: String? = null,
    /** До какого момента я прочитал чат. */
    val readAt: Long = 0,
    /** До какого момента прочитал собеседник. */
    val peerReadAt: Long = 0,
    /** uid собеседника в Firebase (для статуса «в сети» и «печатает…»). */
    val peerUid: String? = null,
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
    indices = [Index("chatId"), Index(value = ["remoteId"], unique = true)],
)
data class MessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val chatId: Long,
    val text: String,
    val timestamp: Long,
    val isOutgoing: Boolean,
    val isRead: Boolean = false,
    val remoteId: String? = null,
    /** Сообщение изменено после отправки. */
    val edited: Boolean = false,
    /** Ответ на другое сообщение: id оригинала, автор и начало его текста. */
    val replyToRemoteId: String? = null,
    val replyAuthor: String? = null,
    val replyText: String? = null,
    /** 0 — текст, 1 — голосовое, 2 — видеокружок. */
    val mediaType: Int = MediaType.TEXT,
    /** Локальный файл с записью (для голосовых и кружков). */
    val mediaPath: String? = null,
    val durationMs: Long = 0,
)
