package com.chatua.app.ui.settings

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.chatua.app.ChatUaApp
import kotlinx.coroutines.launch

/** Общая модель для вкладок «Профиль» и «Настройки». */
class SettingsViewModel(app: Application) : AndroidViewModel(app) {
    private val container = (app as ChatUaApp).container
    private val settings = container.settings

    val themeMode = settings.themeMode
    val accent = settings.accent
    val userName = settings.userName

    /** Вошедший пользователь Firebase; null — демо-режим. */
    val cloudUser = container.backend.user

    /** Мой профиль (с @username и «О себе») из Firestore. */
    val profile = container.backend.profile

    fun setThemeMode(mode: Int) = settings.setThemeMode(mode)
    fun setAccent(index: Int) = settings.setAccent(index)
    fun setUserName(name: String) = settings.setUserName(name)
    fun signOut() = container.backend.signOut()

    /** [onDone] получает текст ошибки или null, если имя сохранено. */
    fun changeUsername(username: String, onDone: (String?) -> Unit) {
        viewModelScope.launch { onDone(container.backend.setUsername(username)) }
    }

    /** Меняет имя и «О себе». В демо-режиме — только локальное имя. */
    fun saveProfile(name: String, bio: String, onDone: (String?) -> Unit) {
        if (!container.backend.isConfigured) {
            if (name.isBlank()) onDone("Имя не может быть пустым") else {
                settings.setUserName(name.trim())
                onDone(null)
            }
            return
        }
        viewModelScope.launch { onDone(container.backend.updateProfile(name, bio)) }
    }
}
