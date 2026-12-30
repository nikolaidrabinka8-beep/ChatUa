package com.chatua.app.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/** Улюблений трек на вкладці «Музика» (зберігається локально, на пристрої). */
@Entity(tableName = "music_favorites")
data class MusicFavoriteEntity(
    @PrimaryKey val id: String,
    val title: String,
    val artist: String,
    val artworkUrl: String,
    val previewUrl: String,
    val addedAt: Long,
)

/** Плейлист, який користувач сам створив на вкладці «Музика». */
@Entity(tableName = "music_playlists")
data class MusicPlaylistEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val createdAt: Long,
)

/** Трек у плейлисті (дані треку продубльовані тут же, без зовнішніх ключів — простіше й надійніше). */
@Entity(tableName = "music_playlist_tracks", indices = [Index(value = ["playlistId"])])
data class MusicPlaylistTrackEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val playlistId: Long,
    val trackId: String,
    val title: String,
    val artist: String,
    val artworkUrl: String,
    val previewUrl: String,
    val addedAt: Long,
)

/** Останні прослухані треки (найновіший — завжди зверху, кожен трек лише один раз). */
@Entity(tableName = "music_history")
data class MusicHistoryEntity(
    @PrimaryKey val id: String,
    val title: String,
    val artist: String,
    val artworkUrl: String,
    val previewUrl: String,
    val playedAt: Long,
)

/** Тип чата. */
object ChatKind {
    const val CONTACT = 0   // обычный собеседник (в демо-режиме отвечает бот)
    const val SAVED = 1     // «Избранное» — заметки самому себе
    const val CHANNEL = 2   // канал: только чтение (демо-новости)
    const val GROUP = 3     // группа в облаке
    const val BROADCAST = 4 // канал в облаке: пишут только владелец и админы с правом «публиковать»
    const val SECRET = 5    // секретный чат 1 на 1: текст шифруется ключами телефонов
}

object MediaType {
    const val TEXT = 0
    const val VOICE = 1
    const val VIDEO = 2
    /** Стикер: в тексте лежит эмодзи, файла нет. */
    const val STICKER = 3
    const val GIF = 4
    /** Фото, видео-файл и произвольный файл. */
    const val IMAGE = 5
    const val VIDEO_FILE = 6
    const val FILE = 7
    /** Свой стикер-картинка (WebP с прозрачностью). */
    const val IMAGE_STICKER = 8
    /** Анимированный стикер из каталога (GIF с прозрачностью). */
    const val GIF_STICKER = 9
    /** Опрос, геопозиция, контакт: данные в fileName, голоса опроса — в reactions. */
    const val POLL = 10
    const val LOCATION = 11
    const val CONTACT = 12
    /** Запис про дзвінок 1-на-1: payload = "outcome:durationSec:video" (done/declined/no_answer/cancelled). */
    const val CALL = 13
    /** Запрошення у гру «Хрестики-нолики»: payload (fileName) = id документа гри в колекції ttt. */
    const val GAME_TTT = 14
    /** Поділений трек із вкладки «Музика»: payload (fileName) = JSON {id,title,artist,artworkUrl,previewUrl}. */
    const val MUSIC = 15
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
    /** Группы и каналы: описание, создатель, мои права, права участников, число участников. */
    val description: String = "",
    val ownerId: String? = null,
    val rights: Int = 0,
    val memberPerms: Int = MemberPerms.ALL,
    val memberCount: Int = 0,
    /** Самое свежее закреплённое сообщение (для компактной плашки) и публичное имя (@name). */
    val pinnedRemoteId: String? = null,
    val pinnedText: String = "",
    /** Все закреплённые сообщения группы/канала: JSON-массив [{id,text}], от старых к новым. */
    val pinsJson: String = "",
    val publicName: String = "",
    /** Автоудаление сообщений через столько секунд (0 — выключено). */
    val ttl: Int = 0,
    /** Темы группы: JSON {id: название}. */
    val topics: String = "",
    /** Якщо увімкнено — повідомлення адмінів підписуються іменем групи, а не особистим. */
    val anonAdmins: Boolean = false,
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
    /** В группах: имя автора сообщения. */
    val senderName: String? = null,
    /** Реакции: JSON {uid: эмодзи}. */
    val reactions: String = "",
    /** Кому принадлежало сообщение до пересылки. */
    val forwardFrom: String? = null,
    /** Для фото, видео и файлов: исходное имя, размер и число частей (0 — файл в самом сообщении). */
    val fileName: String? = null,
    val fileSize: Long = 0,
    /** -1 — большой файл, который отдаёт телефон отправителя напрямую (WebRTC). */
    val chunks: Int = 0,
    /** uid автора (нужен, чтобы запросить у него большой файл). */
    val senderUid: String? = null,
    /** Тема группы, в которой написано сообщение (пусто — «Загальне»). */
    val topic: String = "",
    /** Написано админом в режиме «Анонимный админ»: показываем имя группы вместо личного. */
    val anon: Boolean = false,
)

/** Закреплённые сообщения группы/канала: JSON-массив [{"id":...,"text":...}], от старых к новым. */
data class PinnedItem(val id: String, val text: String)
object Pins {
    fun parse(json: String): List<PinnedItem> = runCatching {
        val arr = org.json.JSONArray(json)
        (0 until arr.length()).map {
            val o = arr.getJSONObject(it)
            PinnedItem(o.getString("id"), o.optString("text"))
        }
    }.getOrDefault(emptyList())

    fun encode(items: List<PinnedItem>): String {
        if (items.isEmpty()) return ""
        val arr = org.json.JSONArray()
        items.forEach { arr.put(org.json.JSONObject().apply { put("id", it.id); put("text", it.text) }) }
        return arr.toString()
    }
}

/** Темы группы: хранятся как JSON {id: название}, порядок — по id (он содержит время). */
object Topics {
    fun parse(json: String): List<Pair<String, String>> = runCatching {
        val o = org.json.JSONObject(json)
        o.keys().asSequence().map { it to o.getString(it) }.sortedBy { it.first }.toList()
    }.getOrDefault(emptyList())
}

/** Реакции на сообщение: хранятся как JSON-объект uid → эмодзи. */
object Reactions {
    fun parse(json: String): Map<String, String> = runCatching {
        val o = org.json.JSONObject(json)
        o.keys().asSequence().associateWith { o.getString(it) }
    }.getOrDefault(emptyMap())

    fun encode(map: Map<String, String>): String =
        if (map.isEmpty()) "" else org.json.JSONObject(map).toString()
}

/** Права администратора (битовая маска; у владельца ещё и бит OWNER). */
object Rights {
    const val CHANGE_INFO = 1
    const val POST = 2
    const val DELETE = 4
    const val BAN = 8
    const val INVITE = 16
    const val ADD_ADMINS = 32
    const val OWNER = 64
    const val ADMIN = 128
    const val PIN = 256
    const val EDIT = 512
    const val ADMIN_ALL = 1 or 2 or 4 or 8 or 16 or 32 or 128 or 256 or 512
}

/** Что разрешено обычным участникам группы. */
object MemberPerms {
    const val SEND = 1
    const val MEDIA = 2
    const val ADD = 4
    const val ALL = 7
}

val ChatEntity.isGroupLike get() = kind == ChatKind.GROUP || kind == ChatKind.BROADCAST
val ChatEntity.isOwner get() = (rights and Rights.OWNER) != 0
val ChatEntity.isAdmin get() = rights != 0
fun ChatEntity.can(right: Int) = (rights and (right or Rights.OWNER)) != 0

fun ChatEntity.canPost(): Boolean = when (kind) {
    ChatKind.CHANNEL -> false
    ChatKind.BROADCAST -> can(Rights.POST)
    ChatKind.GROUP -> isAdmin || (memberPerms and MemberPerms.SEND) != 0
    else -> true
}

fun ChatEntity.canSendMedia(): Boolean =
    kind != ChatKind.GROUP || isAdmin || (memberPerms and MemberPerms.MEDIA) != 0

fun ChatEntity.canInvite(): Boolean =
    isGroupLike && (can(Rights.INVITE) || (kind == ChatKind.GROUP && (memberPerms and MemberPerms.ADD) != 0))

/** Включён ли для меня сейчас режим «Анонимний адмін» (я — адмін групи, де він увімкнений). */
fun ChatEntity.anonNow(): Boolean = kind == ChatKind.GROUP && anonAdmins && isAdmin
