package com.chatua.app.ui.settings

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import com.chatua.app.ChatUaApp

class SettingsViewModel(app: Application) : AndroidViewModel(app) {
    private val container = (app as ChatUaApp).container
    private val settings = container.settings

    val themeMode = settings.themeMode
    val userName = settings.userName

    /** Вошедший пользователь Firebase; null — демо-режим. */
    val cloudUser = container.backend.user

    fun setThemeMode(mode: Int) = settings.setThemeMode(mode)
    fun setUserName(name: String) = settings.setUserName(name)
    fun signOut() = container.backend.signOut()
}
