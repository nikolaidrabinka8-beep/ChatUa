package com.chatua.app.media

import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.flow.MutableStateFlow

/** Единый плеер голосовых: одновременно звучит только одно сообщение. */
object VoicePlayer {
    /** id проигрываемого сообщения; null — тишина. */
    val playing = MutableStateFlow<Long?>(null)
    val positionMs = MutableStateFlow(0)

    private var player: MediaPlayer? = null
    private val handler = Handler(Looper.getMainLooper())
    private val tick = object : Runnable {
        override fun run() {
            val p = player ?: return
            positionMs.value = runCatching { p.currentPosition }.getOrDefault(0)
            handler.postDelayed(this, 100)
        }
    }

    fun toggle(messageId: Long, path: String) {
        if (playing.value == messageId) {
            stop()
            return
        }
        stop()
        try {
            val p = MediaPlayer()
            p.setDataSource(path)
            p.setOnCompletionListener { stop() }
            p.setOnErrorListener { _, _, _ -> stop(); true }
            p.prepare()
            p.start()
            player = p
            playing.value = messageId
            positionMs.value = 0
            handler.post(tick)
        } catch (e: Exception) {
            stop()
        }
    }

    fun stop() {
        handler.removeCallbacks(tick)
        runCatching { player?.stop() }
        runCatching { player?.release() }
        player = null
        playing.value = null
        positionMs.value = 0
    }
}
