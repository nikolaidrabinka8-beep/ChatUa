package com.chatua.app.ui.chat

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.chatua.app.ChatUaApp
import com.chatua.app.data.ChatEntity
import com.chatua.app.data.MessageEntity
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class ChatViewModel(app: Application, savedState: SavedStateHandle) : AndroidViewModel(app) {
    private val repo = (app as ChatUaApp).container.repository
    private val chatId: Long = checkNotNull(savedState.get<Long>("chatId"))

    val chat: StateFlow<ChatEntity?> = repo.chat(chatId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val messages: StateFlow<List<MessageEntity>> = repo.messages(chatId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val isTyping: StateFlow<Boolean> = repo.typing.map { chatId in it }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    fun onOpen() {
        viewModelScope.launch { repo.openChat(chatId) }
    }

    fun onClose() = repo.closeChat(chatId)

    fun send(text: String) {
        viewModelScope.launch { repo.send(chatId, text) }
    }

    fun delete(message: MessageEntity) {
        viewModelScope.launch { repo.deleteMessage(chatId, message.id) }
    }
}
