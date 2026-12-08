package com.chatua.app.data

import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.UserProfileChangeRequest
import com.google.firebase.firestore.DocumentChange
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldPath
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.QuerySnapshot
import com.google.firebase.firestore.SetOptions
import com.google.firebase.Timestamp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import java.util.concurrent.ConcurrentHashMap

data class CloudUser(val uid: String, val name: String, val email: String)

/**
 * Облачная часть мессенджера: Firebase Auth (email + пароль) и Firestore.
 *
 * Данные из Firestore зеркалируются в Room, поэтому UI работает с локальной базой
 * и продолжает показывать переписку без сети.
 *
 * Структура Firestore:
 *   users/{uid}                    — name, email, emailLower
 *   chats/{uidA_uidB}              — members[2], memberNames{uid: имя}, createdAt, readAt{uid: время}
 *   chats/{chatId}/messages/{id}   — senderId, text, timestamp
 */
class FirebaseBackend(
    context: Context,
    private val dao: ChatDao,
    private val scope: CoroutineScope,
) {
    /** false, если рядом с проектом нет google-services.json — тогда работает демо-режим. */
    val isConfigured: Boolean = FirebaseApp.getApps(context).isNotEmpty()

    /** Подставляется репозиторием: открыт ли сейчас этот чат на экране. */
    var isChatOpen: (Long) -> Boolean = { false }

    private val auth: FirebaseAuth? = if (isConfigured) FirebaseAuth.getInstance() else null
    private val db: FirebaseFirestore? = if (isConfigured) FirebaseFirestore.getInstance() else null

    private val _user = MutableStateFlow(auth?.currentUser?.toCloudUser())
    val user: StateFlow<CloudUser?> = _user.asStateFlow()

    private val _syncError = MutableStateFlow<String?>(null)
    val syncError: StateFlow<String?> = _syncError.asStateFlow()

    // Все изменения Room из слушателей идут через одну очередь — так порядок сохраняется.
    private val work = Channel<suspend () -> Unit>(Channel.UNLIMITED)

    @Volatile
    private var generation = 0
    private var chatsListener: ListenerRegistration? = null
    private val messageListeners = ConcurrentHashMap<String, ListenerRegistration>()

    init {
        scope.launch {
            for (job in work) {
                try {
                    job()
                } catch (_: Exception) {
                    // Одна неудачная операция не должна останавливать синхронизацию.
                }
            }
        }
        if (isConfigured) {
            // Слушатель срабатывает сразу при подписке и при каждом входе/выходе.
            auth?.addAuthStateListener { onAuthChanged(it.currentUser) }
        }
    }

    // ---------- Аккаунт ----------

    suspend fun signIn(email: String, password: String): Result<Unit> = runCatching {
        requireAuth().signInWithEmailAndPassword(email.trim(), password).await()
        Unit
    }

    suspend fun register(name: String, email: String, password: String): Result<Unit> = runCatching {
        val cleanName = name.trim()
        val cleanEmail = email.trim()
        val result = requireAuth().createUserWithEmailAndPassword(cleanEmail, password).await()
        val created = result.user ?: error("Не удалось создать аккаунт")
        created.updateProfile(
            UserProfileChangeRequest.Builder().setDisplayName(cleanName).build()
        ).await()
        requireDb().collection("users").document(created.uid).set(
            mapOf(
                "name" to cleanName,
                "email" to cleanEmail,
                "emailLower" to cleanEmail.lowercase(),
            )
        ).await()
        onAuthChanged(auth?.currentUser) // обновить имя в _user
    }

    fun signOut() {
        auth?.signOut()
    }

    private fun onAuthChanged(firebaseUser: FirebaseUser?) {
        val newUser = firebaseUser?.toCloudUser()
        val oldUser = _user.value
        if (newUser?.uid == oldUser?.uid) {
            _user.value = newUser // тот же человек — например, обновилось имя
            if (newUser != null && chatsListener == null) startSync(newUser.uid)
            return
        }
        stopSync()
        _user.value = newUser
        val gen = generation
        post(gen) { dao.clearChats() }
        if (newUser != null) startSync(newUser.uid)
    }

    private fun FirebaseUser.toCloudUser() = CloudUser(
        uid = uid,
        name = displayName.orEmpty().ifBlank { email.orEmpty().substringBefore('@') },
        email = email.orEmpty(),
    )

    // ---------- Синхронизация ----------

    private fun post(gen: Int, block: suspend () -> Unit) {
        work.trySend { if (gen == generation) block() }
    }

    private fun stopSync() {
        generation++
        chatsListener?.remove()
        chatsListener = null
        messageListeners.values.forEach { it.remove() }
        messageListeners.clear()
        _syncError.value = null
    }

    private fun startSync(uid: String) {
        val gen = generation
        chatsListener = requireDb().collection("chats")
            .whereArrayContains("members", uid)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    _syncError.value = "Нет доступа к Firestore: ${error.code.name}. " +
                        "Проверьте правила базы (firestore.rules)."
                    return@addSnapshotListener
                }
                _syncError.value = null
                if (snapshot != null) post(gen) { handleChats(gen, uid, snapshot) }
            }
    }

    private suspend fun handleChats(gen: Int, uid: String, snapshot: QuerySnapshot) {
        val seen = mutableSetOf<String>()
        for (doc in snapshot.documents) {
            val remoteId = doc.id
            seen += remoteId

            val members = (doc.get("members") as? List<*>)?.filterIsInstance<String>() ?: continue
            val peerUid = members.firstOrNull { it != uid } ?: uid
            val names = doc.get("memberNames") as? Map<*, *>
            val title = (names?.get(peerUid) as? String).orEmpty().ifBlank { "Пользователь" }

            val readAt = doc.get("readAt") as? Map<*, *>
            val myRead = (readAt?.get(uid) as? Timestamp)?.toDate()?.time ?: 0L
            val peerRead = (readAt?.get(peerUid) as? Timestamp)?.toDate()?.time ?: 0L
            val created = doc.getTimestamp("createdAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                ?.toDate()?.time ?: System.currentTimeMillis()

            val existing = dao.getChatByRemoteId(remoteId)
            val chatId: Long
            if (existing == null) {
                chatId = dao.insertChat(
                    ChatEntity(
                        title = title,
                        remoteId = remoteId,
                        lastTimestamp = created,
                        readAt = myRead,
                        peerReadAt = peerRead,
                    )
                )
            } else {
                chatId = existing.id
                dao.updateChat(
                    existing.copy(
                        title = title,
                        readAt = maxOf(existing.readAt, myRead),
                        peerReadAt = maxOf(existing.peerReadAt, peerRead),
                    )
                )
            }
            dao.markOutgoingReadUpTo(chatId, maxOf(peerRead, existing?.peerReadAt ?: 0L))
            if (!isChatOpen(chatId)) dao.recomputeUnread(chatId)

            if (!messageListeners.containsKey(remoteId)) {
                messageListeners[remoteId] = listenMessages(gen, uid, chatId, remoteId)
            }
        }

        // Чаты, которых больше нет на сервере.
        for (remoteId in messageListeners.keys.toList()) {
            if (remoteId !in seen) {
                messageListeners.remove(remoteId)?.remove()
                dao.getChatByRemoteId(remoteId)?.let { dao.deleteChat(it.id) }
            }
        }
    }

    private fun listenMessages(gen: Int, uid: String, chatId: Long, remoteId: String): ListenerRegistration =
        requireDb().collection("chats").document(remoteId).collection("messages")
            .orderBy("timestamp")
            .addSnapshotListener { snapshot, error ->
                if (error != null || snapshot == null) return@addSnapshotListener
                post(gen) { handleMessages(uid, chatId, snapshot) }
            }

    private suspend fun handleMessages(uid: String, chatId: Long, snapshot: QuerySnapshot) {
        for (change in snapshot.documentChanges) {
            val doc = change.document
            if (change.type == DocumentChange.Type.REMOVED) {
                dao.deleteMessageByRemoteId(doc.id)
                continue
            }
            val sender = doc.getString("senderId") ?: continue
            val text = doc.getString("text") ?: continue
            val time = doc.getTimestamp("timestamp", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                ?.toDate()?.time ?: System.currentTimeMillis()

            val existing = dao.getMessageByRemoteId(doc.id)
            if (existing == null) {
                dao.insertMessage(
                    MessageEntity(
                        chatId = chatId,
                        text = text,
                        timestamp = time,
                        isOutgoing = sender == uid,
                        remoteId = doc.id,
                    )
                )
            } else if (existing.timestamp != time) {
                dao.updateMessage(existing.copy(timestamp = time))
            }
        }

        val chat = dao.getChat(chatId) ?: return
        val last = dao.lastMessage(chatId)
        dao.updateLast(chatId, last?.text.orEmpty(), last?.timestamp ?: chat.lastTimestamp, 0)
        dao.markOutgoingReadUpTo(chatId, chat.peerReadAt)
        if (isChatOpen(chatId)) markRead(chat) else dao.recomputeUnread(chatId)
    }

    // ---------- Действия ----------

    /** Находит человека по email и создаёт чат с ним. Возвращает текст ошибки или null. */
    suspend fun startChatWithEmail(rawEmail: String): String? {
        val me = _user.value ?: return "Сначала войдите в аккаунт"
        val email = rawEmail.trim().lowercase()
        if (email.isEmpty()) return "Введите email"
        if (email == me.email.lowercase()) return "Это ваш собственный адрес"
        return try {
            withTimeout(15_000) {
                val found = requireDb().collection("users")
                    .whereEqualTo("emailLower", email).limit(1).get().await()
                val peer = found.documents.firstOrNull()
                    ?: return@withTimeout "Пользователь с таким email не найден"
                val peerName = peer.getString("name").orEmpty().ifBlank { email.substringBefore('@') }
                val members = listOf(me.uid, peer.id).sorted()
                requireDb().collection("chats").document(members.joinToString("_")).set(
                    mapOf(
                        "members" to members,
                        "memberNames" to mapOf(me.uid to me.name, peer.id to peerName),
                        "createdAt" to FieldValue.serverTimestamp(),
                    ),
                    SetOptions.merge(),
                ).await()
                null
            }
        } catch (e: Exception) {
            errorText(e)
        }
    }

    /** Сообщение сразу появляется в Room, а в Firestore уходит в фоне (работает и офлайн). */
    suspend fun sendMessage(chat: ChatEntity, text: String) {
        val me = _user.value ?: return
        val remoteChat = chat.remoteId ?: return
        val ref = requireDb().collection("chats").document(remoteChat).collection("messages").document()
        val now = System.currentTimeMillis()

        dao.insertMessage(
            MessageEntity(chatId = chat.id, text = text, timestamp = now, isOutgoing = true, remoteId = ref.id)
        )
        dao.updateLast(chat.id, text, now, 0)

        val gen = generation
        ref.set(
            mapOf(
                "senderId" to me.uid,
                "text" to text,
                "timestamp" to FieldValue.serverTimestamp(),
            )
        ).addOnFailureListener {
            post(gen) { dao.deleteMessageByRemoteId(ref.id) }
        }
    }

    fun deleteMessage(chat: ChatEntity, message: MessageEntity) {
        val chatRemote = chat.remoteId ?: return
        val messageRemote = message.remoteId ?: return
        requireDb().collection("chats").document(chatRemote)
            .collection("messages").document(messageRemote).delete()
    }

    /** Отметить чат прочитанным у меня (и сообщить об этом собеседнику). */
    suspend fun markRead(chat: ChatEntity) {
        val me = _user.value ?: return
        val remoteChat = chat.remoteId ?: return
        val latest = dao.lastMessage(chat.id)?.timestamp ?: 0L
        val readAt = maxOf(System.currentTimeMillis(), latest)
        dao.setReadAt(chat.id, readAt)
        dao.recomputeUnread(chat.id)
        requireDb().collection("chats").document(remoteChat)
            .update(FieldPath.of("readAt", me.uid), FieldValue.serverTimestamp())
    }

    fun errorText(e: Throwable): String = when {
        e is FirebaseNetworkException -> "Нет соединения с интернетом"
        e is FirebaseAuthException -> when (e.errorCode) {
            "ERROR_INVALID_EMAIL" -> "Некорректный email"
            "ERROR_WRONG_PASSWORD", "ERROR_INVALID_CREDENTIAL", "ERROR_USER_NOT_FOUND" ->
                "Неверный email или пароль"
            "ERROR_EMAIL_ALREADY_IN_USE" -> "Этот email уже зарегистрирован"
            "ERROR_WEAK_PASSWORD" -> "Пароль слишком простой (минимум 6 символов)"
            "ERROR_OPERATION_NOT_ALLOWED" -> "В Firebase не включён вход по email и паролю"
            else -> e.message ?: "Ошибка входа"
        }
        e is kotlinx.coroutines.TimeoutCancellationException -> "Сервер не отвечает, попробуйте позже"
        else -> e.message ?: "Неизвестная ошибка"
    }

    private fun requireAuth() = auth ?: error("Firebase не настроен")
    private fun requireDb() = db ?: error("Firebase не настроен")
}
