package com.chatua.app.ui.music

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.chatua.app.ChatUaApp
import com.chatua.app.R
import com.chatua.app.media.Track
import com.chatua.app.ui.chatlist.ChatListViewModel
import com.chatua.app.ui.displayTitle
import kotlinx.coroutines.launch

/** Діалог вибору співрозмовника, якому надіслати трек у чат (картка з обкладинкою й кнопкою «Відкрити трек»). */
@Composable
fun ShareTrackDialog(track: Track, onDismiss: () -> Unit, vm: ChatListViewModel = viewModel()) {
    val context = LocalContext.current
    val backend = (context.applicationContext as ChatUaApp).container.backend
    val contacts by vm.contacts.collectAsStateWithLifecycle()
    val friends = contacts.filter { !it.peerUid.isNullOrBlank() }
    var sent by remember { mutableStateOf(setOf<Long>()) }
    val scope = rememberCoroutineScope()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.music_share_in_chat)) },
        text = {
            if (friends.isEmpty()) {
                Text(stringResource(R.string.ttt_no_friends))
            } else {
                LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    items(friends, key = { it.id }) { chat ->
                        val title = chat.displayTitle()
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(title, fontSize = 15.sp, modifier = Modifier.weight(1f))
                            TextButton(
                                enabled = chat.id !in sent,
                                onClick = {
                                    val peer = chat.peerUid ?: return@TextButton
                                    scope.launch {
                                        backend.sendTrack(peer, track)
                                        sent = sent + chat.id
                                    }
                                },
                            ) {
                                Text(stringResource(if (chat.id in sent) R.string.aqua_gift_sent else R.string.music_send))
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.ok)) } },
    )
}
