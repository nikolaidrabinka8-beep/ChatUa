package com.chatua.app.ui.home

import androidx.annotation.StringRes
import com.chatua.app.R
import androidx.compose.ui.res.stringResource
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chatua.app.ui.theme.LocalChatColors

enum class Tab(@StringRes val labelRes: Int, val icon: ImageVector) {
    CHATS(R.string.tab_chats, Icons.Filled.ChatBubble),
    CONTACTS(R.string.tab_contacts, Icons.Filled.People),
    GAME(R.string.tab_game, Icons.Filled.SportsEsports),
    MUSIC(R.string.tab_music, Icons.Filled.MusicNote),
    SETTINGS(R.string.tab_settings, Icons.Filled.Settings),
    PROFILE(R.string.tab_profile, Icons.Filled.Person),
}

/**
 * Плавающая «капсула»: подпись показывает только выбранная вкладка,
 * остальные — иконки. Так панель занимает меньше места, чем у привычных мессенджеров.
 */
@Composable
fun ChatUaBottomBar(
    selected: Tab,
    unread: Int,
    onSelect: (Tab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalChatColors.current
    Surface(
        modifier = modifier
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 12.dp),
        shape = RoundedCornerShape(30.dp),
        color = colors.card,
        shadowElevation = 10.dp,
        border = BorderStroke(1.dp, colors.meta.copy(alpha = 0.18f)),
    ) {
        Row(
            modifier = Modifier.padding(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Tab.entries.forEach { tab ->
                val isSelected = tab == selected
                val background by animateColorAsState(
                    if (isSelected) colors.badge else Color.Transparent,
                    label = "tab-bg",
                )
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(24.dp))
                        .background(background)
                        .clickable { onSelect(tab) }
                        .padding(horizontal = 14.dp, vertical = 11.dp)
                        .animateContentSize(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BadgedBox(
                        badge = {
                            if (tab == Tab.CHATS && unread > 0) {
                                Badge { Text(if (unread > 99) "99+" else unread.toString()) }
                            }
                        },
                    ) {
                        Icon(
                            tab.icon,
                            contentDescription = stringResource(tab.labelRes),
                            tint = if (isSelected) colors.onBadge else colors.meta,
                        )
                    }
                    if (isSelected) {
                        Spacer(Modifier.width(8.dp))
                        Text(
                            stringResource(tab.labelRes),
                            color = colors.onBadge,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}
