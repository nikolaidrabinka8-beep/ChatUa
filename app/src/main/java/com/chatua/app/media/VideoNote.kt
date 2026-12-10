package com.chatua.app.media

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.widget.VideoView
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import java.io.File

/** Результат записи кружка: файл и длительность; null — отмена или слишком коротко. */
typealias VideoNoteResult = (File?, Long) -> Unit

/**
 * Круглое окно записи. [stopRequest]: 0 — идёт запись, 1 — остановить и отправить, 2 — отменить.
 * Камера и запись живут, пока composable на экране.
 */
@Composable
fun VideoNoteRecorder(size: Dp, stopRequest: Int, onResult: VideoNoteResult) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val previewView = remember {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }
    }
    val request = rememberUpdatedState(stopRequest)
    val result = rememberUpdatedState(onResult)
    var recording by remember { mutableStateOf<Recording?>(null) }

    DisposableEffect(Unit) {
        val out = File(context.cacheDir, "note_${System.nanoTime()}.mp4")
        val future = ProcessCameraProvider.getInstance(context)
        var provider: ProcessCameraProvider? = null
        var active: Recording? = null
        var delivered = false
        var disposed = false
        future.addListener({
            if (disposed) return@addListener
            try {
                val p = future.get()
                provider = p
                val preview = Preview.Builder().build().also { it.setSurfaceProvider(previewView.surfaceProvider) }
                val recorder = Recorder.Builder()
                    .setQualitySelector(
                        QualitySelector.from(Quality.SD, FallbackStrategy.lowerQualityOrHigherThan(Quality.SD)),
                    )
                    .setTargetVideoEncodingBitRate(250_000)
                    .build()
                val capture = VideoCapture.withOutput(recorder)
                p.unbindAll()
                p.bindToLifecycle(owner, CameraSelector.DEFAULT_FRONT_CAMERA, preview, capture)
                @Suppress("MissingPermission")
                active = capture.output
                    .prepareRecording(context, FileOutputOptions.Builder(out).build())
                    .withAudioEnabled()
                    .start(ContextCompat.getMainExecutor(context)) { event ->
                        if (event is VideoRecordEvent.Finalize && !delivered) {
                            delivered = true
                            val ms = event.recordingStats.recordedDurationNanos / 1_000_000
                            val good = !event.hasError() && request.value == 1 && ms >= 700 && !disposed
                            if (!good) out.delete()
                            if (!disposed) result.value(if (good) out else null, ms)
                        }
                    }
                recording = active
                // Палец уже отпустили, пока камера запускалась.
                if (request.value != 0) active?.stop()
            } catch (e: Exception) {
                out.delete()
                if (!delivered) {
                    delivered = true
                    result.value(null, 0)
                }
            }
        }, ContextCompat.getMainExecutor(context))

        onDispose {
            disposed = true
            runCatching { active?.stop() }
            runCatching { provider?.unbindAll() }
            if (!delivered) out.delete()
        }
    }

    LaunchedEffect(stopRequest) {
        if (stopRequest != 0) recording?.stop()
    }

    AndroidView(
        factory = { previewView },
        modifier = Modifier.size(size).clip(CircleShape),
    )
}

/** Проигрыватель кружка: круг с первым кадром, тап — пуск и пауза, длительность в углу. */
@Composable
fun VideoNotePlayer(path: String, durationMs: Long, size: Dp, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    // Пропорции ролика нужны, чтобы по центру вырезать квадрат без искажений.
    val aspect = remember(path) { videoAspect(path) }
    val box = size
    val (w, h) = if (aspect < 1f) box to box / aspect else box * aspect to box
    var playing by remember(path) { mutableStateOf(false) }
    val view = remember(path) {
        VideoView(context).apply {
            setVideoURI(Uri.fromFile(File(path)))
            setOnPreparedListener { it.isLooping = false; seekTo(150) }
            setOnCompletionListener { playing = false; seekTo(150) }
        }
    }
    DisposableEffect(view) { onDispose { runCatching { view.stopPlayback() } } }

    Box(
        modifier
            .size(box)
            .clip(CircleShape)
            .background(Color.Black)
            .clickable {
                if (view.isPlaying) {
                    view.pause()
                    playing = false
                } else {
                    view.start()
                    playing = true
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        AndroidView(factory = { view }, modifier = Modifier.requiredSize(w, h))
        if (!playing) {
            Box(
                Modifier.size(48.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.45f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = Color.White, modifier = Modifier.size(30.dp))
            }
        }
        val total = (durationMs / 1000).toInt()
        Text(
            "%d:%02d".format(total / 60, total % 60),
            color = Color.White,
            fontSize = 12.sp,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 10.dp)
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = 0.45f))
                .padding(horizontal = 8.dp, vertical = 2.dp),
        )
    }
}

private fun videoAspect(path: String): Float = try {
    val r = MediaMetadataRetriever()
    r.setDataSource(path)
    var w = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toFloatOrNull() ?: 1f
    var h = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toFloatOrNull() ?: 1f
    val rotation = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
    r.release()
    if (rotation == 90 || rotation == 270) { val t = w; w = h; h = t }
    if (w <= 0f || h <= 0f) 1f else w / h
} catch (e: Exception) {
    1f
}
