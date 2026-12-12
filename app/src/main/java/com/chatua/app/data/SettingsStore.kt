package com.chatua.app.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Простые настройки приложения в SharedPreferences. */
class SettingsStore(private val context: Context) {
    private val prefs = context.getSharedPreferences("chatua_prefs", Context.MODE_PRIVATE)

    /** 0 — как в системе, 1 — светлая, 2 — тёмная. */
    private val _themeMode = MutableStateFlow(prefs.getInt(KEY_THEME, 0))
    val themeMode: StateFlow<Int> = _themeMode.asStateFlow()

    /** Индекс акцентного цвета (см. Accents в теме). */
    private val _accent = MutableStateFlow(prefs.getInt(KEY_ACCENT, 0))
    val accent: StateFlow<Int> = _accent.asStateFlow()

    fun setAccent(index: Int) {
        prefs.edit().putInt(KEY_ACCENT, index).apply()
        _accent.value = index
    }

    /** Язык интерфейса: "uk" или "en". */
    private val _language = MutableStateFlow(Locales.code(context))
    val language: StateFlow<String> = _language.asStateFlow()

    fun setLanguage(code: String) {
        Locales.save(context, code)
        _language.value = code
    }

    // Конфиденциальность: что о вас видят собеседники.
    private val _showOnline = MutableStateFlow(prefs.getBoolean(KEY_SHOW_ONLINE, true))
    val showOnline: StateFlow<Boolean> = _showOnline.asStateFlow()
    private val _showTyping = MutableStateFlow(prefs.getBoolean(KEY_SHOW_TYPING, true))
    val showTyping: StateFlow<Boolean> = _showTyping.asStateFlow()
    private val _sendReadReceipts = MutableStateFlow(prefs.getBoolean(KEY_SEND_READ, true))
    val sendReadReceipts: StateFlow<Boolean> = _sendReadReceipts.asStateFlow()

    private val _linkPreviews = MutableStateFlow(prefs.getBoolean(KEY_LINKS, true))
    val linkPreviews: StateFlow<Boolean> = _linkPreviews.asStateFlow()
    fun setLinkPreviews(value: Boolean) = putBoolean(KEY_LINKS, value, _linkPreviews)

    fun setShowOnline(value: Boolean) = putBoolean(KEY_SHOW_ONLINE, value, _showOnline)
    fun setShowTyping(value: Boolean) = putBoolean(KEY_SHOW_TYPING, value, _showTyping)
    fun setSendReadReceipts(value: Boolean) = putBoolean(KEY_SEND_READ, value, _sendReadReceipts)

    // Уведомления.
    private val _notificationsEnabled = MutableStateFlow(prefs.getBoolean(KEY_NOTIFY, true))
    val notificationsEnabled: StateFlow<Boolean> = _notificationsEnabled.asStateFlow()
    private val _notificationPreview = MutableStateFlow(prefs.getBoolean(KEY_PREVIEW, true))
    val notificationPreview: StateFlow<Boolean> = _notificationPreview.asStateFlow()

    private val _backgroundService = MutableStateFlow(prefs.getBoolean(KEY_BACKGROUND, true))
    val backgroundService: StateFlow<Boolean> = _backgroundService.asStateFlow()
    fun setBackgroundService(value: Boolean) = putBoolean(KEY_BACKGROUND, value, _backgroundService)

    fun setNotificationsEnabled(value: Boolean) = putBoolean(KEY_NOTIFY, value, _notificationsEnabled)
    fun setNotificationPreview(value: Boolean) = putBoolean(KEY_PREVIEW, value, _notificationPreview)

    private fun putBoolean(key: String, value: Boolean, flow: MutableStateFlow<Boolean>) {
        prefs.edit().putBoolean(key, value).apply()
        flow.value = value
    }

    private val _userName = MutableStateFlow(prefs.getString(KEY_NAME, DEFAULT_NAME) ?: DEFAULT_NAME)
    val userName: StateFlow<String> = _userName.asStateFlow()

    fun setThemeMode(mode: Int) {
        prefs.edit().putInt(KEY_THEME, mode).apply()
        _themeMode.value = mode
    }

    fun setUserName(name: String) {
        prefs.edit().putString(KEY_NAME, name).apply()
        _userName.value = name
    }

    var seeded: Boolean
        get() = prefs.getBoolean(KEY_SEEDED, false)
        set(value) {
            prefs.edit().putBoolean(KEY_SEEDED, value).apply()
        }

    private companion object {
        const val KEY_THEME = "theme"
        const val KEY_SHOW_ONLINE = "show_online"
        const val KEY_SHOW_TYPING = "show_typing"
        const val KEY_SEND_READ = "send_read"
        const val KEY_LINKS = "link_previews"
        const val KEY_NOTIFY = "notify"
        const val KEY_BACKGROUND = "background_service"
        const val KEY_PREVIEW = "notify_preview"
        const val KEY_ACCENT = "accent"
        const val KEY_NAME = "name"
        const val KEY_SEEDED = "seeded"
        const val DEFAULT_NAME = ""
    }
}
