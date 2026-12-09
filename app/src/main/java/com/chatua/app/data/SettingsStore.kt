package com.chatua.app.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Простые настройки приложения в SharedPreferences. */
class SettingsStore(context: Context) {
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
        const val KEY_ACCENT = "accent"
        const val KEY_NAME = "name"
        const val KEY_SEEDED = "seeded"
        const val DEFAULT_NAME = "Вы"
    }
}
