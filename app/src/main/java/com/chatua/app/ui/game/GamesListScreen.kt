package com.chatua.app.ui.game

import com.chatua.app.R
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chatua.app.ChatUaApp
import com.chatua.app.ui.theme.LocalChatColors

private enum class GameKind { SOLO, CHALLENGE }
private data class GameEntry(val emoji: String, val titleRes: Int, val subtitleRes: Int, val kind: GameKind, val soloKey: String? = null)

private val GAMES = listOf(
    GameEntry("\uD83C\uDF84", R.string.yolka_game_name, R.string.yolka_game_subtitle, GameKind.SOLO, "yolka"),
    GameEntry("\u2B55", R.string.ttt_game_name, R.string.ttt_game_subtitle, GameKind.CHALLENGE),
    GameEntry("\uD83D\uDC20", R.string.aqua_game_name, R.string.aqua_game_subtitle, GameKind.SOLO, "aquarium"),
)

/**
 * Список доступних міні-ігор. Натискання на вкладку «Гра» відкриває цей список:
 * «Ялинка» й «Акваріум» відкриваються одразу, а «Хрестики-нолики» спершу просить
 * обрати друга, якого викликати на партію.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GamesListScreen(bottomInset: Dp, onOpenSolo: (String) -> Unit, onOpenGame: (String) -> Unit) {
    val colors = LocalChatColors.current
    val context = LocalContext.current
    val ttt = (context.applicationContext as ChatUaApp).container.ttt
    var showInvite by remember { mutableStateOf(false) }
    if (showInvite) {
        TicTacToeInviteDialog(
            ttt = ttt,
            onDismiss = { showInvite = false },
            onOpenGame = { id -> showInvite = false; onOpenGame(id) },
        )
    }
    Scaffold(
        containerColor = colors.screen,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.games_title), fontWeight = FontWeight.SemiBold) },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = colors.appBar,
                    titleContentColor = colors.onAppBar,
                ),
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(bottom = bottomInset + 16.dp, top = 8.dp),
        ) {
            items(GAMES) { game ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            when (game.kind) {
                                GameKind.SOLO -> onOpenSolo(game.soloKey ?: return@clickable)
                                GameKind.CHALLENGE -> showInvite = true
                            }
                        }
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier
                            .size(50.dp)
                            .clip(RoundedCornerShape(percent = 32))
                            .background(colors.badge),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(game.emoji, fontSize = 24.sp)
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(game.titleRes), fontWeight = FontWeight.Medium, fontSize = 16.sp)
                        Text(stringResource(game.subtitleRes), color = colors.meta, fontSize = 13.sp)
                    }
                    Icon(
                        Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        tint = colors.meta,
                    )
                }
            }
        }
    }
}
