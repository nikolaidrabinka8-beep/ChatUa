package com.chatua.app.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.net.Uri
import java.io.ByteArrayOutputStream
import java.io.File

/** Свои стикеры: квадратные WebP 512×512 с прозрачностью, лежат в filesDir/mystickers. */
object StickerLibrary {
    const val SIZE = 512
    private const val MAX_BYTES = 900_000

    private fun dir(context: Context) = File(context.filesDir, "mystickers").apply { mkdirs() }

    fun list(context: Context): List<File> =
        dir(context).listFiles { f -> f.extension == "webp" }?.sortedByDescending { it.name } ?: emptyList()

    /** Загружает картинку и приводит к квадрату: [crop] — обрезать по центру, иначе вписать с прозрачными полями. */
    fun load(context: Context, uri: Uri, crop: Boolean): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (minOf(bounds.outWidth, bounds.outHeight) / sample > SIZE * 2) sample *= 2
        val src = context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: return null
        return square(src, crop)
    }

    fun loadFile(path: String): Bitmap? {
        val src = BitmapFactory.decodeFile(path) ?: return null
        return square(src, crop = false)
    }

    private fun square(src: Bitmap, crop: Boolean): Bitmap {
        val out = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        val scale = if (crop) maxOf(SIZE / src.width.toFloat(), SIZE / src.height.toFloat())
        else minOf(SIZE / src.width.toFloat(), SIZE / src.height.toFloat())
        val w = src.width * scale
        val h = src.height * scale
        val m = Matrix().apply { postScale(scale, scale); postTranslate((SIZE - w) / 2f, (SIZE - h) / 2f) }
        canvas.drawBitmap(src, m, paint)
        return out
    }

    /**
     * Убирает однотонный фон: от краёв заливкой стираются пиксели, похожие на цвет углов.
     * [tolerance] — допустимая разница цвета (0..120); граница слегка смягчается.
     */
    fun removeBackground(src: Bitmap, tolerance: Int): Bitmap {
        val w = src.width
        val h = src.height
        val px = IntArray(w * h)
        src.getPixels(px, 0, w, 0, 0, w, h)
        val corners = intArrayOf(px[0], px[w - 1], px[(h - 1) * w], px[h * w - 1])
        val ref = intArrayOf(
            corners.sumOf { Color.red(it) } / 4,
            corners.sumOf { Color.green(it) } / 4,
            corners.sumOf { Color.blue(it) } / 4,
        )
        fun similar(c: Int): Boolean {
            if (Color.alpha(c) < 20) return true
            return maxOf(
                kotlin.math.abs(Color.red(c) - ref[0]),
                kotlin.math.abs(Color.green(c) - ref[1]),
                kotlin.math.abs(Color.blue(c) - ref[2]),
            ) <= tolerance
        }
        val removed = BooleanArray(w * h)
        val queue = IntArray(w * h)
        var head = 0
        var tail = 0
        fun push(i: Int) {
            if (!removed[i] && similar(px[i])) { removed[i] = true; queue[tail++] = i }
        }
        for (x in 0 until w) { push(x); push((h - 1) * w + x) }
        for (y in 0 until h) { push(y * w); push(y * w + w - 1) }
        while (head < tail) {
            val i = queue[head++]
            val x = i % w
            val y = i / w
            if (x > 0) push(i - 1)
            if (x < w - 1) push(i + 1)
            if (y > 0) push(i - w)
            if (y < h - 1) push(i + w)
        }
        val result = IntArray(w * h)
        for (i in px.indices) {
            if (removed[i]) { result[i] = Color.TRANSPARENT; continue }
            val x = i % w
            val y = i / w
            val edge = (x > 0 && removed[i - 1]) || (x < w - 1 && removed[i + 1]) || (y > 0 && removed[i - w]) || (y < h - 1 && removed[i + w])
            result[i] = if (edge) (px[i] and 0x00FFFFFF) or (0xA0 shl 24) else px[i]
        }
        return Bitmap.createBitmap(result, w, h, Bitmap.Config.ARGB_8888)
    }

    /** Сохраняет стикер; возвращает файл или null, если не удалось уложиться в лимит размера. */
    @Suppress("DEPRECATION")
    fun save(context: Context, bitmap: Bitmap): File? {
        var bmp = bitmap
        var quality = 90
        repeat(5) {
            val out = ByteArrayOutputStream()
            bmp.compress(Bitmap.CompressFormat.WEBP, quality, out)
            if (out.size() <= MAX_BYTES) {
                val file = File(dir(context), "s${System.currentTimeMillis()}.webp")
                file.writeBytes(out.toByteArray())
                return file
            }
            quality -= 15
            if (quality < 40) { bmp = Bitmap.createScaledBitmap(bmp, bmp.width * 3 / 4, bmp.height * 3 / 4, true); quality = 80 }
        }
        return null
    }
}
