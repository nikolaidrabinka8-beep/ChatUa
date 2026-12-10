package com.chatua.app.ui.chat

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.chatua.app.data.MessageEntity
import com.chatua.app.media.VoicePlayer
import kotlin.random.Random

/** Голосовое сообщение: кнопка, «волна» с прогрессом и время. */
@Composable
fun VoiceContent(message: MessageEntity, fg: Color) {
    val playingId by VoicePlayer.playing.collectAsStateWithLifecycle()
    val pos by VoicePlayer.positionMs.collectAsStateWithLifecycle()
    val isPlaying = playingId == message.id
    val progress = if (isPlaying && message.durationMs > 0) (pos / message.durationMs.toFloat()).coerceIn(0f, 1f) else 0f
    val bars = remember(message.id) {
        val r = Random(message.id)
        List(30) { 0.25f + r.nextFloat() * 0.75f }
    }
    val path = message.mediaPath
    val shown = if (isPlaying) pos.toLong() else message.durationMs
    val seconds = (shown / 1000).toInt()

    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(fg.copy(alpha = 0.2f))
                .clickable(enabled = path != null) { if (path != null) VoicePlayer.toggle(message.id, path) },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                contentDescription = null,
                tint = fg,
                modifier = Modifier.size(26.dp),
            )
        }
        Spacer(Modifier.width(10.dp))
        Column {
            Canvas(Modifier.width(150.dp).height(26.dp)) {
                val slot = size.width / bars.size
                val barW = slot * 0.6f
                bars.forEachIndexed { i, v ->
                    val h = size.height * v
                    val played = (i + 1f) / bars.size <= progress
                    drawRoundRect(
                        color = if (played) fg else fg.copy(alpha = 0.4f),
                        topLeft = Offset(i * slot, (size.height - h) / 2),
                        size = Size(barW, h),
                        cornerRadius = CornerRadius(barW / 2),
                    )
                }
            }
            Text("%d:%02d".format(seconds / 60, seconds % 60), fontSize = 12.sp, color = fg.copy(alpha = 0.75f))
        }
    }
}
