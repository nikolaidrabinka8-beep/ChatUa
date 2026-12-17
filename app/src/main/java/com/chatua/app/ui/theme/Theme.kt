package com.chatua.app.ui.theme

import androidx.annotation.StringRes
import com.chatua.app.R
import android.app.Activity
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

/**
 * Фирменный стиль ChatUa: «ночное небо + колос».
 * Глубокий индиго, тёплый акцентный градиент в исходящих сообщениях,
 * фон переписки с орнаментом-вышиванкой и скруглённые «квадраты» вместо круглых аватарок.
 */
data class Accent(@StringRes val nameRes: Int, val start: Color, val end: Color, val onColor: Color)

val Accents = listOf(
    Accent(R.string.accent_amber, Color(0xFFF5B942), Color(0xFFE8893A), Color(0xFF2A1B05)),
    Accent(R.string.accent_teal, Color(0xFF4FD1C5), Color(0xFF2BA6B5), Color(0xFF042A2E)),
    Accent(R.string.accent_poppy, Color(0xFFFF8A8A), Color(0xFFE0485E), Color(0xFF330A12)),
    Accent(R.string.accent_lavender, Color(0xFFB59CFF), Color(0xFF8A6CF0), Color(0xFF1A0F40)),
    Accent(R.string.accent_emerald, Color(0xFF6EE7A8), Color(0xFF1FA971), Color(0xFF04271A)),
    Accent(R.string.accent_sky, Color(0xFF7CC6FF), Color(0xFF3B82F6), Color(0xFF05213F)),
    Accent(R.string.accent_rose, Color(0xFFFF9ACB), Color(0xFFD9468F), Color(0xFF3A0B24)),
    Accent(R.string.accent_sunset, Color(0xFFFFB27A), Color(0xFFF0546B), Color(0xFF3A1208)),
)

data class ChatColors(
    val screen: Color,
    val card: Color,
    val appBar: Color,
    val onAppBar: Color,
    val outgoing: Color,
    val outgoingEnd: Color,
    val onOutgoing: Color,
    val incoming: Color,
    val onIncoming: Color,
    val chatBgTop: Color,
    val chatBgBottom: Color,
    val pattern: Color,
    val inputBar: Color,
    val meta: Color,
    val tick: Color,
    /** Заливка акцентных элементов: плашка непрочитанных, активная вкладка. */
    val badge: Color,
    val onBadge: Color,
    /** Акцент для текста и значков на фоне экрана (темнее в светлой теме — читаемость). */
    val accentText: Color,
)

private fun buildColors(dark: Boolean, accent: Accent): ChatColors =
    if (dark) {
        ChatColors(
            screen = Color(0xFF0E1126),
            card = Color(0xFF1A1F3D),
            appBar = Color(0xFF141833),
            onAppBar = Color(0xFFF2F0FF),
            outgoing = accent.start,
            outgoingEnd = accent.end,
            onOutgoing = accent.onColor,
            incoming = Color(0xFF232950),
            onIncoming = Color(0xFFF2F0FF),
            chatBgTop = Color(0xFF0E1126),
            chatBgBottom = Color(0xFF171B3A),
            pattern = accent.start.copy(alpha = 0.075f),
            inputBar = Color(0xFF141833),
            meta = Color(0xFF8E94BD),
            tick = accent.onColor.copy(alpha = 0.75f),
            badge = accent.start,
            onBadge = accent.onColor,
            accentText = accent.start,
        )
    } else {
        ChatColors(
            screen = Color(0xFFFAF5EA),
            card = Color(0xFFFFFFFF),
            appBar = Color(0xFF262A5C),
            onAppBar = Color(0xFFFFF4DC),
            outgoing = accent.start,
            outgoingEnd = accent.end,
            onOutgoing = accent.onColor,
            incoming = Color(0xFFFFFFFF),
            onIncoming = Color(0xFF1D1F3A),
            chatBgTop = Color(0xFFF6EEDB),
            chatBgBottom = Color(0xFFFBF6EA),
            pattern = Color(0xFF262A5C).copy(alpha = 0.07f),
            inputBar = Color(0xFFFFFDF8),
            meta = Color(0xFF7B7F9E),
            tick = accent.onColor.copy(alpha = 0.7f),
            badge = accent.start,
            onBadge = accent.onColor,
            accentText = lerp(accent.end, Color.Black, 0.35f),
        )
    }

val LocalChatColors = staticCompositionLocalOf { buildColors(true, Accents[0]) }

/**
 * Мягкие, сильно скруглённые формы для всплывающих елементів:
 * extraSmall — меню вибору повідомлення (DropdownMenu), extraLarge — діалоги підтвердження (AlertDialog).
 */
private val ChatShapes = Shapes(
    extraSmall = RoundedCornerShape(18.dp),
    small = RoundedCornerShape(18.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

@Composable
fun ChatUaTheme(darkTheme: Boolean, accentIndex: Int = 0, content: @Composable () -> Unit) {
    val accent = Accents[accentIndex.coerceIn(0, Accents.lastIndex)]
    val c = buildColors(darkTheme, accent)

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as Activity).window
            val controller = WindowCompat.getInsetsController(window, view)
            // Верхняя панель всегда тёмная — значки статус-бара светлые; нижняя зависит от фона экрана.
            controller.isAppearanceLightStatusBars = false
            controller.isAppearanceLightNavigationBars = !darkTheme
        }
    }

    val scheme = if (darkTheme) {
        darkColorScheme(
            primary = c.badge,
            onPrimary = c.onBadge,
            background = c.screen,
            surface = c.screen,
            surfaceContainerHigh = c.card,
            onBackground = c.onIncoming,
            onSurface = c.onIncoming,
            onSurfaceVariant = c.meta,
        )
    } else {
        lightColorScheme(
            primary = c.accentText,
            onPrimary = Color.White,
            background = c.screen,
            surface = c.screen,
            surfaceContainerHigh = c.card,
            onBackground = c.onIncoming,
            onSurface = c.onIncoming,
            onSurfaceVariant = c.meta,
        )
    }

    CompositionLocalProvider(LocalChatColors provides c) {
        MaterialTheme(colorScheme = scheme, shapes = ChatShapes, content = content)
    }
}
