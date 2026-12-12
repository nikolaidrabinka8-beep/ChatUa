package com.chatua.app.media

import android.content.Context
import android.net.Uri
import java.io.File

/** «Мои GIF»: гифки с устройства, сохранённые для быстрой отправки. */
object GifLibrary {
    private const val MAX_BYTES = 900_000

    private fun dir(context: Context) = File(context.filesDir, "gifs").apply { mkdirs() }

    fun list(context: Context): List<File> =
        dir(context).listFiles { f -> f.extension == "gif" }?.sortedByDescending { it.lastModified() }.orEmpty()

    /** Возвращает true, если GIF добавлен; false — слишком большой или не читается. */
    fun add(context: Context, uri: Uri): Boolean = runCatching {
        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return false
        if (bytes.size > MAX_BYTES) return false
        File(dir(context), "g${System.currentTimeMillis()}.gif").writeBytes(bytes)
        true
    }.getOrDefault(false)
}
