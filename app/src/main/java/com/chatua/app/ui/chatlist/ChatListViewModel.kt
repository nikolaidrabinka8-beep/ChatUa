package com.chatua.app.ui.chatlist

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.chatua.app.ChatUaApp
import com.chatua.app.data.ChatEntity
import com.chatua.app.data.ChatKind
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class MessageHit(val chat: ChatEntity, val message: com.chatua.app.data.MessageEntity)

@OptIn(kotlinx.coroutines.FlowPreview::class, kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class ChatListViewModel(app: Application) : AndroidViewModel(app) {
    private val container = (app as ChatUaApp).container
    private val repo = container.repository

    /** true — чаты облачные (Firebase), false — локальный демо-режим. */
    val isCloud: Boolean = repo.isCloud
    val syncError: StateFlow<String?> = container.backend.syncError

    val query = MutableStateFlow("")

    private val prefs = container.chatPrefs
    val muted = prefs.muted
    val archived = prefs.archived
    val folders = prefs.folders
    val drafts = prefs.drafts

    /** Сообщения, найденные по тексту запроса во всех чатах. */
    val hits: StateFlow<List<MessageHit>> = combine(query, repo.chats) { q, chats -> q.trim() to chats }
        .debounce(250)
        .mapLatest { (q, chats) ->
            repo.searchMessages(q).mapNotNull { m -> chats.firstOrNull { it.id == m.chatId }?.let { MessageHit(it, m) } }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun jumpTo(messageId: Long) { repo.jumpTo.value = messageId }

    /** Вкладка списка: 0 — все, -1 — архив, иначе id папки. */
    val filter = MutableStateFlow(0L)

    val chats: StateFlow<List<ChatEntity>> = combine(
        combine(repo.chats, query, filter) { a, b, c -> Triple(a, b, c) },
        prefs.archived,
        prefs.folders,
    ) { (list, q, f), arch, folders ->
        val needle = q.trim()
        if (needle.isNotEmpty()) {
            list.filter {
                it.title.contains(needle, ignoreCase = true) ||
                    it.lastMessage.contains(needle, ignoreCase = true)
            }
        } else when (f) {
            0L -> list.filter { it.id !in arch }
            -1L -> list.filter { it.id in arch }
            else -> {
                val folder = folders.firstOrNull { it.id == f }
                list.filter { folder != null && folder.matches(it) && it.id !in arch }
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Всего непрочитанных — для значка на вкладке «Чаты» (без тихих и архивных). */
    val totalUnread: StateFlow<Int> = combine(repo.chats, prefs.muted, prefs.archived) { list, m, a ->
        list.filter { it.id !in m && it.id !in a }.sumOf { it.unread }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    fun toggleMute(chat: ChatEntity) = prefs.toggleMute(chat.id)
    fun toggleArchive(chat: ChatEntity) = prefs.toggleArchive(chat.id)
    fun addFolder(name: String, rules: Int = 0) = prefs.addFolder(name, rules)
    fun setFolderRules(id: Long, rules: Int) = prefs.setFolderRules(id, rules)
    fun deleteFolder(id: Long) {
        if (filter.value == id) filter.value = 0L
        prefs.deleteFolder(id)
    }
    fun setInFolder(folderId: Long, chat: ChatEntity, inside: Boolean) = prefs.setInFolder(folderId, chat.id, inside)

    /** Люди, с которыми есть переписка, по алфавиту. */
    val contacts: StateFlow<List<ChatEntity>> = repo.chats
        .map { list -> list.filter { it.kind == ChatKind.CONTACT }.sortedBy { it.title.lowercase() } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** [onDone] получает текст ошибки или null при успехе. */
    fun createChat(input: String, onDone: (String?) -> Unit) {
        if (input.isBlank()) return
        viewModelScope.launch { onDone(repo.createChat(input)) }
    }

    fun setPinned(chat: ChatEntity, pinned: Boolean) {
        viewModelScope.launch { repo.setPinned(chat.id, pinned) }
    }

    fun delete(chat: ChatEntity) {
        viewModelScope.launch { repo.deleteChat(chat.id) }
    }
}
