package com.chatua.app.ui.home

import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import com.chatua.app.ui.game.GameScreen
import com.chatua.app.ui.profile.ProfileScreen
import com.chatua.app.ui.settings.SettingsScreen

/** Главный экран с пятью вкладками и плавающей панелью снизу. */
@Composable
fun HomeScreen(onOpenChat: (Long) -> Unit, onCreate: (Int) -> Unit, onJoin: () -> Unit, onBlocked: () -> Unit, onHelp: () -> Unit = {}, onAdmin: () -> Unit = {}, listVm: ChatListViewModel = viewModel()) {
    var tabIndex by rememberSaveable { mutableIntStateOf(Tab.CHATS.ordinal) }
    val tab = Tab.entries[tabIndex]
    val unread by listVm.totalUnread.collectAsStateWithLifecycle()
    val barInset = 84.dp

    BackHandler(enabled = tab != Tab.CHATS) { tabIndex = Tab.CHATS.ordinal }

    Box(Modifier.fillMaxSize()) {
        Crossfade(targetState = tab, label = "home-tab") { current ->
            when (current) {
                Tab.CHATS -> ChatListScreen(onOpenChat = onOpenChat, onCreate = onCreate, onJoin = onJoin, bottomInset = barInset)
                Tab.CONTACTS -> ContactsScreen(onOpenChat = onOpenChat, bottomInset = barInset)
                // У грі плаваюча панель вкладок схована — гра займає весь екран, вихід через
                // системне «Назад» (GameScreen сам обробляє його через onExit).
                Tab.GAME -> GameScreen(bottomInset = 0.dp, onExit = { tabIndex = Tab.CHATS.ordinal })
                Tab.SETTINGS -> SettingsScreen(bottomInset = barInset, onOpenBlocked = onBlocked, onOpenHelp = onHelp, onOpenAdmin = onAdmin)
                Tab.PROFILE -> ProfileScreen(
                    bottomInset = barInset,
                    onOpenSettings = { tabIndex = Tab.SETTINGS.ordinal },
                )
            }
        }
        if (tab != Tab.GAME) {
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
