package com.chatua.app.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.util.LruCache
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.max
import kotlin.math.min

/**
 * Фото профиля на устройстве: файл на пользователя в filesDir/avatars. В облаке фото лежит
 * в документе avatars/{uid} (квадрат 256 px, JPEG, ~20 КБ) — Firebase Storage не нужен.
 */
object AvatarStore {
    /** Растёт при любом изменении; по нему перерисовываются аватарки. */
    val version = MutableStateFlow(0)

    /** Ключ собственного фото в демо-режиме (без аккаунта). */
    const val LOCAL = "me"

    private val cache = LruCache<String, Bitmap>(40)

    private fun file(context: Context, uid: String): File {
        val dir = File(context.filesDir, "avatars").apply { mkdirs() }
        return File(dir, "${uid.replace(Regex("[^A-Za-z0-9_-]"), "_")}.jpg")
    }

    fun save(context: Context, uid: String, bytes: ByteArray) {
        file(context, uid).writeBytes(bytes)
        cache.remove(uid)
        version.value++
    }

    fun delete(context: Context, uid: String) {
        file(context, uid).delete()
        cache.remove(uid)
        version.value++
    }

    fun bitmap(context: Context, uid: String): Bitmap? {
        cache.get(uid)?.let { return it }
        val f = file(context, uid)
        if (!f.exists()) return null
        val bmp = BitmapFactory.decodeFile(f.absolutePath) ?: return null
        cache.put(uid, bmp)
        return bmp
    }

    fun has(context: Context, uid: String) = file(context, uid).exists()

    /** Из выбранной картинки делает квадрат 256x256 (по центру) и сжимает в JPEG. */
    fun process(context: Context, uri: Uri): ByteArray? = try {
        val source: Bitmap = if (Build.VERSION.SDK_INT >= 28) {
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val scale = 1024f / max(info.size.width, info.size.height)
                if (scale < 1f) decoder.setTargetSize((info.size.width * scale).toInt(), (info.size.height * scale).toInt())
            }
        } else {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            var sample = 1
            while (max(bounds.outWidth, bounds.outHeight) / sample > 1024) sample *= 2
            context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
            } ?: error("decode")
        }
        val side = min(source.width, source.height)
        val square = Bitmap.createBitmap(source, (source.width - side) / 2, (source.height - side) / 2, side, side)
        val small = Bitmap.createScaledBitmap(square, 256, 256, true)
        ByteArrayOutputStream().also { small.compress(Bitmap.CompressFormat.JPEG, 85, it) }.toByteArray()
    } catch (e: Exception) {
        null
    }
}
