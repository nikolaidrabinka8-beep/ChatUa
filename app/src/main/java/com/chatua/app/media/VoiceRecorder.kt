package com.chatua.app.media

import android.content.Context
import android.media.MediaRecorder
import android.os.Build
import java.io.File

/** Запись голосового: AAC 24 кбит/с, ~3 КБ в секунду — минута влезает в 200 КБ. */
class VoiceRecorder(private val context: Context) {
    private var recorder: MediaRecorder? = null
    private var file: File? = null
    private var startedAt = 0L

    fun start(): Boolean {
        val out = File(context.cacheDir, "voice_${System.nanoTime()}.m4a")
        return try {
            val r = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(context) else @Suppress("DEPRECATION") MediaRecorder()
            r.setAudioSource(MediaRecorder.AudioSource.MIC)
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            r.setAudioChannels(1)
            r.setAudioSamplingRate(16_000)
            r.setAudioEncodingBitRate(24_000)
            r.setOutputFile(out.absolutePath)
            r.prepare()
            r.start()
            recorder = r
            file = out
            startedAt = System.currentTimeMillis()
            true
        } catch (e: Exception) {
            release()
            out.delete()
            false
        }
    }

    /** Останавливает запись; null — слишком коротко или произошла ошибка. */
    fun stop(): Pair<File, Long>? {
        val r = recorder ?: return null
        val out = file
        val duration = System.currentTimeMillis() - startedAt
        val ok = try {
            r.stop()
            true
        } catch (e: Exception) {
            false
        }
        release()
        if (!ok || out == null || duration < 700) {
            out?.delete()
            return null
        }
        return out to duration
    }

    fun cancel() {
        val out = file
        try {
            recorder?.stop()
        } catch (_: Exception) {
        }
        release()
        out?.delete()
    }

    private fun release() {
        runCatching { recorder?.release() }
        recorder = null
        file = null
    }
}
