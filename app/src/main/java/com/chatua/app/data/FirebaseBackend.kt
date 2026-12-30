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
import com.chatua.app.media.fileLabel
import com.chatua.app.media.FilePicker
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
    private val chatPrefs: ChatPrefs,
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

    /** Доступ к Firestore для звонков. */
    val firestore: FirebaseFirestore? get() = db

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
    private var cleanupJob: kotlinx.coroutines.Job? = null

    /** Пользователи, которых я заблокировал (хранится в моём профиле, общий для устройств). */
    private val _blocked = MutableStateFlow<Set<String>>(emptySet())
    val blocked: StateFlow<Set<String>> = _blocked.asStateFlow()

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

    /** Выставляет AdminBackend из config/app: закрыта ли регистрация. */
    @Volatile var registrationOpen: Boolean = true

    suspend fun register(
        name: String,
        username: String,
        email: String,
        password: String,
    ): Result<Unit> = runCatching {
        if (!registrationOpen) throw IllegalArgumentException(s(R.string.adm_reg_closed))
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
        cleanupJob?.cancel()
        cleanupJob = null
        _blocked.value = emptySet()
        _profile.value = null
        messageListeners.values.forEach { it.remove() }
        messageListeners.clear()
        _syncError.value = null
    }

    private fun startSync(uid: String) {
        fetchAvatar(uid)
        runCatching {
            requireDb().collection("users").document(uid).set(mapOf("secretKey" to secretCrypto.publicKey()), SetOptions.merge())
        }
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
                _blocked.value = (snapshot.get("blocked") as? List<*>)?.mapNotNull { it as? String }?.toSet().orEmpty()
            }
        cleanupJob?.cancel()
        cleanupJob = scope.launch {
            while (true) {
                runCatching { cleanupExpired() }
                kotlinx.coroutines.delay(30_000)
            }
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
            val type = doc.getString("type")
            val groupKind = when (type) {
                "group" -> ChatKind.GROUP
                "channel" -> ChatKind.BROADCAST
                else -> null
            }
            val isSecret = doc.getBoolean("secret") == true
            // Для группы «собеседник» — сама группа: ключ фото g_<id>.
            val peerUid = if (groupKind != null) "g_$remoteId" else members.firstOrNull { it != uid } ?: uid
            val names = doc.get("memberNames") as? Map<*, *>
            fetchAvatar(peerUid)
            if (groupKind != null) {
                val remoteV = doc.getLong("photoV") ?: 0L
                if (remoteV != (knownPhotoV[peerUid] ?: remoteV)) fetchAvatar(peerUid, force = true)
            }
            val title = if (groupKind != null) {
                doc.getString("title").orEmpty().ifBlank { s(R.string.default_user) }
            } else {
                (names?.get(peerUid) as? String).orEmpty().ifBlank { s(R.string.default_user) }
            }
            val ownerId = doc.getString("ownerId")
            val myRights = when {
                groupKind == null -> 0
                ownerId == uid -> Rights.OWNER or Rights.ADMIN_ALL
                else -> GroupCodec.rightsFromMap((doc.get("admins") as? Map<*, *>)?.get(uid) as? Map<*, *>)
            }
            val memberPerms = GroupCodec.permsFromMap(doc.get("perms") as? Map<*, *>)
            val description = doc.getString("description").orEmpty()
            val pinsList = (doc.get("pins") as? List<*>)?.mapNotNull { (it as? Map<*, *>) }
                ?.mapNotNull { m -> (m["id"] as? String)?.let { PinnedItem(it, (m["text"] as? String).orEmpty()) } }
                ?: (doc.get("pinned") as? Map<*, *>)?.let { m -> (m["id"] as? String)?.let { listOf(PinnedItem(it, (m["text"] as? String).orEmpty())) } }.orEmpty()
            val pinsJson = Pins.encode(pinsList)
            val pinnedId = pinsList.lastOrNull()?.id
            val pinnedText = pinsList.lastOrNull()?.text.orEmpty()
            val publicName = doc.getString("publicName").orEmpty()
            val ttl = (doc.getLong("ttl") ?: 0L).toInt()
            val anonAdmins = doc.getBoolean("anonAdmins") ?: false
            val topicsJson = org.json.JSONObject((doc.get("topics") as? Map<*, *>).orEmpty().entries.associate { it.key.toString() to it.value.toString() }).toString().let { if (it == "{}") "" else it }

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
                        kind = if (isSecret) ChatKind.SECRET else groupKind ?: ChatKind.CONTACT,
                        description = description,
                        ownerId = ownerId,
                        rights = myRights,
                        memberPerms = memberPerms,
                        memberCount = members.size,
                        pinnedRemoteId = pinnedId,
                        ttl = ttl,
                        topics = topicsJson,
                        pinnedText = pinnedText,
                        pinsJson = pinsJson,
                        publicName = publicName,
                        anonAdmins = anonAdmins,
                    )
                )
            } else {
                chatId = existing.id
                dao.updateChat(
                    existing.copy(
                        title = title,
                        peerUid = peerUid,
                        kind = if (isSecret) ChatKind.SECRET else groupKind ?: existing.kind,
                        description = description,
                        ownerId = ownerId,
                        rights = myRights,
                        memberPerms = memberPerms,
                        memberCount = members.size,
                        pinnedRemoteId = pinnedId,
                        ttl = ttl,
                        topics = topicsJson,
                        pinnedText = pinnedText,
                        pinsJson = pinsJson,
                        publicName = publicName,
                        anonAdmins = anonAdmins,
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

    /** Дополнительные фото профиля (до 4): ячейки avatars/{uid}_x1..x4. */
    suspend fun extraPhotos(uid: String): List<Pair<Int, ByteArray>> {
        if (!isConfigured) return emptyList()
        val db = requireDb()
        return (1..4).mapNotNull { n ->
            runCatching {
                db.collection("avatars").document("${uid}_x$n").get().await().getBlob("photo")?.toBytes()?.let { n to it }
            }.getOrNull()
        }
    }

    suspend fun addExtraPhoto(bytes: ByteArray): String? {
        val me = _user.value ?: return s(R.string.err_sign_in_first)
        return try {
            withTimeout(20_000) {
                val db = requireDb()
                val used = extraPhotos(me.uid).map { it.first }.toSet()
                val slot = (1..4).firstOrNull { it !in used } ?: return@withTimeout s(R.string.ph_full)
                db.collection("avatars").document("${me.uid}_x$slot")
                    .set(mapOf("photo" to com.google.firebase.firestore.Blob.fromBytes(bytes), "v" to System.currentTimeMillis())).await()
                null
            }
        } catch (e: Exception) {
            errorText(e)
        }
    }

    suspend fun removeExtraPhoto(n: Int) {
        val me = _user.value ?: return
        runCatching { requireDb().collection("avatars").document("${me.uid}_x$n").delete().await() }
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
        const val CHUNK_BYTES = 700_000
    }

    private fun readReactions(doc: DocumentSnapshot): String {
        val map = (doc.get("reactions") as? Map<*, *>).orEmpty()
        return Reactions.encode(map.entries.mapNotNull { (k, v) -> if (k is String && v is String) k to v else null }.toMap())
    }

    /** Ставит или снимает (emoji == null) мою реакцию на сообщение. */
    suspend fun setReaction(chat: ChatEntity, message: MessageEntity, emoji: String?) {
        val me = _user.value ?: return
        val chatRemote = chat.remoteId ?: return
        val messageRemote = message.remoteId ?: return
        val map = Reactions.parse(message.reactions).toMutableMap()
        if (emoji == null) map.remove(me.uid) else map[me.uid] = emoji
        dao.updateMessage(message.copy(reactions = Reactions.encode(map)))
        requireDb().collection("chats").document(chatRemote)
            .collection("messages").document(messageRemote)
            .update(FieldPath.of("reactions", me.uid), emoji ?: FieldValue.delete())
    }

    private suspend fun handleMessages(uid: String, chatId: Long, snapshot: QuerySnapshot) {
        val previousLast = dao.lastMessage(chatId)?.timestamp
        val filterChat = dao.getChat(chatId)
        val ttlMs = (filterChat?.ttl ?: 0) * 1000L
        for (change in snapshot.documentChanges) {
            val doc = change.document
            if (change.type == DocumentChange.Type.REMOVED) {
                dao.deleteMessageByRemoteId(doc.id)
                continue
            }
            if (chatPrefs.isHidden(doc.id)) continue
            val sender = doc.getString("senderId") ?: continue
            var text = doc.getString("text") ?: continue
            if (filterChat?.kind == ChatKind.SECRET && text.startsWith(com.chatua.app.data.SecretCrypto.PREFIX)) {
                val pk = filterChat.peerUid?.let { peerKey(it) }
                text = (if (pk != null) secretCrypto.decrypt(text, pk) else null) ?: s(R.string.sc_undecryptable)
            }
            val time = doc.getTimestamp("timestamp", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                ?.toDate()?.time ?: System.currentTimeMillis()
            // Чёрный список: сообщения заблокированных в личке не сохраняем и не показываем.
            if (sender != uid && filterChat?.kind == ChatKind.CONTACT && sender in _blocked.value) continue
            // Автоудаление: просроченное не возвращаем после повторной синхронизации.
            if (ttlMs > 0 && System.currentTimeMillis() - time > ttlMs) continue

            val edited = doc.getBoolean("edited") ?: false
            val existing = dao.getMessageByRemoteId(doc.id)
            val mediaType = (doc.getLong("mediaType") ?: 0L).toInt()
            val durationMs = doc.getLong("durationMs") ?: 0L
            var mediaPath = existing?.mediaPath
            if (mediaType != MediaType.TEXT && (mediaPath == null || !java.io.File(mediaPath).exists())) {
                doc.getBlob("data")?.toBytes()?.let { mediaPath = MediaFiles.store(context, doc.id, mediaType, it, MediaFiles.extOf(doc.getString("fileName"))).absolutePath }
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
                        reactions = readReactions(doc),
                        forwardFrom = doc.getString("forwardFrom"),
                        fileName = doc.getString("fileName"),
                        fileSize = doc.getLong("fileSize") ?: 0L,
                        chunks = (doc.getLong("chunks") ?: 0L).toInt(),
                        senderUid = sender,
                        mediaType = mediaType,
                        mediaPath = mediaPath,
                        durationMs = durationMs,
                        senderName = doc.getString("senderName"),
                        topic = doc.getString("topic").orEmpty(),
                        anon = doc.getBoolean("anon") ?: false,
                    )
                )
                // Уведомление — после сохранения и под защитой: его сбой не должен терять сообщение.
                if (incoming && fresh && !isChatOpen(chatId)) {
                    runCatching {
                        val chat = dao.getChat(chatId)
                        val myName = _profile.value?.username.orEmpty()
                        val mentioned = myName.isNotBlank() &&
                            Regex("(?<![A-Za-z0-9_])@" + Regex.escape(myName) + "(?![A-Za-z0-9_])", RegexOption.IGNORE_CASE).containsMatchIn(text)
                        // Упоминание пробивает «без звука».
                        chat?.takeIf { !chatPrefs.isMuted(it.id) || mentioned }?.remoteId?.let { remote ->
                            val authorLabel = if (doc.getBoolean("anon") == true) chat.title else doc.getString("senderName").orEmpty()
                            val shown = if (chat.kind == ChatKind.GROUP) "$authorLabel: $text" else text
                            Notifier.showMessage(
                                context, settings, remote, chat.title, com.chatua.app.text.Markup.strip(shown),
                                silent = chatPrefs.isQuiet(chat.id) && !mentioned,
                                hidePreview = chatPrefs.isPreviewHidden(chat.id) || chat.kind == ChatKind.SECRET,
                            )
                        }
                    }
                }
            } else {
                val updated = existing.copy(timestamp = time, text = text, edited = edited, mediaPath = mediaPath, reactions = readReactions(doc), topic = doc.getString("topic").orEmpty())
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
    /** «Удалить у себя»: сообщение остаётся в облаке, но этот телефон его больше не показывает. */
    fun hideMessage(remoteId: String) = chatPrefs.hide(remoteId)

    val myUid: String? get() = _user.value?.uid
    val myName: String get() = _user.value?.name.orEmpty()

    suspend fun sendMessage(chat: ChatEntity, text: String, reply: MessageEntity? = null, mediaType: Int = MediaType.TEXT, forwardFrom: String? = null, payload: String? = null, replyFragment: String? = null) {
        val me = _user.value ?: return
        val remoteChat = chat.remoteId ?: return
        val ref = requireDb().collection("chats").document(remoteChat).collection("messages").document()
        val now = System.currentTimeMillis()

        val replyAuthor = reply?.let { if (it.isOutgoing) me.name else (it.senderName ?: chat.title) }
        val replyText = (replyFragment?.takeIf { it.isNotBlank() } ?: reply?.text)?.take(160)
        val anonNow = chat.anonNow()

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
                mediaType = mediaType,
                senderName = if (anonNow) null else if (chat.kind == ChatKind.GROUP) me.name else null,
                anon = anonNow,
                topic = topicFor(chat.id),
                forwardFrom = forwardFrom,
                fileName = payload,
            )
        )
        dao.updateLast(chat.id, text, now, 0)

        val secret = chat.kind == ChatKind.SECRET
        val wire = if (secret) {
            val k = chat.peerUid?.let { peerKey(it) }
            if (k == null) { post(generation) { dao.deleteMessageByRemoteId(ref.id) }; return }
            secretCrypto.encrypt(text, k)
        } else text
        val data = mutableMapOf<String, Any>(
            "senderId" to me.uid,
            "text" to wire,
            "timestamp" to FieldValue.serverTimestamp(),
        )
        if (anonNow) data["anon"] = true else if (chat.kind == ChatKind.GROUP) data["senderName"] = me.name
        data["topic"] = topicFor(chat.id)
        if (mediaType != MediaType.TEXT) data["mediaType"] = mediaType
        if (forwardFrom != null) data["forwardFrom"] = forwardFrom
        if (payload != null) data["fileName"] = payload
        if (reply?.remoteId != null) {
            data["replyToId"] = reply.remoteId
            data["replyAuthor"] = replyAuthor.orEmpty()
            data["replyText"] = if (secret) "🔒" else replyText.orEmpty()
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
    suspend fun sendMedia(chat: ChatEntity, type: Int, source: java.io.File, durationMs: Long, forwardFrom: String? = null): String? {
        if (chat.kind == ChatKind.SECRET) return s(R.string.sc_text_only)
        val me = _user.value ?: return s(R.string.err_sign_in_first)
        val remoteChat = chat.remoteId ?: return null
        val bytes = source.readBytes()
        if (bytes.size > MAX_MEDIA_BYTES) return s(R.string.media_too_big)
        val ref = requireDb().collection("chats").document(remoteChat).collection("messages").document()
        val now = System.currentTimeMillis()
        val label = mediaLabel(type, durationMs)
        val stored = MediaFiles.store(context, ref.id, type, bytes)
        val anonNow = chat.anonNow()

        dao.insertMessage(
            MessageEntity(
                chatId = chat.id, text = label, timestamp = now, isOutgoing = true, remoteId = ref.id,
                mediaType = type, mediaPath = stored.absolutePath, durationMs = durationMs,
                senderName = if (anonNow) null else if (chat.kind == ChatKind.GROUP) me.name else null,
                anon = anonNow,
                topic = topicFor(chat.id),
                forwardFrom = forwardFrom,
            )
        )
        dao.updateLast(chat.id, label, now, 0)

        val gen = generation
        ref.set(
            mapOf<String, Any>(
                "senderId" to me.uid,
                "senderName" to if (anonNow) "" else if (chat.kind == ChatKind.GROUP) me.name else "",
            "topic" to topicFor(chat.id),
                "anon" to anonNow,
                "text" to label,
                "timestamp" to FieldValue.serverTimestamp(),
                "mediaType" to type,
                "durationMs" to durationMs,
                "data" to com.google.firebase.firestore.Blob.fromBytes(bytes),
            ) + (if (forwardFrom != null) mapOf("forwardFrom" to forwardFrom) else emptyMap())
        ).addOnFailureListener { post(gen) { dao.deleteMessageByRemoteId(ref.id) } }
        return null
    }

    /** Изменить своё сообщение. Локально меняется сразу, в облаке — в фоне. */
    suspend fun editMessage(chat: ChatEntity, message: MessageEntity, newText: String) {
        if (newText == message.text || chat.kind == ChatKind.SECRET) return
        if (!message.isOutgoing && !(chat.isGroupLike && chat.can(Rights.EDIT))) return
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
        if (!settings.showTyping.value || chat.isGroupLike) return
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

    /** Профиль любого пользователя в реальном времени (имя, @username, о себе, статус). */
    fun observeUser(uid: String): Flow<UserCard> = callbackFlow {
        if (!isConfigured) {
            trySend(UserCard(loaded = true))
            awaitClose { }
            return@callbackFlow
        }
        val reg = requireDb().collection("users").document(uid).addSnapshotListener { snapshot, _ ->
            if (snapshot == null) return@addSnapshotListener
            val remoteV = snapshot.getLong("photoV") ?: 0L
            if (remoteV != (knownPhotoV[uid] ?: remoteV)) fetchAvatar(uid, force = true)
            trySend(
                UserCard(
                    name = snapshot.getString("name").orEmpty(),
                    username = snapshot.getString("username").orEmpty(),
                    bio = snapshot.getString("bio").orEmpty(),
                    online = snapshot.getBoolean("online") ?: false,
                    lastSeen = snapshot.getTimestamp("lastSeen", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        ?.toDate()?.time ?: 0L,
                    loaded = true,
                ),
            )
        }
        awaitClose { reg.remove() }
    }

    /** Находит или создаёт личный чат с человеком и возвращает его локальный id (null — не вышло). */
    suspend fun openDirect(peerUid: String, peerName: String): Long? {
        val me = _user.value ?: return null
        if (peerUid == me.uid) return null
        dao.getChatByPeer(peerUid)?.let { return it.id }
        return try {
            val members = listOf(me.uid, peerUid).sorted()
            val remote = members.joinToString("_")
            withTimeout(15_000) {
                requireDb().collection("chats").document(remote).set(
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
                // Слушатель чатов зеркалирует документ в Room — ждём появления.
                var found: ChatEntity? = null
                var tries = 0
                while (found == null && tries < 40) {
                    found = dao.getChatByRemoteId(remote)
                    if (found == null) kotlinx.coroutines.delay(250)
                    tries++
                }
                found?.id
            }
        } catch (e: Exception) {
            null
        }
    }

    /** Живые данные о собеседнике: профиль, присутствие и набор текста. */
    fun observePeer(chat: ChatEntity): Flow<PeerInfo> = callbackFlow {
        val peerUid = chat.peerUid
        val remoteChat = chat.remoteId
        if (!isConfigured || peerUid == null || remoteChat == null || chat.isGroupLike) {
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
        val ref = requireDb().collection("chats").document(chatRemote).collection("messages").document(messageRemote)
        if (message.chunks > 0) {
            // Сначала части файла (правила проверяют автора по самому сообщению), потом само сообщение.
            scope.launch {
                runCatching { for (i in 0 until message.chunks) ref.collection("parts").document(i.toString()).delete().await() }
                ref.delete()
            }
        } else {
            ref.delete()
        }
    }

    /**
     * Фото, видео и файлы. Firebase Storage на бесплатном тарифе недоступен, поэтому файл до ~0,8 МБ
     * лежит прямо в сообщении, а более крупный (до 8 МБ) режется на части в подколлекции parts.
     * Отправка идёт в фоне; при сбое сообщение убирается из чата.
     */
    suspend fun sendFile(chat: ChatEntity, type: Int, bytes: ByteArray, name: String, forwardFrom: String? = null): String? {
        if (chat.kind == ChatKind.SECRET) return s(R.string.sc_text_only)
        val me = _user.value ?: return s(R.string.err_sign_in_first)
        val remoteChat = chat.remoteId ?: return null
        if (bytes.size > FilePicker.MAX_FILE_BYTES) return s(R.string.fl_too_big)
        val ref = requireDb().collection("chats").document(remoteChat).collection("messages").document()
        val now = System.currentTimeMillis()
        val label = fileLabel(type, name)
        val stored = MediaFiles.store(context, ref.id, type, bytes, MediaFiles.extOf(name))
        val chunks = if (bytes.size <= MAX_MEDIA_BYTES) 0 else (bytes.size + CHUNK_BYTES - 1) / CHUNK_BYTES
        val anonNow = chat.anonNow()
        dao.insertMessage(
            MessageEntity(
                chatId = chat.id, text = label, timestamp = now, isOutgoing = true, remoteId = ref.id,
                mediaType = type, mediaPath = stored.absolutePath,
                senderName = if (anonNow) null else if (chat.kind == ChatKind.GROUP) me.name else null,
                anon = anonNow,
                topic = topicFor(chat.id),
                forwardFrom = forwardFrom, fileName = name, fileSize = bytes.size.toLong(), chunks = chunks,
            )
        )
        dao.updateLast(chat.id, label, now, 0)
        val data = mutableMapOf<String, Any>(
            "senderId" to me.uid,
            "senderName" to if (anonNow) "" else if (chat.kind == ChatKind.GROUP) me.name else "",
            "anon" to anonNow,
            "topic" to topicFor(chat.id),
            "text" to label,
            "timestamp" to FieldValue.serverTimestamp(),
            "mediaType" to type,
            "fileName" to name,
            "fileSize" to bytes.size.toLong(),
        )
        if (forwardFrom != null) data["forwardFrom"] = forwardFrom
        if (chunks == 0) data["data"] = com.google.firebase.firestore.Blob.fromBytes(bytes) else data["chunks"] = chunks
        val gen = generation
        scope.launch {
            try {
                for (i in 0 until chunks) {
                    val part = bytes.copyOfRange(i * CHUNK_BYTES, minOf(bytes.size, (i + 1) * CHUNK_BYTES))
                    ref.collection("parts").document(i.toString())
                        .set(mapOf("d" to com.google.firebase.firestore.Blob.fromBytes(part))).await()
                }
                ref.set(data).await()
            } catch (e: Exception) {
                post(gen) { dao.deleteMessageByRemoteId(ref.id) }
            }
        }
        return null
    }

    /** Большой файл (более 8 МБ): остаётся на телефоне, получатель скачивает его напрямую. */
    suspend fun sendP2pFile(chat: ChatEntity, type: Int, name: String, size: Long, uri: android.net.Uri): String? {
        if (chat.kind == ChatKind.SECRET) return s(R.string.sc_text_only)
        val me = _user.value ?: return s(R.string.err_sign_in_first)
        val remoteChat = chat.remoteId ?: return null
        val ref = requireDb().collection("chats").document(remoteChat).collection("messages").document()
        val outFile = MediaFiles.target(context, ref.id, type, MediaFiles.extOf(name))
        try {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                context.contentResolver.openInputStream(uri)!!.use { input -> outFile.outputStream().use { input.copyTo(it) } }
            }
        } catch (e: Exception) {
            outFile.delete()
            return s(R.string.fl_too_big)
        }
        val now = System.currentTimeMillis()
        val label = fileLabel(type, name)
        val anonNow = chat.anonNow()
        dao.insertMessage(
            MessageEntity(
                chatId = chat.id, text = label, timestamp = now, isOutgoing = true, remoteId = ref.id,
                mediaType = type, mediaPath = outFile.absolutePath,
                senderName = if (anonNow) null else if (chat.kind == ChatKind.GROUP) me.name else null,
                anon = anonNow,
                topic = topicFor(chat.id),
                fileName = name, fileSize = size, chunks = -1,
            )
        )
        dao.updateLast(chat.id, label, now, 0)
        val gen = generation
        ref.set(
            mapOf<String, Any>(
                "senderId" to me.uid,
                "senderName" to if (anonNow) "" else if (chat.kind == ChatKind.GROUP) me.name else "",
                "anon" to anonNow,
            "topic" to topicFor(chat.id),
                "text" to label,
                "timestamp" to FieldValue.serverTimestamp(),
                "mediaType" to type,
                "fileName" to name,
                "fileSize" to size,
                "chunks" to -1,
            )
        ).addOnFailureListener { post(gen) { dao.deleteMessageByRemoteId(ref.id) } }
        return null
    }

    /** Скачивает части большого файла и собирает его на устройстве. Возвращает текст ошибки или null. */
    suspend fun downloadFile(chat: ChatEntity, message: MessageEntity): String? {
        val chatRemote = chat.remoteId ?: return null
        val messageRemote = message.remoteId ?: return null
        return try {
            withTimeout<String?>(90_000) {
                val out = java.io.ByteArrayOutputStream()
                for (i in 0 until message.chunks) {
                    val part = requireDb().collection("chats").document(chatRemote)
                        .collection("messages").document(messageRemote)
                        .collection("parts").document(i.toString()).get().await()
                    out.write(part.getBlob("d")?.toBytes() ?: return@withTimeout s(R.string.fl_download_failed))
                }
                val stored = MediaFiles.store(context, messageRemote, message.mediaType, out.toByteArray(), MediaFiles.extOf(message.fileName))
                dao.updateMessage(message.copy(mediaPath = stored.absolutePath))
                null
            }
        } catch (e: Exception) {
            errorText(e)
        }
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

    // ---------- Группы и каналы ----------

    /** Ищет человека по @username или email (для добавления в группу). Возвращает (человек, ошибка). */
    suspend fun findUser(raw: String): Pair<FoundUser?, String?> {
        val me = _user.value ?: return null to s(R.string.err_sign_in_first)
        val query = raw.trim()
        if (query.isEmpty()) return null to s(R.string.err_enter_query)
        return try {
            withTimeout<Pair<FoundUser?, String?>>(15_000) {
                val db = requireDb()
                val doc: DocumentSnapshot
                if (query.contains('@') && !query.startsWith("@")) {
                    doc = db.collection("users").whereEqualTo("emailLower", query.lowercase()).limit(1).get().await()
                        .documents.firstOrNull() ?: return@withTimeout null to s(R.string.err_email_not_found)
                } else {
                    val uname = Usernames.normalize(query)
                    if (!Usernames.isValid(uname)) {
                        return@withTimeout null to s(R.string.err_not_username, s(R.string.err_username_format))
                    }
                    val peer = db.collection("usernames").document(uname).get().await().getString("uid")
                        ?: return@withTimeout null to s(R.string.err_username_not_found, uname)
                    doc = db.collection("users").document(peer).get().await()
                }
                if (doc.id == me.uid) return@withTimeout null to s(R.string.err_self)
                FoundUser(
                    doc.id,
                    doc.getString("name").orEmpty().ifBlank { s(R.string.default_user) },
                    doc.getString("username").orEmpty(),
                ) to null
            }
        } catch (e: Exception) {
            null to errorText(e)
        }
    }

    /** Создаёт группу (kind = GROUP) или канал (BROADCAST); создатель становится владельцем. Возвращает (id, ошибка). */
    suspend fun createGroup(
        kind: Int,
        title: String,
        description: String,
        invited: List<FoundUser>,
        photo: ByteArray?,
        ttl: Int = 0,
    ): Pair<String?, String?> {
        val me = _user.value ?: return null to s(R.string.err_sign_in_first)
        val name = title.trim()
        if (name.isEmpty()) return null to s(R.string.err_name_empty)
        val self = FoundUser(me.uid, me.name, _profile.value?.username.orEmpty())
        val all = (listOf(self) + invited).distinctBy { it.uid }
        return try {
            withTimeout<Pair<String?, String?>>(25_000) {
                val db = requireDb()
                val ref = db.collection("chats").document()
                ref.set(
                    mapOf(
                        "type" to if (kind == ChatKind.BROADCAST) "channel" else "group",
                        "title" to name.take(64),
                        "description" to description.trim().take(255),
                        "ownerId" to me.uid,
                        "members" to all.map { it.uid },
                        "memberNames" to all.associate { it.uid to it.name },
                        "memberUsernames" to all.associate { it.uid to it.username },
                        "admins" to emptyMap<String, Any>(),
                        "perms" to GroupCodec.permsToMap(MemberPerms.ALL),
                        "createdAt" to FieldValue.serverTimestamp(),
                    ) + (if (ttl > 0) mapOf("ttl" to ttl) else emptyMap()),
                ).await()
                if (photo != null) writeGroupPhoto(ref.id, photo)
                ref.id to null
            }
        } catch (e: Exception) {
            null to errorText(e)
        }
    }

    private suspend fun writeGroupPhoto(remoteId: String, bytes: ByteArray?) {
        val db = requireDb()
        val key = "g_$remoteId"
        val v = System.currentTimeMillis()
        if (bytes != null) {
            db.collection("avatars").document(key)
                .set(mapOf("photo" to com.google.firebase.firestore.Blob.fromBytes(bytes), "v" to v)).await()
            db.collection("chats").document(remoteId).update("photoV", v).await()
            knownPhotoV[key] = v
            AvatarStore.save(context, key, bytes)
        } else {
            db.collection("avatars").document(key).delete().await()
            db.collection("chats").document(remoteId).update("photoV", FieldValue.delete()).await()
            knownPhotoV[key] = 0L
            AvatarStore.delete(context, key)
        }
    }

    /** Подписка на состав и роли группы (для экрана «Информация»). */
    fun observeGroup(chat: ChatEntity): Flow<GroupInfo?> = callbackFlow {
        val remote = chat.remoteId
        if (!isConfigured || remote == null) {
            trySend(null)
            awaitClose { }
            return@callbackFlow
        }
        val reg = requireDb().collection("chats").document(remote).addSnapshotListener { snap, _ ->
            if (snap == null || !snap.exists()) return@addSnapshotListener
            val ownerId = snap.getString("ownerId").orEmpty()
            val ids = (snap.get("members") as? List<*>)?.filterIsInstance<String>().orEmpty()
            val names = snap.get("memberNames") as? Map<*, *>
            val unames = snap.get("memberUsernames") as? Map<*, *>
            val admins = snap.get("admins") as? Map<*, *>
            val members = ids.map { id ->
                val adminMap = admins?.get(id) as? Map<*, *>
                GroupMember(
                    uid = id,
                    name = (names?.get(id) as? String).orEmpty().ifBlank { s(R.string.default_user) },
                    username = (unames?.get(id) as? String).orEmpty(),
                    role = when {
                        id == ownerId -> 2
                        adminMap != null -> 1
                        else -> 0
                    },
                    rights = if (id == ownerId) Rights.OWNER or Rights.ADMIN_ALL else GroupCodec.rightsFromMap(adminMap),
                )
            }.sortedWith(compareByDescending<GroupMember> { it.role }.thenBy { it.name.lowercase() })
            trySend(
                GroupInfo(
                    title = snap.getString("title").orEmpty(),
                    description = snap.getString("description").orEmpty(),
                    ownerId = ownerId,
                    members = members,
                    memberPerms = GroupCodec.permsFromMap(snap.get("perms") as? Map<*, *>),
                    publicName = snap.getString("publicName").orEmpty(),
                    inviteCode = snap.getString("inviteCode").orEmpty(),
                    banned = (snap.get("banned") as? Map<*, *>)?.entries?.associate { it.key.toString() to it.value.toString() }.orEmpty(),
                ),
            )
        }
        awaitClose { reg.remove() }
    }

    private suspend fun updateChatDoc(chat: ChatEntity, fields: Map<String, Any>): String? {
        val remote = chat.remoteId ?: return null
        return try {
            withTimeout<String?>(15_000) {
                requireDb().collection("chats").document(remote).update(fields).await()
                null
            }
        } catch (e: Exception) {
            errorText(e)
        }
    }

    suspend fun updateGroupInfo(chat: ChatEntity, title: String, description: String): String? {
        val name = title.trim()
        if (name.isEmpty()) return s(R.string.err_name_empty)
        return updateChatDoc(chat, mapOf("title" to name.take(64), "description" to description.trim().take(255)))
    }

    suspend fun setGroupPhoto(chat: ChatEntity, bytes: ByteArray?): String? {
        val remote = chat.remoteId ?: return null
        return try {
            withTimeout<String?>(25_000) {
                writeGroupPhoto(remote, bytes)
                null
            }
        } catch (e: Exception) {
            errorText(e)
        }
    }

    suspend fun addMembers(chat: ChatEntity, users: List<FoundUser>): String? {
        if (users.isEmpty()) return null
        val fields = mutableMapOf<String, Any>("members" to FieldValue.arrayUnion(*users.map { it.uid }.toTypedArray()))
        users.forEach {
            fields["memberNames.${it.uid}"] = it.name
            fields["memberUsernames.${it.uid}"] = it.username
        }
        return updateChatDoc(chat, fields)
    }

    suspend fun unban(chat: ChatEntity, uid: String): String? =
        updateChatDoc(chat, mapOf("banned.$uid" to FieldValue.delete()))

    /** Удаляет участника; если задано [banName] — ещё и вносит в чёрный список группы. */
    suspend fun removeMember(chat: ChatEntity, uid: String, banName: String? = null): String? = updateChatDoc(
        chat,
        (if (banName != null) mapOf<String, Any>("banned.$uid" to banName) else emptyMap<String, Any>()) + mapOf<String, Any>(
            "members" to FieldValue.arrayRemove(uid),
            "memberNames.$uid" to FieldValue.delete(),
            "memberUsernames.$uid" to FieldValue.delete(),
            "admins.$uid" to FieldValue.delete(),
        ),
    )

    suspend fun leaveGroup(chat: ChatEntity): String? {
        val me = _user.value ?: return s(R.string.err_sign_in_first)
        val error = removeMember(chat, me.uid)
        if (error == null) dao.deleteChat(chat.id)
        return error
    }

    /** Назначает админа с правами [rights] или снимает (rights = null). */
    suspend fun setAdmin(chat: ChatEntity, uid: String, rights: Int?): String? = updateChatDoc(
        chat,
        mapOf("admins.$uid" to (if (rights == null) FieldValue.delete() else GroupCodec.rightsToMap(rights))),
    )

    suspend fun transferOwnership(chat: ChatEntity, uid: String): String? {
        val me = _user.value ?: return s(R.string.err_sign_in_first)
        return updateChatDoc(
            chat,
            mapOf(
                "ownerId" to uid,
                "admins.$uid" to FieldValue.delete(),
                "admins.${me.uid}" to GroupCodec.rightsToMap(Rights.ADMIN_ALL),
            ),
        )
    }

    suspend fun setMemberPerms(chat: ChatEntity, perms: Int): String? =
        updateChatDoc(chat, mapOf("perms" to GroupCodec.permsToMap(perms)))

    /** Удаляет группу или канал у всех (только владелец). */
    suspend fun deleteGroup(chat: ChatEntity): String? {
        val remote = chat.remoteId ?: return null
        return try {
            withTimeout<String?>(40_000) {
                val db = requireDb()
                val messages = db.collection("chats").document(remote).collection("messages")
                while (true) {
                    val batchDocs = messages.limit(400).get().await().documents
                    if (batchDocs.isEmpty()) break
                    val batch = db.batch()
                    batchDocs.forEach { batch.delete(it.reference) }
                    batch.commit().await()
                }
                db.collection("chats").document(remote).delete().await()
                dao.deleteChat(chat.id)
                null
            }
        } catch (e: Exception) {
            errorText(e)
        }
    }

    // ---------- Чёрный список (личные чаты) ----------
    suspend fun setBlocked(peerUid: String, block: Boolean): String? {
        val me = _user.value ?: return s(R.string.err_sign_in_first)
        return try {
            withTimeout<String?>(15_000) {
                requireDb().collection("users").document(me.uid).set(
                    mapOf("blocked" to if (block) FieldValue.arrayUnion(peerUid) else FieldValue.arrayRemove(peerUid)),
                    com.google.firebase.firestore.SetOptions.merge(),
                ).await()
                null
            }
        } catch (e: Exception) {
            errorText(e)
        }
    }

    /** Имена заблокированных для экрана списка. */
    suspend fun blockedUsers(): List<FoundUser> = _blocked.value.map { id ->
        runCatching {
            val d = requireDb().collection("users").document(id).get().await()
            FoundUser(id, d.getString("name").orEmpty().ifBlank { s(R.string.default_user) }, d.getString("username").orEmpty())
        }.getOrElse { FoundUser(id, s(R.string.default_user), "") }
    }

    // ---------- Секретные чаты ----------
    private val secretCrypto = com.chatua.app.data.SecretCrypto(context)
    private val peerKeys = java.util.concurrent.ConcurrentHashMap<String, String>()

    private suspend fun peerKey(peerUid: String): String? {
        peerKeys[peerUid]?.let { return it }
        val k = runCatching { requireDb().collection("users").document(peerUid).get().await().getString("secretKey") }.getOrNull()
        if (!k.isNullOrBlank()) peerKeys[peerUid] = k
        return k
    }

    /** Создаёт (или находит) секретный чат с человеком. Возвращает id чата или null. */
    suspend fun openSecret(peerUid: String, peerName: String): Long? {
        val me = _user.value ?: return null
        if (peerUid == me.uid || peerKey(peerUid) == null) return null
        val members = listOf(me.uid, peerUid).sorted()
        val remote = "s_" + members.joinToString("_")
        dao.getChatByRemoteId(remote)?.let { return it.id }
        return try {
            withTimeout(15_000) {
                requireDb().collection("chats").document(remote).set(
                    mapOf(
                        "members" to members,
                        "memberNames" to mapOf(me.uid to me.name, peerUid to peerName.ifBlank { s(R.string.default_user) }),
                        "secret" to true,
                        "createdAt" to FieldValue.serverTimestamp(),
                    ),
                    SetOptions.merge(),
                ).await()
                var found: ChatEntity? = null
                var tries = 0
                while (found == null && tries < 40) {
                    found = dao.getChatByRemoteId(remote)
                    if (found == null) kotlinx.coroutines.delay(250)
                    tries++
                }
                found?.id
            }
        } catch (e: Exception) {
            null
        }
    }

    // ---------- Темы группы ----------
    /** Выбранная в открытом чате тема: все отправки идут в неё. */
    val activeTopics = java.util.concurrent.ConcurrentHashMap<Long, String>()
    private fun topicFor(chatId: Long): String = activeTopics[chatId].orEmpty()

    suspend fun setTopics(chat: ChatEntity, topics: List<Pair<String, String>>): String? =
        updateChatDoc(chat, mapOf("topics" to topics.associate { it.first to it.second }))

    // ---------- Анонимный админ ----------
    suspend fun setAnonAdmins(chat: ChatEntity, on: Boolean): String? =
        updateChatDoc(chat, mapOf("anonAdmins" to on))

    // ---------- Автоудаление ----------
    suspend fun setTtl(chat: ChatEntity, seconds: Int): String? {
        val error = updateChatDoc(chat, mapOf("ttl" to if (seconds <= 0) FieldValue.delete() else seconds))
        if (error == null) {
            val notice = if (seconds > 0) s(R.string.ttl_notice_on, Ttl.label(context, seconds)) else s(R.string.ttl_notice_off)
            runCatching { sendMessage(chat.copy(ttl = seconds), notice) }
        }
        return error
    }

    /** Удаляет просроченные сообщения у меня; свои — ещё и из облака, чтобы они пропали у всех. */
    private suspend fun cleanupExpired() {
        if (_user.value == null) return
        for (chat in dao.allChats()) {
            if (chat.ttl <= 0 || chat.remoteId == null) continue
            val expired = dao.expiredMessages(chat.id, System.currentTimeMillis() - chat.ttl * 1000L)
            if (expired.isEmpty()) continue
            for (m in expired) {
                if (m.isOutgoing && m.remoteId != null) {
                    runCatching {
                        requireDb().collection("chats").document(chat.remoteId)
                            .collection("messages").document(m.remoteId).delete()
                    }
                }
                m.mediaPath?.let { runCatching { java.io.File(it).delete() } }
                dao.deleteMessage(m.id)
            }
            val last = dao.lastMessage(chat.id)
            dao.updateLast(chat.id, last?.text.orEmpty(), last?.timestamp ?: chat.lastTimestamp, 0)
            dao.recomputeUnread(chat.id)
        }
    }

    /**
     * Пишет в личный чат с [peerUid] запись о звонке — особым сообщением (MediaType.CALL),
     * чтобы в обоих чатах оно выглядело как отдельная «плашка звонка», как в Telegram.
     * [outcome]: done | declined | no_answer | cancelled. Пишет всегда звонивший — так её видят оба.
     */
    suspend fun logCall(peerUid: String, outcome: String, durationSec: Long, video: Boolean) {
        val chat = dao.getChatByPeer(peerUid) ?: return
        val text = when (outcome) {
            "done" -> s(R.string.call_log_done, "%02d:%02d".format(durationSec / 60, durationSec % 60))
            "declined" -> s(R.string.call_log_declined)
            "no_answer" -> s(R.string.call_log_no_answer)
            else -> s(R.string.call_log_cancelled)
        }
        val payload = "$outcome:$durationSec:${if (video) 1 else 0}"
        sendMessage(chat, text, mediaType = MediaType.CALL, payload = payload)
    }

    /**
     * Пише у чат з [peerUid] запрошення зіграти в «Хрестики-нолики» — особливим повідомленням
     * (MediaType.GAME_TTT), payload = id партії в колекції ttt, щоб другий гравець міг її відкрити.
     */
    suspend fun sendGameInvite(peerUid: String, gameId: String) {
        val chat = dao.getChatByPeer(peerUid) ?: return
        sendMessage(chat, s(R.string.ttt_log_invite), mediaType = MediaType.GAME_TTT, payload = gameId)
    }

    /** Пише у чат з [peerUid] підсумок зіграного раунду «Хрестики-нолики»: переможця (або нічию) і рахунок пари. */
    suspend fun sendGameResult(peerUid: String, p1Name: String, p1Score: Int, p2Name: String, p2Score: Int, winnerName: String?) {
        val chat = dao.getChatByPeer(peerUid) ?: return
        val text = if (winnerName != null) {
            s(R.string.ttt_result_win, winnerName, p1Name, p1Score, p2Score, p2Name)
        } else {
            s(R.string.ttt_result_draw, p1Name, p1Score, p2Score, p2Name)
        }
        sendMessage(chat, text, mediaType = MediaType.TEXT)
    }

    /** Пише у чат з [peerUid], що всю гру «Хрестики-нолики» остаточно завершено, з підсумковим рахунком. */
    suspend fun sendGameOver(peerUid: String, p1Name: String, p1Score: Int, p2Name: String, p2Score: Int) {
        val chat = dao.getChatByPeer(peerUid) ?: return
        sendMessage(chat, s(R.string.ttt_game_over, p1Name, p1Score, p2Score, p2Name), mediaType = MediaType.TEXT)
    }

    /** Ділиться треком із вкладки «Музика» у чаті з [peerUid] — особливим повідомленням (MediaType.MUSIC). */
    suspend fun sendTrack(peerUid: String, track: com.chatua.app.media.Track) {
        val chat = dao.getChatByPeer(peerUid) ?: return
        sendMessage(chat, s(R.string.music_share_log, track.title, track.artist), mediaType = MediaType.MUSIC, payload = track.toJson())
    }

    // ---------- Закреп (несколько сообщений сразу, как в Telegram) ----------
    /** Закрепляет сообщение, если оно ещё не закреплено, иначе открепляет. Хранит не больше 20 последних. */
    suspend fun togglePinned(chat: ChatEntity, message: MessageEntity): String? {
        val id = message.remoteId ?: return null
        val current = Pins.parse(chat.pinsJson)
        val next = if (current.any { it.id == id }) {
            current.filterNot { it.id == id }
        } else {
            (current + PinnedItem(id, message.text.take(120).ifBlank { "…" })).takeLast(20)
        }
        return writePins(chat, next)
    }

    /** Открепляет конкретное сообщение из списка (кнопка в экране «Закреплённые»). */
    suspend fun unpin(chat: ChatEntity, id: String): String? =
        writePins(chat, Pins.parse(chat.pinsJson).filterNot { it.id == id })

    private suspend fun writePins(chat: ChatEntity, items: List<PinnedItem>): String? = updateChatDoc(
        chat,
        mapOf(
            "pinned" to FieldValue.delete(),
            "pins" to if (items.isEmpty()) FieldValue.delete() else items.map { mapOf("id" to it.id, "text" to it.text) },
        ),
    )

    // ---------- Ссылки-приглашения и публичные имена ----------
    private val nameRegex = Regex("^[a-z][a-z0-9_]{4,31}$")

    private fun randomCode(): String {
        val alphabet = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789"
        val rnd = java.security.SecureRandom()
        return (1..12).map { alphabet[rnd.nextInt(alphabet.length)] }.joinToString("")
    }

    /** Создаёт новую ссылку-приглашение (старая перестаёт работать). Возвращает (код, ошибка). */
    suspend fun createInvite(chat: ChatEntity, oldCode: String): Pair<String?, String?> {
        val remote = chat.remoteId ?: return null to null
        return try {
            withTimeout<Pair<String?, String?>>(15_000) {
                val db = requireDb()
                val code = randomCode()
                val batch = db.batch()
                batch.set(
                    db.collection("links").document("i_$code"),
                    mapOf("chatId" to remote, "title" to chat.title, "type" to if (chat.kind == ChatKind.BROADCAST) "channel" else "group"),
                )
                if (oldCode.isNotEmpty()) batch.delete(db.collection("links").document("i_$oldCode"))
                batch.update(db.collection("chats").document(remote), "inviteCode", code)
                batch.commit().await()
                code to null
            }
        } catch (e: Exception) {
            null to errorText(e)
        }
    }

    suspend fun revokeInvite(chat: ChatEntity, oldCode: String): String? {
        val remote = chat.remoteId ?: return null
        return try {
            withTimeout<String?>(15_000) {
                val db = requireDb()
                val batch = db.batch()
                batch.delete(db.collection("links").document("i_$oldCode"))
                batch.update(db.collection("chats").document(remote), "inviteCode", FieldValue.delete())
                batch.commit().await()
                null
            }
        } catch (e: Exception) {
            errorText(e)
        }
    }

    /** Публичное имя группы или канала (только владелец). Пустая строка — сделать приватным. */
    suspend fun setPublicName(chat: ChatEntity, raw: String, oldName: String): String? {
        val remote = chat.remoteId ?: return null
        val name = raw.trim().removePrefix("@").lowercase()
        if (name.isNotEmpty() && !nameRegex.matches(name)) return s(R.string.err_public_name)
        return try {
            withTimeout<String?>(15_000) {
                val db = requireDb()
                if (name.isNotEmpty() && name != oldName &&
                    db.collection("links").document("n_$name").get().await().exists()
                ) return@withTimeout s(R.string.err_name_taken)
                val batch = db.batch()
                if (name.isNotEmpty()) {
                    batch.set(
                        db.collection("links").document("n_$name"),
                        mapOf("chatId" to remote, "title" to chat.title, "type" to if (chat.kind == ChatKind.BROADCAST) "channel" else "group"),
                    )
                }
                if (oldName.isNotEmpty() && oldName != name) batch.delete(db.collection("links").document("n_$oldName"))
                batch.update(
                    db.collection("chats").document(remote),
                    "publicName", if (name.isEmpty()) FieldValue.delete() else name,
                )
                batch.commit().await()
                null
            }
        } catch (e: Exception) {
            errorText(e)
        }
    }

    /** Разбирает ссылку (chatua://join/КОД), @имя или голый код и находит группу. */
    suspend fun resolveLink(raw: String): Pair<LinkInfo?, String?> {
        if (!isConfigured) return null to s(R.string.err_sign_in_first)
        val text = raw.trim()
        val key = when {
            text.startsWith("@") -> "n_" + text.removePrefix("@").lowercase()
            text.contains("/") -> "i_" + text.trimEnd('/').substringAfterLast('/')
            nameRegex.matches(text.lowercase()) && text.all { it.isLowerCase() || it.isDigit() || it == '_' } -> "n_" + text
            else -> "i_$text"
        }
        return try {
            withTimeout<Pair<LinkInfo?, String?>>(12_000) {
                val snap = requireDb().collection("links").document(key).get().await()
                if (!snap.exists()) return@withTimeout null to s(R.string.err_link_invalid)
                val chatId = snap.getString("chatId").orEmpty()
                val info = LinkInfo(
                    key = key,
                    chatId = chatId,
                    title = snap.getString("title").orEmpty(),
                    type = snap.getString("type").orEmpty(),
                    alreadyIn = dao.getChatByRemoteId(chatId) != null,
                )
                info to null
            }
        } catch (e: Exception) {
            null to errorText(e)
        }
    }

    /** Вступает по ссылке; возвращает локальный id чата, когда тот появился. */
    suspend fun joinByLink(info: LinkInfo): Pair<Long?, String?> {
        val me = _user.value ?: return null to s(R.string.err_sign_in_first)
        dao.getChatByRemoteId(info.chatId)?.let { return it.id to null }
        return try {
            withTimeout<Pair<Long?, String?>>(25_000) {
                requireDb().collection("chats").document(info.chatId).update(
                    mapOf(
                        "members" to FieldValue.arrayUnion(me.uid),
                        "memberNames.${me.uid}" to me.name,
                        "memberUsernames.${me.uid}" to _profile.value?.username.orEmpty(),
                        "joinVia" to info.key,
                    ),
                ).await()
                var id: Long? = null
                while (id == null) {
                    id = dao.getChatByRemoteId(info.chatId)?.id
                    if (id == null) kotlinx.coroutines.delay(300)
                }
                id to null
            }
        } catch (e: Exception) {
            null to errorText(e)
        }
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
