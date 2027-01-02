package com.chatua.app.media

import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.flow.MutableStateFlow

/** Единый плеер превью-треков на вкладке «Музика»: одновременно звучит только один. */
object MusicPlayer {
    /** id трека, що грає; null — тиша. */
    val playingId = MutableStateFlow<String?>(null)
    val buffering = MutableStateFlow(false)
    val positionMs = MutableStateFlow(0)
    val durationMs = MutableStateFlow(0)

    private var player: MediaPlayer? = null
    private var onCompleted: (() -> Unit)? = null
    private val handler = Handler(Looper.getMainLooper())
    private val tick = object : Runnable {
        override fun run() {
            val p = player ?: return
            positionMs.value = runCatching { p.currentPosition }.getOrDefault(0)
            handler.postDelayed(this, 150)
        }
    }

    /** [onCompleted] викликається, коли прев'ю догравало до кінця саме собою (не через stop() ззовні) — для автопереходу до наступного треку. */
    fun toggle(id: String, previewUrl: String, onCompleted: (() -> Unit)? = null) {
        if (playingId.value == id) {
            stop()
            return
        }
        stop()
        try {
            val p = MediaPlayer()
            p.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build(),
            )
            p.setDataSource(previewUrl)
            p.setOnPreparedListener {
                buffering.value = false
                durationMs.value = it.duration
                it.start()
                handler.post(tick)
            }
            p.setOnCompletionListener {
                val cb = this.onCompleted
                stop()
                cb?.invoke()
            }
            p.setOnErrorListener { _, _, _ -> stop(); true }
            player = p
            this.onCompleted = onCompleted
            playingId.value = id
            buffering.value = true
            positionMs.value = 0
            durationMs.value = 0
            p.prepareAsync()
        } catch (e: Exception) {
            stop()
        }
    }

    fun stop() {
        handler.removeCallbacks(tick)
        runCatching { player?.stop() }
        runCatching { player?.release() }
        player = null
        onCompleted = null
        playingId.value = null
        buffering.value = false
        positionMs.value = 0
        durationMs.value = 0
    }
}
