package com.chatua.app.ui.game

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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.chatua.app.R
import com.chatua.app.data.TicTacToeBackend
import com.chatua.app.ui.chatlist.ChatListViewModel
import com.chatua.app.ui.displayTitle
import kotlinx.coroutines.launch

/**
 * Діалог вибору співрозмовника, якого викликати на «Хрестики-нолики»: створює партію
 * і одразу відкриває її для того, хто викликав (другу приходить запрошення в чат).
 */
@Composable
fun TicTacToeInviteDialog(ttt: TicTacToeBackend, onDismiss: () -> Unit, onOpenGame: (String) -> Unit, vm: ChatListViewModel = viewModel()) {
    val contacts by vm.contacts.collectAsStateWithLifecycle()
    val friends = contacts.filter { !it.peerUid.isNullOrBlank() }
    var sending by remember { mutableStateOf(setOf<Long>()) }
    val scope = rememberCoroutineScope()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.ttt_pick_friend)) },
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
                                enabled = chat.id !in sending,
                                onClick = {
                                    val peer = chat.peerUid ?: return@TextButton
                                    sending = sending + chat.id
                                    scope.launch {
                                        val gameId = ttt.challenge(peer, title)
                                        if (gameId != null) onOpenGame(gameId) else sending = sending - chat.id
                                    }
                                },
                            ) {
                                Text(stringResource(R.string.ttt_challenge))
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.ok)) } },
    )
}
