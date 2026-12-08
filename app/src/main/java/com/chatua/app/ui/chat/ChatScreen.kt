package com.chatua.app.ui.chat

import android.widget.Toast
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AttachFile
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.chatua.app.data.ChatKind
import com.chatua.app.data.MessageEntity
import com.chatua.app.ui.Avatar
import com.chatua.app.ui.formatMessageTime
import com.chatua.app.ui.theme.LocalChatColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(onBack: () -> Unit, vm: ChatViewModel = viewModel()) {
    val chat by vm.chat.collectAsStateWithLifecycle()
    val messages by vm.messages.collectAsStateWithLifecycle()
    val typing by vm.isTyping.collectAsStateWithLifecycle()
    val colors = LocalChatColors.current
    val context = LocalContext.current

    var input by rememberSaveable { mutableStateOf("") }
    val listState = rememberLazyListState()

    DisposableEffect(Unit) {
        vm.onOpen()
        onDispose { vm.onClose() }
    }

    // Список перевёрнут: индекс 0 — самое новое сообщение.
    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) listState.animateScrollToItem(0)
    }

    val current = chat
    val subtitle = when {
        typing -> "печатает…"
        current?.remoteId != null -> ""
        current?.kind == ChatKind.CHANNEL -> "канал"
        current?.kind == ChatKind.SAVED -> "заметки"
        else -> "в сети"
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
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад")
                    }
                },
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (current != null) {
                            Avatar(current.title, current.id, current.kind, size = 40.dp)
                        }
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(current?.title.orEmpty(), fontSize = 17.sp, maxLines = 1)
                            if (subtitle.isNotEmpty()) Text(
                                subtitle,
                                fontSize = 12.sp,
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
                        "Писать в канале могут только администраторы",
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
                InputBar(
                    value = input,
                    onValueChange = { input = it },
                    onSend = {
                        vm.send(input)
                        input = ""
                    },
                    onSoon = { Toast.makeText(context, "Скоро будет доступно", Toast.LENGTH_SHORT).show() },
                )
            }
        },
    ) { padding ->
        Box(
            Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(listOf(colors.chatBgTop, colors.chatBgBottom)))
                .padding(padding)
        ) {
            LazyColumn(
                state = listState,
                reverseLayout = true,
                modifier = Modifier.fillMaxSize(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 8.dp),
            ) {
                items(messages.asReversed(), key = { it.id }) { message ->
                    MessageBubble(message = message, onDelete = { vm.delete(message) })
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MessageBubble(message: MessageEntity, onDelete: () -> Unit) {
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
            Surface(
                shape = shape,
                color = if (message.isOutgoing) colors.outgoing else colors.incoming,
                shadowElevation = 1.dp,
                modifier = Modifier
                    .widthIn(max = 300.dp)
                    .combinedClickable(onClick = {}, onLongClick = { menu = true }),
            ) {
                Column(Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
                    Text(
                        text = message.text,
                        fontSize = 16.sp,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Row(
                        modifier = Modifier.align(Alignment.End),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = formatMessageTime(message.timestamp),
                            fontSize = 11.sp,
                            color = colors.meta,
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
                    text = { Text("Копировать") },
                    onClick = {
                        clipboard.setText(AnnotatedString(message.text))
                        menu = false
                    },
                )
                // Чужие сообщения в облачном чате удалить нельзя (правила Firestore).
                if (message.isOutgoing || message.remoteId == null) {
                    DropdownMenuItem(
                        text = { Text("Удалить") },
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

@Composable
private fun InputBar(
    value: String,
    onValueChange: (String) -> Unit,
    onSend: () -> Unit,
    onSoon: () -> Unit,
) {
    val colors = LocalChatColors.current
    Surface(color = colors.inputBar, modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .navigationBarsPadding()
                .padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onSoon) {
                Icon(Icons.Filled.EmojiEmotions, contentDescription = "Эмодзи", tint = colors.meta)
            }
            TextField(
                value = value,
                onValueChange = onValueChange,
                modifier = Modifier.weight(1f),
                placeholder = { Text("Сообщение", color = colors.meta) },
                maxLines = 5,
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                ),
            )
            IconButton(onClick = onSoon) {
                Icon(Icons.Filled.AttachFile, contentDescription = "Прикрепить", tint = colors.meta)
            }
            if (value.isNotBlank()) {
                IconButton(onClick = onSend) {
                    Icon(
                        Icons.AutoMirrored.Filled.Send,
                        contentDescription = "Отправить",
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            } else {
                IconButton(onClick = onSoon) {
                    Icon(Icons.Filled.Mic, contentDescription = "Голосовое", tint = colors.meta)
                }
            }
        }
    }
}
