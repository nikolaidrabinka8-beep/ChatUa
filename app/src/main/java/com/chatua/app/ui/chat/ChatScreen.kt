package com.chatua.app.ui.chat

import com.chatua.app.ui.displayTitle
import android.content.Context
import com.chatua.app.R
import androidx.compose.ui.res.stringResource
import android.widget.Toast
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Done
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.EmojiEmotions
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.chatua.app.data.ChatKind
import com.chatua.app.data.MessageEntity
import com.chatua.app.ui.Avatar
import com.chatua.app.ui.dayOf
import com.chatua.app.ui.formatDayLabel
import com.chatua.app.ui.formatLastSeen
import com.chatua.app.ui.formatMessageTime
import com.chatua.app.ui.theme.EmbroideryBackground
import com.chatua.app.ui.theme.LocalChatColors
import kotlinx.coroutines.launch

/** Строка списка: заголовок дня или сообщение. */
private sealed interface ChatRow {
    val key: String

    data class Day(val epochDay: Long) : ChatRow {
        override val key: String get() = "d$epochDay"
    }

    data class Msg(val message: MessageEntity) : ChatRow {
        override val key: String get() = "m${message.id}"
    }
}

private val emojis = listOf(
    "😀", "😃", "😄", "😁", "😆", "😅", "😂", "🤣", "🙂", "😉", "😊", "😇",
    "😍", "🥰", "😘", "😋", "😎", "🤩", "🥳", "😏", "😒", "😞", "😔", "😢",
    "😭", "😤", "😡", "🤯", "😱", "🤔", "🙄", "😴", "🤗", "👍", "👎", "👏",
    "🙌", "🙏", "💪", "👋", "✌️", "🤝", "❤️", "🧡", "💛", "💚", "💙", "💜",
    "🖤", "💔", "🔥", "✨", "🎉", "🎂", "🎁", "🌹", "☀️", "🌈", "⭐", "🇺🇦",
)

private fun statusLine(context: Context, status: PeerStatus): String {
    val presence = when {
        status.online -> context.getString(R.string.status_online)
        status.lastSeen > 0 -> context.getString(R.string.status_last_seen, formatLastSeen(context, status.lastSeen))
        else -> ""
    }
    val username = status.username?.takeIf { it.isNotBlank() }?.let { "@$it" }
    return listOfNotNull(username, presence.ifEmpty { null }).joinToString(" · ")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(onBack: () -> Unit, vm: ChatViewModel = viewModel()) {
    val chat by vm.chat.collectAsStateWithLifecycle()
    val messages by vm.messages.collectAsStateWithLifecycle()
    val botTyping by vm.isTyping.collectAsStateWithLifecycle()
    val status by vm.peerStatus.collectAsStateWithLifecycle()
    val colors = LocalChatColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var input by rememberSaveable { mutableStateOf("") }
    var replyTo by remember { mutableStateOf<MessageEntity?>(null) }
    var editing by remember { mutableStateOf<MessageEntity?>(null) }
    var showEmoji by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()

    DisposableEffect(Unit) {
        vm.onOpen()
        onDispose { vm.onClose() }
    }

    // Строки идут от новых к старым (список перевёрнут), заголовок дня — над первым сообщением дня.
    val rows = remember(messages) {
        buildList<ChatRow> {
            var lastDay = Long.MIN_VALUE
            for (m in messages) {
                val day = dayOf(m.timestamp)
                if (day != lastDay) {
                    add(ChatRow.Day(day))
                    lastDay = day
                }
                add(ChatRow.Msg(m))
            }
        }.asReversed()
    }

    LaunchedEffect(messages.size) {
        if (rows.isNotEmpty()) listState.animateScrollToItem(0)
    }

    // Сообщаем собеседнику «печатает…» только при наборе нового сообщения.
    LaunchedEffect(input) {
        if (input.isNotBlank() && editing == null) vm.onTyping()
    }

    val current = chat
    val cloud = current?.remoteId != null
    val subtitle = when {
        cloud && status.typing -> context.getString(R.string.status_typing)
        !cloud && botTyping -> context.getString(R.string.status_typing)
        cloud -> statusLine(context, status)
        current?.kind == ChatKind.CHANNEL -> context.getString(R.string.status_channel)
        current?.kind == ChatKind.SAVED -> context.getString(R.string.status_notes)
        else -> context.getString(R.string.status_online)
    }

    Scaffold(
        modifier = Modifier.imePadding(),
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = colors.appBar,
                    titleContentColor = colors.onAppBar,
                    navigationIconContentColor = colors.onAppBar,
                ),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (current != null) {
                            Avatar(current.title, current.id, current.kind, size = 40.dp)
                        }
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(current?.displayTitle().orEmpty(), fontSize = 17.sp, maxLines = 1)
                            if (subtitle.isNotEmpty()) Text(
                                subtitle,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                color = colors.onAppBar.copy(alpha = 0.75f),
                            )
                        }
                    }
                },
            )
        },
        bottomBar = {
            if (current?.kind == ChatKind.CHANNEL) {
                Surface(color = colors.inputBar, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        stringResource(R.string.channel_readonly),
                        color = colors.meta,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(16.dp),
                        fontSize = 14.sp,
                    )
                }
            } else {
                Column {
                    val editTarget = editing
                    val replyTarget = replyTo
                    if (editTarget != null) {
                        ComposerBanner(
                            title = stringResource(R.string.editing),
                            text = editTarget.text,
                            onClose = {
                                editing = null
                                input = ""
                            },
                        )
                    } else if (replyTarget != null) {
                        ComposerBanner(
                            title = stringResource(
                                R.string.reply_to,
                                if (replyTarget.isOutgoing) stringResource(R.string.you) else current?.displayTitle().orEmpty(),
                            ),
                            text = replyTarget.text,
                            onClose = { replyTo = null },
                        )
                    }
                    InputBar(
                        value = input,
                        onValueChange = { input = it },
                        navPadding = !showEmoji,
                        onEmoji = { showEmoji = !showEmoji },
                        onSend = {
                            val target = editing
                            if (target != null) vm.edit(target, input) else vm.send(input, replyTo)
                            input = ""
                            editing = null
                            replyTo = null
                        },
                        onSoon = { Toast.makeText(context, context.getString(R.string.soon), Toast.LENGTH_SHORT).show() },
                    )
                    if (showEmoji) {
                        EmojiPanel(onPick = { input += it })
                    }
                }
            }
        },
    ) { padding ->
        EmbroideryBackground(Modifier.fillMaxSize()) {
            LazyColumn(
                state = listState,
                reverseLayout = true,
                modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(vertical = 8.dp),
            ) {
                items(rows, key = { it.key }) { row ->
                    when (row) {
                        is ChatRow.Day -> DayChip(formatDayLabel(context, row.epochDay))
                        is ChatRow.Msg -> {
                            val message = row.message
                            MessageBubble(
                                message = message,
                                canEdit = message.isOutgoing && current?.kind != ChatKind.CHANNEL,
                                onReply = {
                                    replyTo = message
                                    editing = null
                                },
                                onEdit = {
                                    editing = message
                                    replyTo = null
                                    input = message.text
                                },
                                onDelete = { vm.delete(message) },
                                onQuoteClick = {
                                    val target = message.replyToRemoteId
                                    val index = rows.indexOfFirst {
                                        it is ChatRow.Msg && it.message.remoteId == target
                                    }
                                    if (target != null && index >= 0) {
                                        scope.launch { listState.animateScrollToItem(index) }
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DayChip(label: String) {
    Box(Modifier.fillMaxWidth().padding(vertical = 6.dp), contentAlignment = Alignment.Center) {
        Surface(shape = RoundedCornerShape(50), color = Color.Black.copy(alpha = 0.28f)) {
            Text(
                label,
                color = Color.White,
                fontSize = 12.sp,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MessageBubble(
    message: MessageEntity,
    canEdit: Boolean,
    onReply: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onQuoteClick: () -> Unit,
) {
    val colors = LocalChatColors.current
    val clipboard = LocalClipboardManager.current
    var menu by remember { mutableStateOf(false) }

    val shape = if (message.isOutgoing) {
        RoundedCornerShape(16.dp, 16.dp, 4.dp, 16.dp)
    } else {
        RoundedCornerShape(16.dp, 16.dp, 16.dp, 4.dp)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 2.dp),
        horizontalArrangement = if (message.isOutgoing) Arrangement.End else Arrangement.Start,
    ) {
        Box {
            val bubbleBrush = if (message.isOutgoing) {
                Brush.linearGradient(listOf(colors.outgoing, colors.outgoingEnd))
            } else {
                Brush.linearGradient(listOf(colors.incoming, colors.incoming))
            }
            val textColor = if (message.isOutgoing) colors.onOutgoing else colors.onIncoming
            val quoteColor = if (message.isOutgoing) colors.onOutgoing else colors.accentText
            val timeColor = if (message.isOutgoing) colors.onOutgoing.copy(alpha = 0.65f) else colors.meta
            Surface(
                shape = shape,
                color = Color.Transparent,
                shadowElevation = 1.dp,
                modifier = Modifier
                    .widthIn(max = 300.dp)
                    .background(bubbleBrush, shape)
                    .combinedClickable(onClick = {}, onLongClick = { menu = true }),
            ) {
                Column(Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
                    val quote = message.replyText
                    if (quote != null) {
                        Row(
                            Modifier
                                .padding(bottom = 4.dp)
                                .height(IntrinsicSize.Min)
                                .clickable(onClick = onQuoteClick)
                        ) {
                            Box(
                                Modifier
                                    .width(3.dp)
                                    .fillMaxHeight()
                                    .background(quoteColor, RoundedCornerShape(2.dp))
                            )
                            Column(Modifier.padding(start = 6.dp)) {
                                Text(
                                    message.replyAuthor.orEmpty(),
                                    color = quoteColor,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                )
                                Text(
                                    quote,
                                    fontSize = 13.sp,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    color = textColor.copy(alpha = 0.8f),
                                )
                            }
                        }
                    }
                    Text(
                        text = message.text,
                        fontSize = 16.sp,
                        color = textColor,
                    )
                    Row(
                        modifier = Modifier.align(Alignment.End),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = (if (message.edited) stringResource(R.string.edited_prefix) else "") + formatMessageTime(message.timestamp),
                            fontSize = 11.sp,
                            color = timeColor,
                        )
                        if (message.isOutgoing) {
                            Icon(
                                imageVector = if (message.isRead) Icons.Filled.DoneAll else Icons.Filled.Done,
                                contentDescription = null,
                                tint = colors.tick,
                                modifier = Modifier
                                    .padding(start = 3.dp)
                                    .width(15.dp),
                            )
                        }
                    }
                }
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.menu_reply)) },
                    onClick = {
                        onReply()
                        menu = false
                    },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.menu_copy)) },
                    onClick = {
                        clipboard.setText(AnnotatedString(message.text))
                        menu = false
                    },
                )
                if (canEdit) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.menu_edit)) },
                        onClick = {
                            onEdit()
                            menu = false
                        },
                    )
                }
                // Чужие сообщения в облачном чате удалить нельзя (правила Firestore).
                if (message.isOutgoing || message.remoteId == null) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.menu_delete)) },
                        onClick = {
                            onDelete()
                            menu = false
                        },
                    )
                }
            }
        }
    }
}

/** Плашка над полем ввода: «Ответ: …» или «Редактирование». */
@Composable
private fun ComposerBanner(title: String, text: String, onClose: () -> Unit) {
    val colors = LocalChatColors.current
    Surface(color = colors.inputBar, modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.padding(start = 16.dp, end = 4.dp, top = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .width(3.dp)
                    .height(34.dp)
                    .background(colors.accentText, RoundedCornerShape(2.dp))
            )
            Column(Modifier.weight(1f).padding(start = 8.dp)) {
                Text(title, color = colors.accentText, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1)
                Text(text, color = colors.meta, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            IconButton(onClick = onClose) {
                Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.cancel), tint = colors.meta)
            }
        }
    }
}

@Composable
private fun EmojiPanel(onPick: (String) -> Unit) {
    val colors = LocalChatColors.current
    Surface(color = colors.inputBar, modifier = Modifier.fillMaxWidth()) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(8),
            modifier = Modifier
                .navigationBarsPadding()
                .height(220.dp),
        ) {
            gridItems(emojis) { emoji ->
                Box(
                    Modifier
                        .clickable { onPick(emoji) }
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(emoji, fontSize = 24.sp)
                }
            }
        }
    }
}

@Composable
private fun InputBar(
    value: String,
    onValueChange: (String) -> Unit,
    navPadding: Boolean,
    onEmoji: () -> Unit,
    onSend: () -> Unit,
    onSoon: () -> Unit,
) {
    val colors = LocalChatColors.current
    Surface(color = colors.inputBar, modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .then(if (navPadding) Modifier.navigationBarsPadding() else Modifier)
                .padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onEmoji) {
                Icon(Icons.Filled.EmojiEmotions, contentDescription = stringResource(R.string.emoji), tint = colors.meta)
            }
            TextField(
                value = value,
                onValueChange = onValueChange,
                modifier = Modifier.weight(1f),
                placeholder = { Text(stringResource(R.string.message_hint), color = colors.meta) },
                maxLines = 5,
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                ),
            )
            IconButton(onClick = onSoon) {
                Icon(Icons.Filled.AttachFile, contentDescription = stringResource(R.string.attach), tint = colors.meta)
            }
            if (value.isNotBlank()) {
                IconButton(onClick = onSend) {
                    Icon(
                        Icons.AutoMirrored.Filled.Send,
                        contentDescription = stringResource(R.string.send),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            } else {
                IconButton(onClick = onSoon) {
                    Icon(Icons.Filled.Mic, contentDescription = stringResource(R.string.voice), tint = colors.meta)
                }
            }
        }
    }
}
