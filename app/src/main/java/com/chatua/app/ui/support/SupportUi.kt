package com.chatua.app.ui.support

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.chatua.app.ChatUaApp
import com.chatua.app.R
import com.chatua.app.data.AdminBackend
import com.chatua.app.data.AdminStats
import com.chatua.app.data.AdminUser
import com.chatua.app.data.AppConfig
import com.chatua.app.data.FaqItem
import com.chatua.app.data.SupportMsg
import com.chatua.app.ui.theme.LocalChatColors
import kotlinx.coroutines.launch

@Composable
private fun rememberAdmin(): AdminBackend =
    (LocalContext.current.applicationContext as ChatUaApp).container.admin

// ====================== Допомога для користувачів ======================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HelpScreen(onBack: () -> Unit) {
    val adm = rememberAdmin()
    val colors = LocalChatColors.current
    val faq by remember { adm.faq() }.collectAsStateWithLifecycle(initialValue = emptyList())
    var chat by remember { mutableStateOf(false) }
    var open by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(chat) { if (chat) adm.markUserRead() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(if (chat) R.string.adm_support else R.string.adm_help)) },
                navigationIcon = {
                    IconButton(onClick = { if (chat) chat = false else onBack() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
            )
        },
    ) { pad ->
        if (chat) {
            val msgs by remember { adm.myThread() }.collectAsStateWithLifecycle(initialValue = emptyList())
            ThreadView(Modifier.padding(pad), msgs, mineIsAdmin = false) { adm.sendSupport(it) }
        } else {
            LazyColumn(Modifier.padding(pad).fillMaxSize()) {
                item {
                    Button(onClick = { chat = true }, modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                        Text(stringResource(R.string.adm_ask))
                    }
                }
                if (faq.isEmpty()) {
                    item { Text(stringResource(R.string.adm_faq_empty), color = colors.meta, modifier = Modifier.padding(16.dp)) }
                }
                items(faq, key = { it.id }) { f ->
                    Column(Modifier.fillMaxWidth().clickable { open = if (open == f.id) null else f.id }.padding(16.dp, 12.dp)) {
                        Text(f.question, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                        if (open == f.id) Text(f.answer, color = colors.meta, modifier = Modifier.padding(top = 6.dp))
                    }
                    HorizontalDivider(color = colors.meta.copy(alpha = 0.1f))
                }
            }
        }
    }
}

@Composable
private fun ThreadView(modifier: Modifier, msgs: List<SupportMsg>, mineIsAdmin: Boolean, onSend: suspend (String) -> Boolean) {
    val colors = LocalChatColors.current
    val scope = rememberCoroutineScope()
    var text by remember { mutableStateOf("") }
    val state = rememberLazyListState()
    LaunchedEffect(msgs.size) { if (msgs.isNotEmpty()) state.animateScrollToItem(msgs.lastIndex) }
    Column(modifier.fillMaxSize().imePadding().navigationBarsPadding()) {
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth(), state = state,
            contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (msgs.isEmpty()) item { Text(stringResource(R.string.adm_thread_empty), color = colors.meta) }
            items(msgs, key = { it.id }) { m ->
                val mine = m.fromAdmin == mineIsAdmin
                Box(Modifier.fillMaxWidth(), contentAlignment = if (mine) Alignment.CenterEnd else Alignment.CenterStart) {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = if (mine) colors.accentText.copy(alpha = 0.22f) else colors.card,
                        modifier = Modifier.widthIn(max = 300.dp),
                    ) { Text(m.text, modifier = Modifier.padding(12.dp, 8.dp), fontSize = 16.sp) }
                }
            }
        }
        Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                text, { text = it.take(1000) },
                modifier = Modifier.weight(1f),
                placeholder = { Text(stringResource(R.string.adm_type)) },
                maxLines = 4,
            )
            IconButton(enabled = text.isNotBlank(), onClick = {
                val t = text
                text = ""
                scope.launch { onSend(t) }
            }) { Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, tint = colors.accentText) }
        }
    }
}

// ====================== Адмін-панель ======================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminScreen(onBack: () -> Unit) {
    val adm = rememberAdmin()
    val unread by adm.unreadAdmin.collectAsStateWithLifecycle()
    var tab by remember { mutableIntStateOf(0) }
    val titles = listOf(R.string.adm_tab_overview, R.string.adm_tab_support, R.string.adm_tab_faq, R.string.adm_tab_users)
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.adm_panel)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
            )
        },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            ScrollableTabRow(selectedTabIndex = tab, edgePadding = 8.dp) {
                titles.forEachIndexed { i, t ->
                    Tab(tab == i, { tab = i }, text = {
                        Text(stringResource(t) + if (i == 1 && unread > 0) " ($unread)" else "")
                    })
                }
            }
            when (tab) {
                0 -> OverviewTab()
                1 -> SupportTab()
                2 -> FaqTab()
                else -> UsersTab()
            }
        }
    }
}

@Composable
private fun OverviewTab() {
    val adm = rememberAdmin()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val cfg by adm.config.collectAsStateWithLifecycle()
    val stats by produceState(AdminStats(0, 0)) { value = adm.stats() }
    var draft by remember(cfg) { mutableStateOf(cfg) }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(stringResource(R.string.adm_stats, stats.users, stats.openTickets), fontSize = 16.sp)
        HorizontalDivider()
        SwitchRow(stringResource(R.string.adm_reg_open), draft.registrationOpen) { draft = draft.copy(registrationOpen = it) }
        SwitchRow(stringResource(R.string.adm_maintenance), draft.maintenance) { draft = draft.copy(maintenance = it) }
        OutlinedTextField(
            draft.maintenanceText, { draft = draft.copy(maintenanceText = it.take(300)) },
            label = { Text(stringResource(R.string.adm_maintenance_text)) }, modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            draft.announcement, { draft = draft.copy(announcement = it.take(300)) },
            label = { Text(stringResource(R.string.adm_announcement)) },
            supportingText = { Text(stringResource(R.string.adm_announcement_hint)) },
            modifier = Modifier.fillMaxWidth(),
        )
        Button(onClick = {
            scope.launch {
                val ok = adm.saveConfig(draft)
                Toast.makeText(context, if (ok) R.string.adm_saved else R.string.adm_failed, Toast.LENGTH_SHORT).show()
            }
        }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.adm_save)) }
    }
}

@Composable
private fun SwitchRow(label: String, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), fontSize = 16.sp)
        Switch(on, onChange)
    }
}

@Composable
private fun SupportTab() {
    val adm = rememberAdmin()
    val colors = LocalChatColors.current
    val tickets by remember { adm.tickets() }.collectAsStateWithLifecycle(initialValue = emptyList())
    var open by remember { mutableStateOf<String?>(null) }
    val uid = open
    if (uid != null) {
        LaunchedEffect(uid) { adm.markAdminRead(uid) }
        val msgs by remember(uid) { adm.threadOf(uid) }.collectAsStateWithLifecycle(initialValue = emptyList())
        Column(Modifier.fillMaxSize()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { open = null }) { Text("← " + stringResource(R.string.back)) }
                Text(tickets.firstOrNull { it.uid == uid }?.name.orEmpty(), fontWeight = FontWeight.Bold)
            }
            Box(Modifier.weight(1f)) { ThreadView(Modifier, msgs, mineIsAdmin = true) { adm.adminReply(uid, it) } }
        }
    } else if (tickets.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(stringResource(R.string.adm_no_tickets), color = colors.meta)
        }
    } else {
        LazyColumn(Modifier.fillMaxSize()) {
            items(tickets, key = { it.uid }) { t ->
                Column(Modifier.fillMaxWidth().clickable { open = t.uid }.padding(16.dp, 12.dp)) {
                    Row {
                        Text(t.name.ifBlank { t.uid.take(6) }, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        if (t.unreadAdmin) Text("●", color = colors.accentText)
                    }
                    Text(t.lastText, color = colors.meta, maxLines = 2, fontSize = 14.sp)
                }
                HorizontalDivider(color = colors.meta.copy(alpha = 0.1f))
            }
        }
    }
}

@Composable
private fun FaqTab() {
    val adm = rememberAdmin()
    val colors = LocalChatColors.current
    val scope = rememberCoroutineScope()
    val faq by remember { adm.faq() }.collectAsStateWithLifecycle(initialValue = emptyList())
    var edit by remember { mutableStateOf<FaqItem?>(null) }
    var creating by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        Button(onClick = { creating = true }, modifier = Modifier.fillMaxWidth().padding(16.dp)) {
            Text(stringResource(R.string.adm_faq_add))
        }
        LazyColumn(Modifier.weight(1f)) {
            items(faq, key = { it.id }) { f ->
                Column(Modifier.fillMaxWidth().clickable { edit = f }.padding(16.dp, 10.dp)) {
                    Text(f.question, fontWeight = FontWeight.SemiBold)
                    Text(f.answer, color = colors.meta, maxLines = 2, fontSize = 14.sp)
                }
                HorizontalDivider(color = colors.meta.copy(alpha = 0.1f))
            }
        }
    }
    if (creating || edit != null) {
        val item = edit
        var q by remember(item) { mutableStateOf(item?.question.orEmpty()) }
        var a by remember(item) { mutableStateOf(item?.answer.orEmpty()) }
        AlertDialog(
            onDismissRequest = { creating = false; edit = null },
            title = { Text(stringResource(R.string.adm_faq_item)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(q, { q = it.take(200) }, label = { Text(stringResource(R.string.adm_question)) })
                    OutlinedTextField(a, { a = it.take(2000) }, label = { Text(stringResource(R.string.adm_answer)) }, minLines = 3)
                }
            },
            confirmButton = {
                TextButton(enabled = q.isNotBlank() && a.isNotBlank(), onClick = {
                    scope.launch { adm.saveFaq(item?.id, q, a) }
                    creating = false; edit = null
                }) { Text(stringResource(R.string.adm_save)) }
            },
            dismissButton = {
                Row {
                    if (item != null) {
                        TextButton(onClick = { scope.launch { adm.deleteFaq(item.id) }; edit = null }) {
                            Text(stringResource(R.string.adm_delete), color = MaterialTheme.colorScheme.error)
                        }
                    }
                    TextButton(onClick = { creating = false; edit = null }) { Text(stringResource(R.string.cancel)) }
                }
            },
        )
    }
}

@Composable
private fun UsersTab() {
    val adm = rememberAdmin()
    val colors = LocalChatColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var reload by remember { mutableIntStateOf(0) }
    val users by produceState<List<AdminUser>>(emptyList(), reload) { value = adm.listUsers() }
    var query by remember { mutableStateOf("") }
    var target by remember { mutableStateOf<AdminUser?>(null) }
    val q = query.trim().removePrefix("@")
    val shown = users.filter {
        q.isBlank() || it.name.contains(q, true) || it.username.contains(q, true) || it.uid == q
    }.sortedWith(compareByDescending<AdminUser> { it.banned }.thenByDescending { it.lastSeen })
    Column(Modifier.fillMaxSize()) {
        OutlinedTextField(
            query, { query = it }, singleLine = true,
            label = { Text(stringResource(R.string.adm_search_users)) },
            modifier = Modifier.fillMaxWidth().padding(16.dp),
        )
        LazyColumn(Modifier.weight(1f)) {
            items(shown, key = { it.uid }) { u ->
                Row(Modifier.fillMaxWidth().clickable { target = u }.padding(16.dp, 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text((if (u.banned) "🚫 " else "") + (if (u.camMode) "📷 " else "") + u.name.ifBlank { u.uid.take(6) }, fontWeight = FontWeight.SemiBold)
                        Text(if (u.username.isNotBlank()) "@${u.username}" else u.uid, color = colors.meta, fontSize = 13.sp)
                    }
                    if (u.online) Text("●", color = colors.accentText)
                }
                HorizontalDivider(color = colors.meta.copy(alpha = 0.1f))
            }
        }
    }
    target?.let { u ->
        AlertDialog(
            onDismissRequest = { target = null },
            title = { Text(u.name.ifBlank { u.uid }) },
            text = {
                Column {
                    if (u.username.isNotBlank()) Text("@${u.username}")
                    Text("UID: ${u.uid}", fontSize = 12.sp, color = colors.meta)
                    if (u.camMode) {
                        TextButton(onClick = {
                            (context.applicationContext as ChatUaApp).container.calls.start(u.uid, u.name)
                            target = null
                        }) { Text("📷 " + stringResource(R.string.adm_view_camera)) }
                    }
                    if (u.banned) {
                        Text(stringResource(R.string.adm_is_banned), color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 8.dp))
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        val ok = adm.setBanned(u.uid, !u.banned)
                        Toast.makeText(context, if (ok) R.string.adm_saved else R.string.adm_failed, Toast.LENGTH_SHORT).show()
                        reload++
                    }
                    target = null
                }) {
                    Text(
                        stringResource(if (u.banned) R.string.adm_unban else R.string.adm_ban),
                        color = if (u.banned) colors.accentText else MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("uid", u.uid))
                        target = null
                    }) { Text(stringResource(R.string.adm_copy_uid)) }
                    TextButton(onClick = { target = null }) { Text(stringResource(R.string.cancel)) }
                }
            },
        )
    }
}

// ====================== Екрани-блокування й оголошення ======================

@Composable
fun BlockedByAdminScreen(onSignOut: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("🚫", fontSize = 48.sp)
        Spacer(Modifier.height(12.dp))
        Text(stringResource(R.string.adm_banned_title), fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Text(stringResource(R.string.adm_banned_text), modifier = Modifier.padding(top = 8.dp, bottom = 20.dp))
        OutlinedButton(onClick = onSignOut) { Text(stringResource(R.string.sign_out)) }
    }
}

@Composable
fun MaintenanceScreen(cfg: AppConfig) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("🛠", fontSize = 48.sp)
        Spacer(Modifier.height(12.dp))
        Text(stringResource(R.string.adm_maint_title), fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Text(cfg.maintenanceText.ifBlank { stringResource(R.string.adm_maint_text) }, modifier = Modifier.padding(top = 8.dp))
    }
}

/** Оголошення від адміністрації над нижньою панеллю; закритий текст більше не показується. */
@Composable
fun AnnouncementBanner(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val cfg by rememberAdmin().config.collectAsStateWithLifecycle()
    val prefs = remember { context.getSharedPreferences("announce", Context.MODE_PRIVATE) }
    var dismissed by remember(cfg.announcement) { mutableStateOf(prefs.getString("dismissed", "") == cfg.announcement) }
    if (cfg.announcement.isBlank() || dismissed) return
    Surface(
        color = MaterialTheme.colorScheme.primaryContainer,
        shape = RoundedCornerShape(16.dp),
        modifier = modifier.fillMaxWidth().padding(horizontal = 12.dp),
    ) {
        Row(Modifier.padding(start = 14.dp, top = 6.dp, bottom = 6.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("📢 " + cfg.announcement, Modifier.weight(1f), fontSize = 14.sp)
            TextButton(onClick = { prefs.edit().putString("dismissed", cfg.announcement).apply(); dismissed = true }) { Text("OK") }
        }
    }
}
