package com.chatua.app.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

data class Folder(val id: Long, val name: String, val chatIds: Set<Long>, val rules: Int = 0) {
    /** Подходит ли чат под правила папки (типы чатов и непрочитанные). */
    fun matches(chat: ChatEntity): Boolean {
        if (chat.id in chatIds) return true
        if (rules == 0) return false
        val type = when (chat.kind) {
            ChatKind.GROUP -> RULE_GROUPS
            ChatKind.CHANNEL, ChatKind.BROADCAST -> RULE_CHANNELS
            else -> RULE_CONTACTS
        }
        return (rules and type) != 0 || ((rules and RULE_UNREAD) != 0 && chat.unread > 0)
    }

    companion object {
        const val RULE_CONTACTS = 1
        const val RULE_GROUPS = 2
        const val RULE_CHANNELS = 4
        const val RULE_UNREAD = 8
    }
}
data class Scheduled(val id: Long, val chatId: Long, val text: String, val at: Long)

/**
 * Личная организация чатов на этом устройстве: тихий режим, архив, папки,
 * черновики и сообщения, запланированные к отправке.
 */
class ChatPrefs(context: Context) {
    private val prefs = context.getSharedPreferences("chat_prefs", Context.MODE_PRIVATE)

    private fun readSet(key: String): Set<Long> =
        prefs.getString(key, "").orEmpty().split(",").mapNotNull { it.toLongOrNull() }.toSet()

    private fun writeSet(key: String, set: Set<Long>) {
        prefs.edit().putString(key, set.joinToString(",")).apply()
    }

    // ---------- Фон переписки: свій файл-зображення для кожного чату окремо ----------
    private fun readWallpapers(): Map<Long, String> = runCatching {
        val o = JSONObject(prefs.getString("wallpapers", "{}"))
        o.keys().asSequence().mapNotNull { k -> k.toLongOrNull()?.let { it to o.getString(k) } }.toMap()
    }.getOrDefault(emptyMap())

    private val _wallpapers = MutableStateFlow(readWallpapers())
    val wallpapers: StateFlow<Map<Long, String>> = _wallpapers.asStateFlow()

    fun wallpaper(chatId: Long): String? = _wallpapers.value[chatId]

    fun setWallpaper(chatId: Long, path: String?) {
        val next = if (path == null) _wallpapers.value - chatId else _wallpapers.value + (chatId to path)
        val o = JSONObject()
        next.forEach { (k, v) -> o.put(k.toString(), v) }
        prefs.edit().putString("wallpapers", o.toString()).apply()
        _wallpapers.value = next
    }

    private val _muted = MutableStateFlow(readSet("muted"))
    val muted: StateFlow<Set<Long>> = _muted.asStateFlow()
    private val _archived = MutableStateFlow(readSet("archived"))
    val archived: StateFlow<Set<Long>> = _archived.asStateFlow()

    fun isMuted(chatId: Long) = chatId in _muted.value

    // Тихие уведомления (без звука) и скрытый текст — по чатам.
    private val _quiet = MutableStateFlow(readSet("quiet"))
    val quiet: StateFlow<Set<Long>> = _quiet.asStateFlow()
    private val _hidePreview = MutableStateFlow(readSet("hidePreview"))
    val hidePreview: StateFlow<Set<Long>> = _hidePreview.asStateFlow()

    fun isQuiet(chatId: Long) = chatId in _quiet.value
    fun isPreviewHidden(chatId: Long) = chatId in _hidePreview.value

    fun toggleQuiet(chatId: Long) {
        val next = if (isQuiet(chatId)) _quiet.value - chatId else _quiet.value + chatId
        writeSet("quiet", next); _quiet.value = next
    }

    fun togglePreview(chatId: Long) {
        val next = if (isPreviewHidden(chatId)) _hidePreview.value - chatId else _hidePreview.value + chatId
        writeSet("hidePreview", next); _hidePreview.value = next
    }

    fun toggleMute(chatId: Long) {
        val next = if (isMuted(chatId)) _muted.value - chatId else _muted.value + chatId
        writeSet("muted", next)
        _muted.value = next
    }

    fun toggleArchive(chatId: Long) {
        val next = if (chatId in _archived.value) _archived.value - chatId else _archived.value + chatId
        writeSet("archived", next)
        _archived.value = next
    }

    // ---------- Одноразовые медиа: уже просмотренные ----------
    private var viewedOnce: Set<String> = prefs.getString("viewedOnce", "").orEmpty().split(",").filter { it.isNotBlank() }.toSet()
    private val _viewedTick = MutableStateFlow(0)
    val viewedTick: StateFlow<Int> = _viewedTick.asStateFlow()

    fun markViewed(remoteId: String) {
        viewedOnce = viewedOnce + remoteId
        prefs.edit().putString("viewedOnce", viewedOnce.joinToString(",")).apply()
        _viewedTick.value++
    }

    fun isViewed(remoteId: String?) = remoteId != null && remoteId in viewedOnce

    // ---------- Удалено «у себя» ----------
    private var hidden: Set<String> = prefs.getString("hidden", "").orEmpty().split(",").filter { it.isNotBlank() }.toSet()

    fun hide(remoteId: String) {
        hidden = hidden + remoteId
        prefs.edit().putString("hidden", hidden.joinToString(",")).apply()
    }

    fun isHidden(remoteId: String) = remoteId in hidden

    // ---------- Папки ----------
    private fun readFolders(): List<Folder> = runCatching {
        val arr = JSONArray(prefs.getString("folders", "[]"))
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            Folder(o.getLong("id"), o.getString("name"), o.optString("chats").split(",").mapNotNull { it.toLongOrNull() }.toSet(), o.optInt("rules", 0))
        }
    }.getOrDefault(emptyList())

    private val _folders = MutableStateFlow(readFolders())
    val folders: StateFlow<List<Folder>> = _folders.asStateFlow()

    private fun saveFolders(list: List<Folder>) {
        val arr = JSONArray()
        list.forEach { arr.put(JSONObject().put("id", it.id).put("name", it.name).put("chats", it.chatIds.joinToString(",")).put("rules", it.rules)) }
        prefs.edit().putString("folders", arr.toString()).apply()
        _folders.value = list
    }

    fun addFolder(name: String, rules: Int = 0) {
        val n = name.trim().take(24)
        if (n.isEmpty()) return
        saveFolders(_folders.value + Folder(System.currentTimeMillis(), n, emptySet(), rules))
    }

    fun setFolderRules(id: Long, rules: Int) = saveFolders(_folders.value.map { if (it.id == id) it.copy(rules = rules) else it })

    fun deleteFolder(id: Long) = saveFolders(_folders.value.filter { it.id != id })

    fun setInFolder(folderId: Long, chatId: Long, inside: Boolean) {
        saveFolders(_folders.value.map {
            if (it.id != folderId) it else it.copy(chatIds = if (inside) it.chatIds + chatId else it.chatIds - chatId)
        })
    }

    // ---------- Черновики ----------
    private fun readDrafts(): Map<Long, String> = runCatching {
        val o = JSONObject(prefs.getString("drafts", "{}"))
        o.keys().asSequence().mapNotNull { k -> k.toLongOrNull()?.let { it to o.getString(k) } }.toMap()
    }.getOrDefault(emptyMap())

    private val _drafts = MutableStateFlow(readDrafts())
    val drafts: StateFlow<Map<Long, String>> = _drafts.asStateFlow()

    fun draft(chatId: Long): String = _drafts.value[chatId].orEmpty()

    fun setDraft(chatId: Long, text: String) {
        if (draft(chatId) == text) return
        val next = if (text.isBlank()) _drafts.value - chatId else _drafts.value + (chatId to text)
        val o = JSONObject()
        next.forEach { (k, v) -> o.put(k.toString(), v) }
        prefs.edit().putString("drafts", o.toString()).apply()
        _drafts.value = next
    }

    // ---------- Отправка по расписанию ----------
    private fun readScheduled(): List<Scheduled> = runCatching {
        val arr = JSONArray(prefs.getString("scheduled", "[]"))
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            Scheduled(o.getLong("id"), o.getLong("chat"), o.getString("text"), o.getLong("at"))
        }
    }.getOrDefault(emptyList())

    private val _scheduled = MutableStateFlow(readScheduled())
    val scheduled: StateFlow<List<Scheduled>> = _scheduled.asStateFlow()

    private fun saveScheduled(list: List<Scheduled>) {
        val arr = JSONArray()
        list.forEach { arr.put(JSONObject().put("id", it.id).put("chat", it.chatId).put("text", it.text).put("at", it.at)) }
        prefs.edit().putString("scheduled", arr.toString()).apply()
        _scheduled.value = list
    }

    fun schedule(chatId: Long, text: String, at: Long) {
        if (text.isBlank()) return
        saveScheduled((_scheduled.value + Scheduled(System.nanoTime(), chatId, text, at)).sortedBy { it.at })
    }

    fun cancelScheduled(id: Long) = saveScheduled(_scheduled.value.filter { it.id != id })

    /** Забирает сообщения, время которых пришло, и убирает их из очереди. */
    fun takeDue(now: Long): List<Scheduled> {
        val due = _scheduled.value.filter { it.at <= now }
        if (due.isNotEmpty()) saveScheduled(_scheduled.value - due.toSet())
        return due
    }
}
