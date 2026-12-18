package com.chatua.app.ui.bots

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chatua.app.ChatUaApp
import com.chatua.app.R
import com.chatua.app.data.BotBackend
import com.chatua.app.ui.theme.LocalChatColors
import kotlinx.coroutines.launch

private data class BfLine(val fromBot: Boolean, val text: String)

/**
 * BotFather у вигляді локального «чату»: команди обробляються прямо в клієнті та пишуть
 * у Firestore (bots/{username}) — окремий сервер для цього не потрібен, він знадобиться лише
 * щоб самі боти могли приймати й надсилати повідомлення через токен.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BotFatherScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val bots = (context.applicationContext as ChatUaApp).container.bots
    val colors = LocalChatColors.current
    val scope = rememberCoroutineScope()
    val lines = remember { mutableStateListOf<BfLine>() }
    var input by remember { mutableStateOf("") }
    val listState = rememberLazyListState()

    LaunchedEffect(Unit) { lines += BfLine(true, context.getString(R.string.bf_welcome)) }
    LaunchedEffect(lines.size) { if (lines.isNotEmpty()) listState.animateScrollToItem(lines.lastIndex) }

    fun say(text: String) { lines += BfLine(true, text) }

    fun handle(raw: String) {
        lines += BfLine(false, raw)
        val parts = raw.trim().split(Regex("\\s+"), limit = 3)
        val cmd = parts.getOrNull(0)?.lowercase().orEmpty()
        scope.launch {
            when {
                cmd == "/start" || cmd == "/help" -> say(context.getString(R.string.bf_help))

                cmd == "/newbot" -> say(context.getString(R.string.bf_newbot_usage))

                cmd == "/create" && parts.size >= 3 -> {
                    val name = parts[1]
                    val username = parts[2].lowercase()
                    when {
                        !BotBackend.validUsername(username) -> say(context.getString(R.string.bf_bad_username))
                        !bots.isUsernameFree(username) -> say(context.getString(R.string.bf_username_taken))
                        else -> bots.createBot(name, username).fold(
                            onSuccess = { token -> say(context.getString(R.string.bf_created, name, username, token)) },
                            onFailure = { say(context.getString(R.string.bf_error, it.message ?: "?")) },
                        )
                    }
                }

                cmd == "/mybots" -> {
                    val mine = bots.myBots()
                    say(
                        if (mine.isEmpty()) context.getString(R.string.bf_no_bots)
                        else mine.joinToString("\n") { "🤖 ${it.name} — @${it.username}" },
                    )
                }

                cmd == "/token" && parts.size >= 2 -> {
                    val username = parts[1].removePrefix("@").lowercase()
                    bots.regenerateToken(username).fold(
                        onSuccess = { token -> say(context.getString(R.string.bf_token, username, token)) },
                        onFailure = { say(context.getString(R.string.bf_not_owner)) },
                    )
                }

                cmd == "/setname" && parts.size >= 3 -> {
                    val username = parts[1].removePrefix("@").lowercase()
                    bots.setName(username, parts[2]).fold(
                        onSuccess = { say(context.getString(R.string.bf_done)) },
                        onFailure = { say(context.getString(R.string.bf_not_owner)) },
                    )
                }

                cmd == "/setabouttext" && parts.size >= 3 -> {
                    val username = parts[1].removePrefix("@").lowercase()
                    bots.setAbout(username, parts[2]).fold(
                        onSuccess = { say(context.getString(R.string.bf_done)) },
                        onFailure = { say(context.getString(R.string.bf_not_owner)) },
                    )
                }

                cmd == "/setdescription" && parts.size >= 3 -> {
                    val username = parts[1].removePrefix("@").lowercase()
                    bots.setDescription(username, parts[2]).fold(
                        onSuccess = { say(context.getString(R.string.bf_done)) },
                        onFailure = { say(context.getString(R.string.bf_not_owner)) },
                    )
                }

                cmd == "/setcommands" && parts.size >= 3 -> {
                    val username = parts[1].removePrefix("@").lowercase()
                    bots.setCommandsText(username, parts[2]).fold(
                        onSuccess = { say(context.getString(R.string.bf_done)) },
                        onFailure = { say(context.getString(R.string.bf_not_owner)) },
                    )
                }

                cmd == "/setinline" && parts.size >= 3 -> {
                    val username = parts[1].removePrefix("@").lowercase()
                    val on = parts[2].trim().lowercase() in listOf("on", "1", "true", "так")
                    bots.setInline(username, on).fold(
                        onSuccess = { say(context.getString(R.string.bf_done)) },
                        onFailure = { say(context.getString(R.string.bf_not_owner)) },
                    )
                }

                cmd == "/deletebot" && parts.size >= 2 -> {
                    val username = parts[1].removePrefix("@").lowercase()
                    bots.deleteBot(username).fold(
                        onSuccess = { say(context.getString(R.string.bf_deleted, username)) },
                        onFailure = { say(context.getString(R.string.bf_not_owner)) },
                    )
                }

                else -> say(context.getString(R.string.bf_unknown))
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("BotFather") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back)) }
                },
            )
        },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().imePadding().navigationBarsPadding()) {
            LazyColumn(
                Modifier.weight(1f).fillMaxWidth(), state = listState,
                contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(lines) { l ->
                    Box(Modifier.fillMaxWidth(), contentAlignment = if (l.fromBot) Alignment.CenterStart else Alignment.CenterEnd) {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = if (l.fromBot) colors.card else colors.accentText.copy(alpha = 0.22f),
                            modifier = Modifier.widthIn(max = 320.dp),
                        ) { Text(l.text, modifier = Modifier.padding(12.dp, 8.dp), fontSize = 15.sp) }
                    }
                }
            }
            Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    input, { input = it },
                    modifier = Modifier.weight(1f),
                    placeholder = { Text(stringResource(R.string.bf_placeholder)) },
                )
                IconButton(enabled = input.isNotBlank(), onClick = {
                    val t = input; input = ""
                    handle(t)
                }) { Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, tint = colors.accentText) }
            }
        }
    }
}
