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
import com.chatua.app.data.GroupInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalCoroutinesApi::class)
class GroupInfoViewModel(app: Application, saved: SavedStateHandle) : AndroidViewModel(app) {
    private val container = (app as ChatUaApp).container
    private val backend = container.backend
    private val chatId: Long = checkNotNull(saved.get<Long>("chatId"))

    val chat: StateFlow<ChatEntity?> = container.repository.chat(chatId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val info: StateFlow<GroupInfo?> = chat
        .distinctUntilChangedBy { it?.remoteId }
        .flatMapLatest { c -> if (c == null) flowOf(null) else backend.observeGroup(c) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Мои личные чаты — быстрый выбор, кого добавить. */
    val contacts: StateFlow<List<ChatEntity>> = container.repository.chats
        .map { list -> list.filter { it.kind == ChatKind.CONTACT && it.peerUid != null && it.remoteId != null } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val myUid: String? get() = backend.user.value?.uid

    /** Выполняет действие и сообщает текст ошибки (или null) в [onDone]. */
    private fun run(onDone: (String?) -> Unit, block: suspend (ChatEntity) -> String?) {
        val c = chat.value ?: return
        viewModelScope.launch { onDone(block(c)) }
    }

    fun saveInfo(title: String, description: String, onDone: (String?) -> Unit) =
        run(onDone) { backend.updateGroupInfo(it, title, description) }

    fun setPhoto(uri: Uri?, onDone: (String?) -> Unit) = run(onDone) { c ->
        val bytes = uri?.let { withContext(Dispatchers.IO) { AvatarStore.process(getApplication(), it) } }
        backend.setGroupPhoto(c, bytes)
    }

    fun addByQuery(query: String, onDone: (String?) -> Unit) = run(onDone) { c ->
        val (user, error) = backend.findUser(query)
        if (user == null) error else backend.addMembers(c, listOf(user))
    }

    fun addContact(contact: ChatEntity, onDone: (String?) -> Unit) = run(onDone) { c ->
        val uid = contact.peerUid ?: return@run null
        backend.addMembers(c, listOf(FoundUser(uid, contact.title, "")))
    }

    fun remove(uid: String, onDone: (String?) -> Unit, banName: String? = null) = run(onDone) { backend.removeMember(it, uid, banName) }
    fun unban(uid: String, onDone: (String?) -> Unit) = run(onDone) { backend.unban(it, uid) }
    fun setTtl(seconds: Int, onDone: (String?) -> Unit) = run(onDone) { backend.setTtl(it, seconds) }
    fun setAnonAdmins(on: Boolean, onDone: (String?) -> Unit) = run(onDone) { backend.setAnonAdmins(it, on) }
    fun setAdmin(uid: String, rights: Int?, onDone: (String?) -> Unit) = run(onDone) { backend.setAdmin(it, uid, rights) }
    fun transfer(uid: String, onDone: (String?) -> Unit) = run(onDone) { backend.transferOwnership(it, uid) }
    fun setPerms(perms: Int, onDone: (String?) -> Unit) = run(onDone) { backend.setMemberPerms(it, perms) }
    fun createInvite(oldCode: String, onDone: (String?) -> Unit) = run(onDone) { backend.createInvite(it, oldCode).second }
    fun revokeInvite(oldCode: String, onDone: (String?) -> Unit) = run(onDone) { backend.revokeInvite(it, oldCode) }
    fun setPublicName(name: String, old: String, onDone: (String?) -> Unit) = run(onDone) { backend.setPublicName(it, name, old) }
    fun leave(onDone: (String?) -> Unit) = run(onDone) { backend.leaveGroup(it) }
    fun delete(onDone: (String?) -> Unit) = run(onDone) { backend.deleteGroup(it) }
}
