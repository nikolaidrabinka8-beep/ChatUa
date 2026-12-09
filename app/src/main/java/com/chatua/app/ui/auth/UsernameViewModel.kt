package com.chatua.app.ui.auth

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.chatua.app.ChatUaApp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Выбор @username: для старых аккаунтов без имени и для смены в настройках. */
class UsernameViewModel(app: Application) : AndroidViewModel(app) {
    private val backend = (app as ChatUaApp).container.backend

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    fun clearError() {
        _error.value = null
    }

    /** [onSuccess] вызывается, когда имя занято за вами. */
    fun save(username: String, onSuccess: () -> Unit = {}) {
        if (_busy.value) return
        _busy.value = true
        _error.value = null
        viewModelScope.launch {
            val problem = backend.setUsername(username)
            _busy.value = false
            if (problem == null) onSuccess() else _error.value = problem
        }
    }

    fun signOut() = backend.signOut()
}
