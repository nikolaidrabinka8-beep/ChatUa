package com.chatua.app.ui.game

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.chatua.app.ChatUaApp
import com.chatua.app.R
import com.chatua.app.data.TttState
import com.chatua.app.ui.theme.LocalChatColors
import kotlinx.coroutines.launch

/** Екран партії «Хрестики-нолики»: дошка 3×3, синхронізована через Firestore з другом. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TicTacToeScreen(gameId: String, onExit: () -> Unit) {
    val context = LocalContext.current
    val container = (context.applicationContext as ChatUaApp).container
    val ttt = container.ttt
    val myUid = container.backend.user.collectAsStateWithLifecycle().value?.uid
    val initial: TttState? = null
    val state by remember(gameId) { ttt.observe(gameId) }.collectAsStateWithLifecycle(initialValue = initial)
    val s = state
    val colors = LocalChatColors.current
    val scope = rememberCoroutineScope()

    BackHandler { onExit() }

    Scaffold(
        containerColor = colors.screen,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.ttt_bubble_title), fontWeight = FontWeight.SemiBold) },
                navigationIcon = {
                    IconButton(onClick = onExit) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
                actions = {
                    if (s != null && !s.finished) {
                        IconButton(onClick = { scope.launch { ttt.finish(s); onExit() } }) {
                            Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.ttt_finish))
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = colors.appBar,
                    titleContentColor = colors.onAppBar,
                ),
            )
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            when {
                s == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
                else -> {
                    val mine = myUid != null && myUid == s.p1
                    val oppName = (if (mine) s.p2Name else s.p1Name).ifBlank { "…" }
                    val meName = (if (mine) s.p1Name else s.p2Name).ifBlank { "…" }

                    val myScore = if (mine) s.p1Score else s.p2Score
                    val oppScore = if (mine) s.p2Score else s.p1Score

                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        PlayerTag(meName, "❌".takeIf { mine } ?: "⭕", highlight = s.winner == null && s.turn == myUid)
                        Text("$myScore : $oppScore", color = colors.meta, fontSize = 18.sp, fontWeight = FontWeight.Medium)
                        PlayerTag(oppName, "⭕".takeIf { mine } ?: "❌", highlight = s.winner == null && s.turn != myUid)
                    }

                    Spacer(Modifier.height(18.dp))

                    val status = when {
                        s.finished -> stringResource(R.string.ttt_finished_status)
                        s.winner == "draw" -> stringResource(R.string.ttt_draw)
                        s.winner == myUid -> stringResource(R.string.ttt_you_win)
                        s.winner != null -> stringResource(R.string.ttt_you_lose)
                        s.turn == myUid -> stringResource(R.string.ttt_your_turn)
                        else -> stringResource(R.string.ttt_opponent_turn)
                    }
                    Text(status, fontWeight = FontWeight.Medium, fontSize = 16.sp, color = colors.accentText)

                    Spacer(Modifier.height(18.dp))

                    LazyVerticalGrid(
                        columns = GridCells.Fixed(3),
                        modifier = Modifier.fillMaxWidth().aspectRatio(1f),
                        userScrollEnabled = false,
                    ) {
                        items(9) { i ->
                            val mark = s.board.getOrElse(i) { 0 }
                            val clickable = !s.finished && s.winner == null && s.turn == myUid && mark == 0
                            val won = i in s.winLine
                            Box(
                                Modifier
                                    .padding(4.dp)
                                    .aspectRatio(1f)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(if (won) colors.accentText.copy(alpha = 0.3f) else colors.badge)
                                    .clickable(enabled = clickable) { scope.launch { ttt.move(s, i) } },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    when (mark) {
                                        1 -> "❌"
                                        2 -> "⭕"
                                        else -> ""
                                    },
                                    fontSize = 40.sp,
                                )
                            }
                        }
                    }

                    if (s.winner != null && !s.finished) {
                        Spacer(Modifier.height(18.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Button(onClick = { scope.launch { ttt.restart(s) } }) {
                                Text(stringResource(R.string.ttt_restart))
                            }
                            Button(onClick = { scope.launch { ttt.finish(s); onExit() } }) {
                                Text(stringResource(R.string.ttt_finish))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PlayerTag(name: String, mark: String, highlight: Boolean) {
    val colors = LocalChatColors.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(mark, fontSize = 18.sp)
        Spacer(Modifier.size(6.dp))
        Text(
            name,
            fontSize = 14.sp,
            fontWeight = if (highlight) FontWeight.Bold else FontWeight.Normal,
            color = if (highlight) colors.accentText else colors.meta,
        )
    }
}
