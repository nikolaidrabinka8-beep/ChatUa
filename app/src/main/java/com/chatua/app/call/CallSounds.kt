package com.chatua.app.call

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.Ringtone
import android.media.RingtoneManager
import android.media.ToneGenerator
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Звуки звонков: рингтон и вибрация на входящем, гудки «вызов» у звонящего,
 * короткий сигнал при завершении разговора. Следит за [CallManager.state].
 */
class CallSounds(private val context: Context, private val calls: CallManager) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val handler = Handler(Looper.getMainLooper())
    private var ringtone: Ringtone? = null
    private var tone: ToneGenerator? = null
    private var last = CallPhase.IDLE

    init {
        scope.launch {
            calls.state.collect { st ->
                val now = st.phase
                if (now != last) {
                    val before = last
                    last = now
                    stopAll()
                    when (now) {
                        CallPhase.INCOMING -> startRinging()
                        CallPhase.OUTGOING -> startRingback()
                        CallPhase.ACTIVE -> if (before == CallPhase.CONNECTING || before == CallPhase.OUTGOING) beep(ToneGenerator.TONE_PROP_ACK, 250)
                        CallPhase.IDLE -> if (before != CallPhase.INCOMING) beep(ToneGenerator.TONE_PROP_PROMPT, 600)
                        else -> {}
                    }
                }
            }
        }
    }

    private fun audio() = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    private fun startRinging() {
        val mode = audio().ringerMode
        if (mode == AudioManager.RINGER_MODE_NORMAL) {
            runCatching {
                val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
                ringtone = RingtoneManager.getRingtone(context, uri)?.apply {
                    audioAttributes = AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                    if (Build.VERSION.SDK_INT >= 28) isLooping = true
                    play()
                }
            }
        }
        if (mode != AudioManager.RINGER_MODE_SILENT) {
            runCatching {
                val v = context.getSystemService(Vibrator::class.java)
                val pattern = longArrayOf(0, 800, 700)
                if (Build.VERSION.SDK_INT >= 26) v?.vibrate(VibrationEffect.createWaveform(pattern, 0))
                else @Suppress("DEPRECATION") v?.vibrate(pattern, 0)
            }
        }
    }

    private fun startRingback() {
        runCatching {
            tone = ToneGenerator(AudioManager.STREAM_VOICE_CALL, 80).also { it.startTone(ToneGenerator.TONE_SUP_RINGTONE) }
        }
    }

    private fun beep(type: Int, ms: Int) {
        runCatching {
            val t = ToneGenerator(AudioManager.STREAM_VOICE_CALL, 80)
            t.startTone(type, ms)
            handler.postDelayed({ runCatching { t.release() } }, ms + 300L)
        }
    }

    private fun stopAll() {
        runCatching { ringtone?.stop() }
        ringtone = null
        runCatching { context.getSystemService(Vibrator::class.java)?.cancel() }
        runCatching { tone?.stopTone(); tone?.release() }
        tone = null
    }
}
