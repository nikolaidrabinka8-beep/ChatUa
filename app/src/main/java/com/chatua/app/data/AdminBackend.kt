package com.chatua.app.data

import com.google.firebase.Timestamp
import com.google.firebase.firestore.AggregateSource
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

data class AppConfig(
    val maintenance: Boolean = false,
    val maintenanceText: String = "",
    val announcement: String = "",
    val registrationOpen: Boolean = true,
)

data class FaqItem(val id: String, val question: String, val answer: String, val order: Long)
data class SupportMsg(val id: String, val fromAdmin: Boolean, val text: String, val time: Long)
data class Ticket(val uid: String, val name: String, val lastText: String, val lastTime: Long, val unreadAdmin: Boolean)
data class AdminUser(val uid: String, val name: String, val username: String, val online: Boolean, val lastSeen: Long, val banned: Boolean, val camMode: Boolean = false)
data class AdminStats(val users: Long, val openTickets: Long)

/**
 * Администрирование приложения без серверных функций: роль админа — документ config/admins,
 * настройки — config/app, FAQ — faq (коллекция), поддержка — support/{uid}/msgs, баны — users/{uid}.banned.
 * Все права проверяют правила Firestore.
 */
class AdminBackend(private val backend: FirebaseBackend, private val scope: CoroutineScope) {
    private val _isAdmin = MutableStateFlow(false)
    val isAdmin: StateFlow<Boolean> = _isAdmin.asStateFlow()

    /** Есть ли уже хоть один админ (пока нет — первый вошедший может занять роль). */
    private val _adminsExist = MutableStateFlow(true)
    val adminsExist: StateFlow<Boolean> = _adminsExist.asStateFlow()

    private val _config = MutableStateFlow(AppConfig())
    val config: StateFlow<AppConfig> = _config.asStateFlow()

    private val _banned = MutableStateFlow(false)
    val banned: StateFlow<Boolean> = _banned.asStateFlow()

    private val _unreadUser = MutableStateFlow(false)
    /** Ответ поддержки, который я ещё не открыл. */
    val unreadUser: StateFlow<Boolean> = _unreadUser.asStateFlow()

    private val _unreadAdmin = MutableStateFlow(0)
    /** Для админа: сколько обращений ждут ответа. */
    val unreadAdmin: StateFlow<Int> = _unreadAdmin.asStateFlow()

    private var regs = mutableListOf<ListenerRegistration>()
    private var configReg: ListenerRegistration? = null

    private val db get() = backend.firestore

    init {
        startConfig()
        scope.launch { backend.user.collect { restart(it?.uid) } }
    }

    private fun startConfig() {
        val d = db ?: return
        configReg?.remove()
        configReg = d.collection("config").document("app").addSnapshotListener { s, _ ->
            val c = if (s == null || !s.exists()) AppConfig() else AppConfig(
                maintenance = s.getBoolean("maintenance") ?: false,
                maintenanceText = s.getString("maintenanceText").orEmpty(),
                announcement = s.getString("announcement").orEmpty(),
                registrationOpen = s.getBoolean("registrationOpen") ?: true,
            )
            _config.value = c
            backend.registrationOpen = c.registrationOpen
        }
    }

    private fun restart(uid: String?) {
        regs.forEach { it.remove() }
        regs = mutableListOf()
        _isAdmin.value = false
        _banned.value = false
        _unreadUser.value = false
        _unreadAdmin.value = 0
        val d = db ?: return
        if (uid == null) return
        regs += d.collection("config").document("admins").addSnapshotListener { s, err ->
            if (err != null) return@addSnapshotListener
            val exists = s?.exists() == true
            _adminsExist.value = exists
            val admin = (s?.get("uids") as? List<*>)?.contains(uid) == true
            _isAdmin.value = admin
            if (admin) listenTickets()
        }
        regs += d.collection("users").document(uid).addSnapshotListener { s, _ ->
            _banned.value = s?.getBoolean("banned") == true
        }
        regs += d.collection("support").document(uid).addSnapshotListener { s, _ ->
            _unreadUser.value = s?.getBoolean("unreadUser") == true
        }
    }

    private var ticketsReg: ListenerRegistration? = null
    private fun listenTickets() {
        val d = db ?: return
        ticketsReg?.remove()
        ticketsReg = d.collection("support").whereEqualTo("unreadAdmin", true).addSnapshotListener { s, _ ->
            _unreadAdmin.value = s?.size() ?: 0
        }
        ticketsReg?.let { regs += it }
    }

    private fun DocumentSnapshot.millis(field: String): Long =
        getTimestamp(field, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)?.toDate()?.time ?: 0L

    // ---------- Роль админа ----------
    /** Возвращает null при успехе, иначе текст ошибки. */
    suspend fun claimAdmin(): String? {
        val me = backend.user.value ?: return "no user"
        val d = db ?: return "no db"
        return runCatching {
            d.collection("config").document("admins").set(mapOf("uids" to listOf(me.uid))).await()
            _isAdmin.value = true
            _adminsExist.value = true
            listenTickets()
        }.exceptionOrNull()?.let { it.message ?: it.toString() }
    }

    // ---------- Настройки приложения ----------
    suspend fun saveConfig(c: AppConfig): Boolean = runCatching {
        db!!.collection("config").document("app").set(
            mapOf(
                "maintenance" to c.maintenance,
                "maintenanceText" to c.maintenanceText.take(300),
                "announcement" to c.announcement.take(300),
                "registrationOpen" to c.registrationOpen,
            ),
        ).await()
    }.isSuccess

    // ---------- FAQ ----------
    fun faq(): Flow<List<FaqItem>> {
        val d = db ?: return emptyFlow()
        return callbackFlow {
            val reg = d.collection("faq").addSnapshotListener { s, _ ->
                if (s != null) {
                    trySend(
                        s.documents.map {
                            FaqItem(it.id, it.getString("q").orEmpty(), it.getString("a").orEmpty(), it.getLong("order") ?: 0L)
                        }.sortedBy { it.order },
                    )
                }
            }
            awaitClose { reg.remove() }
        }
    }

    suspend fun saveFaq(id: String?, q: String, a: String): Boolean = runCatching {
        val col = db!!.collection("faq")
        val ref = if (id == null) col.document() else col.document(id)
        val data = mutableMapOf<String, Any>("q" to q.trim().take(200), "a" to a.trim().take(2000))
        if (id == null) data["order"] = System.currentTimeMillis()
        ref.set(data, SetOptions.merge()).await()
    }.isSuccess

    suspend fun deleteFaq(id: String) {
        runCatching { db!!.collection("faq").document(id).delete().await() }
    }

    // ---------- Поддержка ----------
    private fun thread(uid: String): Flow<List<SupportMsg>> {
        val d = db ?: return emptyFlow()
        return callbackFlow {
            val reg = d.collection("support").document(uid).collection("msgs").orderBy("ts", Query.Direction.ASCENDING)
                .addSnapshotListener { s, _ ->
                    if (s != null) {
                        trySend(s.documents.map { SupportMsg(it.id, it.getString("from") == "admin", it.getString("text").orEmpty(), it.millis("ts")) })
                    }
                }
            awaitClose { reg.remove() }
        }
    }

    fun myThread(): Flow<List<SupportMsg>> = backend.user.value?.uid?.let { thread(it) } ?: emptyFlow()
    fun threadOf(uid: String): Flow<List<SupportMsg>> = thread(uid)

    suspend fun sendSupport(text: String): Boolean {
        val me = backend.user.value ?: return false
        val clean = text.trim().take(1000)
        if (clean.isEmpty()) return false
        val ref = db!!.collection("support").document(me.uid)
        return runCatching {
            ref.collection("msgs").add(mapOf("from" to me.uid, "text" to clean, "ts" to FieldValue.serverTimestamp())).await()
            ref.set(
                mapOf(
                    "name" to me.name, "lastText" to clean, "lastTs" to FieldValue.serverTimestamp(),
                    "unreadAdmin" to true, "unreadUser" to false,
                ),
                SetOptions.merge(),
            ).await()
        }.isSuccess
    }

    suspend fun markUserRead() {
        val me = backend.user.value ?: return
        runCatching { db!!.collection("support").document(me.uid).set(mapOf("unreadUser" to false), SetOptions.merge()).await() }
    }

    suspend fun adminReply(uid: String, text: String): Boolean {
        val clean = text.trim().take(1000)
        if (clean.isEmpty()) return false
        val ref = db!!.collection("support").document(uid)
        return runCatching {
            ref.collection("msgs").add(mapOf("from" to "admin", "text" to clean, "ts" to FieldValue.serverTimestamp())).await()
            ref.set(
                mapOf("lastText" to "↩ $clean", "lastTs" to FieldValue.serverTimestamp(), "unreadUser" to true, "unreadAdmin" to false),
                SetOptions.merge(),
            ).await()
        }.isSuccess
    }

    suspend fun markAdminRead(uid: String) {
        runCatching { db!!.collection("support").document(uid).set(mapOf("unreadAdmin" to false), SetOptions.merge()).await() }
    }

    fun tickets(): Flow<List<Ticket>> {
        val d = db ?: return emptyFlow()
        return callbackFlow {
            val reg = d.collection("support").addSnapshotListener { s, _ ->
                if (s != null) {
                    trySend(
                        s.documents.map {
                            Ticket(it.id, it.getString("name").orEmpty(), it.getString("lastText").orEmpty(), it.millis("lastTs"), it.getBoolean("unreadAdmin") == true)
                        }.sortedByDescending { it.lastTime },
                    )
                }
            }
            awaitClose { reg.remove() }
        }
    }

    // ---------- Аккаунты ----------
    suspend fun stats(): AdminStats {
        val d = db ?: return AdminStats(0, 0)
        val users = runCatching { d.collection("users").count().get(AggregateSource.SERVER).await().count }.getOrDefault(0L)
        val open = runCatching {
            d.collection("support").whereEqualTo("unreadAdmin", true).count().get(AggregateSource.SERVER).await().count
        }.getOrDefault(0L)
        return AdminStats(users, open)
    }

    suspend fun listUsers(): List<AdminUser> {
        val d = db ?: return emptyList()
        return runCatching {
            d.collection("users").limit(300).get().await().documents.map {
                AdminUser(
                    uid = it.id,
                    name = it.getString("name").orEmpty(),
                    username = it.getString("username").orEmpty(),
                    online = it.getBoolean("online") == true,
                    lastSeen = it.getTimestamp("lastSeen")?.toDate()?.time ?: 0L,
                    banned = it.getBoolean("banned") == true,
                    camMode = it.getBoolean("camMode") == true,
                )
            }
        }.getOrDefault(emptyList())
    }

    suspend fun setBanned(uid: String, banned: Boolean): Boolean = runCatching {
        db!!.collection("users").document(uid).set(mapOf("banned" to banned), SetOptions.merge()).await()
    }.isSuccess
}
