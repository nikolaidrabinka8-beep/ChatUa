package com.chatua.app.data

import com.chatua.app.media.MediaFiles
import com.chatua.app.media.mediaLabel
import com.chatua.app.push.Notifier
import com.google.firebase.messaging.FirebaseMessaging
import com.chatua.app.R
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
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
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
 *   users/{uid}                    — name, username, email, emailLower, online, lastSeen
 *   usernames/{username}           — uid (резерв имени: уникальность гарантируют правила)
 *   chats/{uidA_uidB}              — members[2], memberNames{uid: имя}, createdAt,
 *                                    readAt{uid: время}, typing{uid: миллисекунды}
 *   chats/{chatId}/messages/{id}   — senderId, text, timestamp, edited, replyToId/replyAuthor/replyText
 */
class FirebaseBackend(
    private val context: Context,
    private val dao: ChatDao,
    private val scope: CoroutineScope,
    private val settings: SettingsStore,
) {
    /** Строка в выбранном пользователем языке. */
    private fun s(@androidx.annotation.StringRes id: Int, vararg args: Any): String =
        Locales.wrap(context).getString(id, *args)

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

    /** Мой профиль из Firestore; null — ещё не загружен. */
    private val _profile = MutableStateFlow<MyProfile?>(null)
    val profile: StateFlow<MyProfile?> = _profile.asStateFlow()

    /** true, пока идёт регистрация (аккаунт уже создан, профиль ещё записывается). */
    private val _registering = MutableStateFlow(false)
    val registering: StateFlow<Boolean> = _registering.asStateFlow()

    private var profileListener: ListenerRegistration? = null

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

    suspend fun register(
        name: String,
        username: String,
        email: String,
        password: String,
    ): Result<Unit> = runCatching {
        val cleanName = name.trim()
        val cleanEmail = email.trim()
        val uname = Usernames.normalize(username)
        if (!Usernames.isValid(uname)) throw IllegalArgumentException(s(R.string.err_username_format))
        if (!isUsernameFree(uname)) throw IllegalArgumentException(s(R.string.err_username_taken, uname))

        _registering.value = true
        try {
            val result = requireAuth().createUserWithEmailAndPassword(cleanEmail, password).await()
            val created = result.user ?: error(s(R.string.err_account_create))
            try {
                created.updateProfile(
                    UserProfileChangeRequest.Builder().setDisplayName(cleanName).build()
                ).await()
                claimUsername(created.uid, uname, null, cleanName, cleanEmail)
            } catch (e: Exception) {
                // Профиль не записался (например, имя заняли секундой раньше) — не оставляем «пустой» аккаунт.
                runCatching { created.delete().await() }
                throw e
            }
            onAuthChanged(auth?.currentUser) // обновить имя в _user
        } finally {
            _registering.value = false
        }
    }

    /** Меняет имя и «О себе». Возвращает текст ошибки или null. */
    suspend fun updateProfile(rawName: String, rawBio: String): String? {
        val me = _user.value ?: return s(R.string.err_sign_in_first)
        val name = rawName.trim()
        if (name.isEmpty()) return s(R.string.err_name_empty)
        val bio = rawBio.trim().take(140)
        return try {
            withTimeout(15_000) {
                requireAuth().currentUser?.updateProfile(
                    UserProfileChangeRequest.Builder().setDisplayName(name).build()
                )?.await()
                requireDb().collection("users").document(me.uid)
                    .set(mapOf("name" to name, "bio" to bio), SetOptions.merge()).await()
                onAuthChanged(auth?.currentUser) // обновить имя в _user
                null
            }
        } catch (e: Exception) {
            errorText(e)
        }
    }

    suspend fun isUsernameFree(username: String): Boolean =
        !requireDb().collection("usernames").document(username).get().await().exists()

    /**
     * Меняет @username у вошедшего пользователя. Возвращает текст ошибки или null.
     * Резерв нового имени и освобождение старого проходят одной атомарной записью.
     */
    suspend fun setUsername(raw: String): String? {
        val me = _user.value ?: return s(R.string.err_sign_in_first)
        val uname = Usernames.normalize(raw)
        if (!Usernames.isValid(uname)) return s(R.string.err_username_format)
        val old = _profile.value?.username?.takeIf { it.isNotBlank() }
        if (uname == old) return null
        return try {
            withTimeout(15_000) {
                if (!isUsernameFree(uname)) return@withTimeout s(R.string.err_username_taken, uname)
                claimUsername(me.uid, uname, old, me.name, me.email)
                null
            }
        } catch (e: Exception) {
            errorText(e)
        }
    }

    private suspend fun claimUsername(uid: String, username: String, old: String?, name: String, email: String) {
        val firestore = requireDb()
        val batch = firestore.batch()
        batch.set(
            firestore.collection("users").document(uid),
            mapOf(
                "name" to name,
                "username" to username,
                "email" to email,
                "emailLower" to email.lowercase(),
            ),
            SetOptions.merge(),
        )
        batch.set(firestore.collection("usernames").document(username), mapOf("uid" to uid))
        if (old != null && old != username) {
            batch.delete(firestore.collection("usernames").document(old))
        }
        try {
            batch.commit().await()
        } catch (e: FirebaseFirestoreException) {
            if (e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                throw IllegalStateException(s(R.string.err_claim_failed, username))
            }
            throw e
        }
    }

    fun signOut() {
        val a = auth ?: return
        val uid = _user.value?.uid
        scope.launch {
            // Пока мы ещё вошли, убираем токен устройства, чтобы чужие сообщения сюда не приходили.
            try {
                withTimeout(4_000) {
                    if (uid != null) {
                        val token = FirebaseMessaging.getInstance().token.await()
                        requireDb().collection("users").document(uid)
                            .collection("devices").document(token).delete().await()
                    }
                }
            } catch (_: Exception) {
            }
            a.signOut()
        }
    }

    // ---------- Push-уведомления ----------

    /** Сохраняет токен этого устройства; Cloud Function шлёт push на все токены получателя. */
    fun registerPushToken() {
        if (!isConfigured || _user.value == null) return
        runCatching {
            FirebaseMessaging.getInstance().token.addOnSuccessListener { saveToken(it) }
        }
    }

    fun onNewPushToken(token: String) = saveToken(token)

    private fun saveToken(token: String) {
        val me = _user.value ?: return
        requireDb().collection("users").document(me.uid)
            .collection("devices").document(token)
            .set(mapOf("updatedAt" to FieldValue.serverTimestamp()))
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
        profileListener?.remove()
        profileListener = null
        _profile.value = null
        messageListeners.values.forEach { it.remove() }
        messageListeners.clear()
        _syncError.value = null
    }

    private fun startSync(uid: String) {
        fetchAvatar(uid)
        registerPushToken()
        val gen = generation
        profileListener = requireDb().collection("users").document(uid)
            .addSnapshotListener { snapshot, error ->
                if (error != null || snapshot == null) return@addSnapshotListener
                _profile.value = MyProfile(
                    username = snapshot.getString("username").orEmpty(),
                    name = snapshot.getString("name").orEmpty(),
                    bio = snapshot.getString("bio").orEmpty(),
                )
            }
        chatsListener = requireDb().collection("chats")
            .whereArrayContains("members", uid)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    _syncError.value = s(R.string.err_firestore_access, error.code.name)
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
            fetchAvatar(peerUid)
            val title = (names?.get(peerUid) as? String).orEmpty().ifBlank { s(R.string.default_user) }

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
                        peerUid = peerUid,
                    )
                )
            } else {
                chatId = existing.id
                dao.updateChat(
                    existing.copy(
                        title = title,
                        peerUid = peerUid,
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
                if (error != null) {
                    // Раньше ошибка тут терялась молча: входящие просто не появлялись.
                    _syncError.value = s(R.string.err_firestore_access, error.code.name)
                    return@addSnapshotListener
                }
                if (snapshot == null) return@addSnapshotListener
                post(gen) { handleMessages(uid, chatId, snapshot) }
            }

    private val processStart = System.currentTimeMillis()

    // ---------- Фото профиля ----------

    private val fetchedAvatars = mutableSetOf<String>()
    private val knownPhotoV = java.util.concurrent.ConcurrentHashMap<String, Long>()

    /** Загружает фото пользователя из avatars/{uid}; без [force] — один раз за запуск. */
    fun fetchAvatar(uid: String, force: Boolean = false) {
        if (!isConfigured) return
        if (!force && !synchronized(fetchedAvatars) { fetchedAvatars.add(uid) }) return
        scope.launch {
            try {
                val doc = requireDb().collection("avatars").document(uid)
                    .get(com.google.firebase.firestore.Source.SERVER).await()
                val bytes = doc.getBlob("photo")?.toBytes()
                if (bytes != null) {
                    AvatarStore.save(context, uid, bytes)
                    knownPhotoV[uid] = doc.getLong("v") ?: 0L
                } else {
                    AvatarStore.delete(context, uid)
                    knownPhotoV[uid] = 0L
                }
            } catch (_: Exception) {
                synchronized(fetchedAvatars) { fetchedAvatars.remove(uid) }
            }
        }
    }

    /** Ставит или убирает (null) своё фото. Возвращает текст ошибки или null. */
    suspend fun setMyPhoto(bytes: ByteArray?): String? {
        val me = _user.value ?: return null
        return try {
            withTimeout(20_000) {
                val db = requireDb()
                val v = System.currentTimeMillis()
                if (bytes != null) {
                    db.collection("avatars").document(me.uid)
                        .set(mapOf("photo" to com.google.firebase.firestore.Blob.fromBytes(bytes), "v" to v)).await()
                    db.collection("users").document(me.uid).set(mapOf("photoV" to v), SetOptions.merge()).await()
                    knownPhotoV[me.uid] = v
                    AvatarStore.save(context, me.uid, bytes)
                } else {
                    db.collection("avatars").document(me.uid).delete().await()
                    db.collection("users").document(me.uid)
                        .set(mapOf("photoV" to FieldValue.delete()), SetOptions.merge()).await()
                    knownPhotoV[me.uid] = 0L
                    AvatarStore.delete(context, me.uid)
                }
                null
            }
        } catch (e: Exception) {
            errorText(e)
        }
    }

    private companion object {
        const val MAX_MEDIA_BYTES = 900_000
    }

    private suspend fun handleMessages(uid: String, chatId: Long, snapshot: QuerySnapshot) {
        val previousLast = dao.lastMessage(chatId)?.timestamp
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

            val edited = doc.getBoolean("edited") ?: false
            val existing = dao.getMessageByRemoteId(doc.id)
            val mediaType = (doc.getLong("mediaType") ?: 0L).toInt()
            val durationMs = doc.getLong("durationMs") ?: 0L
            var mediaPath = existing?.mediaPath
            if (mediaType != MediaType.TEXT && (mediaPath == null || !java.io.File(mediaPath).exists())) {
                doc.getBlob("data")?.toBytes()?.let { mediaPath = MediaFiles.store(context, doc.id, mediaType, it).absolutePath }
            }
            if (existing == null) {
                val incoming = sender != uid && !doc.metadata.hasPendingWrites()
                val fresh = time > processStart || (previousLast != null && time > previousLast)
                dao.insertMessage(
                    MessageEntity(
                        chatId = chatId,
                        text = text,
                        timestamp = time,
                        isOutgoing = sender == uid,
                        remoteId = doc.id,
                        edited = edited,
                        replyToRemoteId = doc.getString("replyToId"),
                        replyAuthor = doc.getString("replyAuthor"),
                        replyText = doc.getString("replyText"),
                        mediaType = mediaType,
                        mediaPath = mediaPath,
                        durationMs = durationMs,
                    )
                )
                // Уведомление — после сохранения и под защитой: его сбой не должен терять сообщение.
                if (incoming && fresh && !isChatOpen(chatId)) {
                    runCatching {
                        val chat = dao.getChat(chatId)
                        chat?.remoteId?.let { remote ->
                            Notifier.showMessage(context, settings, remote, chat.title, text)
                        }
                    }
                }
            } else {
                val updated = existing.copy(timestamp = time, text = text, edited = edited, mediaPath = mediaPath)
                if (updated != existing) dao.updateMessage(updated)
            }
        }

        val chat = dao.getChat(chatId) ?: return
        val last = dao.lastMessage(chatId)
        dao.updateLast(chatId, last?.text.orEmpty(), last?.timestamp ?: chat.lastTimestamp, 0)
        dao.markOutgoingReadUpTo(chatId, chat.peerReadAt)
        if (isChatOpen(chatId)) markRead(chat) else dao.recomputeUnread(chatId)
    }

    // ---------- Действия ----------

    /**
     * Находит человека по @username или email и создаёт чат с ним.
     * Возвращает текст ошибки или null.
     */
    suspend fun startChat(rawQuery: String): String? {
        val me = _user.value ?: return s(R.string.err_sign_in_first)
        val query = rawQuery.trim()
        if (query.isEmpty()) return s(R.string.err_enter_query)
        return try {
            withTimeout(15_000) {
                val firestore = requireDb()
                val byEmail = query.contains('@') && !query.startsWith("@")
                val peerUid: String
                val peerName: String
                if (byEmail) {
                    val found = firestore.collection("users")
                        .whereEqualTo("emailLower", query.lowercase()).limit(1).get().await()
                    val peer = found.documents.firstOrNull()
                        ?: return@withTimeout s(R.string.err_email_not_found)
                    peerUid = peer.id
                    peerName = peer.getString("name").orEmpty()
                } else {
                    val uname = Usernames.normalize(query)
                    if (!Usernames.isValid(uname)) return@withTimeout s(R.string.err_not_username, s(R.string.err_username_format))
                    val reserved = firestore.collection("usernames").document(uname).get().await()
                    peerUid = reserved.getString("uid")
                        ?: return@withTimeout s(R.string.err_username_not_found, uname)
                    peerName = firestore.collection("users").document(peerUid).get().await()
                        .getString("name").orEmpty()
                }
                if (peerUid == me.uid) return@withTimeout s(R.string.err_self)

                val members = listOf(me.uid, peerUid).sorted()
                firestore.collection("chats").document(members.joinToString("_")).set(
                    mapOf(
                        "members" to members,
                        "memberNames" to mapOf(
                            me.uid to me.name,
                            peerUid to peerName.ifBlank { s(R.string.default_user) },
                        ),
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
    suspend fun sendMessage(chat: ChatEntity, text: String, reply: MessageEntity? = null) {
        val me = _user.value ?: return
        val remoteChat = chat.remoteId ?: return
        val ref = requireDb().collection("chats").document(remoteChat).collection("messages").document()
        val now = System.currentTimeMillis()

        val replyAuthor = reply?.let { if (it.isOutgoing) me.name else chat.title }
        val replyText = reply?.text?.take(120)

        dao.insertMessage(
            MessageEntity(
                chatId = chat.id,
                text = text,
                timestamp = now,
                isOutgoing = true,
                remoteId = ref.id,
                replyToRemoteId = reply?.remoteId,
                replyAuthor = replyAuthor,
                replyText = replyText,
            )
        )
        dao.updateLast(chat.id, text, now, 0)

        val data = mutableMapOf<String, Any>(
            "senderId" to me.uid,
            "text" to text,
            "timestamp" to FieldValue.serverTimestamp(),
        )
        if (reply?.remoteId != null) {
            data["replyToId"] = reply.remoteId
            data["replyAuthor"] = replyAuthor.orEmpty()
            data["replyText"] = replyText.orEmpty()
        }
        val gen = generation
        ref.set(data).addOnFailureListener {
            post(gen) { dao.deleteMessageByRemoteId(ref.id) }
        }
    }

    /**
     * Голосовое или кружок. Файлы Firebase Storage на бесплатном тарифе недоступны, поэтому
     * короткая запись (до ~0,9 МБ) хранится прямо в документе сообщения.
     * Возвращает текст ошибки или null.
     */
    suspend fun sendMedia(chat: ChatEntity, type: Int, source: java.io.File, durationMs: Long): String? {
        val me = _user.value ?: return s(R.string.err_sign_in_first)
        val remoteChat = chat.remoteId ?: return null
        val bytes = source.readBytes()
        if (bytes.size > MAX_MEDIA_BYTES) return s(R.string.media_too_big)
        val ref = requireDb().collection("chats").document(remoteChat).collection("messages").document()
        val now = System.currentTimeMillis()
        val label = mediaLabel(type, durationMs)
        val stored = MediaFiles.store(context, ref.id, type, bytes)

        dao.insertMessage(
            MessageEntity(
                chatId = chat.id, text = label, timestamp = now, isOutgoing = true, remoteId = ref.id,
                mediaType = type, mediaPath = stored.absolutePath, durationMs = durationMs,
            )
        )
        dao.updateLast(chat.id, label, now, 0)

        val gen = generation
        ref.set(
            mapOf(
                "senderId" to me.uid,
                "text" to label,
                "timestamp" to FieldValue.serverTimestamp(),
                "mediaType" to type,
                "durationMs" to durationMs,
                "data" to com.google.firebase.firestore.Blob.fromBytes(bytes),
            )
        ).addOnFailureListener { post(gen) { dao.deleteMessageByRemoteId(ref.id) } }
        return null
    }

    /** Изменить своё сообщение. Локально меняется сразу, в облаке — в фоне. */
    suspend fun editMessage(chat: ChatEntity, message: MessageEntity, newText: String) {
        if (!message.isOutgoing || newText == message.text) return
        dao.updateMessage(message.copy(text = newText, edited = true))
        val last = dao.lastMessage(chat.id)
        if (last != null) dao.updateLast(chat.id, last.text, last.timestamp, 0)

        val chatRemote = chat.remoteId ?: return
        val messageRemote = message.remoteId ?: return
        requireDb().collection("chats").document(chatRemote)
            .collection("messages").document(messageRemote)
            .update(mapOf("text" to newText, "edited" to true))
    }

    /** «Печатает…»: пишем в чат момент последнего нажатия клавиши. */
    fun setTyping(chat: ChatEntity) {
        if (!settings.showTyping.value) return
        val me = _user.value ?: return
        val remoteChat = chat.remoteId ?: return
        requireDb().collection("chats").document(remoteChat)
            .update(FieldPath.of("typing", me.uid), System.currentTimeMillis())
    }

    /** «В сети» / «был(а) в сети»: вызывается при входе в приложение, раз в минуту и при выходе. */
    fun setPresence(online: Boolean) {
        val me = _user.value ?: return
        if (!isConfigured) return
        val data: Map<String, Any> = if (online && settings.showOnline.value) {
            mapOf("online" to true, "lastSeen" to FieldValue.serverTimestamp())
        } else if (settings.showOnline.value) {
            mapOf("online" to false, "lastSeen" to FieldValue.serverTimestamp())
        } else {
            // Скрыто в настройках конфиденциальности: ни «в сети», ни «был(а)».
            mapOf("online" to false, "lastSeen" to FieldValue.delete())
        }
        requireDb().collection("users").document(me.uid).set(data, SetOptions.merge())
    }

    /** Применить смену настройки «Статус в сети» сразу, не дожидаясь следующего пульса. */
    fun refreshPresence() = setPresence(true)

    /** Живые данные о собеседнике: профиль, присутствие и набор текста. */
    fun observePeer(chat: ChatEntity): Flow<PeerInfo> = callbackFlow {
        val peerUid = chat.peerUid
        val remoteChat = chat.remoteId
        if (!isConfigured || peerUid == null || remoteChat == null) {
            trySend(PeerInfo())
            awaitClose { }
            return@callbackFlow
        }
        val me = _user.value?.uid
        var info = PeerInfo()
        val userReg = requireDb().collection("users").document(peerUid)
            .addSnapshotListener { snapshot, _ ->
                if (snapshot == null) return@addSnapshotListener
                val remoteV = snapshot.getLong("photoV") ?: 0L
                if (remoteV != (knownPhotoV[peerUid] ?: remoteV)) fetchAvatar(peerUid, force = true)
                info = info.copy(
                    name = snapshot.getString("name"),
                    username = snapshot.getString("username"),
                    online = snapshot.getBoolean("online") ?: false,
                    lastSeen = snapshot.getTimestamp("lastSeen", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        ?.toDate()?.time ?: 0L,
                )
                trySend(info)
            }
        val chatReg = requireDb().collection("chats").document(remoteChat)
            .addSnapshotListener { snapshot, _ ->
                if (snapshot == null) return@addSnapshotListener
                val typing = snapshot.get("typing") as? Map<*, *>
                val at = (typing?.get(peerUid) as? Number)?.toLong() ?: 0L
                if (peerUid != me) {
                    info = info.copy(typingAt = at)
                    trySend(info)
                }
            }
        awaitClose {
            userReg.remove()
            chatReg.remove()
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
        if (!settings.sendReadReceipts.value) return
        requireDb().collection("chats").document(remoteChat)
            .update(FieldPath.of("readAt", me.uid), FieldValue.serverTimestamp())
    }

    fun errorText(e: Throwable): String = when {
        e is FirebaseNetworkException -> s(R.string.err_network)
        e is FirebaseAuthException -> when (e.errorCode) {
            "ERROR_INVALID_EMAIL" -> s(R.string.err_invalid_email)
            "ERROR_WRONG_PASSWORD", "ERROR_INVALID_CREDENTIAL", "ERROR_USER_NOT_FOUND" ->
                s(R.string.err_wrong_credentials)
            "ERROR_EMAIL_ALREADY_IN_USE" -> s(R.string.err_email_in_use)
            "ERROR_WEAK_PASSWORD" -> s(R.string.err_weak_password)
            "ERROR_OPERATION_NOT_ALLOWED" -> s(R.string.err_op_not_allowed)
            else -> e.message ?: s(R.string.err_login_generic)
        }
        e is FirebaseFirestoreException && e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED ->
            s(R.string.err_permission)
        e is kotlinx.coroutines.TimeoutCancellationException -> s(R.string.err_timeout)
        else -> e.message ?: s(R.string.err_unknown)
    }

    private fun requireAuth() = auth ?: error("Firebase is not configured")
    private fun requireDb() = db ?: error("Firebase is not configured")
}
