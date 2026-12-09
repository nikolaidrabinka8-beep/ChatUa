package com.chatua.app.ui.auth

import com.chatua.app.data.Locales
import com.chatua.app.R
import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.chatua.app.ChatUaApp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class AuthViewModel(app: Application) : AndroidViewModel(app) {
    private val backend = (app as ChatUaApp).container.backend

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    private fun text(id: Int) = Locales.wrap(getApplication()).getString(id)

    fun clearError() {
        _error.value = null
    }

    fun submit(register: Boolean, name: String, username: String, email: String, password: String) {
        if (_busy.value) return
        if (register && name.isBlank()) {
            _error.value = text(R.string.err_enter_name)
            return
        }
        if (register && username.isBlank()) {
            _error.value = text(R.string.err_enter_username)
            return
        }
        if (email.isBlank() || password.isEmpty()) {
            _error.value = text(R.string.err_enter_credentials)
            return
        }
        _busy.value = true
        _error.value = null
        viewModelScope.launch {
            val result = if (register) backend.register(name, username, email, password)
            else backend.signIn(email, password)
            _busy.value = false
            result.exceptionOrNull()?.let { _error.value = backend.errorText(it) }
            // При успехе экран сам исчезнет: MainActivity следит за backend.user.
        }
    }
}
