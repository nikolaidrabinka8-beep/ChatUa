package com.chatua.app.ui.home

import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.chatua.app.ui.chatlist.ChatListScreen
import com.chatua.app.ui.chatlist.ChatListViewModel
import com.chatua.app.ui.contacts.ContactsScreen
import com.chatua.app.ui.game.AquariumScreen
import com.chatua.app.ui.game.GameScreen
import com.chatua.app.ui.game.GamesListScreen
import com.chatua.app.ui.music.MusicScreen
import com.chatua.app.ui.profile.ProfileScreen
import com.chatua.app.ui.settings.SettingsScreen

/** Главный экран с вкладками и плавающей панелью снизу. */
@Composable
fun HomeScreen(onOpenChat: (Long) -> Unit, onCreate: (Int) -> Unit, onJoin: () -> Unit, onBlocked: () -> Unit, onHelp: () -> Unit = {}, onAdmin: () -> Unit = {}, onOpenGame: (String) -> Unit = {}, listVm: ChatListViewModel = viewModel()) {
    var tabIndex by rememberSaveable { mutableIntStateOf(Tab.CHATS.ordinal) }
    val tab = Tab.entries[tabIndex]
    val unread by listVm.totalUnread.collectAsStateWithLifecycle()
    val barInset = 84.dp
    // Вкладка «Гра» спершу показує список ігор, і лише вибір конкретної соло-гри
    // зі списку («Ялинка» або «Акваріум») відкриває саму гру на весь екран.
    var soloGame by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(tab) { if (tab != Tab.GAME) soloGame = null }
    val inGame = tab == Tab.GAME && soloGame != null

    BackHandler(enabled = tab != Tab.CHATS && !inGame) { tabIndex = Tab.CHATS.ordinal }

    Box(Modifier.fillMaxSize()) {
        Crossfade(targetState = tab, label = "home-tab") { current ->
            when (current) {
                Tab.CHATS -> ChatListScreen(onOpenChat = onOpenChat, onCreate = onCreate, onJoin = onJoin, bottomInset = barInset)
                Tab.CONTACTS -> ContactsScreen(onOpenChat = onOpenChat, bottomInset = barInset)
                // У грі плаваюча панель вкладок схована — гра займає весь екран, вихід через
                // системне «Назад» (GameScreen сам обробляє його через onExit) повертає до списку ігор.
                Tab.GAME -> when (soloGame) {
                    "yolka" -> GameScreen(bottomInset = 0.dp, onExit = { soloGame = null })
                    "aquarium" -> AquariumScreen(bottomInset = 0.dp, onExit = { soloGame = null })
                    else -> GamesListScreen(bottomInset = barInset, onOpenSolo = { soloGame = it }, onOpenGame = onOpenGame)
                }
                Tab.MUSIC -> MusicScreen(bottomInset = barInset)
                Tab.SETTINGS -> SettingsScreen(bottomInset = barInset, onOpenBlocked = onBlocked, onOpenHelp = onHelp, onOpenAdmin = onAdmin)
                Tab.PROFILE -> ProfileScreen(
                    bottomInset = barInset,
                    onOpenSettings = { tabIndex = Tab.SETTINGS.ordinal },
                )
            }
        }
        if (!inGame) {
            com.chatua.app.ui.support.AnnouncementBanner(Modifier.align(Alignment.BottomCenter).padding(bottom = barInset + 4.dp))
            ChatUaBottomBar(
                selected = tab,
                unread = unread,
                onSelect = { tabIndex = it.ordinal },
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
    }
}
