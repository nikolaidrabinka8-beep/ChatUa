package com.chatua.app.data

import android.content.Context
import com.chatua.app.R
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
 * Единая точка доступа к чатам и сообщениям для UI.
 *
 * Если Firebase настроен ([FirebaseBackend.isConfigured]) — чаты облачные и синхронизируются
 * с Firestore. Если нет — работает локальный демо-режим с ботами.
 */
class ChatRepository(
    private val context: Context,
    private val dao: ChatDao,
    private val scope: CoroutineScope,
    private val backend: FirebaseBackend,
) {
    private fun text(@androidx.annotation.StringRes id: Int) = Locales.wrap(context).getString(id)

    val chats: Flow<List<ChatEntity>> = dao.observeChats()

    val isCloud: Boolean get() = backend.isConfigured

    private val _typing = MutableStateFlow<Set<Long>>(emptySet())
    val typing: StateFlow<Set<Long>> = _typing.asStateFlow()

    private val openChatId = MutableStateFlow<Long?>(null)

    init {
        backend.isChatOpen = { id -> openChatId.value == id }
    }

    fun chat(id: Long): Flow<ChatEntity?> = dao.observeChat(id)

    fun messages(chatId: Long): Flow<List<MessageEntity>> = dao.observeMessages(chatId)

    /**
     * Облако: [input] — @username или email собеседника. Демо: [input] — имя нового чата.
     * Возвращает текст ошибки или null, если всё удалось.
     */
    suspend fun createChat(input: String): String? {
        if (backend.isConfigured) return backend.startChat(input)
        dao.insertChat(ChatEntity(title = input.trim(), lastTimestamp = System.currentTimeMillis()))
        return null
    }

    suspend fun setPinned(chatId: Long, pinned: Boolean) = dao.setPinned(chatId, pinned)

    suspend fun deleteChat(chatId: Long) = dao.deleteChat(chatId)

    suspend fun openChat(chatId: Long) {
        openChatId.value = chatId
        val chat = dao.getChat(chatId) ?: return
        if (chat.remoteId != null) backend.markRead(chat) else dao.clearUnread(chatId)
    }

    fun closeChat(chatId: Long) {
        openChatId.update { if (it == chatId) null else it }
    }

    /** Голосовое / кружок. Возвращает текст ошибки или null. */
    suspend fun sendMedia(chatId: Long, type: Int, file: java.io.File, durationMs: Long): String? {
        val chat = dao.getChat(chatId) ?: return null
        if (chat.remoteId != null) return backend.sendMedia(chat, type, file, durationMs)
        val now = System.currentTimeMillis()
        val stored = com.chatua.app.media.MediaFiles.store(context, "local_$now", type, file.readBytes())
        val label = com.chatua.app.media.mediaLabel(type, durationMs)
        dao.insertMessage(
            MessageEntity(
                chatId = chatId, text = label, timestamp = now, isOutgoing = true,
                isRead = chat.kind == ChatKind.SAVED,
                mediaType = type, mediaPath = stored.absolutePath, durationMs = durationMs,
            )
        )
        dao.updateLast(chatId, label, now, 0)
        return null
    }

    suspend fun sendFile(chatId: Long, type: Int, bytes: ByteArray, name: String): String? {
        val chat = dao.getChat(chatId) ?: return null
        if (chat.remoteId != null) return backend.sendFile(chat, type, bytes, name)
        val now = System.currentTimeMillis()
        val stored = com.chatua.app.media.MediaFiles.store(context, "local_$now", type, bytes, com.chatua.app.media.MediaFiles.extOf(name))
        val label = com.chatua.app.media.fileLabel(type, name)
        dao.insertMessage(
            MessageEntity(
                chatId = chatId, text = label, timestamp = now, isOutgoing = true,
                isRead = chat.kind == ChatKind.SAVED,
                mediaType = type, mediaPath = stored.absolutePath, fileName = name, fileSize = bytes.size.toLong(),
            )
        )
        dao.updateLast(chatId, label, now, 0)
        return null
    }

    suspend fun sendBigFile(chatId: Long, type: Int, name: String, size: Long, uri: android.net.Uri): String? {
        val chat = dao.getChat(chatId) ?: return null
        if (chat.remoteId == null) return context.getString(R.string.fl_too_big)
        return backend.sendP2pFile(chat, type, name, size, uri)
    }

    suspend fun downloadFile(chatId: Long, messageId: Long): String? {
        val chat = dao.getChat(chatId) ?: return null
        val message = dao.getMessage(messageId) ?: return null
        return backend.downloadFile(chat, message)
    }

    suspend fun send(chatId: Long, text: String, replyToId: Long? = null, mediaType: Int = MediaType.TEXT, replyFragment: String? = null) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        val chat = dao.getChat(chatId) ?: return
        if (chat.kind == ChatKind.CHANNEL) return
        val reply = replyToId?.let { dao.getMessage(it) }

        if (chat.remoteId != null) {
            backend.sendMessage(chat, clean, reply, mediaType, replyFragment = replyFragment)
            return
        }

        val now = System.currentTimeMillis()
        val isSaved = chat.kind == ChatKind.SAVED
        dao.insertMessage(
            MessageEntity(
                chatId = chatId,
                text = clean,
                timestamp = now,
                isOutgoing = true,
                isRead = isSaved,
                replyAuthor = reply?.let { if (it.isOutgoing) text(R.string.you) else chat.title },
                replyText = (replyFragment?.takeIf { it.isNotBlank() } ?: reply?.text)?.take(160),
                mediaType = mediaType,
            )
        )
        dao.updateLast(chatId, clean, now, 0)

        if (!isSaved) {
            scope.launch { botReply(chatId, clean) }
        }
    }

    /** Пересылает сообщение в чат [targetId]; [from] — имя того, кто его написал. */
    suspend fun forward(targetId: Long, m: MessageEntity, from: String) {
        val chat = dao.getChat(targetId) ?: return
        if (chat.kind == ChatKind.CHANNEL) return
        if (chat.kind == ChatKind.BROADCAST && !chat.can(Rights.POST)) return
        val origin = m.forwardFrom ?: from
        val path = m.mediaPath
        val isRaw = m.mediaType == MediaType.IMAGE || m.mediaType == MediaType.VIDEO_FILE || m.mediaType == MediaType.FILE
        val isFile = (isRaw || m.mediaType == MediaType.VOICE || m.mediaType == MediaType.VIDEO || m.mediaType == MediaType.GIF || m.mediaType == MediaType.IMAGE_STICKER || m.mediaType == MediaType.GIF_STICKER) && path != null
        if (chat.remoteId != null) {
            if (isRaw && path != null && java.io.File(path).exists()) backend.sendFile(chat, m.mediaType, java.io.File(path).readBytes(), m.fileName ?: "file", origin)
            else if (isFile && java.io.File(path!!).exists()) backend.sendMedia(chat, m.mediaType, java.io.File(path), m.durationMs, origin)
            else if (!isFile) backend.sendMessage(chat, m.text, null, m.mediaType, origin, m.fileName.takeIf { m.mediaType >= MediaType.POLL })
        } else if (!isFile) {
            send(targetId, m.text, null, m.mediaType)
        }
    }

    suspend fun editMessage(chatId: Long, messageId: Long, text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        val chat = dao.getChat(chatId) ?: return
        val message = dao.getMessage(messageId) ?: return
        backend.editMessage(chat, message, clean)
    }

    fun setTyping(chatId: Long) {
        scope.launch {
            val chat = dao.getChat(chatId) ?: return@launch
            if (chat.remoteId != null) backend.setTyping(chat)
        }
    }

    fun observePeer(chat: ChatEntity): Flow<PeerInfo> = backend.observePeer(chat)

    /** Сообщение, к которому нужно прокрутить чат после перехода из поиска. */
    val jumpTo = MutableStateFlow<Long?>(null)

    suspend fun searchMessages(query: String): List<MessageEntity> {
        val q = query.trim()
        if (q.length < 2) return emptyList()
        return dao.textMessages().filter { it.text.contains(q, ignoreCase = true) }.take(50)
    }

    suspend fun deleteMessageForMe(chatId: Long, messageId: Long) {
        val message = dao.getMessage(messageId) ?: return
        message.remoteId?.let { backend.hideMessage(it) }
        dao.deleteMessage(messageId)
        val last = dao.lastMessage(chatId)
        dao.updateLast(chatId, last?.text.orEmpty(), last?.timestamp ?: 0L, 0)
    }

    suspend fun deleteMessage(chatId: Long, messageId: Long) {
        val message = dao.getMessage(messageId) ?: return
        val chat = dao.getChat(chatId)
        if (chat != null && message.remoteId != null) backend.deleteMessage(chat, message)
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

        val reply = BotBrain.reply(context, incomingText)
        val now = System.currentTimeMillis()
        dao.insertMessage(
            MessageEntity(chatId = chatId, text = reply, timestamp = now, isOutgoing = false)
        )
        val unreadDelta = if (openChatId.value == chatId) 0 else 1
        dao.updateLast(chatId, reply, now, unreadDelta)
    }

    /** Первый запуск демо-режима: создаём несколько чатов, чтобы приложение не было пустым. */
    suspend fun seedIfNeeded(settings: SettingsStore) {
        if (backend.isConfigured || settings.seeded) return
        val now = System.currentTimeMillis()
        val minute = 60_000L

        val saved = dao.insertChat(
            ChatEntity(title = "Saved Messages", kind = ChatKind.SAVED, isPinned = true)
        )
        addSeedMessage(saved, text(R.string.seed_saved), now - 50 * minute, outgoing = true)

        val news = dao.insertChat(
            ChatEntity(title = "ChatUa News", kind = ChatKind.CHANNEL, isPinned = true)
        )
        addSeedMessage(news, text(R.string.seed_news_1), now - 40 * minute)
        addSeedMessage(news, text(R.string.seed_news_2), now - 39 * minute, unread = 1)

        val bot = dao.insertChat(ChatEntity(title = "ChatUa Bot"))
        addSeedMessage(bot, text(R.string.seed_bot), now - 5 * minute, unread = 1)

        settings.seeded = true
    }

    private suspend fun addSeedMessage(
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
