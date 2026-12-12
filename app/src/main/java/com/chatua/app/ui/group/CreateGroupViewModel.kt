package com.chatua.app.ui.group

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.chatua.app.ChatUaApp
import com.chatua.app.data.AvatarStore
import com.chatua.app.data.ChatEntity
import com.chatua.app.data.ChatKind
import com.chatua.app.data.FoundUser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class CreateGroupViewModel(app: Application, saved: SavedStateHandle) : AndroidViewModel(app) {
    private val container = (app as ChatUaApp).container
    private val backend = container.backend

    /** ChatKind.GROUP или ChatKind.BROADCAST. */
    val kind: Int = saved.get<Int>("kind") ?: ChatKind.GROUP

    /** Люди, с которыми уже есть личный чат, — их можно сразу отметить. */
    val contacts: StateFlow<List<ChatEntity>> = container.repository.chats
        .map { list -> list.filter { it.kind == ChatKind.CONTACT && it.peerUid != null && it.remoteId != null } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val selected = MutableStateFlow<Map<String, FoundUser>>(emptyMap())
    val busy = MutableStateFlow(false)

    fun toggle(chat: ChatEntity) {
        val uid = chat.peerUid ?: return
        selected.value = selected.value.toMutableMap().also {
            if (it.containsKey(uid)) it.remove(uid) else it[uid] = FoundUser(uid, chat.title, "")
        }
    }

    /** Добавляет человека по @username / email; [onDone] получает текст ошибки или null. */
    fun addByQuery(query: String, onDone: (String?) -> Unit) {
        viewModelScope.launch {
            val (user, error) = backend.findUser(query)
            if (user != null) selected.value = selected.value + (user.uid to user)
            onDone(error)
        }
    }

    /** Создаёт чат; [onDone] получает (id в облаке, ошибка). */
    fun create(title: String, description: String, photo: Uri?, ttl: Int, onDone: (String?, String?) -> Unit) {
        if (busy.value) return
        busy.value = true
        viewModelScope.launch {
            val bytes = photo?.let { withContext(Dispatchers.IO) { AvatarStore.process(getApplication(), it) } }
            val (id, error) = backend.createGroup(kind, title, description, selected.value.values.toList(), bytes, ttl)
            busy.value = false
            onDone(id, error)
        }
    }

    suspend fun localIdFor(remoteId: String): Long? = container.repository.chats
        .mapNotNull { list -> list.firstOrNull { it.remoteId == remoteId } }
        .first().id
}
