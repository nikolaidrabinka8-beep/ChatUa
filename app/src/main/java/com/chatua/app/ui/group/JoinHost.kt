package com.chatua.app.ui.group

import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.chatua.app.ChatUaApp
import com.chatua.app.R
import com.chatua.app.data.LinkInfo
import kotlinx.coroutines.launch

/**
 * Вступление по ссылке-приглашению или публичному @имени.
 * [initial] — готовая ссылка (из deep link); если null, сначала просим ввести.
 */
@Composable
fun JoinHost(initial: String?, onClose: () -> Unit, onOpenChat: (Long) -> Unit) {
    val context = LocalContext.current
    val backend = (context.applicationContext as ChatUaApp).container.backend
    val scope = rememberCoroutineScope()
    var input by remember { mutableStateOf(initial.orEmpty()) }
    var info by remember { mutableStateOf<LinkInfo?>(null) }
    var busy by remember { mutableStateOf(false) }

    fun toast(text: String) = Toast.makeText(context, text, Toast.LENGTH_LONG).show()
    fun resolve(text: String) {
        busy = true
        scope.launch {
            val (found, error) = backend.resolveLink(text)
            busy = false
            if (found != null) info = found else toast(error ?: context.getString(R.string.err_link_invalid))
        }
    }
    LaunchedEffect(initial) { if (!initial.isNullOrBlank()) resolve(initial) }

    val found = info
    if (found == null) {
        AlertDialog(
            onDismissRequest = onClose,
            title = { Text(stringResource(R.string.join_by_link)) },
            text = {
                OutlinedTextField(
                    input, { input = it }, singleLine = true,
                    label = { Text(stringResource(R.string.join_hint)) },
                    modifier = Modifier.padding(top = 4.dp),
                )
            },
            confirmButton = {
                TextButton(enabled = input.isNotBlank() && !busy, onClick = { resolve(input) }) {
                    Text(stringResource(R.string.ok))
                }
            },
            dismissButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.cancel)) } },
        )
    } else {
        AlertDialog(
            onDismissRequest = onClose,
            title = { Text(stringResource(R.string.join_title)) },
            text = {
                Column {
                    Text(found.title.ifBlank { "ChatUa" })
                    if (found.alreadyIn) Text(stringResource(R.string.already_in), modifier = Modifier.padding(top = 6.dp))
                }
            },
            confirmButton = {
                TextButton(enabled = !busy, onClick = {
                    busy = true
                    scope.launch {
                        val (id, error) = backend.joinByLink(found)
                        busy = false
                        if (id != null) {
                            onClose()
                            onOpenChat(id)
                        } else toast(error ?: context.getString(R.string.err_link_invalid))
                    }
                }) { Text(stringResource(if (found.alreadyIn) R.string.open_btn else R.string.join_btn)) }
            },
            dismissButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.cancel)) } },
        )
    }
}
