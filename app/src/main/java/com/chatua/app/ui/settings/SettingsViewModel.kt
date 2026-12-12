package com.chatua.app.ui.settings

import kotlinx.coroutines.withContext
import com.chatua.app.data.Locales
import com.chatua.app.R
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
    val language = settings.language
    val updater = container.updater

    /** Ключ собственного фото: uid аккаунта или локальный ключ в демо-режиме. */
    fun photoKey(): String = container.backend.user.value?.uid ?: com.chatua.app.data.AvatarStore.LOCAL

    /** Ставит фото из выбранной картинки; [onError] получает текст ошибки. */
    fun setPhoto(uri: android.net.Uri, onError: (String) -> Unit) {
        val app = getApplication<Application>()
        viewModelScope.launch {
            val bytes = withContext(kotlinx.coroutines.Dispatchers.IO) { com.chatua.app.data.AvatarStore.process(app, uri) }
            if (bytes == null) {
                onError(com.chatua.app.data.Locales.wrap(app).getString(com.chatua.app.R.string.photo_error))
                return@launch
            }
            if (container.backend.user.value == null) {
                com.chatua.app.data.AvatarStore.save(app, com.chatua.app.data.AvatarStore.LOCAL, bytes)
            } else {
                container.backend.setMyPhoto(bytes)?.let(onError)
            }
        }
    }

    fun removePhoto(onError: (String) -> Unit) {
        val app = getApplication<Application>()
        viewModelScope.launch {
            if (container.backend.user.value == null) {
                com.chatua.app.data.AvatarStore.delete(app, com.chatua.app.data.AvatarStore.LOCAL)
            } else {
                container.backend.setMyPhoto(null)?.let(onError)
            }
        }
    }
    val showOnline = settings.showOnline
    val showTyping = settings.showTyping
    val sendReadReceipts = settings.sendReadReceipts
    val linkPreviews = settings.linkPreviews
    fun setLinkPreviews(v: Boolean) = settings.setLinkPreviews(v)
    val notificationsEnabled = settings.notificationsEnabled
    val notificationPreview = settings.notificationPreview
    val backgroundService = settings.backgroundService
    fun setBackgroundService(v: Boolean) = settings.setBackgroundService(v)

    fun setLanguage(code: String) = settings.setLanguage(code)
    fun setShowOnline(v: Boolean) {
        settings.setShowOnline(v)
        container.backend.refreshPresence()
    }
    fun setShowTyping(v: Boolean) = settings.setShowTyping(v)
    fun setSendReadReceipts(v: Boolean) = settings.setSendReadReceipts(v)
    fun setNotificationsEnabled(v: Boolean) = settings.setNotificationsEnabled(v)
    fun setNotificationPreview(v: Boolean) = settings.setNotificationPreview(v)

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
            if (name.isBlank()) onDone(Locales.wrap(getApplication()).getString(R.string.err_name_empty)) else {
                settings.setUserName(name.trim())
                onDone(null)
            }
            return
        }
        viewModelScope.launch { onDone(container.backend.updateProfile(name, bio)) }
    }
}
