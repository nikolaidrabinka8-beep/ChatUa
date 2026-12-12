package com.chatua.app.ui.group

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.chatua.app.R
import com.chatua.app.data.AvatarStore
import com.chatua.app.data.ChatKind
import com.chatua.app.ui.Avatar
import com.chatua.app.ui.theme.LocalChatColors
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Новая группа или канал: фото, название, описание (канал) и выбор участников. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreateGroupScreen(
    onBack: () -> Unit,
    onCreated: (Long) -> Unit,
    vm: CreateGroupViewModel = viewModel(),
) {
    val colors = LocalChatColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val contacts by vm.contacts.collectAsStateWithLifecycle()
    val selected by vm.selected.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val channel = vm.kind == ChatKind.BROADCAST

    var title by rememberSaveable { mutableStateOf("") }
    var description by rememberSaveable { mutableStateOf("") }
    var query by rememberSaveable { mutableStateOf("") }
    var photo by remember { mutableStateOf<Uri?>(null) }
    var ttl by remember { mutableStateOf(0) }
    var ttlDialog by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { photo = it }
    val preview = remember(photo) {
        photo?.let { AvatarStore.process(context, it) }?.let { android.graphics.BitmapFactory.decodeByteArray(it, 0, it.size) }
    }

    val submit = {
        error = null
        vm.create(title, description, photo, ttl) { remoteId, problem ->
            if (problem != null || remoteId == null) {
                error = problem
            } else {
                scope.launch {
                    val id = withTimeoutOrNull(10_000) { vm.localIdFor(remoteId) }
                    if (id != null) onCreated(id) else onBack()
                }
            }
        }
    }

    Scaffold(
        modifier = Modifier.imePadding(),
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = colors.appBar,
                    titleContentColor = colors.onAppBar,
                    navigationIconContentColor = colors.onAppBar,
                    actionIconContentColor = colors.onAppBar,
                ),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
                title = { Text(stringResource(if (channel) R.string.new_channel else R.string.new_group)) },
                actions = {
                    if (busy) {
                        CircularProgressIndicator(Modifier.padding(end = 16.dp).size(24.dp), strokeWidth = 2.dp)
                    } else {
                        IconButton(onClick = submit, enabled = title.isNotBlank()) {
                            Icon(Icons.Filled.Check, contentDescription = stringResource(R.string.create))
                        }
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(Modifier.padding(padding).fillMaxSize()) {
            item {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .size(68.dp)
                            .clip(RoundedCornerShape(percent = 32))
                            .background(colors.badge)
                            .clickable { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (preview != null) {
                            Image(preview.asImageBitmap(), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                        } else {
                            Icon(Icons.Filled.CameraAlt, null, tint = colors.onBadge, modifier = Modifier.size(30.dp))
                        }
                    }
                    Spacer(Modifier.width(14.dp))
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it.take(64) },
                        label = { Text(stringResource(if (channel) R.string.channel_name else R.string.group_name)) },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            item {
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it.take(255) },
                    label = { Text(stringResource(R.string.channel_desc_hint)) },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                )
                Row(
                    Modifier.fillMaxWidth().clickable { ttlDialog = true }.padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(stringResource(R.string.ttl_row), modifier = Modifier.weight(1f), fontSize = 16.sp)
                    Text(com.chatua.app.data.Ttl.label(context, ttl), color = colors.accentText, fontSize = 14.sp)
                }
                if (ttlDialog) {
                    com.chatua.app.ui.TtlDialog(ttl, { ttl = it; ttlDialog = false }, { ttlDialog = false })
                }
                error?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, fontSize = 13.sp, modifier = Modifier.padding(16.dp, 8.dp))
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    stringResource(R.string.add_members) + if (selected.isNotEmpty()) " · " + stringResource(R.string.members_selected, selected.size) else "",
                    color = colors.accentText,
                    fontWeight = FontWeight.Medium,
                    fontSize = 14.sp,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
                Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        label = { Text(stringResource(R.string.find_by_username)) },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        enabled = query.isNotBlank(),
                        onClick = {
                            vm.addByQuery(query) { problem ->
                                error = problem
                                if (problem == null) query = ""
                            }
                        },
                    ) { Text(stringResource(R.string.add_btn)) }
                }
                // Люди, добавленные вручную, которых нет среди контактов.
                selected.values.filter { u -> contacts.none { it.peerUid == u.uid } }.forEach { user ->
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Avatar(user.name, user.uid.hashCode().toLong(), ChatKind.CONTACT, size = 40.dp, uid = user.uid)
                        Spacer(Modifier.width(12.dp))
                        Text(user.name + if (user.username.isNotEmpty()) "  @${user.username}" else "", modifier = Modifier.weight(1f))
                        Checkbox(checked = true, onCheckedChange = { vm.selected.value = vm.selected.value - user.uid })
                    }
                }
                if (contacts.isNotEmpty()) {
                    Text(
                        stringResource(R.string.contacts_section),
                        color = colors.accentText,
                        fontWeight = FontWeight.Medium,
                        fontSize = 14.sp,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                }
            }
            items(contacts, key = { it.id }) { chat ->
                val checked = selected.containsKey(chat.peerUid)
                Row(
                    Modifier.fillMaxWidth().clickable { vm.toggle(chat) }.padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Avatar(chat.title, chat.id, chat.kind, size = 44.dp, uid = chat.peerUid)
                    Spacer(Modifier.width(12.dp))
                    Text(chat.title, modifier = Modifier.weight(1f), fontSize = 16.sp)
                    Checkbox(checked = checked, onCheckedChange = { vm.toggle(chat) })
                }
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}
