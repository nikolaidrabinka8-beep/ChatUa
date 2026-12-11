package com.chatua.app.ui.call

import android.Manifest
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.chatua.app.R
import com.chatua.app.call.CallManager
import com.chatua.app.call.CallPhase
import com.chatua.app.data.ChatKind
import com.chatua.app.ui.Avatar
import kotlinx.coroutines.delay

/** Полноэкранный экран звонка: входящий, исходящий и разговор. */
@Composable
fun CallOverlay(calls: CallManager) {
    val st by calls.state.collectAsStateWithLifecycle()
    if (st.phase == CallPhase.IDLE) return
    val context = LocalContext.current
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) calls.accept() else {
            Toast.makeText(context, R.string.call_need_mic, Toast.LENGTH_SHORT).show()
            calls.decline()
        }
    }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(st.phase) {
        while (st.phase == CallPhase.ACTIVE) {
            now = System.currentTimeMillis()
            delay(1_000)
        }
    }
    val status = when (st.phase) {
        CallPhase.OUTGOING -> stringResource(R.string.call_calling)
        CallPhase.INCOMING -> stringResource(R.string.call_incoming)
        CallPhase.CONNECTING -> stringResource(R.string.call_connecting)
        else -> {
            val sec = ((now - st.startedAt) / 1000).coerceAtLeast(0)
            "%02d:%02d".format(sec / 60, sec % 60)
        }
    }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier.fillMaxSize().padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Avatar(st.peerName, st.peerUid.hashCode().toLong(), ChatKind.CONTACT, size = 140.dp, uid = st.peerUid)
            Spacer(Modifier.height(24.dp))
            Text(st.peerName, fontSize = 28.sp, fontWeight = FontWeight.Bold)
            Text(status, fontSize = 16.sp, modifier = Modifier.padding(top = 6.dp), color = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(64.dp))
            if (st.phase == CallPhase.INCOMING) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    RoundButton(Icons.Filled.CallEnd, stringResource(R.string.call_decline), Color(0xFFE53935)) { calls.decline() }
                    RoundButton(Icons.Filled.Call, stringResource(R.string.call_answer), Color(0xFF2E9E4F)) {
                        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                            calls.accept()
                        } else permission.launch(Manifest.permission.RECORD_AUDIO)
                    }
                }
            } else {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    RoundButton(
                        if (st.muted) Icons.Filled.MicOff else Icons.Filled.Mic,
                        stringResource(R.string.call_mute),
                        if (st.muted) MaterialTheme.colorScheme.primary else Color(0x33808080),
                    ) { calls.toggleMute() }
                    RoundButton(Icons.Filled.CallEnd, stringResource(R.string.call_hangup), Color(0xFFE53935)) { calls.hangup() }
                    RoundButton(
                        if (st.speaker) Icons.Filled.VolumeUp else Icons.Filled.VolumeOff,
                        stringResource(R.string.call_speaker),
                        if (st.speaker) MaterialTheme.colorScheme.primary else Color(0x33808080),
                    ) { calls.toggleSpeaker() }
                }
            }
        }
    }
}

@Composable
private fun RoundButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, color: Color, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        IconButton(
            onClick = onClick,
            modifier = Modifier.size(68.dp).clip(CircleShape).background(color),
        ) {
            Icon(icon, contentDescription = label, tint = Color.White, modifier = Modifier.size(30.dp))
        }
        Text(label, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
    }
}
