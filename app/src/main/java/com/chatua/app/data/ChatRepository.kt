package com.chatua.app.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.random.Random

/**
 * Единая точка доступа к чатам и сообщениям.
 *
 * Сейчас всё хранится локально (Room), а ответы дают «боты».
 * Чтобы подключить настоящий сервер (WebSocket / Firebase), достаточно
 * заменить внутренности [send] и добавить синхронизацию — UI менять не нужно.
 */
class ChatRepository(
    private val dao: ChatDao,
    private val scope: CoroutineScope,
) {
    val chats: Flow<List<ChatEntity>> = dao.observeChats()

    private val _typing = MutableStateFlow<Set<Long>>(emptySet())
    val typing: StateFlow<Set<Long>> = _typing.asStateFlow()

    private val openChatId = MutableStateFlow<Long?>(null)

    fun chat(id: Long): Flow<ChatEntity?> = dao.observeChat(id)

    fun messages(chatId: Long): Flow<List<MessageEntity>> = dao.observeMessages(chatId)

    suspend fun createChat(title: String): Long =
        dao.insertChat(ChatEntity(title = title, lastTimestamp = System.currentTimeMillis()))

    suspend fun setPinned(chatId: Long, pinned: Boolean) = dao.setPinned(chatId, pinned)

    suspend fun deleteChat(chatId: Long) = dao.deleteChat(chatId)

    suspend fun openChat(chatId: Long) {
        openChatId.value = chatId
        dao.clearUnread(chatId)
    }

    fun closeChat(chatId: Long) {
        openChatId.update { if (it == chatId) null else it }
    }

    suspend fun send(chatId: Long, text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        val chat = dao.getChat(chatId) ?: return
        if (chat.kind == ChatKind.CHANNEL) return

        val now = System.currentTimeMillis()
        val isSaved = chat.kind == ChatKind.SAVED
        dao.insertMessage(
            MessageEntity(
                chatId = chatId,
                text = clean,
                timestamp = now,
                isOutgoing = true,
                isRead = isSaved,
            )
        )
        dao.updateLast(chatId, clean, now, 0)

        if (!isSaved) {
            scope.launch { botReply(chatId, clean) }
        }
    }

    suspend fun deleteMessage(chatId: Long, messageId: Long) {
        dao.deleteMessage(messageId)
        val last = dao.lastMessage(chatId)
        dao.updateLast(chatId, last?.text.orEmpty(), last?.timestamp ?: 0L, 0)
    }

    private suspend fun botReply(chatId: Long, incomingText: String) {
        delay(500)
        dao.markOutgoingRead(chatId)
        _typing.update { it + chatId }
        delay(Random.nextLong(700, 1600))
        _typing.update { it - chatId }

        // Чат могли удалить, пока бот «печатал».
        if (dao.getChat(chatId) == null) return

        val reply = BotBrain.reply(incomingText)
        val now = System.currentTimeMillis()
        dao.insertMessage(
            MessageEntity(chatId = chatId, text = reply, timestamp = now, isOutgoing = false)
        )
        val unreadDelta = if (openChatId.value == chatId) 0 else 1
        dao.updateLast(chatId, reply, now, unreadDelta)
    }

    /** Первый запуск: создаём несколько чатов, чтобы приложение не было пустым. */
    suspend fun seedIfNeeded(settings: SettingsStore) {
        if (settings.seeded) return
        val now = System.currentTimeMillis()
        val minute = 60_000L

        val saved = dao.insertChat(
            ChatEntity(title = "Избранное", kind = ChatKind.SAVED, isPinned = true)
        )
        addIncomingSeed(saved, "Здесь можно сохранять заметки для себя ✍️", now - 50 * minute, outgoing = true)

        val news = dao.insertChat(
            ChatEntity(title = "Новости ChatUa", kind = ChatKind.CHANNEL, isPinned = true)
        )
        addIncomingSeed(news, "Добро пожаловать в ChatUa! 🇺🇦", now - 40 * minute)
        addIncomingSeed(news, "Это канал: писать в нём могут только администраторы.", now - 39 * minute, unread = 1)

        val bot = dao.insertChat(ChatEntity(title = "ChatUa Bot"))
        addIncomingSeed(bot, "Привет! Напиши мне что-нибудь или отправь /help.", now - 5 * minute, unread = 1)

        settings.seeded = true
    }

    private suspend fun addIncomingSeed(
        chatId: Long,
        text: String,
        time: Long,
        outgoing: Boolean = false,
        unread: Int = 0,
    ) {
        dao.insertMessage(
            MessageEntity(
                chatId = chatId,
                text = text,
                timestamp = time,
                isOutgoing = outgoing,
                isRead = true,
            )
        )
        dao.updateLast(chatId, text, time, unread)
    }
}
