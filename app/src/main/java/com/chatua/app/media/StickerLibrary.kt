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

    /** Настройки редактора стикера. */
    data class Params(
        val crop: Boolean = false,
        val zoom: Float = 1f,
        val offsetX: Float = 0f,
        val offsetY: Float = 0f,
        val rotation: Int = 0,
        val flip: Boolean = false,
        val removeBg: Boolean = false,
        val tolerance: Int = 40,
        /** 0 — квадрат, 1 — скруглённый, 2 — круг. */
        val shape: Int = 0,
        val outline: Int = 0,
        val outlineColor: Int = Color.WHITE,
        val text: String = "",
        val textColor: Int = Color.WHITE,
        /** 0 — сверху, 1 — по центру, 2 — снизу. */
        val textPos: Int = 2,
        val textSize: Float = 0.12f,
    )

    /** Читает картинку для редактора (до ~1024 px по меньшей стороне). */
    fun decode(context: Context, uri: Uri): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (minOf(bounds.outWidth, bounds.outHeight) / sample > 1536) sample *= 2
        return context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        }
    }

    /** Собирает итоговый стикер 512×512 по настройкам. */
    fun render(src: Bitmap, p: Params): Bitmap {
        val m0 = Matrix().apply {
            postRotate(p.rotation.toFloat(), src.width / 2f, src.height / 2f)
        }
        var base = Bitmap.createBitmap(src, 0, 0, src.width, src.height, m0, true)
        if (p.flip) base = Bitmap.createBitmap(base, 0, 0, base.width, base.height, Matrix().apply { preScale(-1f, 1f) }, true)
        val out = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        val fit = if (p.crop) maxOf(SIZE / base.width.toFloat(), SIZE / base.height.toFloat())
        else minOf(SIZE / base.width.toFloat(), SIZE / base.height.toFloat())
        val scale = fit * p.zoom
        val tx = (SIZE - base.width * scale) / 2f + p.offsetX * SIZE / 2f
        val ty = (SIZE - base.height * scale) / 2f + p.offsetY * SIZE / 2f
        canvas.drawBitmap(base, Matrix().apply { postScale(scale, scale); postTranslate(tx, ty) }, paint)
        var result = out
        if (p.removeBg) result = removeBackground(result, p.tolerance)
        if (p.shape != 0) {
            val masked = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
            val c = Canvas(masked)
            c.drawBitmap(result, 0f, 0f, null)
            val mask = Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.DST_IN) }
            val maskBmp = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
            val mc = Canvas(maskBmp)
            val rect = RectF(0f, 0f, SIZE.toFloat(), SIZE.toFloat())
            val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK }
            if (p.shape == 2) mc.drawOval(rect, fill) else mc.drawRoundRect(rect, SIZE * 0.18f, SIZE * 0.18f, fill)
            c.drawBitmap(maskBmp, 0f, 0f, mask)
            result = masked
        }
        if (p.outline > 0) result = withOutline(result, p.outline, p.outlineColor)
        if (p.text.isNotBlank()) drawCaption(result, p)
        return result
    }

    /** Контур вокруг непрозрачной части (как белая обводка у стикеров Telegram). */
    private fun withOutline(src: Bitmap, width: Int, color: Int): Bitmap {
        val inner = SIZE - width * 2
        val small = Bitmap.createScaledBitmap(src, inner, inner, true)
        val out = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val tint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = android.graphics.PorterDuffColorFilter(color, android.graphics.PorterDuff.Mode.SRC_IN)
        }
        for (ring in listOf(width * 0.5f, width.toFloat())) {
            for (i in 0 until 24) {
                val a = Math.PI * 2 * i / 24
                c.drawBitmap(small, width + (Math.cos(a) * ring).toFloat(), width + (Math.sin(a) * ring).toFloat(), tint)
            }
        }
        c.drawBitmap(small, width.toFloat(), width.toFloat(), Paint(Paint.FILTER_BITMAP_FLAG))
        return out
    }

    /** Подпись поверх стикера: цветной текст с тёмной обводкой, подгоняется по ширине. */
    private fun drawCaption(bmp: Bitmap, p: Params) {
        val c = Canvas(bmp)
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = p.textColor
            textAlign = Paint.Align.CENTER
            typeface = android.graphics.Typeface.create(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD)
            textSize = SIZE * p.textSize
        }
        val maxWidth = SIZE * 0.92f
        val measured = fill.measureText(p.text)
        if (measured > maxWidth) fill.textSize = fill.textSize * maxWidth / measured
        val stroke = Paint(fill).apply {
            style = Paint.Style.STROKE
            strokeWidth = fill.textSize * 0.16f
            color = if (p.textColor == Color.BLACK) Color.WHITE else Color.BLACK
            strokeJoin = Paint.Join.ROUND
        }
        val metrics = fill.fontMetrics
        val y = when (p.textPos) {
            0 -> SIZE * 0.04f - metrics.ascent
            1 -> SIZE / 2f - (metrics.ascent + metrics.descent) / 2f
            else -> SIZE * 0.96f - metrics.descent
        }
        c.drawText(p.text, SIZE / 2f, y, stroke)
        c.drawText(p.text, SIZE / 2f, y, fill)
    }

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
        val corners = intArrayOf(px[0], px[w - 1], px[(h - 1) * w], px[h * w - 1]).filter { Color.alpha(it) >= 20 }
        val ref = if (corners.isEmpty()) null else intArrayOf(
            corners.sumOf { Color.red(it) } / corners.size,
            corners.sumOf { Color.green(it) } / corners.size,
            corners.sumOf { Color.blue(it) } / corners.size,
        )
        fun similar(c: Int): Boolean {
            if (Color.alpha(c) < 20) return true
            if (ref == null) return false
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
