package com.chatua.app.ui.chat

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.chatua.app.ChatUaApp
import com.chatua.app.data.ChatEntity
import com.chatua.app.data.MediaType
import com.chatua.app.data.MessageEntity
import com.chatua.app.data.PeerInfo
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Что показать в шапке чата о собеседнике. */
data class PeerStatus(
    val username: String? = null,
    val typing: Boolean = false,
    val online: Boolean = false,
    val lastSeen: Long = 0,
)

@OptIn(ExperimentalCoroutinesApi::class)
class ChatViewModel(app: Application, savedState: SavedStateHandle) : AndroidViewModel(app) {
    private val repo = (app as ChatUaApp).container.repository
    private val backend = (app as ChatUaApp).container.backend
    private val prefs = (app as ChatUaApp).container.chatPrefs
    private val container = (app as ChatUaApp).container
    private val chatId: Long = checkNotNull(savedState.get<Long>("chatId"))
    private var lastTypingSent = 0L

    val chat: StateFlow<ChatEntity?> = repo.chat(chatId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val messages: StateFlow<List<MessageEntity>> = repo.messages(chatId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Демо-режим: бот «печатает». */
    val isTyping: StateFlow<Boolean> = repo.typing.map { chatId in it }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    private val peerInfo = chat
        .distinctUntilChangedBy { it?.remoteId to it?.peerUid }
        .flatMapLatest { c -> if (c == null) flowOf(PeerInfo()) else repo.observePeer(c) }

    private val ticker = flow {
        while (true) {
            emit(System.currentTimeMillis())
            delay(1_000)
        }
    }

    /** Статус собеседника: «печатает», «в сети» или «был(а) в сети». Пересчитывается раз в секунду. */
    val peerStatus: StateFlow<PeerStatus> = combine(peerInfo, ticker) { info, now ->
        PeerStatus(
            username = info.username,
            typing = now - info.typingAt < TYPING_TIMEOUT_MS,
            online = info.online && now - info.lastSeen < ONLINE_TIMEOUT_MS,
            lastSeen = info.lastSeen,
        )
    }.distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PeerStatus())

    fun onOpen() {
        viewModelScope.launch { repo.openChat(chatId) }
    }

    fun onClose() = repo.closeChat(chatId)

    val myUid: String? get() = backend.myUid
    val allChats = repo.chats

    fun react(message: MessageEntity, emoji: String?) {
        val c = chat.value ?: return
        viewModelScope.launch { backend.setReaction(c, message, emoji) }
    }

    fun forward(messages: List<MessageEntity>, targets: List<Long>) {
        val title = chat.value?.title.orEmpty()
        val me = backend.myName
        viewModelScope.launch {
            for (t in targets) for (m in messages.sortedBy { it.timestamp }) {
                val from = if (m.isOutgoing) me else (m.senderName ?: title)
                repo.forward(t, m, from)
            }
        }
    }

    fun initialDraft(): String = prefs.draft(chatId)
    fun saveDraft(text: String) = prefs.setDraft(chatId, text)
    fun schedule(text: String, at: Long) = prefs.schedule(chatId, text, at)
    fun cancelScheduled(id: Long) = prefs.cancelScheduled(id)
    val scheduled = prefs.scheduled.map { list -> list.filter { it.chatId == chatId } }

    fun sendPicked(uri: android.net.Uri, type: Int, onError: (String) -> Unit, once: Boolean = false) {
        val ctx = getApplication<android.app.Application>()
        viewModelScope.launch {
            if (type != MediaType.IMAGE) {
                val (name, size) = com.chatua.app.media.FilePicker.info(ctx, uri)
                if (size > com.chatua.app.media.FilePicker.MAX_FILE_BYTES) {
                    if (size > com.chatua.app.media.FilePicker.MAX_P2P_BYTES) {
                        onError(ctx.getString(com.chatua.app.R.string.fl_too_big_p2p))
                    } else {
                        repo.sendBigFile(chatId, type, name, size, uri)?.let(onError)
                    }
                    return@launch
                }
            }
            val picked = com.chatua.app.media.FilePicker.load(ctx, uri, type)
            if (picked == null) {
                onError(ctx.getString(com.chatua.app.R.string.fl_too_big))
                return@launch
            }
            val outName = if (once && type != MediaType.FILE) "once|" + picked.name else picked.name
            repo.sendFile(chatId, type, picked.bytes, outName)?.let(onError)
        }
    }

    fun download(message: MessageEntity, onError: (String) -> Unit) {
        if (message.chunks == -1) {
            container.p2p.request(message)
            return
        }
        viewModelScope.launch { repo.downloadFile(chatId, message.id)?.let(onError) }
    }

    fun sendSticker(emoji: String) {
        viewModelScope.launch { repo.send(chatId, emoji, null, MediaType.STICKER) }
    }

    /** Опрос, геопозиция или контакт: [text] — подпись для списка чатов, [payload] — данные. */
    fun sendRich(type: Int, text: String, payload: String) {
        val c = chat.value ?: return
        viewModelScope.launch { backend.sendMessage(c, text, null, type, null, payload) }
    }

    fun send(text: String, replyTo: MessageEntity?, fragment: String? = null) {
        viewModelScope.launch { repo.send(chatId, text, replyTo?.id, MediaType.TEXT, fragment) }
    }

    fun members(c: ChatEntity): kotlinx.coroutines.flow.Flow<com.chatua.app.data.GroupInfo?> = backend.observeGroup(c)

    /** [onError] получает текст ошибки, если запись не отправлена. */
    fun sendMedia(type: Int, file: java.io.File, durationMs: Long, onError: (String) -> Unit) {
        viewModelScope.launch {
            val error = repo.sendMedia(chatId, type, file, durationMs)
            file.delete()
            if (error != null) onError(error)
        }
    }

    val blocked = backend.blocked

    fun setBlocked(peerUid: String, block: Boolean) {
        viewModelScope.launch { backend.setBlocked(peerUid, block) }
    }

    fun addTopic(name: String) {
        val c = chat.value ?: return
        val n = name.trim().take(30)
        if (n.isEmpty()) return
        val id = System.currentTimeMillis().toString(36).padStart(9, '0')
        viewModelScope.launch { backend.setTopics(c, com.chatua.app.data.Topics.parse(c.topics) + (id to n)) }
    }

    fun deleteTopic(id: String) {
        val c = chat.value ?: return
        viewModelScope.launch { backend.setTopics(c, com.chatua.app.data.Topics.parse(c.topics).filter { it.first != id }) }
    }

    fun setActiveTopic(topic: String) {
        val c = chat.value ?: return
        backend.activeTopics[c.id] = topic
    }

    fun setTtl(seconds: Int) {
        val c = chat.value ?: return
        viewModelScope.launch { backend.setTtl(c, seconds) }
    }

    fun pin(message: MessageEntity) {
        val c = chat.value ?: return
        viewModelScope.launch { backend.togglePinned(c, message) }
    }

    fun unpin(id: String) {
        val c = chat.value ?: return
        viewModelScope.launch { backend.unpin(c, id) }
    }

    fun edit(message: MessageEntity, text: String) {
        viewModelScope.launch { repo.editMessage(chatId, message.id, text) }
    }

    /** Вызывается при вводе текста; сообщает собеседнику «печатает…» не чаще раза в 3 секунды. */
    fun onTyping() {
        val now = System.currentTimeMillis()
        if (now - lastTypingSent < 3_000) return
        lastTypingSent = now
        repo.setTyping(chatId)
    }

    val jumpTo = repo.jumpTo
    fun clearJump() { repo.jumpTo.value = null }

    fun deleteForMe(message: MessageEntity) {
        viewModelScope.launch { repo.deleteMessageForMe(chatId, message.id) }
    }

    fun delete(message: MessageEntity) {
        viewModelScope.launch { repo.deleteMessage(chatId, message.id) }
    }

    private companion object {
        const val TYPING_TIMEOUT_MS = 6_000L
        const val ONLINE_TIMEOUT_MS = 150_000L
    }
}
