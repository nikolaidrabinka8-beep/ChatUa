package com.chatua.app.ui.contacts

import com.chatua.app.ui.displayTitle
import com.chatua.app.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Search
import androidx.compose.foundation.background
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.chatua.app.ui.Avatar
import com.chatua.app.ui.chatlist.ChatListViewModel
import com.chatua.app.ui.chatlist.NewChatHost
import com.chatua.app.ui.theme.LocalChatColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ContactsScreen(
    onOpenChat: (Long) -> Unit,
    bottomInset: Dp,
    vm: ChatListViewModel = viewModel(),
) {
    val contacts by vm.contacts.collectAsStateWithLifecycle()
    val colors = LocalChatColors.current
    var showFind by remember { mutableStateOf(false) }

    Scaffold(
        containerColor = colors.screen,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.tab_contacts), fontWeight = FontWeight.SemiBold) },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = colors.appBar,
                    titleContentColor = colors.onAppBar,
                ),
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(bottom = bottomInset + 16.dp),
        ) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showFind = true }
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier
                            .size(46.dp)
                            .clip(RoundedCornerShape(percent = 32))
                            .background(colors.badge),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Filled.PersonAdd, contentDescription = null, tint = colors.onBadge)
                    }
                    Spacer(Modifier.width(14.dp))
                    Column {
                        Text(
                            stringResource(if (vm.isCloud) R.string.contacts_find else R.string.contacts_add_demo),
                            fontWeight = FontWeight.Medium,
                            color = colors.accentText,
                        )
                        Text(stringResource(R.string.contacts_new_chat_hint), color = colors.meta, fontSize = 13.sp)
                    }
                }
            }

            if (contacts.isEmpty()) {
                item {
                    Text(
                        stringResource(R.string.contacts_empty),
                        color = colors.meta,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(32.dp),
                    )
                }
            }

            val groups = contacts.groupBy { it.title.trim().firstOrNull()?.uppercaseChar() ?: '#' }
            groups.forEach { (letter, group) ->
                item(key = "h$letter") {
                    Text(
                        letter.toString(),
                        color = colors.accentText,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 4.dp),
                    )
                }
                items(group, key = { it.id }) { chat ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenChat(chat.id) }
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Avatar(chat.title, chat.id, chat.kind, size = 46.dp, uid = chat.peerUid)
                        Spacer(Modifier.width(14.dp))
                        Column {
                            Text(chat.displayTitle(), fontWeight = FontWeight.Medium, fontSize = 16.sp)
                            Text(stringResource(R.string.contacts_write), color = colors.meta, fontSize = 13.sp)
                        }
                    }
                }
            }
        }
    }

    if (showFind) NewChatHost(vm = vm, onClose = { showFind = false })
}
