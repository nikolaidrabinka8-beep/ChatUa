package com.chatua.app.ui.group

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.chatua.app.R
import com.chatua.app.data.AvatarStore
import com.chatua.app.data.ChatEntity
import com.chatua.app.data.ChatKind
import com.chatua.app.data.GroupMember
import com.chatua.app.data.MemberPerms
import com.chatua.app.data.Rights
import com.chatua.app.data.can
import com.chatua.app.data.canInvite
import com.chatua.app.data.isAdmin
import com.chatua.app.data.isOwner
import com.chatua.app.ui.Avatar
import com.chatua.app.ui.theme.EmbroideryBackground
import com.chatua.app.ui.theme.LocalChatColors

private sealed interface Dlg {
    data object None : Dlg
    data object Edit : Dlg
    data object Add : Dlg
    data object PhotoMenu : Dlg
    data object PublicName : Dlg
    data object Ttl : Dlg
    data object Leave : Dlg
    data object Delete : Dlg
    data class Member(val m: GroupMember) : Dlg
    data class Rights(val m: GroupMember) : Dlg
    data class Transfer(val m: GroupMember) : Dlg
}

/** Информация о группе или канале: состав, роли, права, настройки и выход. */
@Composable
fun GroupInfoScreen(onBack: () -> Unit, onLeft: () -> Unit, onOpenUser: (String, String) -> Unit = { _, _ -> }, vm: GroupInfoViewModel = viewModel()) {
    val chat by vm.chat.collectAsStateWithLifecycle()
    val info by vm.info.collectAsStateWithLifecycle()
    val contacts by vm.contacts.collectAsStateWithLifecycle()
    val colors = LocalChatColors.current
    val context = LocalContext.current
    val c = chat ?: return
    val channel = c.kind == ChatKind.BROADCAST
    var dialog by remember { mutableStateOf<Dlg>(Dlg.None) }
    val done: (String?) -> Unit = { err -> if (err != null) Toast.makeText(context, err, Toast.LENGTH_LONG).show() }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) vm.setPhoto(uri, done)
    }

    val canEditInfo = c.can(Rights.CHANGE_INFO)
    val members = info?.members.orEmpty()
    val count = if (members.isNotEmpty()) members.size else c.memberCount
    val countText = context.resources.getQuantityString(
        if (channel) R.plurals.subscribers_count else R.plurals.members_count, count, count,
    )
    // Список подписчиков канала видят только админы; в группе — все.
    val showMembers = !channel || c.isAdmin

    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).navigationBarsPadding()) {
            EmbroideryBackground(Modifier.fillMaxWidth()) {
                Column(
                    Modifier.fillMaxWidth().statusBarsPadding().padding(top = 56.dp, bottom = 22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(Modifier.clickable(enabled = canEditInfo) { dialog = Dlg.PhotoMenu }) {
                        Avatar(c.title, c.id, c.kind, size = 104.dp, uid = c.peerUid)
                        if (canEditInfo) {
                            Box(
                                Modifier.align(Alignment.BottomEnd).size(32.dp).clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primary),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(Icons.Filled.CameraAlt, null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(17.dp))
                            }
                        }
                    }
                    Text(
                        info?.title?.ifBlank { null } ?: c.title,
                        fontSize = 24.sp, fontWeight = FontWeight.Bold, color = colors.onIncoming,
                        modifier = Modifier.padding(top = 12.dp, start = 16.dp, end = 16.dp),
                    )
                    Text(countText, color = colors.accentText, fontSize = 14.sp)
                }
            }

            Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (c.canInvite()) Tile(Icons.Filled.PersonAdd, stringResource(R.string.add_member), { dialog = Dlg.Add }, Modifier.weight(1f))
                if (canEditInfo) Tile(Icons.Filled.Edit, stringResource(R.string.edit_group), { dialog = Dlg.Edit }, Modifier.weight(1f))
                if (c.isOwner) {
                    Tile(Icons.Filled.Delete, stringResource(R.string.delete_group), { dialog = Dlg.Delete }, Modifier.weight(1f), danger = true)
                } else {
                    Tile(Icons.AutoMirrored.Filled.ExitToApp, stringResource(R.string.leave_group), { dialog = Dlg.Leave }, Modifier.weight(1f), danger = true)
                }
            }

            val desc = info?.description?.ifBlank { null } ?: c.description.ifBlank { null }
            // Ссылка-приглашение и публичное имя.
            if (c.can(Rights.INVITE) || c.isOwner) {
                val code = info?.inviteCode.orEmpty()
                val link = "chatua://join/$code"
                val publicName = info?.publicName ?: c.publicName
                Card {
                    Column(Modifier.padding(16.dp)) {
                        if (c.can(Rights.INVITE)) {
                            Text(stringResource(R.string.invite_link), color = colors.accentText, fontWeight = FontWeight.Medium, fontSize = 14.sp)
                            if (code.isEmpty()) {
                                TextButton(onClick = { vm.createInvite("", done) }) { Text(stringResource(R.string.new_link)) }
                            } else {
                                Text(link, fontSize = 15.sp, modifier = Modifier.padding(vertical = 6.dp))
                                Row {
                                    TextButton(onClick = {
                                        val cm = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                                        cm.setPrimaryClip(android.content.ClipData.newPlainText("link", link))
                                        Toast.makeText(context, context.getString(R.string.link_copied), Toast.LENGTH_SHORT).show()
                                    }) { Text(stringResource(R.string.copy_link)) }
                                    TextButton(onClick = {
                                        val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                                            type = "text/plain"
                                            putExtra(android.content.Intent.EXTRA_TEXT, context.getString(R.string.invite_share_text, c.title, link))
                                        }
                                        context.startActivity(android.content.Intent.createChooser(send, null))
                                    }) { Text(stringResource(R.string.share_link)) }
                                    TextButton(onClick = { vm.createInvite(code, done) }) { Text(stringResource(R.string.new_link)) }
                                }
                            }
                        }
                        if (c.isOwner) {
                            if (c.can(Rights.INVITE)) HorizontalDivider(Modifier.padding(vertical = 6.dp), color = colors.meta.copy(alpha = 0.1f))
                            Row(Modifier.fillMaxWidth().clickable { dialog = Dlg.PublicName }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(stringResource(R.string.public_name), color = colors.accentText, fontWeight = FontWeight.Medium, fontSize = 14.sp)
                                    Text(
                                        if (publicName.isNotEmpty()) "@$publicName" else stringResource(R.string.public_name_hint),
                                        fontSize = 15.sp,
                                    )
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
            }

            if (canEditInfo) {
                Card {
                    Row(
                        Modifier.fillMaxWidth().clickable { dialog = Dlg.Ttl }.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(stringResource(R.string.ttl_title), modifier = Modifier.weight(1f), fontSize = 16.sp)
                        Text(com.chatua.app.data.Ttl.label(context, c.ttl), color = colors.accentText, fontSize = 14.sp)
                    }
                }
                Spacer(Modifier.height(12.dp))
            }

            if (canEditInfo && c.kind == ChatKind.GROUP) {
                Card {
                    Row(
                        Modifier.fillMaxWidth().padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.anon_admins_title), fontSize = 16.sp)
                            Text(stringResource(R.string.anon_admins_hint), color = colors.meta, fontSize = 12.sp)
                        }
                        androidx.compose.material3.Switch(
                            checked = c.anonAdmins,
                            onCheckedChange = { vm.setAnonAdmins(it, done) },
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
            }

            if (desc != null) {
                Card {
                    Column(Modifier.padding(16.dp)) {
                        Text(desc, fontSize = 15.sp)
                        Text(stringResource(R.string.group_desc_hint), color = colors.meta, fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp))
                    }
                }
                Spacer(Modifier.height(12.dp))
            }

            // Права обычных участников — у групп, и только тем, кто управляет участниками.
            if (c.kind == ChatKind.GROUP && (c.isOwner || c.can(Rights.BAN))) {
                val perms = info?.memberPerms ?: c.memberPerms
                Card {
                    Column {
                        Text(
                            stringResource(R.string.permissions_title),
                            color = colors.accentText, fontWeight = FontWeight.Medium, fontSize = 14.sp,
                            modifier = Modifier.padding(16.dp, 12.dp, 16.dp, 0.dp),
                        )
                        PermRow(R.string.perm_send, (perms and MemberPerms.SEND) != 0) { vm.setPerms(toggle(perms, MemberPerms.SEND, it), done) }
                        PermRow(R.string.perm_media, (perms and MemberPerms.MEDIA) != 0) { vm.setPerms(toggle(perms, MemberPerms.MEDIA, it), done) }
                        PermRow(R.string.perm_add, (perms and MemberPerms.ADD) != 0) { vm.setPerms(toggle(perms, MemberPerms.ADD, it), done) }
                    }
                }
                Spacer(Modifier.height(12.dp))
            }

            if (showMembers && members.isNotEmpty()) {
                Card {
                    Column {
                        Text(
                            stringResource(if (channel) R.string.subscribers_title else R.string.members_title),
                            color = colors.accentText, fontWeight = FontWeight.Medium, fontSize = 14.sp,
                            modifier = Modifier.padding(16.dp, 12.dp, 16.dp, 4.dp),
                        )
                        members.forEachIndexed { i, m ->
                            if (i > 0) HorizontalDivider(Modifier.padding(start = 68.dp), color = colors.meta.copy(alpha = 0.1f))
                            val manageable = m.uid != vm.myUid && m.role != 2 &&
                                (c.isOwner || c.can(Rights.BAN) || c.can(Rights.ADD_ADMINS)) &&
                                (c.isOwner || m.role == 0)
                            Row(
                                Modifier.fillMaxWidth()
                                    .clickable(enabled = manageable || m.uid != vm.myUid) {
                                        if (manageable) dialog = Dlg.Member(m) else onOpenUser(m.uid, m.name)
                                    }
                                    .padding(horizontal = 16.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Avatar(m.name, m.uid.hashCode().toLong(), ChatKind.CONTACT, size = 42.dp, uid = m.uid)
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(m.name, fontSize = 16.sp, maxLines = 1)
                                    if (m.username.isNotEmpty()) Text("@${m.username}", color = colors.meta, fontSize = 13.sp)
                                }
                                if (m.role > 0) {
                                    Text(
                                        stringResource(if (m.role == 2) R.string.role_owner else R.string.role_admin),
                                        color = colors.accentText, fontSize = 12.sp,
                                    )
                                }
                            }
                        }
                    }
                }
            }
            val banned = info?.banned.orEmpty()
            if (!channel && banned.isNotEmpty() && (c.isOwner || c.can(Rights.BAN))) {
                Spacer(Modifier.height(12.dp))
                Card {
                    Column {
                        Text(
                            stringResource(R.string.banned_title),
                            color = colors.accentText, fontWeight = FontWeight.Medium, fontSize = 14.sp,
                            modifier = Modifier.padding(16.dp, 12.dp, 16.dp, 4.dp),
                        )
                        banned.forEach { (uid, name) ->
                            Row(
                                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(name, modifier = Modifier.weight(1f), fontSize = 16.sp)
                                TextButton(onClick = { vm.unban(uid, done) }) { Text(stringResource(R.string.unban)) }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(32.dp))
        }

        IconButton(onClick = onBack, modifier = Modifier.statusBarsPadding().padding(4.dp)) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back), tint = colors.onIncoming)
        }
    }

    // ---------- Диалоги ----------
    when (val d = dialog) {
        Dlg.None -> {}
        Dlg.PhotoMenu -> AlertDialog(
            onDismissRequest = { dialog = Dlg.None },
            title = { Text(stringResource(R.string.photo_title)) },
            text = {
                Column {
                    TextButton(onClick = {
                        dialog = Dlg.None
                        picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }) { Text(stringResource(R.string.photo_change)) }
                    if (AvatarStore.has(context, c.peerUid ?: "")) {
                        TextButton(onClick = { dialog = Dlg.None; vm.setPhoto(null, done) }) {
                            Text(stringResource(R.string.photo_remove), color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { dialog = Dlg.None }) { Text(stringResource(R.string.cancel)) } },
        )
        Dlg.Ttl -> com.chatua.app.ui.TtlDialog(
            current = c.ttl,
            onSelect = { dialog = Dlg.None; vm.setTtl(it, done) },
            onDismiss = { dialog = Dlg.None },
        )
        Dlg.PublicName -> {
            val old = info?.publicName ?: c.publicName
            var t by remember { mutableStateOf(old) }
            AlertDialog(
                onDismissRequest = { dialog = Dlg.None },
                title = { Text(stringResource(R.string.public_name)) },
                text = {
                    Column {
                        OutlinedTextField(t, { t = it.lowercase().filter { ch -> ch.isLetterOrDigit() || ch == '_' }.take(32) },
                            singleLine = true, prefix = { Text("@") })
                        Text(stringResource(R.string.public_name_hint), color = colors.meta, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
                        if (old.isNotEmpty()) {
                            TextButton(onClick = { dialog = Dlg.None; vm.setPublicName("", old, done) }) {
                                Text(stringResource(R.string.make_private), color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(enabled = t.isNotBlank() && t != old, onClick = { dialog = Dlg.None; vm.setPublicName(t, old, done) }) {
                        Text(stringResource(R.string.save))
                    }
                },
                dismissButton = { TextButton(onClick = { dialog = Dlg.None }) { Text(stringResource(R.string.cancel)) } },
            )
        }
        Dlg.Edit -> {
            var t by remember { mutableStateOf(info?.title ?: c.title) }
            var ds by remember { mutableStateOf(info?.description ?: c.description) }
            AlertDialog(
                onDismissRequest = { dialog = Dlg.None },
                title = { Text(stringResource(R.string.edit_group)) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(t, { t = it.take(64) }, singleLine = true,
                            label = { Text(stringResource(if (channel) R.string.channel_name else R.string.group_name)) })
                        OutlinedTextField(ds, { ds = it.take(255) }, label = { Text(stringResource(R.string.group_desc_hint)) })
                    }
                },
                confirmButton = {
                    TextButton(enabled = t.isNotBlank(), onClick = { dialog = Dlg.None; vm.saveInfo(t, ds, done) }) {
                        Text(stringResource(R.string.save))
                    }
                },
                dismissButton = { TextButton(onClick = { dialog = Dlg.None }) { Text(stringResource(R.string.cancel)) } },
            )
        }
        Dlg.Add -> {
            var q by remember { mutableStateOf("") }
            val present = members.map { it.uid }.toSet()
            AlertDialog(
                onDismissRequest = { dialog = Dlg.None },
                title = { Text(stringResource(R.string.add_member)) },
                text = {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        OutlinedTextField(q, { q = it }, singleLine = true, label = { Text(stringResource(R.string.find_by_username)) })
                        contacts.filter { it.peerUid !in present }.forEach { contact ->
                            Row(
                                Modifier.fillMaxWidth().clickable {
                                    dialog = Dlg.None
                                    vm.addContact(contact, done)
                                }.padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Avatar(contact.title, contact.id, contact.kind, size = 36.dp, uid = contact.peerUid)
                                Spacer(Modifier.width(10.dp))
                                Text(contact.title)
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(enabled = q.isNotBlank(), onClick = { dialog = Dlg.None; vm.addByQuery(q, done) }) {
                        Text(stringResource(R.string.add_btn))
                    }
                },
                dismissButton = { TextButton(onClick = { dialog = Dlg.None }) { Text(stringResource(R.string.cancel)) } },
            )
        }
        is Dlg.Member -> {
            val m = d.m
            AlertDialog(
                onDismissRequest = { dialog = Dlg.None },
                title = { Text(m.name) },
                text = {
                    Column {
                        if (c.isOwner || c.can(Rights.ADD_ADMINS)) {
                            TextButton(onClick = { dialog = Dlg.Rights(m) }) {
                                Text(stringResource(if (m.role == 1) R.string.edit_rights else R.string.make_admin))
                            }
                            if (m.role == 1) {
                                TextButton(onClick = { dialog = Dlg.None; vm.setAdmin(m.uid, null, done) }) {
                                    Text(stringResource(R.string.dismiss_admin))
                                }
                            }
                        }
                        if (c.isOwner) {
                            TextButton(onClick = { dialog = Dlg.Transfer(m) }) { Text(stringResource(R.string.transfer_owner)) }
                        }
                        if (c.isOwner || c.can(Rights.BAN)) {
                            TextButton(onClick = { dialog = Dlg.None; vm.remove(m.uid, done) }) {
                                Text(stringResource(R.string.remove_member), color = MaterialTheme.colorScheme.error)
                            }
                            if (!channel) {
                                TextButton(onClick = { dialog = Dlg.None; vm.remove(m.uid, done, banName = m.name) }) {
                                    Text(stringResource(R.string.ban_remove), color = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }
                },
                confirmButton = {},
                dismissButton = { TextButton(onClick = { dialog = Dlg.None }) { Text(stringResource(R.string.cancel)) } },
            )
        }
        is Dlg.Rights -> {
            val m = d.m
            val options = buildList {
                add(R.string.right_change_info to Rights.CHANGE_INFO)
                if (channel) add(R.string.right_post to Rights.POST)
                add(R.string.right_delete to Rights.DELETE)
                add(R.string.right_ban to Rights.BAN)
                add(R.string.right_invite to Rights.INVITE)
                add(R.string.right_add_admins to Rights.ADD_ADMINS)
                add(R.string.right_pin to Rights.PIN)
                add(R.string.right_edit to Rights.EDIT)
            }.filter { (_, bit) -> c.can(bit) } // нельзя выдать то, чего нет у самого
            var bits by remember { mutableStateOf(if (m.role == 1) m.rights else Rights.ADMIN) }
            AlertDialog(
                onDismissRequest = { dialog = Dlg.None },
                title = { Text(stringResource(R.string.admin_rights_title)) },
                text = {
                    Column {
                        options.forEach { (label, bit) ->
                            PermRow(label, (bits and bit) != 0) { on -> bits = if (on) bits or bit else bits and bit.inv() }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { dialog = Dlg.None; vm.setAdmin(m.uid, bits or Rights.ADMIN, done) }) {
                        Text(stringResource(R.string.save))
                    }
                },
                dismissButton = { TextButton(onClick = { dialog = Dlg.None }) { Text(stringResource(R.string.cancel)) } },
            )
        }
        is Dlg.Transfer -> AlertDialog(
            onDismissRequest = { dialog = Dlg.None },
            text = { Text(stringResource(R.string.transfer_confirm, d.m.name)) },
            confirmButton = {
                TextButton(onClick = { dialog = Dlg.None; vm.transfer(d.m.uid, done) }) { Text(stringResource(R.string.ok)) }
            },
            dismissButton = { TextButton(onClick = { dialog = Dlg.None }) { Text(stringResource(R.string.cancel)) } },
        )
        Dlg.Leave -> AlertDialog(
            onDismissRequest = { dialog = Dlg.None },
            text = { Text(stringResource(R.string.confirm_leave, c.title)) },
            confirmButton = {
                TextButton(onClick = {
                    dialog = Dlg.None
                    vm.leave { err -> if (err == null) onLeft() else done(err) }
                }) { Text(stringResource(R.string.leave_group), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { dialog = Dlg.None }) { Text(stringResource(R.string.cancel)) } },
        )
        Dlg.Delete -> AlertDialog(
            onDismissRequest = { dialog = Dlg.None },
            text = { Text(stringResource(R.string.confirm_delete, c.title)) },
            confirmButton = {
                TextButton(onClick = {
                    dialog = Dlg.None
                    vm.delete { err -> if (err == null) onLeft() else done(err) }
                }) { Text(stringResource(R.string.delete_group), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { dialog = Dlg.None }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

private fun toggle(bits: Int, flag: Int, on: Boolean) = if (on) bits or flag else bits and flag.inv()

@Composable
private fun Card(content: @Composable () -> Unit) {
    val colors = LocalChatColors.current
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = colors.card,
        border = androidx.compose.foundation.BorderStroke(1.dp, colors.meta.copy(alpha = 0.14f)),
        modifier = Modifier.padding(horizontal = 16.dp).fillMaxWidth(),
    ) { content() }
}

@Composable
private fun PermRow(label: Int, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(stringResource(label), modifier = Modifier.weight(1f), fontSize = 15.sp)
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun Tile(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit, modifier: Modifier, danger: Boolean = false) {
    val colors = LocalChatColors.current
    val tint = if (danger) MaterialTheme.colorScheme.error else colors.accentText
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(20.dp),
        color = colors.card,
        border = androidx.compose.foundation.BorderStroke(1.dp, colors.meta.copy(alpha = 0.14f)),
        modifier = modifier,
    ) {
        Column(Modifier.padding(vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(icon, null, tint = tint)
            Text(label, color = tint, fontSize = 12.sp, maxLines = 1, modifier = Modifier.padding(top = 4.dp))
        }
    }
}
