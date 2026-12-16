package com.chatua.app.ui.chat

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.chatua.app.ChatUaApp
import com.chatua.app.R
import com.chatua.app.data.ChatEntity

@Composable
fun VoiceBanner(chat: ChatEntity, onOpen: () -> Unit) {
    val voice = (LocalContext.current.applicationContext as ChatUaApp).container.voice
    val remote = chat.remoteId ?: return
    val room by remember(remote) { voice.room(remote) }.collectAsState(initial = emptyList())
    val mine by voice.state.collectAsState()
    val inHere = mine?.chatRemoteId == remote
    if (!inHere && room.isEmpty()) return
    Surface(color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.fillMaxWidth().clickable { onOpen() }) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (inHere) stringResource(R.string.vc_in) else stringResource(R.string.vc_banner, room.size),
                modifier = Modifier.weight(1f),
            )
            Text(if (inHere) "" else stringResource(R.string.vc_join), color = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
fun VoiceDialog(chat: ChatEntity, onDismiss: () -> Unit, onStarted: () -> Unit) {
    val context = LocalContext.current
    val voice = (context.applicationContext as ChatUaApp).container.voice
    val remote = chat.remoteId ?: return
    val room by remember(remote) { voice.room(remote) }.collectAsState(initial = emptyList())
    val st by voice.state.collectAsState()
    val inHere = st?.chatRemoteId == remote
    val meUser by (context.applicationContext as ChatUaApp).container.backend.user.collectAsState()
    val me = meUser?.uid
    val roomNow by androidx.compose.runtime.rememberUpdatedState(room)
    val join = {
        val first = roomNow.isEmpty()
        voice.join(chat)
        if (first) onStarted()
    }
    var pending by remember { mutableStateOf<(() -> Unit)?>(null) }
    val perm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) pending?.invoke() else android.widget.Toast.makeText(context, R.string.call_need_mic, android.widget.Toast.LENGTH_SHORT).show()
        pending = null
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.vc_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                room.forEach {
                    Text(
                        (if (it.uid == me) it.name + " (" + stringResource(R.string.vc_you) + ")" else it.name) +
                            (if (it.muted) " · " + stringResource(R.string.vc_muted) else ""),
                    )
                }
                if (inHere) {
                    OutlinedButton(onClick = { voice.toggleMute() }, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(if (st?.muted == true) R.string.vc_unmute else R.string.vc_mute))
                    }
                    OutlinedButton(onClick = { voice.toggleSpeaker() }, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.vc_speaker) + if (st?.speaker == true) " ✓" else "")
                    }
                }
            }
        },
        confirmButton = {
            if (inHere) {
                Button(
                    onClick = { voice.leave(); onDismiss() },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                ) { Text(stringResource(R.string.vc_leave)) }
            } else {
                Button(onClick = {
                    if (androidx.core.content.ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                        PackageManager.PERMISSION_GRANTED
                    ) join() else {
                        pending = join
                        perm.launch(Manifest.permission.RECORD_AUDIO)
                    }
                }) { Text(stringResource(if (room.isEmpty()) R.string.vc_start else R.string.vc_join)) }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.back)) } },
    )
}
