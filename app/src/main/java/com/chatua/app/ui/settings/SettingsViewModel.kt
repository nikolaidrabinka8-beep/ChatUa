package com.chatua.app.ui.settings

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.chatua.app.ChatUaApp
import kotlinx.coroutines.launch

class SettingsViewModel(app: Application) : AndroidViewModel(app) {
    private val container = (app as ChatUaApp).container
    private val settings = container.settings

    val themeMode = settings.themeMode
    val userName = settings.userName

    /** Вошедший пользователь Firebase; null — демо-режим. */
    val cloudUser = container.backend.user

    /** Мой профиль (с @username) из Firestore. */
    val profile = container.backend.profile

    fun setThemeMode(mode: Int) = settings.setThemeMode(mode)
    fun setUserName(name: String) = settings.setUserName(name)
    fun signOut() = container.backend.signOut()

    /** [onDone] получает текст ошибки или null, если имя сохранено. */
    fun changeUsername(username: String, onDone: (String?) -> Unit) {
        viewModelScope.launch { onDone(container.backend.setUsername(username)) }
    }
}
