package com.chatua.app.ui.theme

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp

// Ромб-«рожа» из крестиков: контур и точка в центре, как на вышитой рубашке.
private val rhombus = listOf(
    0 to -2, -1 to -1, 1 to -1, -2 to 0, 2 to 0, -1 to 1, 1 to 1, 0 to 2, 0 to 0,
)

// Маленький крестик между ромбами.
private val sprig = listOf(0 to -1, -1 to 0, 0 to 0, 1 to 0, 0 to 1)

/**
 * Фон переписки: градиент і тонкий орнамент-вишиванка, або власне фото-шпалера
 * (обране в Налаштуваннях), якщо воно задане.
 */
@Composable
fun EmbroideryBackground(modifier: Modifier = Modifier, wallpaper: Bitmap? = null, content: @Composable BoxScope.() -> Unit) {
    val colors = LocalChatColors.current
    Box(modifier = modifier) {
        if (wallpaper != null) {
            Image(
                wallpaper.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Brush.verticalGradient(listOf(colors.chatBgTop.copy(alpha = 0.55f), colors.chatBgBottom.copy(alpha = 0.55f)))),
            )
        } else {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Brush.verticalGradient(listOf(colors.chatBgTop, colors.chatBgBottom)))
                    .drawBehind { drawEmbroidery(colors.pattern) },
            )
        }
        Box(Modifier.fillMaxSize()) { content() }
    }
}

private fun DrawScope.drawEmbroidery(color: Color) {
    val px = 2.5.dp.toPx()
    val step = px * 1.25f
    val cell = px * 18f
    val rows = (size.height / (cell * 0.5f)).toInt() + 2
    val cols = (size.width / cell).toInt() + 2

    for (row in 0 until rows) {
        val y = row * cell * 0.5f
        val shift = if (row % 2 == 0) 0f else cell / 2f
        for (col in 0 until cols) {
            val x = col * cell + shift
            if (row % 2 == 0) {
                for ((dx, dy) in rhombus) drawStitch(color, x, y, dx, dy, step, px)
            } else {
                for ((dx, dy) in sprig) drawStitch(color, x, y, dx, dy, step, px)
            }
        }
    }
}

private fun DrawScope.drawStitch(color: Color, x: Float, y: Float, dx: Int, dy: Int, step: Float, px: Float) {
    drawRect(color, Offset(x + dx * step, y + dy * step), Size(px, px))
}
