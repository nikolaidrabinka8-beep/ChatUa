package com.chatua.app.media

import android.content.Context
import com.chatua.app.data.MediaType
import java.io.File

/** Хранилище записей на устройстве: файлы .m4a (голосовые) и .mp4 (кружки). */
object MediaFiles {
    /** Расширение из имени файла: только буквы и цифры, до 8 символов. */
    fun extOf(name: String?): String? =
        name?.substringAfterLast('.', "")?.lowercase()?.filter { it.isLetterOrDigit() }?.take(8)?.ifEmpty { null }

    /** Путь, где лежит файл сообщения [id] на устройстве. */
    fun target(context: Context, id: String, type: Int, ext0: String? = null): File {
        val ext = when (type) {
            MediaType.VIDEO -> "mp4"
            MediaType.GIF, MediaType.GIF_STICKER -> "gif"
            MediaType.IMAGE -> "jpg"
            MediaType.IMAGE_STICKER -> "webp"
            MediaType.VIDEO_FILE -> ext0 ?: "mp4"
            MediaType.FILE -> ext0 ?: "bin"
            else -> "m4a"
        }
        val dir = File(context.filesDir, "media").apply { mkdirs() }
        return File(dir, "$id.$ext")
    }

    fun store(context: Context, id: String, type: Int, bytes: ByteArray, ext0: String? = null): File {
        val file = target(context, id, type, ext0)
        if (!file.exists() || file.length() != bytes.size.toLong()) file.writeBytes(bytes)
        return file
    }
}

/** Короткая подпись для списка чатов и уведомлений; не зависит от языка. */
fun mediaLabel(type: Int, durationMs: Long): String {
    if (type == MediaType.GIF) return "GIF"
    if (type == MediaType.IMAGE_STICKER || type == MediaType.GIF_STICKER) return "🖼"
    val total = (durationMs / 1000).toInt()
    val time = "%d:%02d".format(total / 60, total % 60)
    return (if (type == MediaType.VIDEO) "⭕ " else "🎤 ") + time
}

/** Подпись фото, видео и файлов для списка чатов; не зависит от языка. */
fun fileLabel(type: Int, name: String): String = if (name.startsWith("once|")) "🔥" else when (type) {
    MediaType.IMAGE -> "📷"
    MediaType.VIDEO_FILE -> "🎬 " + name.take(40)
    else -> "📎 " + name.take(40)
}
