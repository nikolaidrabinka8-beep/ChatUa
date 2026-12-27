package com.chatua.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.core.content.ContextCompat
import com.chatua.app.push.AppState
import com.chatua.app.ui.update.UpdateDialog
import com.chatua.app.push.WatchService
import com.chatua.app.push.ChatUaMessagingService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.drop
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.chatua.app.ui.auth.UsernameScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.chatua.app.ui.auth.AuthScreen
import com.chatua.app.ui.chat.ChatScreen
import com.chatua.app.ui.home.HomeScreen
import com.chatua.app.ui.group.CreateGroupScreen
import com.chatua.app.ui.group.GroupInfoScreen
import com.chatua.app.ui.theme.ChatUaTheme

class MainActivity : ComponentActivity() {
    /** remoteId чата из уведомления, который нужно открыть. */
    private val openRemoteChat = MutableStateFlow<String?>(null)

    /** Ссылка-приглашение из deep link или ручной ввод: "" — просто открыть диалог. */
    private val joinRequest = MutableStateFlow<String?>(null)

    private val notifPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onStart() {
        super.onStart()
        AppState.foreground = true
        (application as ChatUaApp).container.updater.check()
    }

    override fun onStop() {
        AppState.foreground = false
        super.onStop()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openRemoteChat.value = intent.getStringExtra(ChatUaMessagingService.EXTRA_CHAT)
        intent.data?.takeIf { it.scheme == "chatua" }?.let { joinRequest.value = it.toString() }
    }

    override fun attachBaseContext(newBase: android.content.Context) {
        super.attachBaseContext(com.chatua.app.data.Locales.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Android 14+: чтобы входящий звонок открывался на весь экран, нужно разрешение. Просим один раз.
        runCatching {
            if (Build.VERSION.SDK_INT >= 34) {
                val nm = getSystemService(android.app.NotificationManager::class.java)
                val prefs = getSharedPreferences("calls", MODE_PRIVATE)
                if (!nm.canUseFullScreenIntent() && !prefs.getBoolean("fsi_asked", false)) {
                    prefs.edit().putBoolean("fsi_asked", true).apply()
                    startActivity(
                        android.content.Intent(
                            android.provider.Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT,
                            android.net.Uri.parse("package:$packageName"),
                        ),
                    )
                }
            }
        }
        // Входящий звонок показывается поверх экрана блокировки.
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        }
        openRemoteChat.value = intent?.getStringExtra(ChatUaMessagingService.EXTRA_CHAT)
        intent?.data?.takeIf { it.scheme == "chatua" }?.let { joinRequest.value = it.toString() }

        val container = (application as ChatUaApp).container
        val settings = container.settings
        val backend = container.backend

        // Смена языка в настройках — пересоздаём экран, чтобы подхватились новые строки.
        lifecycleScope.launch { settings.language.drop(1).collect { recreate() } }

        // Фоновая служба следует за входом и настройками.
        lifecycleScope.launch {
            kotlinx.coroutines.flow.combine(
                backend.user, settings.notificationsEnabled, settings.backgroundService,
            ) { u, n, b -> Triple(u?.uid, n, b) }.collect { WatchService.sync(this@MainActivity) }
        }

        // Один раз после входа просим разрешение на уведомления (Android 13+).
        lifecycleScope.launch {
            backend.user.collect { user ->
                val prefs = getSharedPreferences("chatua_prefs", MODE_PRIVATE)
                if (user != null && Build.VERSION.SDK_INT >= 33 && !prefs.getBoolean("asked_notif", false) &&
                    ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.POST_NOTIFICATIONS) !=
                    PackageManager.PERMISSION_GRANTED
                ) {
                    prefs.edit().putBoolean("asked_notif", true).apply()
                    notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }
        }

        // «В сети»: отмечаемся при открытии, раз в минуту, и «был(а) в сети» при сворачивании.
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                try {
                    while (true) {
                        backend.setPresence(true)
                        delay(60_000)
                    }
                } finally {
                    backend.setPresence(false)
                }
            }
        }

        val crashFile = java.io.File(filesDir, "crash.txt")
        val lastCrash = runCatching { if (crashFile.exists()) crashFile.readText() else null }.getOrNull()
        crashFile.delete()
        setContent {
            var crash by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(lastCrash) }
            crash?.let { text ->
                val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
                androidx.compose.material3.AlertDialog(
                    onDismissRequest = { crash = null },
                    title = { androidx.compose.material3.Text("Останнє падіння") },
                    text = {
                        androidx.compose.material3.Text(
                            text.lines().take(14).joinToString("\n"),
                            fontSize = androidx.compose.ui.unit.TextUnit(11f, androidx.compose.ui.unit.TextUnitType.Sp),
                            modifier = androidx.compose.ui.Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState()),
                        )
                    },
                    confirmButton = {
                        androidx.compose.material3.TextButton(onClick = {
                            clipboard.setText(androidx.compose.ui.text.AnnotatedString(text))
                            crash = null
                        }) { androidx.compose.material3.Text("Копіювати") }
                    },
                    dismissButton = { androidx.compose.material3.TextButton(onClick = { crash = null }) { androidx.compose.material3.Text("OK") } },
                )
            }
            val mode by settings.themeMode.collectAsStateWithLifecycle()
            val accent by settings.accent.collectAsStateWithLifecycle()
            val cloudUser by backend.user.collectAsStateWithLifecycle()
            val profile by backend.profile.collectAsStateWithLifecycle()
            val registering by backend.registering.collectAsStateWithLifecycle()
            val dark = when (mode) {
                1 -> false
                2 -> true
                else -> isSystemInDarkTheme()
            }

            ChatUaTheme(darkTheme = dark, accentIndex = accent) {
                UpdateDialog(container.updater)
                // Firebase настроен, но вход ещё не выполнен — показываем экран входа.
                val adm = container.admin
                val isAdminUser by adm.isAdmin.collectAsStateWithLifecycle()
                val bannedByAdmin by adm.banned.collectAsStateWithLifecycle()
                val appCfg by adm.config.collectAsStateWithLifecycle()
                if (backend.isConfigured && cloudUser != null && bannedByAdmin && !isAdminUser) {
                    com.chatua.app.ui.support.BlockedByAdminScreen(onSignOut = { backend.signOut() })
                } else if (backend.isConfigured && cloudUser != null && appCfg.maintenance && !isAdminUser) {
                    com.chatua.app.ui.support.MaintenanceScreen(appCfg)
                } else if (backend.isConfigured && (cloudUser == null || registering)) {
                    AuthScreen()
                } else if (backend.isConfigured && profile != null && profile?.username.isNullOrBlank()) {
                    // Аккаунт создан до появления @username — просим выбрать.
                    UsernameScreen()
                } else {
                    val nav = rememberNavController()
                    val pending by openRemoteChat.collectAsStateWithLifecycle()
                    LaunchedEffect(pending) {
                        val remote = pending ?: return@LaunchedEffect
                        val chat = withTimeoutOrNull(8_000) {
                            container.repository.chats
                                .mapNotNull { list -> list.firstOrNull { it.remoteId == remote } }
                                .first()
                        }
                        openRemoteChat.value = null
                        if (chat != null) nav.navigate("chat/${chat.id}") { launchSingleTop = true }
                    }
                    val join by joinRequest.collectAsStateWithLifecycle()
                    join?.let { link ->
                        com.chatua.app.ui.group.JoinHost(
                            initial = link.ifBlank { null },
                            onClose = { joinRequest.value = null },
                            onOpenChat = { id -> nav.navigate("chat/$id") { popUpTo("home") } },
                        )
                    }
                    val backStack by nav.currentBackStackEntryAsState()
                    val currentChatId = backStack?.takeIf { it.destination.route == "chat/{chatId}" }
                        ?.arguments?.getLong("chatId")
                    com.chatua.app.ui.chat.GlobalVoiceBanner(
                        hideForChatId = currentChatId,
                        onOpen = { id -> nav.navigate("chat/$id") { launchSingleTop = true } },
                    )
                    NavHost(
                        navController = nav,
                        startDestination = "home",
                        enterTransition = { androidx.compose.animation.slideInHorizontally(androidx.compose.animation.core.tween(280)) { it / 5 } + androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(280)) },
                        exitTransition = { androidx.compose.animation.slideOutHorizontally(androidx.compose.animation.core.tween(280)) { -it / 8 } + androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(200)) },
                        popEnterTransition = { androidx.compose.animation.slideInHorizontally(androidx.compose.animation.core.tween(280)) { -it / 8 } + androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(280)) },
                        popExitTransition = { androidx.compose.animation.slideOutHorizontally(androidx.compose.animation.core.tween(280)) { it / 5 } + androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(200)) },
                    ) {
                        composable("home") {
                            HomeScreen(
                                onOpenChat = { nav.navigate("chat/$it") },
                                onCreate = { nav.navigate("create/$it") },
                                onJoin = { joinRequest.value = "" },
                                onBlocked = { nav.navigate("blocked") },
                                onHelp = { nav.navigate("help") },
                                onAdmin = { nav.navigate("admin") },
                                onOpenGame = { gameId -> nav.navigate("ttt/$gameId") },
                            )
                        }
                        composable(
                            route = "chat/{chatId}",
                            arguments = listOf(navArgument("chatId") { type = NavType.LongType }),
                        ) {
                            ChatScreen(
                                onBack = { nav.popBackStack() },
                                onOpenInfo = { id -> nav.navigate("info/$id") },
                                onOpenUser = { uid, id, name -> nav.navigate("user/$uid/$id?name=${android.net.Uri.encode(name)}") },
                                onOpenShared = { id -> nav.navigate("shared/$id") },
                                onOpenGame = { gameId -> nav.navigate("ttt/$gameId") },
                            )
                        }
                        composable(
                            route = "ttt/{gameId}",
                            arguments = listOf(navArgument("gameId") { type = NavType.StringType }),
                        ) { entry ->
                            com.chatua.app.ui.game.TicTacToeScreen(
                                gameId = entry.arguments?.getString("gameId").orEmpty(),
                                onExit = { nav.popBackStack() },
                            )
                        }
                        composable(
                            route = "info/{chatId}",
                            arguments = listOf(navArgument("chatId") { type = NavType.LongType }),
                        ) {
                            GroupInfoScreen(
                                onBack = { nav.popBackStack() },
                                onLeft = { nav.popBackStack("home", false) },
                                onOpenUser = { uid, name -> nav.navigate("user/$uid/0?name=${android.net.Uri.encode(name)}") },
                            )
                        }
                        composable("help") { com.chatua.app.ui.support.HelpScreen(onBack = { nav.popBackStack() }) }
                        composable("admin") { com.chatua.app.ui.support.AdminScreen(onBack = { nav.popBackStack() }) }
                        composable(
                            route = "shared/{chatId}",
                            arguments = listOf(navArgument("chatId") { type = NavType.LongType }),
                        ) { entry ->
                            val cid = entry.arguments?.getLong("chatId") ?: 0L
                            com.chatua.app.ui.chat.SharedScreen(
                                chatId = cid,
                                onBack = { nav.popBackStack() },
                                onJump = { mid ->
                                    container.repository.jumpTo.value = mid
                                    if (!nav.popBackStack("chat/{chatId}", false)) nav.navigate("chat/$cid") { popUpTo("home") }
                                },
                            )
                        }
                        composable(
                            route = "user/{uid}/{chatId}?name={name}",
                            arguments = listOf(
                                navArgument("uid") { type = NavType.StringType },
                                navArgument("chatId") { type = NavType.LongType },
                                navArgument("name") { type = NavType.StringType; defaultValue = "" },
                            ),
                        ) { entry ->
                            com.chatua.app.ui.profile.UserProfileScreen(
                                uid = entry.arguments?.getString("uid").orEmpty(),
                                chatId = entry.arguments?.getLong("chatId") ?: 0L,
                                fallbackName = entry.arguments?.getString("name").orEmpty(),
                                onBack = { nav.popBackStack() },
                                onOpenShared = { id -> nav.navigate("shared/$id") },
                                onOpenNewChat = { id -> nav.navigate("chat/$id") { popUpTo("home") } },
                                onOpenChat = { id ->
                                    if ((entry.arguments?.getLong("chatId") ?: 0L) > 0L) nav.popBackStack()
                                    else nav.navigate("chat/$id") { popUpTo("home") }
                                },
                            )
                        }
                        composable("blocked") {
                            com.chatua.app.ui.settings.BlockedScreen(onBack = { nav.popBackStack() })
                        }
                        composable(
                            route = "create/{kind}",
                            arguments = listOf(navArgument("kind") { type = NavType.IntType }),
                        ) {
                            CreateGroupScreen(
                                onBack = { nav.popBackStack() },
                                onCreated = { id ->
                                    nav.navigate("chat/$id") { popUpTo("home") }
                                },
                            )
                        }
                    }
                }
                com.chatua.app.ui.call.CallOverlay(container.calls)
            }
        }
    }
}
