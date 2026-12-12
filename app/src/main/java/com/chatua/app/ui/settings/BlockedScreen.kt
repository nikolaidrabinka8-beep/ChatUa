package com.chatua.app.ui.settings

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.chatua.app.ChatUaApp
import com.chatua.app.R
import com.chatua.app.data.ChatKind
import com.chatua.app.data.FoundUser
import com.chatua.app.ui.Avatar
import com.chatua.app.ui.theme.LocalChatColors
import kotlinx.coroutines.launch

/** Чёрный список: кого я заблокировал в личных чатах. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BlockedScreen(onBack: () -> Unit) {
    val backend = (LocalContext.current.applicationContext as ChatUaApp).container.backend
    val blocked by backend.blocked.collectAsStateWithLifecycle()
    val users by produceState(emptyList<FoundUser>(), blocked) { value = backend.blockedUsers() }
    val scope = rememberCoroutineScope()
    val colors = LocalChatColors.current

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.blocked_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
            )
        },
    ) { padding ->
        if (blocked.isEmpty()) {
            Text(
                stringResource(R.string.blocked_empty),
                color = colors.meta,
                modifier = Modifier.padding(padding).padding(24.dp),
            )
        } else {
            LazyColumn(Modifier.fillMaxSize().padding(padding)) {
                items(users, key = { it.uid }) { u ->
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Avatar(u.name, u.uid.hashCode().toLong(), ChatKind.CONTACT, size = 44.dp, uid = u.uid)
                        Spacer(Modifier.width(12.dp))
                        androidx.compose.foundation.layout.Column(Modifier.weight(1f)) {
                            Text(u.name, fontSize = 16.sp)
                            if (u.username.isNotEmpty()) Text("@${u.username}", color = colors.meta, fontSize = 13.sp)
                        }
                        TextButton(onClick = { scope.launch { backend.setBlocked(u.uid, false) } }) {
                            Text(stringResource(R.string.unblock_user))
                        }
                    }
                }
            }
        }
    }
}
