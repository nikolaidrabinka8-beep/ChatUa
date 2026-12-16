package com.chatua.app.ui.chatlist

import com.chatua.app.ui.displayTitle
import com.chatua.app.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.chatua.app.data.ChatKind
import com.chatua.app.data.ChatEntity
import com.chatua.app.ui.Avatar
import com.chatua.app.ui.formatListTime
import com.chatua.app.ui.theme.LocalChatColors

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun ChatListScreen(
    onOpenChat: (Long) -> Unit,
    onCreate: (Int) -> Unit = {},
    onJoin: () -> Unit = {},
    bottomInset: Dp = 0.dp,
    vm: ChatListViewModel = viewModel(),
) {
    val chats by vm.chats.collectAsStateWithLifecycle()
    val query by vm.query.collectAsStateWithLifecycle()
    val syncError by vm.syncError.collectAsStateWithLifecycle()
    val colors = LocalChatColors.current
    val muted by vm.muted.collectAsStateWithLifecycle()
    val archived by vm.archived.collectAsStateWithLifecycle()
    val folders by vm.folders.collectAsStateWithLifecycle()
    val drafts by vm.drafts.collectAsStateWithLifecycle()
    val hits by vm.hits.collectAsStateWithLifecycle()
    val filter by vm.filter.collectAsStateWithLifecycle()
    var folderDialog by remember { mutableStateOf(false) }
    var rulesFor by remember { mutableStateOf<Long?>(null) }
    var folderPickFor by remember { mutableStateOf<ChatEntity?>(null) }

    var searching by remember { mutableStateOf(false) }
    var showNewChat by remember { mutableStateOf(false) }
    var showMenu by remember { mutableStateOf(false) }
    val context = androidx.compose.ui.platform.LocalContext.current
    var menuChatId by remember { mutableStateOf<Long?>(null) }

    val barColors = TopAppBarDefaults.topAppBarColors(
        containerColor = colors.appBar,
        titleContentColor = colors.onAppBar,
        navigationIconContentColor = colors.onAppBar,
        actionIconContentColor = colors.onAppBar,
    )

    Scaffold(
        topBar = {
            TopAppBar(
                colors = barColors,
                title = {
                    if (searching) {
                        TextField(
                            value = query,
                            onValueChange = { vm.query.value = it },
                            singleLine = true,
                            placeholder = { Text(stringResource(R.string.search), color = colors.onAppBar.copy(alpha = 0.6f)) },
                            colors = TextFieldDefaults.colors(
                                focusedContainerColor = Color.Transparent,
                                unfocusedContainerColor = Color.Transparent,
                                focusedIndicatorColor = Color.Transparent,
                                unfocusedIndicatorColor = Color.Transparent,
                                focusedTextColor = colors.onAppBar,
                                unfocusedTextColor = colors.onAppBar,
                                cursorColor = colors.onAppBar,
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    } else {
                        Text("ChatUa", fontWeight = FontWeight.SemiBold)
                    }
                },
                actions = {
                    IconButton(onClick = {
                        if (searching) vm.query.value = ""
                        searching = !searching
                    }) {
                        Icon(
                            if (searching) Icons.Filled.Close else Icons.Filled.Search,
                            contentDescription = stringResource(R.string.search),
                        )
                    }
                },
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { if (vm.isCloud) showMenu = true else showNewChat = true },
                containerColor = colors.badge,
                contentColor = colors.onBadge,
                shape = RoundedCornerShape(percent = 32),
                modifier = Modifier.padding(bottom = bottomInset),
            ) {
                Icon(Icons.Filled.Edit, contentDescription = stringResource(R.string.new_chat))
            }
        },
    ) { padding ->
      Column(Modifier.fillMaxSize().padding(padding)) {
        FilterRow(
            filter = filter,
            folders = folders,
            archivedCount = archived.size,
            onSelect = { vm.filter.value = it },
            onAdd = { folderDialog = true },
            onDeleteFolder = { vm.deleteFolder(it) },
            onEditRules = { rulesFor = it },
        )
        Box(Modifier.weight(1f)) {
        if (chats.isEmpty() && hits.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = when {
                        syncError != null -> syncError.orEmpty()
                        query.isNotBlank() -> stringResource(R.string.empty_not_found)
                        vm.isCloud -> stringResource(R.string.empty_chats_cloud)
                        else -> stringResource(R.string.empty_chats_demo)
                    },
                    color = colors.meta,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(32.dp),
                )
            }
        } else {
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = bottomInset + 72.dp),
            ) {
                items(chats, key = { it.id }) { chat ->
                    Box(Modifier.animateItem()) {
                        ChatRow(
                            chat = chat,
                            isMuted = chat.id in muted,
                            draft = drafts[chat.id].orEmpty(),
                            onClick = { onOpenChat(chat.id) },
                            onLongClick = { menuChatId = chat.id },
                        )
                        DropdownMenu(
                            expanded = menuChatId == chat.id,
                            onDismissRequest = { menuChatId = null },
                        ) {
                            DropdownMenuItem(
                                text = { Text(stringResource(if (chat.id in muted) R.string.org_unmute else R.string.org_mute)) },
                                onClick = { vm.toggleMute(chat); menuChatId = null },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(if (chat.id in archived) R.string.org_unarchive else R.string.org_archive_chat)) },
                                onClick = { vm.toggleArchive(chat); menuChatId = null },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.org_folder_add)) },
                                onClick = { folderPickFor = chat; menuChatId = null },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(if (chat.isPinned) R.string.unpin else R.string.pin)) },
                                onClick = {
                                    vm.setPinned(chat, !chat.isPinned)
                                    menuChatId = null
                                },
                            )
                            if (!vm.isCloud) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.delete_chat)) },
                                    onClick = {
                                        vm.delete(chat)
                                        menuChatId = null
                                    },
                                )
                            }
                        }
                    }
                    HorizontalDivider(
                        modifier = Modifier.padding(start = 78.dp),
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f),
                    )
                }
                if (hits.isNotEmpty() && query.isNotBlank()) {
                    item(key = "hits_header") {
                        Text(
                            stringResource(R.string.srch_messages),
                            color = colors.accentText,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(start = 16.dp, top = 14.dp, bottom = 4.dp),
                        )
                    }
                    items(hits, key = { "hit_" + it.message.id }) { hit ->
                        Column(
                            Modifier.fillMaxWidth()
                                .clickable { vm.jumpTo(hit.message.id); onOpenChat(hit.chat.id) }
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                        ) {
                            Text(hit.chat.title, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, maxLines = 1)
                            val plain = com.chatua.app.text.Markup.strip(hit.message.text).replace('\n', ' ')
                            val at = plain.indexOf(query.trim(), ignoreCase = true).coerceAtLeast(0)
                            val from = (at - 25).coerceAtLeast(0)
                            Text(
                                (if (from > 0) "…" else "") + plain.drop(from).take(90),
                                color = colors.meta,
                                fontSize = 14.sp,
                                maxLines = 2,
                            )
                        }
                    }
                }
            }
        }
        }
      }
    }

    if (folderDialog) NewFolderDialog(onDismiss = { folderDialog = false }, onCreate = { n, r -> vm.addFolder(n, r); folderDialog = false })
    rulesFor?.let { fid ->
        val cur = folders.firstOrNull { it.id == fid }?.rules ?: 0
        RulesDialog(cur, onDismiss = { rulesFor = null }, onSave = { vm.setFolderRules(fid, it); rulesFor = null })
    }
    folderPickFor?.let { target ->
        FolderPickDialog(chat = target, folders = folders, onToggle = { f, inside -> vm.setInFolder(f, target, inside) }, onDismiss = { folderPickFor = null })
    }

    if (showMenu) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { showMenu = false },
            title = { Text(stringResource(R.string.new_chat)) },
            text = {
                Column {
                    TextButton(onClick = { showMenu = false; showNewChat = true }) { Text(stringResource(R.string.new_chat)) }
                    TextButton(onClick = { showMenu = false; onCreate(ChatKind.GROUP) }) { Text(stringResource(R.string.new_group)) }
                    TextButton(onClick = { showMenu = false; onCreate(ChatKind.BROADCAST) }) { Text(stringResource(R.string.new_channel)) }
                    TextButton(onClick = { showMenu = false; onJoin() }) { Text(stringResource(R.string.join_by_link)) }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { showMenu = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    if (showNewChat) NewChatHost(vm = vm, onClose = { showNewChat = false })
}

/** Диалог «новый чат» с поиском по @username / email; общий для вкладок «Чаты» и «Контакты». */
@Composable
fun NewChatHost(vm: ChatListViewModel, onClose: () -> Unit) {
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    NewChatDialog(
        cloud = vm.isCloud,
        busy = busy,
        error = error,
        onDismiss = onClose,
        onCreate = { input ->
            busy = true
            error = null
            vm.createChat(input) { problem ->
                busy = false
                error = problem
                if (problem == null) onClose()
            }
        },
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ChatRow(chat: ChatEntity, isMuted: Boolean, draft: String, onClick: () -> Unit, onLongClick: () -> Unit) {
    val colors = LocalChatColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Avatar(title = chat.title, seed = chat.id, kind = chat.kind, uid = chat.peerUid)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = chat.displayTitle(),
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    fontWeight = if (chat.unread > 0) FontWeight.Bold else FontWeight.SemiBold,
                    fontSize = 16.5.sp,
                )
                if (isMuted) {
                    Icon(
                        Icons.AutoMirrored.Filled.VolumeOff,
                        contentDescription = null,
                        tint = colors.meta,
                        modifier = Modifier.padding(horizontal = 4.dp).size(15.dp),
                    )
                }
                Text(
                    text = formatListTime(chat.lastTimestamp),
                    color = if (chat.unread > 0) colors.accentText else colors.meta,
                    fontSize = 12.sp,
                )
            }
            Spacer(Modifier.padding(top = 2.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (draft.isNotBlank()) {
                    Text(
                        text = stringResource(R.string.org_draft) + ": ",
                        color = Color(0xFFE5484D),
                        fontSize = 14.sp,
                    )
                }
                Text(
                    text = if (draft.isNotBlank()) com.chatua.app.text.Markup.strip(draft)
                    else com.chatua.app.text.Markup.strip(chat.lastMessage).ifEmpty { stringResource(R.string.no_messages) },
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = if (chat.unread > 0) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f) else colors.meta,
                    fontSize = 14.sp,
                )
                if (chat.unread > 0) {
                    Box(
                        modifier = Modifier
                            .padding(start = 6.dp)
                            .defaultMinSize(minWidth = 22.dp)
                            .background(if (isMuted) androidx.compose.ui.graphics.Brush.linearGradient(listOf(colors.meta, colors.meta)) else androidx.compose.ui.graphics.Brush.linearGradient(listOf(colors.badge, colors.outgoingEnd)), RoundedCornerShape(50))
                            .padding(horizontal = 7.dp, vertical = 2.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = chat.unread.toString(),
                            color = colors.onBadge,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                } else if (chat.isPinned) {
                    Icon(
                        Icons.Filled.PushPin,
                        contentDescription = stringResource(R.string.pinned),
                        tint = colors.meta,
                        modifier = Modifier.padding(start = 4.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun NewChatDialog(
    cloud: Boolean,
    busy: Boolean,
    error: String?,
    onDismiss: () -> Unit,
    onCreate: (String) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.new_chat)) },
        text = {
            Column {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    singleLine = true,
                    label = { Text(stringResource(if (cloud) R.string.new_chat_cloud_label else R.string.new_chat_demo_label)) },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Text
                    ),
                )
                if (error != null) {
                    Text(
                        error,
                        color = MaterialTheme.colorScheme.error,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onCreate(name) }, enabled = name.isNotBlank() && !busy) {
                Text(stringResource(if (busy) R.string.searching else if (cloud) R.string.start_chat else R.string.create))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FilterRow(
    filter: Long,
    folders: List<com.chatua.app.data.Folder>,
    archivedCount: Int,
    onSelect: (Long) -> Unit,
    onAdd: () -> Unit,
    onDeleteFolder: (Long) -> Unit,
    onEditRules: (Long) -> Unit,
) {
    val colors = LocalChatColors.current
    var menuFor by remember { mutableStateOf<Long?>(null) }
    Row(
        Modifier.fillMaxWidth().horizontalScroll(androidx.compose.foundation.rememberScrollState()).padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        @Composable
        fun Chip(id: Long, label: String, deletable: Boolean = false) {
            val sel = filter == id
            Box {
                Box(
                    Modifier.padding(end = 6.dp).clip(RoundedCornerShape(50))
                        .background(if (sel) colors.accentText.copy(alpha = 0.2f) else colors.card)
                        .combinedClickable(onClick = { onSelect(id) }, onLongClick = { if (deletable) menuFor = id })
                        .padding(horizontal = 14.dp, vertical = 7.dp),
                ) {
                    Text(label, color = if (sel) colors.accentText else colors.meta, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                }
                DropdownMenu(expanded = menuFor == id, onDismissRequest = { menuFor = null }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.fr_rules)) },
                        onClick = { menuFor = null; onEditRules(id) },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.org_folder_delete)) },
                        onClick = { menuFor = null; onDeleteFolder(id) },
                    )
                }
            }
        }
        Chip(0L, stringResource(R.string.org_all))
        folders.forEach { Chip(it.id, it.name, deletable = true) }
        if (archivedCount > 0 || filter == -1L) Chip(-1L, stringResource(R.string.org_archive) + if (archivedCount > 0) " $archivedCount" else "")
        Box(
            Modifier.clip(RoundedCornerShape(50)).background(colors.card).clickable(onClick = onAdd).padding(horizontal = 14.dp, vertical = 7.dp),
        ) { Text("+", color = colors.accentText, fontSize = 15.sp, fontWeight = FontWeight.Bold) }
    }
}

@Composable
private fun RuleChecks(rules: Int, onChange: (Int) -> Unit) {
    @Composable
    fun Row2(bit: Int, label: Int) {
        Row(Modifier.fillMaxWidth().clickable { onChange(rules xor bit) }, verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.material3.Checkbox(checked = (rules and bit) != 0, onCheckedChange = { onChange(rules xor bit) })
            Text(stringResource(label))
        }
    }
    Row2(com.chatua.app.data.Folder.RULE_CONTACTS, R.string.fr_contacts)
    Row2(com.chatua.app.data.Folder.RULE_GROUPS, R.string.fr_groups)
    Row2(com.chatua.app.data.Folder.RULE_CHANNELS, R.string.fr_channels)
    Row2(com.chatua.app.data.Folder.RULE_UNREAD, R.string.fr_unread)
}

@Composable
private fun RulesDialog(rules: Int, onDismiss: () -> Unit, onSave: (Int) -> Unit) {
    var r by remember { mutableStateOf(rules) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.fr_rules)) },
        text = { Column { Text(stringResource(R.string.fr_hint)); RuleChecks(r) { r = it } } },
        confirmButton = { TextButton(onClick = { onSave(r) }) { Text("OK") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun NewFolderDialog(onDismiss: () -> Unit, onCreate: (String, Int) -> Unit) {
    var name by remember { mutableStateOf("") }
    var rules by remember { mutableStateOf(0) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.org_folder_new)) },
        text = {
            Column {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(24) },
                    singleLine = true,
                    label = { Text(stringResource(R.string.org_folder_name)) },
                )
                Text(stringResource(R.string.fr_hint), modifier = Modifier.padding(top = 12.dp))
                RuleChecks(rules) { rules = it }
            }
        },
        confirmButton = { TextButton(onClick = { onCreate(name, rules) }, enabled = name.isNotBlank()) { Text(stringResource(R.string.create)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun FolderPickDialog(
    chat: ChatEntity,
    folders: List<com.chatua.app.data.Folder>,
    onToggle: (Long, Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.org_folder_add)) },
        text = {
            Column {
                if (folders.isEmpty()) Text(stringResource(R.string.org_folder_none))
                folders.forEach { f ->
                    val inside = chat.id in f.chatIds
                    Row(
                        Modifier.fillMaxWidth().clickable { onToggle(f.id, !inside) },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        androidx.compose.material3.Checkbox(checked = inside, onCheckedChange = { onToggle(f.id, it) })
                        Text(f.name)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("OK") } },
    )
}
