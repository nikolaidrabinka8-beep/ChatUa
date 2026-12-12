package com.chatua.app.media

import android.content.Context
import com.chatua.app.data.MediaType
import java.io.File

/** Хранилище записей на устройстве: файлы .m4a (голосовые) и .mp4 (кружки). */
object MediaFiles {
    fun store(context: Context, id: String, type: Int, bytes: ByteArray): File {
        val ext = when (type) {
            MediaType.VIDEO -> "mp4"
            MediaType.GIF -> "gif"
            else -> "m4a"
        }
        val dir = File(context.filesDir, "media").apply { mkdirs() }
        val file = File(dir, "$id.$ext")
        if (!file.exists() || file.length() != bytes.size.toLong()) file.writeBytes(bytes)
        return file
    }
}

/** Короткая подпись для списка чатов и уведомлений; не зависит от языка. */
fun mediaLabel(type: Int, durationMs: Long): String {
    if (type == MediaType.GIF) return "GIF"
    val total = (durationMs / 1000).toInt()
    val time = "%d:%02d".format(total / 60, total % 60)
    return (if (type == MediaType.VIDEO) "⭕ " else "🎤 ") + time
}
