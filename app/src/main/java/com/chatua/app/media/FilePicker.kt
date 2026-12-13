package com.chatua.app.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.net.Uri
import android.provider.OpenableColumns
import android.media.ExifInterface
import com.chatua.app.data.MediaType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

/** Читает выбранный файл и готовит его к отправке (фото сжимаются до ~0,8 МБ). */
object FilePicker {
    const val MAX_FILE_BYTES = 8_000_000
    private const val INLINE_LIMIT = 800_000

    class Picked(val bytes: ByteArray, val name: String)

    /** Лимит для передачи напрямую между телефонами. */
    const val MAX_P2P_BYTES = 2_000_000_000L

    /** Имя и размер выбранного файла (размер -1, если неизвестен). */
    fun info(context: Context, uri: Uri): Pair<String, Long> {
        var name = "file"
        var size = -1L
        context.contentResolver.query(uri, null, null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                val n = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val s = c.getColumnIndex(OpenableColumns.SIZE)
                if (n >= 0) name = c.getString(n) ?: name
                if (s >= 0) size = c.getLong(s)
            }
        }
        return name to size
    }

    /** Возвращает файл или null (слишком большой / не прочитался). */
    suspend fun load(context: Context, uri: Uri, type: Int): Picked? = withContext(Dispatchers.IO) {
        runCatching {
            var name = "file"
            var size = -1L
            context.contentResolver.query(uri, null, null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val n = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val s = c.getColumnIndex(OpenableColumns.SIZE)
                    if (n >= 0) name = c.getString(n) ?: name
                    if (s >= 0) size = c.getLong(s)
                }
            }
            if (type == MediaType.IMAGE) return@runCatching compressImage(context, uri, name)
            if (size > MAX_FILE_BYTES) return@runCatching null
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return@runCatching null
            if (bytes.size > MAX_FILE_BYTES) null else Picked(bytes, name)
        }.getOrNull()
    }

    private fun compressImage(context: Context, uri: Uri, name: String): Picked? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 2400) sample *= 2
        var bmp = context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: return null
        val orientation = runCatching {
            context.contentResolver.openInputStream(uri)?.use {
                ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
            }
        }.getOrNull() ?: ExifInterface.ORIENTATION_NORMAL
        val degrees = when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
        if (degrees != 0f) {
            bmp = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, Matrix().apply { postRotate(degrees) }, true)
        }
        if (bmp.hasAlpha()) {
            val flat = Bitmap.createBitmap(bmp.width, bmp.height, Bitmap.Config.ARGB_8888)
            Canvas(flat).apply { drawColor(Color.WHITE); drawBitmap(bmp, 0f, 0f, null) }
            bmp = flat
        }
        var scale = 1600f / maxOf(bmp.width, bmp.height)
        if (scale > 1f) scale = 1f
        var work = if (scale < 1f) Bitmap.createScaledBitmap(bmp, (bmp.width * scale).toInt(), (bmp.height * scale).toInt(), true) else bmp
        repeat(6) {
            var q = 85
            while (q >= 45) {
                val out = ByteArrayOutputStream()
                work.compress(Bitmap.CompressFormat.JPEG, q, out)
                if (out.size() <= INLINE_LIMIT) return Picked(out.toByteArray(), name.substringBeforeLast('.') + ".jpg")
                q -= 10
            }
            work = Bitmap.createScaledBitmap(work, (work.width * 0.75f).toInt(), (work.height * 0.75f).toInt(), true)
        }
        return null
    }
}
