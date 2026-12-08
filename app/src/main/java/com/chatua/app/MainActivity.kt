package com.chatua.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.chatua.app.ui.auth.AuthScreen
import com.chatua.app.ui.chat.ChatScreen
import com.chatua.app.ui.chatlist.ChatListScreen
import com.chatua.app.ui.settings.SettingsScreen
import com.chatua.app.ui.theme.ChatUaTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val container = (application as ChatUaApp).container
        val settings = container.settings
        val backend = container.backend

        setContent {
            val mode by settings.themeMode.collectAsStateWithLifecycle()
            val cloudUser by backend.user.collectAsStateWithLifecycle()
            val dark = when (mode) {
                1 -> false
                2 -> true
                else -> isSystemInDarkTheme()
            }

            ChatUaTheme(darkTheme = dark) {
                // Firebase настроен, но вход ещё не выполнен — показываем экран входа.
                if (backend.isConfigured && cloudUser == null) {
                    AuthScreen()
                } else {
                    val nav = rememberNavController()
                    NavHost(navController = nav, startDestination = "chats") {
                        composable("chats") {
                            ChatListScreen(
                                onOpenChat = { nav.navigate("chat/$it") },
                                onOpenSettings = { nav.navigate("settings") },
                            )
                        }
                        composable(
                            route = "chat/{chatId}",
                            arguments = listOf(navArgument("chatId") { type = NavType.LongType }),
                        ) {
                            ChatScreen(onBack = { nav.popBackStack() })
                        }
                        composable("settings") {
                            SettingsScreen(onBack = { nav.popBackStack() })
                        }
                    }
                }
            }
        }
    }
}
