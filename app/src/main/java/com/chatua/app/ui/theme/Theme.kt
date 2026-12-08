package com.chatua.app.ui.theme

import android.app.Activity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

/** Дополнительные цвета в стиле Telegram, которых нет в Material. */
data class ChatColors(
    val appBar: Color,
    val onAppBar: Color,
    val outgoing: Color,
    val incoming: Color,
    val chatBgTop: Color,
    val chatBgBottom: Color,
    val inputBar: Color,
    val meta: Color,
    val tick: Color,
    val badge: Color,
)

private val LightChatColors = ChatColors(
    appBar = Color(0xFF517DA2),
    onAppBar = Color.White,
    outgoing = Color(0xFFEFFDDE),
    incoming = Color.White,
    chatBgTop = Color(0xFFCDE3C4),
    chatBgBottom = Color(0xFFE3EDD6),
    inputBar = Color.White,
    meta = Color(0xFF8A99A6),
    tick = Color(0xFF5DC452),
    badge = Color(0xFF50A8EB),
)

private val DarkChatColors = ChatColors(
    appBar = Color(0xFF242F3D),
    onAppBar = Color.White,
    outgoing = Color(0xFF2B5278),
    incoming = Color(0xFF182533),
    chatBgTop = Color(0xFF0E1621),
    chatBgBottom = Color(0xFF0B1118),
    inputBar = Color(0xFF17212B),
    meta = Color(0xFF6D7F8F),
    tick = Color(0xFF7DB8E8),
    badge = Color(0xFF4A8FC7),
)

private val LightScheme = lightColorScheme(
    primary = Color(0xFF3390EC),
    onPrimary = Color.White,
    background = Color.White,
    surface = Color.White,
    onBackground = Color(0xFF000000),
    onSurface = Color(0xFF000000),
)

private val DarkScheme = darkColorScheme(
    primary = Color(0xFF6AB2F2),
    onPrimary = Color(0xFF0E1621),
    background = Color(0xFF17212B),
    surface = Color(0xFF17212B),
    onBackground = Color.White,
    onSurface = Color.White,
)

val LocalChatColors = staticCompositionLocalOf { LightChatColors }

@Composable
fun ChatUaTheme(darkTheme: Boolean, content: @Composable () -> Unit) {
    val chatColors = if (darkTheme) DarkChatColors else LightChatColors

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as Activity).window
            // Панель приложения всегда тёмная/цветная — значки статус-бара светлые.
            WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = false
        }
    }

    CompositionLocalProvider(LocalChatColors provides chatColors) {
        MaterialTheme(
            colorScheme = if (darkTheme) DarkScheme else LightScheme,
            content = content,
        )
    }
}
