package com.chatua.app.ui.call

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Headset
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.ScreenShare
import androidx.compose.material.icons.filled.StopScreenShare
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.VideocamOff
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.chatua.app.R
import com.chatua.app.call.CallManager
import com.chatua.app.call.CallPhase
import com.chatua.app.data.ChatKind
import com.chatua.app.ui.Avatar
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.webrtc.RendererCommon
import org.webrtc.SurfaceViewRenderer
import org.webrtc.VideoTrack

/** Полноэкранный экран звонка: входящий, исходящий, разговор, камера и показ экрана. */
@Composable
fun CallOverlay(calls: CallManager) {
    val st by calls.state.collectAsStateWithLifecycle()
    if (st.phase == CallPhase.IDLE) return
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val local by calls.localVideo.collectAsStateWithLifecycle()
    val remote by calls.remoteVideoTrack.collectAsStateWithLifecycle()

    val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) calls.accept() else {
            Toast.makeText(context, R.string.call_need_mic, Toast.LENGTH_SHORT).show()
            calls.decline()
        }
    }
    val cameraPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) calls.startCamera() else Toast.makeText(context, R.string.call_need_camera, Toast.LENGTH_SHORT).show()
    }
    val screenCapture = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val data = result.data
        if (result.resultCode == Activity.RESULT_OK && data != null) calls.startScreen(data)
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
    val showRemote = st.remoteVideo != 0 && remote != null
    val active = st.phase == CallPhase.ACTIVE

    Surface(Modifier.fillMaxSize(), color = if (showRemote) Color.Black else MaterialTheme.colorScheme.background) {
        Box(Modifier.fillMaxSize()) {
            if (showRemote) {
                VideoView(calls, remote, mirror = false, fit = st.remoteVideo == 2, overlay = false, modifier = Modifier.fillMaxSize())
            }
            Column(
                Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (showRemote) {
                    Text(st.peerName, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Color.White)
                    Text(status, fontSize = 14.sp, color = Color.White.copy(alpha = 0.8f))
                    Spacer(Modifier.weight(1f))
                } else {
                    Spacer(Modifier.weight(1f))
                    Avatar(st.peerName, st.peerUid.hashCode().toLong(), ChatKind.CONTACT, size = 140.dp, uid = st.peerUid)
                    Spacer(Modifier.height(24.dp))
                    Text(st.peerName, fontSize = 28.sp, fontWeight = FontWeight.Bold)
                    Text(status, fontSize = 16.sp, modifier = Modifier.padding(top = 6.dp), color = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.weight(1f))
                }
                val labelColor = if (showRemote) Color.White else MaterialTheme.colorScheme.onBackground
                if (st.phase == CallPhase.INCOMING) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        RoundButton(Icons.Filled.CallEnd, stringResource(R.string.call_decline), Color(0xFFE53935), labelColor) { calls.decline() }
                        RoundButton(Icons.Filled.Call, stringResource(R.string.call_answer), Color(0xFF2E9E4F), labelColor) {
                            if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                                calls.accept()
                            } else micPermission.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    }
                } else {
                    val grey = Color(0x55808080)
                    val accent = MaterialTheme.colorScheme.primary
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        RoundButton(
                            if (st.muted) Icons.Filled.MicOff else Icons.Filled.Mic, stringResource(R.string.call_mute),
                            if (st.muted) accent else grey, labelColor, small = true,
                        ) { calls.toggleMute() }
                        if (active) {
                            RoundButton(
                                if (st.camera) Icons.Filled.Videocam else Icons.Filled.VideocamOff, stringResource(R.string.call_camera),
                                if (st.camera) accent else grey, labelColor, small = true,
                            ) {
                                if (st.camera) scope.launch { calls.stopVideo() }
                                else if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                                    calls.startCamera()
                                } else cameraPermission.launch(Manifest.permission.CAMERA)
                            }
                            RoundButton(
                                if (st.screen) Icons.Filled.StopScreenShare else Icons.Filled.ScreenShare, stringResource(R.string.call_screen),
                                if (st.screen) accent else grey, labelColor, small = true,
                            ) {
                                if (st.screen) scope.launch { calls.stopVideo() } else {
                                    val mpm = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                                    screenCapture.launch(mpm.createScreenCaptureIntent())
                                }
                            }
                        }
                        AudioRouteButton(calls, st.audioRoute, accent, grey, labelColor)
                    }
                    Spacer(Modifier.height(20.dp))
                    RoundButton(Icons.Filled.CallEnd, stringResource(R.string.call_hangup), Color(0xFFE53935), labelColor) { calls.hangup() }
                }
            }
            // Своё изображение (камера или экран) — маленьким окном; нажатие переворачивает камеру.
            if (local != null) {
                Box(
                    Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(12.dp)
                        .size(width = 100.dp, height = 140.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable(enabled = st.camera) { calls.switchCamera() },
                ) {
                    VideoView(calls, local, mirror = st.camera, fit = st.screen, overlay = true, modifier = Modifier.fillMaxSize())
                }
            }
        }
    }
}

@Composable
private fun VideoView(calls: CallManager, track: VideoTrack?, mirror: Boolean, fit: Boolean, overlay: Boolean, modifier: Modifier) {
    val context = LocalContext.current
    val view = remember {
        SurfaceViewRenderer(context).apply {
            init(calls.eglBase.eglBaseContext, null)
            setEnableHardwareScaler(true)
            if (overlay) setZOrderMediaOverlay(true)
        }
    }
    view.setMirror(mirror)
    view.setScalingType(
        if (fit) RendererCommon.ScalingType.SCALE_ASPECT_FIT else RendererCommon.ScalingType.SCALE_ASPECT_FILL,
    )
    DisposableEffect(track, view) {
        track?.addSink(view)
        onDispose { track?.removeSink(view) }
    }
    DisposableEffect(view) { onDispose { view.release() } }
    AndroidView(factory = { view }, modifier = modifier)
}

/** Кнопка маршруту звуку: тап відкриває список фізично доступних виходів (динамік/у вуха/навушники/Bluetooth). */
@Composable
private fun AudioRouteButton(
    calls: CallManager,
    route: com.chatua.app.audio.AudioRoute,
    accent: Color,
    grey: Color,
    labelColor: Color,
) {
    var menu by remember { mutableStateOf(false) }
    val icon = when (route) {
        com.chatua.app.audio.AudioRoute.SPEAKER -> Icons.Filled.VolumeUp
        com.chatua.app.audio.AudioRoute.BLUETOOTH -> Icons.Filled.Bluetooth
        com.chatua.app.audio.AudioRoute.WIRED -> Icons.Filled.Headset
        com.chatua.app.audio.AudioRoute.EARPIECE -> Icons.Filled.VolumeOff
    }
    val active = route != com.chatua.app.audio.AudioRoute.EARPIECE
    Box {
        RoundButton(icon, stringResource(R.string.call_speaker), if (active) accent else grey, labelColor, small = true) {
            menu = true
        }
        androidx.compose.material3.DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            calls.availableAudioRoutes().forEach { r ->
                androidx.compose.material3.DropdownMenuItem(
                    text = { Text(stringResource(audioRouteLabel(r))) },
                    leadingIcon = {
                        Icon(
                            when (r) {
                                com.chatua.app.audio.AudioRoute.SPEAKER -> Icons.Filled.VolumeUp
                                com.chatua.app.audio.AudioRoute.BLUETOOTH -> Icons.Filled.Bluetooth
                                com.chatua.app.audio.AudioRoute.WIRED -> Icons.Filled.Headset
                                com.chatua.app.audio.AudioRoute.EARPIECE -> Icons.Filled.VolumeOff
                            },
                            contentDescription = null,
                        )
                    },
                    onClick = { calls.selectAudioRoute(r); menu = false },
                )
            }
        }
    }
}

private fun audioRouteLabel(r: com.chatua.app.audio.AudioRoute): Int = when (r) {
    com.chatua.app.audio.AudioRoute.SPEAKER -> R.string.audio_speaker
    com.chatua.app.audio.AudioRoute.BLUETOOTH -> R.string.audio_bluetooth
    com.chatua.app.audio.AudioRoute.WIRED -> R.string.audio_wired
    com.chatua.app.audio.AudioRoute.EARPIECE -> R.string.audio_earpiece
}

@Composable
private fun RoundButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    color: Color,
    labelColor: Color,
    small: Boolean = false,
    onClick: () -> Unit,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        IconButton(
            onClick = onClick,
            modifier = Modifier.size(if (small) 56.dp else 68.dp).clip(CircleShape).background(color),
        ) {
            Icon(icon, contentDescription = label, tint = Color.White, modifier = Modifier.size(if (small) 26.dp else 30.dp))
        }
        Text(label, fontSize = 12.sp, color = labelColor, modifier = Modifier.padding(top = 6.dp))
    }
}
