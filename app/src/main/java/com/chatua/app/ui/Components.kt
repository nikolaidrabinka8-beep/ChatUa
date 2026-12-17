package com.chatua.app.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.chatua.app.data.AvatarStore
import com.chatua.app.R
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import com.chatua.app.ui.theme.LocalChatColors
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chatua.app.data.ChatKind
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val avatarColors = listOf(
    Color(0xFFE17076), Color(0xFFFAA774), Color(0xFF7BC862), Color(0xFF65AADD),
    Color(0xFFA695E7), Color(0xFFEE7AAE), Color(0xFF6EC9CB),
)

@Composable
fun Avatar(title: String, seed: Long, kind: Int, size: Dp = 54.dp, uid: String? = null) {
    val context = LocalContext.current
    val photoVersion by AvatarStore.version.collectAsStateWithLifecycle()
    val photo = remember(uid, photoVersion) { uid?.let { AvatarStore.bitmap(context, it) } }
    val color = if (kind == ChatKind.SAVED) LocalChatColors.current.badge
    else avatarColors[Math.floorMod(seed, avatarColors.size.toLong()).toInt()]
    // Скруглённый квадрат вместо круга и мягкий градиент — фирменная форма ChatUa.
    Box(
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(percent = 32))
            .background(Brush.linearGradient(listOf(color, lerp(color, Color.Black, 0.28f)))),
        contentAlignment = Alignment.Center,
    ) {
        if (photo != null) {
            Image(
                bitmap = photo.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else if (kind == ChatKind.SAVED) {
            Icon(Icons.Filled.Bookmark, contentDescription = null, tint = LocalChatColors.current.onBadge)
        } else {
            Text(
                text = initials(title),
                color = Color.White,
                fontWeight = FontWeight.Medium,
                fontSize = (size.value * 0.38f).sp,
            )
        }
    }
}

private fun initials(title: String): String =
    title.trim().split(" ").filter { it.isNotEmpty() }.take(2)
        .joinToString("") { it.first().uppercase() }
        .ifEmpty { "?" }

private val timeFormat = DateTimeFormatter.ofPattern("HH:mm")
private val dateFormat = DateTimeFormatter.ofPattern("dd.MM")

/** Сегодня — часы и минуты, иначе — день и месяц. */
fun formatListTime(timestamp: Long): String {
    if (timestamp <= 0L) return ""
    val dateTime = Instant.ofEpochMilli(timestamp).atZone(ZoneId.systemDefault())
    return if (dateTime.toLocalDate() == LocalDate.now()) dateTime.format(timeFormat)
    else dateTime.format(dateFormat)
}

fun formatMessageTime(timestamp: Long): String =
    Instant.ofEpochMilli(timestamp).atZone(ZoneId.systemDefault()).format(timeFormat)


fun dayOf(timestamp: Long): Long =
    Instant.ofEpochMilli(timestamp).atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay()

/** Заголовок дня в переписке: «Сегодня», «Вчера», «7 декабря». */
fun formatDayLabel(context: Context, epochDay: Long): String {
    val date = LocalDate.ofEpochDay(epochDay)
    val today = LocalDate.now()
    return when {
        date == today -> context.getString(R.string.today)
        date == today.minusDays(1) -> context.getString(R.string.yesterday)
        date.year == today.year -> date.format(DateTimeFormatter.ofPattern("d MMMM", Locale.getDefault()))
        else -> date.format(DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.getDefault()))
    }
}

/** «сегодня в 14:05», «вчера в 09:30» или дата. */
fun formatLastSeen(context: Context, timestamp: Long): String {
    val dateTime = Instant.ofEpochMilli(timestamp).atZone(ZoneId.systemDefault())
    val date = dateTime.toLocalDate()
    val today = LocalDate.now()
    return when {
        date == today -> context.getString(R.string.last_seen_today, dateTime.format(timeFormat))
        date == today.minusDays(1) -> context.getString(R.string.last_seen_yesterday, dateTime.format(timeFormat))
        else -> date.format(DateTimeFormatter.ofPattern("dd.MM.yyyy"))
    }
}

/** Название чата для показа: служебные чаты переводятся, имена людей — как есть. */
@androidx.compose.runtime.Composable
fun com.chatua.app.data.ChatEntity.displayTitle(): String = when (kind) {
    ChatKind.SAVED -> androidx.compose.ui.res.stringResource(R.string.saved_messages)
    ChatKind.CHANNEL -> androidx.compose.ui.res.stringResource(R.string.channel_news)
    ChatKind.SECRET -> "🔒 " + title
    else -> title
}
