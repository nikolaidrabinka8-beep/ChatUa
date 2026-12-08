package com.chatua.app.ui.chatlist

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.chatua.app.ChatUaApp
import com.chatua.app.data.ChatEntity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class ChatListViewModel(app: Application) : AndroidViewModel(app) {
    private val container = (app as ChatUaApp).container
    private val repo = container.repository

    /** true — чаты облачные (Firebase), false — локальный демо-режим. */
    val isCloud: Boolean = repo.isCloud
    val syncError: StateFlow<String?> = container.backend.syncError

    val query = MutableStateFlow("")

    val chats: StateFlow<List<ChatEntity>> = combine(repo.chats, query) { list, q ->
        val needle = q.trim()
        if (needle.isEmpty()) list
        else list.filter {
            it.title.contains(needle, ignoreCase = true) ||
                it.lastMessage.contains(needle, ignoreCase = true)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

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
