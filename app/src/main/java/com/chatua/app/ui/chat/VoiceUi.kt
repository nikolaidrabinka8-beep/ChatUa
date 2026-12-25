package com.chatua.app.ui.chat

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Headset
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.VideocamOff
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.chatua.app.ChatUaApp
import com.chatua.app.R
import com.chatua.app.data.ChatEntity
import com.chatua.app.data.ChatKind
import com.chatua.app.ui.Avatar
import org.webrtc.RendererCommon
import org.webrtc.SurfaceViewRenderer
import org.webrtc.VideoTrack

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
    val speaking by voice.speaking.collectAsState()
    val meUser by (context.applicationContext as ChatUaApp).container.backend.user.collectAsState()
    val me = meUser?.uid
    val roomNow by androidx.compose.runtime.rememberUpdatedState(room)
    val join = {
        val first = roomNow.isEmpty()
        voice.join(chat)
        if (first) onStarted()
    }
    val localVideo by voice.localVideo.collectAsState()
    val remoteVideos by voice.remoteVideos.collectAsState()
    var pending by remember { mutableStateOf<(() -> Unit)?>(null) }
    val perm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) pending?.invoke() else android.widget.Toast.makeText(context, R.string.call_need_mic, android.widget.Toast.LENGTH_SHORT).show()
        pending = null
    }
    val camPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) voice.startCamera() else android.widget.Toast.makeText(context, R.string.call_need_camera, android.widget.Toast.LENGTH_SHORT).show()
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.vc_title) + " · " + chat.title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                // Учасники у ряд: якщо хтось шарить камеру — показуємо відео замість аватарки.
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    room.forEach { p ->
                        val connected = p.uid == me || st?.peers?.get(p.uid) == true
                        val isTalking = !p.muted && p.uid in speaking
                        // Своё видео — по мгновенному локальному состоянию (без ожидания Firestore),
                        // чужое — только когда презенс-документ подтверждает, что камера ещё включена
                        // (иначе после выключения камеры у собеседника остался бы замороженный кадр).
                        val videoTrack = if (p.uid == me) {
                            if (st?.camera == true) localVideo else null
                        } else if (p.camera) remoteVideos[p.uid] else null
                        Column(
                            Modifier.width(if (videoTrack != null) 96.dp else 64.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Box(contentAlignment = Alignment.BottomEnd) {
                                if (videoTrack != null) {
                                    Box(
                                        Modifier
                                            .size(width = 96.dp, height = 72.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(Color.Black)
                                            .then(
                                                if (isTalking) Modifier.border(3.dp, Color(0xFF4FC3F7), RoundedCornerShape(12.dp)) else Modifier,
                                            )
                                            .then(if (p.uid == me) Modifier.clickable { voice.switchCamera() } else Modifier),
                                    ) {
                                        VcVideoView(
                                            voice = voice,
                                            track = videoTrack,
                                            mirror = p.uid == me,
                                            modifier = Modifier.size(width = 96.dp, height = 72.dp).clip(RoundedCornerShape(12.dp)),
                                        )
                                    }
                                } else {
                                    Box(
                                        Modifier
                                            .size(60.dp)
                                            .clip(CircleShape)
                                            .background(if (connected) Color(0xFF3F9E4F) else Color(0x55808080))
                                            .then(
                                                if (isTalking) Modifier.border(3.dp, Color(0xFF4FC3F7), CircleShape) else Modifier,
                                            )
                                            .padding(2.dp),
                                    ) {
                                        Avatar(p.name, p.uid.hashCode().toLong(), ChatKind.CONTACT, size = 56.dp, uid = p.uid)
                                    }
                                }
                                if (p.muted) {
                                    Box(
                                        Modifier.size(22.dp).clip(CircleShape)
                                            .background(Color(0xFFE53935)),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(Icons.Filled.MicOff, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                                    }
                                }
                            }
                            Text(
                                if (p.uid == me) stringResource(R.string.vc_you) else p.name,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                fontWeight = if (p.uid == me) FontWeight.Bold else FontWeight.Normal,
                                modifier = Modifier.padding(top = 4.dp).widthIn(max = 96.dp),
                            )
                        }
                    }
                }
                if (inHere) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        VcRoundButton(
                            if (st?.muted == true) Icons.Filled.MicOff else Icons.Filled.Mic,
                            stringResource(if (st?.muted == true) R.string.vc_unmute else R.string.vc_mute),
                            active = st?.muted == true,
                        ) { voice.toggleMute() }
                        VcRoundButton(
                            if (st?.camera == true) Icons.Filled.Videocam else Icons.Filled.VideocamOff,
                            stringResource(R.string.call_camera),
                            active = st?.camera == true,
                        ) {
                            if (st?.camera == true) {
                                voice.stopCamera()
                            } else if (androidx.core.content.ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                                PackageManager.PERMISSION_GRANTED
                            ) {
                                voice.startCamera()
                            } else {
                                camPerm.launch(Manifest.permission.CAMERA)
                            }
                        }
                        VcAudioRouteButton(voice, st?.audioRoute ?: com.chatua.app.audio.AudioRoute.SPEAKER)
                    }
                }
            }
        },
        confirmButton = {
            if (inHere) {
                Button(
                    onClick = { voice.leave(); onDismiss() },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                ) { Icon(Icons.Filled.CallEnd, contentDescription = null, modifier = Modifier.size(18.dp)); Text(" " + stringResource(R.string.vc_leave)) }
            } else {
                Button(onClick = {
                    if (androidx.core.content.ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                        PackageManager.PERMISSION_GRANTED
                    ) join() else {
                        pending = join
                        perm.launch(Manifest.permission.RECORD_AUDIO)
                    }
                }) { Icon(Icons.Filled.Call, contentDescription = null, modifier = Modifier.size(18.dp)); Text(" " + stringResource(if (room.isEmpty()) R.string.vc_start else R.string.vc_join)) }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.back)) } },
    )
}

/** Відеотайл учасника групового голосового чату (своя камера або чужа, через спільний EGL-контекст менеджера). */
@Composable
private fun VcVideoView(voice: com.chatua.app.voice.GroupVoiceManager, track: VideoTrack, mirror: Boolean, modifier: Modifier) {
    val context = LocalContext.current
    val view = remember {
        SurfaceViewRenderer(context).apply {
            init(voice.eglBase.eglBaseContext, null)
            setEnableHardwareScaler(true)
        }
    }
    view.setMirror(mirror)
    view.setScalingType(RendererCommon.ScalingType.SCALE_ASPECT_FILL)
    DisposableEffect(track, view) {
        track.addSink(view)
        onDispose { track.removeSink(view) }
    }
    DisposableEffect(view) { onDispose { view.release() } }
    AndroidView(factory = { view }, modifier = modifier)
}

/** Кнопка маршруту звуку групового чату: тап показує список доступних виходів. */
@Composable
private fun VcAudioRouteButton(voice: com.chatua.app.voice.GroupVoiceManager, route: com.chatua.app.audio.AudioRoute) {
    var menu by remember { mutableStateOf(false) }
    val icon = when (route) {
        com.chatua.app.audio.AudioRoute.SPEAKER -> Icons.Filled.VolumeUp
        com.chatua.app.audio.AudioRoute.BLUETOOTH -> Icons.Filled.Bluetooth
        com.chatua.app.audio.AudioRoute.WIRED -> Icons.Filled.Headset
        com.chatua.app.audio.AudioRoute.EARPIECE -> Icons.Filled.VolumeOff
    }
    Box {
        VcRoundButton(icon, stringResource(R.string.vc_speaker), active = route != com.chatua.app.audio.AudioRoute.EARPIECE) { menu = true }
        androidx.compose.material3.DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            voice.availableAudioRoutes().forEach { r ->
                val label = when (r) {
                    com.chatua.app.audio.AudioRoute.SPEAKER -> R.string.audio_speaker
                    com.chatua.app.audio.AudioRoute.BLUETOOTH -> R.string.audio_bluetooth
                    com.chatua.app.audio.AudioRoute.WIRED -> R.string.audio_wired
                    com.chatua.app.audio.AudioRoute.EARPIECE -> R.string.audio_earpiece
                }
                androidx.compose.material3.DropdownMenuItem(
                    text = { Text(stringResource(label)) },
                    onClick = { voice.selectAudioRoute(r); menu = false },
                )
            }
        }
    }
}

/**
 * Плашка «Ви в голосовому чаті», видима на будь-якому екрані (не лише в самому чаті),
 * поки активний [com.chatua.app.voice.GroupVoiceManager]. [hideForChatId] ховає її,
 * коли користувач уже дивиться саме той чат (там є своя вбудована [VoiceBanner]).
 */
@Composable
fun GlobalVoiceBanner(hideForChatId: Long?, onOpen: (Long) -> Unit) {
    val voice = (LocalContext.current.applicationContext as ChatUaApp).container.voice
    val st by voice.state.collectAsState()
    val state = st ?: return
    if (state.chatId == hideForChatId) return
    Surface(color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.fillMaxWidth().clickable { onOpen(state.chatId) }) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Mic, contentDescription = null, modifier = Modifier.size(18.dp))
            Text(
                stringResource(R.string.vc_in) + " · " + state.title,
                modifier = Modifier.weight(1f).padding(start = 8.dp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(stringResource(R.string.vc_open), color = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
private fun VcRoundButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, active: Boolean, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        IconButton(
            onClick = onClick,
            modifier = Modifier.size(52.dp).clip(CircleShape)
                .background(if (active) MaterialTheme.colorScheme.primary else Color(0x33808080)),
        ) {
            Icon(icon, contentDescription = label, tint = if (active) Color.White else MaterialTheme.colorScheme.onSurface)
        }
        Text(label, fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp))
    }
}
