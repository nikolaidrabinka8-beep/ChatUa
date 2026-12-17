package com.chatua.app.ui.profile

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.chatua.app.ChatUaApp
import com.chatua.app.R
import com.chatua.app.data.ChatKind
import com.chatua.app.data.UserCard
import com.chatua.app.ui.Avatar
import com.chatua.app.ui.formatLastSeen
import com.chatua.app.ui.theme.EmbroideryBackground
import com.chatua.app.ui.theme.LocalChatColors
import kotlinx.coroutines.launch

/** Профиль другого пользователя: фото, имя, @username, «о себе», статус и быстрые действия. */
@Composable
fun UserProfileScreen(
    uid: String,
    chatId: Long,
    fallbackName: String,
    onBack: () -> Unit,
    onOpenChat: (Long) -> Unit,
    onOpenShared: (Long) -> Unit = {},
    onOpenNewChat: (Long) -> Unit = {},
) {
    val context = LocalContext.current
    val container = (context.applicationContext as ChatUaApp).container
    val backend = container.backend
    val colors = LocalChatColors.current
    val scope = rememberCoroutineScope()

    val card by remember(uid) { backend.observeUser(uid) }.collectAsStateWithLifecycle(initialValue = UserCard())
    val blocked by backend.blocked.collectAsStateWithLifecycle()
    val muted by container.chatPrefs.muted.collectAsStateWithLifecycle()
    val isBlocked = uid in blocked
    val isMuted = chatId in muted
    val isMe = backend.myUid == uid
    val name = card.name.ifBlank { fallbackName.ifBlank { stringResource(R.string.default_user) } }
    var busy by remember { mutableStateOf(false) }
    var zoom by remember { mutableStateOf(false) }

    var pendingCall by remember { mutableStateOf<(() -> Unit)?>(null) }
    val callPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) pendingCall?.invoke() else Toast.makeText(context, R.string.call_need_mic, Toast.LENGTH_SHORT).show()
        pendingCall = null
    }

    val status = when {
        !card.loaded -> ""
        card.online -> stringResource(R.string.status_online)
        card.lastSeen > 0 -> stringResource(R.string.status_last_seen, formatLastSeen(context, card.lastSeen))
        else -> ""
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        EmbroideryBackground(Modifier.fillMaxWidth()) {
            Box(Modifier.fillMaxWidth()) {
                IconButton(onClick = onBack, modifier = Modifier.statusBarsPadding().padding(4.dp)) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back), tint = colors.onIncoming)
                }
                Column(
                    modifier = Modifier.fillMaxWidth().statusBarsPadding().padding(top = 24.dp, bottom = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(Modifier.clickable { zoom = true }) {
                        Avatar(title = name, seed = uid.hashCode().toLong(), kind = ChatKind.CONTACT, size = 120.dp, uid = uid)
                    }
                    Text(
                        name,
                        fontSize = 26.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.onIncoming,
                        modifier = Modifier.padding(top = 14.dp, start = 16.dp, end = 16.dp),
                    )
                    if (status.isNotEmpty()) {
                        Text(status, color = if (card.online) colors.accentText else colors.meta, fontSize = 14.sp)
                    }
                }
            }
        }

        if (!isMe) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Tile(Icons.AutoMirrored.Filled.Send, stringResource(R.string.up_write), Modifier.weight(1f)) {
                    if (busy) return@Tile
                    if (chatId > 0) onOpenChat(chatId) else {
                        busy = true
                        scope.launch {
                            val id = backend.openDirect(uid, name)
                            busy = false
                            if (id != null) onOpenChat(id)
                            else Toast.makeText(context, R.string.up_open_fail, Toast.LENGTH_SHORT).show()
                        }
                    }
                }
                Tile(Icons.Filled.Lock, stringResource(R.string.sc_tile), Modifier.weight(1f)) {
                    if (busy) return@Tile
                    busy = true
                    scope.launch {
                        val id = backend.openSecret(uid, name)
                        busy = false
                        if (id != null) onOpenNewChat(id)
                        else Toast.makeText(context, R.string.sc_no_key, Toast.LENGTH_LONG).show()
                    }
                }
                Tile(Icons.Filled.Call, stringResource(R.string.up_call), Modifier.weight(1f)) {
                    val go = { container.calls.start(uid, name) }
                    if (androidx.core.content.ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                        PackageManager.PERMISSION_GRANTED
                    ) go() else {
                        pendingCall = go
                        callPermission.launch(Manifest.permission.RECORD_AUDIO)
                    }
                }
                if (chatId > 0) {
                    Tile(
                        if (isMuted) Icons.Filled.NotificationsOff else Icons.Filled.Notifications,
                        stringResource(if (isMuted) R.string.up_unmute else R.string.up_mute),
                        Modifier.weight(1f),
                    ) { container.chatPrefs.toggleMute(chatId) }
                }
                Tile(
                    Icons.Filled.Block,
                    stringResource(if (isBlocked) R.string.up_unblock else R.string.up_block),
                    Modifier.weight(1f),
                    danger = !isBlocked,
                ) { scope.launch { backend.setBlocked(uid, !isBlocked) } }
            }
        } else {
            Spacer(Modifier.height(16.dp))
        }

        Surface(
            shape = RoundedCornerShape(24.dp),
            color = colors.card,
            border = BorderStroke(1.dp, colors.meta.copy(alpha = 0.14f)),
            modifier = Modifier.padding(horizontal = 16.dp).fillMaxWidth(),
        ) {
            Column {
                if (card.username.isNotBlank()) {
                    Info(
                        value = "@${card.username}",
                        label = stringResource(R.string.up_username),
                        onClick = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.setPrimaryClip(ClipData.newPlainText("username", "@${card.username}"))
                            Toast.makeText(context, R.string.up_copied, Toast.LENGTH_SHORT).show()
                        },
                    )
                    HorizontalDivider(color = colors.meta.copy(alpha = 0.12f))
                }
                Info(
                    value = card.bio.ifBlank { stringResource(R.string.up_no_bio) },
                    label = stringResource(R.string.up_bio),
                )
                if (chatId > 0) {
                    HorizontalDivider(color = colors.meta.copy(alpha = 0.12f))
                    Info(
                        value = stringResource(R.string.sh_title),
                        label = stringResource(R.string.sh_subtitle),
                        onClick = { onOpenShared(chatId) },
                    )
                }
                if (card.username.isNotBlank()) {
                    HorizontalDivider(color = colors.meta.copy(alpha = 0.12f))
                    Info(
                        value = stringResource(R.string.up_share),
                        label = "@${card.username}",
                        onClick = {
                            val send = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, context.getString(R.string.share_text, card.username))
                            }
                            context.startActivity(Intent.createChooser(send, null))
                        },
                    )
                }
            }
        }
        if (isBlocked) {
            Text(
                stringResource(R.string.up_blocked_note),
                color = MaterialTheme.colorScheme.error,
                fontSize = 13.sp,
                modifier = Modifier.padding(24.dp, 12.dp),
            )
        }
        Spacer(Modifier.navigationBarsPadding().height(24.dp))
    }
    if (zoom) AvatarZoom(uid, name) { zoom = false }
}

@Composable
private fun Tile(icon: ImageVector, label: String, modifier: Modifier, danger: Boolean = false, onClick: () -> Unit) {
    val colors = LocalChatColors.current
    val tint = if (danger) MaterialTheme.colorScheme.error else colors.accentText
    Surface(
        modifier = modifier.clickable(onClick = onClick),
        shape = RoundedCornerShape(20.dp),
        color = colors.card,
        border = BorderStroke(1.dp, colors.meta.copy(alpha = 0.14f)),
    ) {
        Column(Modifier.padding(vertical = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(icon, contentDescription = null, tint = tint)
            Text(label, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1, modifier = Modifier.padding(top = 6.dp))
        }
    }
}

@Composable
private fun Info(value: String, label: String, onClick: (() -> Unit)? = null) {
    val colors = LocalChatColors.current
    Column(
        Modifier.fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 18.dp, vertical = 13.dp),
    ) {
        Text(value, fontSize = 17.sp)
        Text(label, fontSize = 13.sp, color = colors.meta, modifier = Modifier.padding(top = 2.dp))
    }
}
