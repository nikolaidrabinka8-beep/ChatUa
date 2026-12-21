package com.chatua.app.ui.game

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import com.chatua.app.data.YolkaBackend
import com.chatua.app.data.YolkaFriend
import com.chatua.app.ui.chatlist.ChatListViewModel
import kotlinx.coroutines.launch

/**
 * Список друзів (контактів), які теж грають у «Ялинку», з їхнім прогресом, і кнопка
 * «сходити в гості» — подарувати їм воду. Інших гравців поза контактами тут не показуємо.
 */
@Composable
fun YolkaFriendsDialog(yolka: YolkaBackend, onDismiss: () -> Unit, vm: ChatListViewModel = viewModel()) {
    val contacts by vm.contacts.collectAsStateWithLifecycle()
    var loading by remember { mutableStateOf(true) }
    var friends by remember { mutableStateOf<List<YolkaFriend>>(emptyList()) }
    var giftSent by remember { mutableStateOf(setOf<String>()) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(contacts) {
        loading = true
        val uids = contacts.mapNotNull { it.peerUid }
        friends = yolka.friendsStatus(uids)
        loading = false
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.yolka_friends_title)) },
        text = {
            when {
                loading -> CircularProgressIndicator(modifier = Modifier.padding(16.dp))
                friends.isEmpty() -> Text(stringResource(R.string.yolka_friends_empty))
                else -> LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    items(friends, key = { it.uid }) { f ->
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(f.name.ifBlank { "@" + f.username }, fontSize = 15.sp)
                                Text(
                                    stringResource(R.string.yolka_friend_stats, f.level, f.coins, f.wins),
                                    fontSize = 12.sp,
                                )
                            }
                            TextButton(
                                enabled = f.uid !in giftSent,
                                onClick = {
                                    scope.launch {
                                        yolka.giftWater(f.uid)
                                        giftSent = giftSent + f.uid
                                    }
                                },
                            ) {
                                Text(stringResource(if (f.uid in giftSent) R.string.yolka_gift_sent else R.string.yolka_gift))
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.ok)) } },
    )
}
