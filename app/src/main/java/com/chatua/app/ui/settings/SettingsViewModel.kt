package com.chatua.app.ui.settings

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import com.chatua.app.ChatUaApp

class SettingsViewModel(app: Application) : AndroidViewModel(app) {
    private val settings = (app as ChatUaApp).container.settings

    val themeMode = settings.themeMode
    val userName = settings.userName

    fun setThemeMode(mode: Int) = settings.setThemeMode(mode)
    fun setUserName(name: String) = settings.setUserName(name)
}
