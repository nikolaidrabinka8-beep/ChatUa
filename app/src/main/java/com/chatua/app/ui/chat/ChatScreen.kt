package com.chatua.app.ui.chat

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloat
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.core.content.ContextCompat
import com.chatua.app.data.MediaType
import com.chatua.app.media.VideoNotePlayer
import com.chatua.app.media.VideoNoteRecorder
import com.chatua.app.media.VoicePlayer
import com.chatua.app.media.VoiceRecorder
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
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
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Done
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.EmojiEmotions
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MoreVert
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.focus.onFocusChanged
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
import com.chatua.app.data.Rights
import com.chatua.app.data.can
import com.chatua.app.data.canPost
import com.chatua.app.data.canSendMedia
import com.chatua.app.data.isGroupLike
import android.content.Intent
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
fun ChatScreen(onBack: () -> Unit, onOpenInfo: (Long) -> Unit = {}, onOpenUser: (String, Long, String) -> Unit = { _, _, _ -> }, onOpenShared: (Long) -> Unit = {}, onOpenGame: (String) -> Unit = {}, vm: ChatViewModel = viewModel()) {
    val chat by vm.chat.collectAsStateWithLifecycle()
    val messages by vm.messages.collectAsStateWithLifecycle()
    val botTyping by vm.isTyping.collectAsStateWithLifecycle()
    val status by vm.peerStatus.collectAsStateWithLifecycle()
    val colors = LocalChatColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var input by rememberSaveable { mutableStateOf(vm.initialDraft()) }
    var selected by remember { mutableStateOf(setOf<Long>()) }
    var chatSearch by remember { mutableStateOf(false) }
    var chatQuery by remember { mutableStateOf("") }
    var matchIdx by remember { mutableStateOf(0) }
    var highlightId by remember { mutableStateOf<Long?>(null) }
    var deleteItems by remember { mutableStateOf<List<MessageEntity>?>(null) }
    val p2pProgress by (context.applicationContext as com.chatua.app.ChatUaApp).container.p2p.progress.collectAsStateWithLifecycle()
    var forwardItems by remember { mutableStateOf<List<MessageEntity>?>(null) }
    var showSchedule by remember { mutableStateOf(false) }
    var showScheduledList by remember { mutableStateOf(false) }
    val scheduledMsgs by vm.scheduled.collectAsStateWithLifecycle(emptyList())
    var replyTo by remember { mutableStateOf<MessageEntity?>(null) }
    var editing by remember { mutableStateOf<MessageEntity?>(null) }
    androidx.compose.runtime.LaunchedEffect(input) { if (editing == null) vm.saveDraft(input) }
    var showEmoji by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    forwardItems?.let { items ->
        val all by vm.allChats.collectAsStateWithLifecycle(emptyList())
        com.chatua.app.ui.chat.ForwardDialog(
            chats = all,
            onDismiss = { forwardItems = null },
            onSend = { targets ->
                vm.forward(items, targets)
                forwardItems = null
                selected = emptySet()
                Toast.makeText(context, R.string.ms_forwarded, Toast.LENGTH_SHORT).show()
            },
        )
    }
    androidx.activity.compose.BackHandler(enabled = selected.isNotEmpty()) { selected = emptySet() }
    if (showSchedule) {
        com.chatua.app.ui.chat.ScheduleDialog(
            onDismiss = { showSchedule = false },
            onPick = { at ->
                showSchedule = false
                vm.schedule(input, at)
                input = ""
                replyTo = null
                Toast.makeText(context, R.string.org_scheduled_ok, Toast.LENGTH_SHORT).show()
            },
        )
    }
    if (showScheduledList) {
        com.chatua.app.ui.chat.ScheduledListDialog(
            items = scheduledMsgs,
            onCancel = { vm.cancelScheduled(it) },
            onDismiss = { showScheduledList = false },
        )
    }

    // Запись голосовых и кружков.
    var recMode by rememberSaveable { mutableStateOf(MediaType.VOICE) }
    var recording by remember { mutableStateOf<Int?>(null) }
    var cancelHint by remember { mutableStateOf(false) }
    var videoStop by remember { mutableStateOf(0) }
    var elapsedMs by remember { mutableStateOf(0L) }
    val voiceRecorder = remember { VoiceRecorder(context) }
    val clipboardManager = LocalClipboardManager.current
    val showError: (String) -> Unit = { Toast.makeText(context, it, Toast.LENGTH_LONG).show() }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {}
    var moreMenu by remember { mutableStateOf(false) }
    var voiceDialog by remember { mutableStateOf(false) }
    var gifs by remember { mutableStateOf(com.chatua.app.media.GifLibrary.list(context)) }
    var showAttach by remember { mutableStateOf(false) }
    var myStickers by remember { mutableStateOf(com.chatua.app.media.StickerLibrary.list(context)) }
    var stickerSource by remember { mutableStateOf<android.net.Uri?>(null) }
    val stickerPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri -> if (uri != null) stickerSource = uri }
    stickerSource?.let { src ->
        com.chatua.app.ui.chat.StickerEditorDialog(
            uri = src,
            onDismiss = { stickerSource = null },
            onSave = { bmp ->
                stickerSource = null
                if (com.chatua.app.media.StickerLibrary.save(context, bmp) != null) {
                    myStickers = com.chatua.app.media.StickerLibrary.list(context)
                    Toast.makeText(context, R.string.stk_saved, Toast.LENGTH_SHORT).show()
                } else showError(context.getString(R.string.media_too_big))
            },
        )
    }
    var onceMode by remember { mutableStateOf(false) }
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) vm.sendPicked(uri, MediaType.IMAGE, showError, onceMode)
        onceMode = false
    }
    val videoPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) vm.sendPicked(uri, MediaType.VIDEO_FILE, showError, onceMode)
        onceMode = false
    }
    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) vm.sendPicked(uri, MediaType.FILE, showError)
    }
    val secretChat = chat?.kind == ChatKind.SECRET
    androidx.compose.runtime.DisposableEffect(secretChat) {
        val w = (context as? android.app.Activity)?.window
        if (secretChat) w?.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
        onDispose { if (secretChat) w?.clearFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE) }
    }
    var fragmentTarget by remember { mutableStateOf<MessageEntity?>(null) }
    var replyFragment by remember { mutableStateOf<Pair<Long, String>?>(null) }
    var translateText by remember { mutableStateOf<String?>(null) }
    var detailTrack by remember { mutableStateOf<com.chatua.app.media.Track?>(null) }
    var notifDialog by remember { mutableStateOf(false) }
    val prefsStore = (context.applicationContext as com.chatua.app.ChatUaApp).container.chatPrefs
    val wallpapers by prefsStore.wallpapers.collectAsStateWithLifecycle()
    val wallpaperPath = chat?.id?.let { wallpapers[it] }
    val wallpaperBmp by androidx.compose.runtime.produceState<android.graphics.Bitmap?>(null, wallpaperPath) {
        value = wallpaperPath?.let { p -> runCatching { android.graphics.BitmapFactory.decodeFile(p) }.getOrNull() }
    }
    var wallpaperDialog by remember { mutableStateOf(false) }
    val mutedSet by prefsStore.muted.collectAsStateWithLifecycle()
    val quietSet by prefsStore.quiet.collectAsStateWithLifecycle()
    val hiddenPreviewSet by prefsStore.hidePreview.collectAsStateWithLifecycle()
    val appLang by (context.applicationContext as com.chatua.app.ChatUaApp).container.settings.language.collectAsStateWithLifecycle()
    val dictation = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val said = r.data?.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (!said.isNullOrBlank()) input = (input.trimEnd() + " " + said).trim()
    }
    fragmentTarget?.let { t ->
        com.chatua.app.ui.chat.FragmentReplyDialog(
            text = t.text,
            onDismiss = { fragmentTarget = null },
            onPick = { frag -> replyTo = t; editing = null; replyFragment = t.id to frag; fragmentTarget = null },
        )
    }
    translateText?.let { t ->
        com.chatua.app.ui.chat.TranslateDialog(t, appLang.ifBlank { "uk" }.take(2), onDismiss = { translateText = null })
    }
    detailTrack?.let { t ->
        com.chatua.app.ui.music.TrackDetailSheet(track = t, onDismiss = { detailTrack = null })
    }
    if (notifDialog) {
        val cid = chat?.id ?: 0L
        com.chatua.app.ui.chat.ChatNotifDialog(
            muted = cid in mutedSet, quiet = cid in quietSet, preview = cid !in hiddenPreviewSet,
            onMute = { prefsStore.toggleMute(cid) }, onQuiet = { prefsStore.toggleQuiet(cid) },
            onPreview = { prefsStore.togglePreview(cid) }, onDismiss = { notifDialog = false },
        )
    }
    var pollDialog by remember { mutableStateOf(false) }
    var pinsDialog by remember { mutableStateOf(false) }
    var contactDialog by remember { mutableStateOf(false) }
    var pendingLoc by remember { mutableStateOf<(() -> Unit)?>(null) }
    val locPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) pendingLoc?.invoke() else Toast.makeText(context, R.string.loc_need_permission, Toast.LENGTH_SHORT).show()
        pendingLoc = null
    }
    if (pollDialog) {
        com.chatua.app.ui.chat.CreatePollDialog(
            onDismiss = { pollDialog = false },
            onCreate = { p ->
                pollDialog = false
                vm.sendRich(MediaType.POLL, "📊 " + p.question, com.chatua.app.ui.chat.Rich.encodePoll(p))
            },
        )
    }
    if (contactDialog) {
        val all by vm.allChats.collectAsStateWithLifecycle(emptyList())
        com.chatua.app.ui.chat.ContactPickDialog(
            chats = all,
            onDismiss = { contactDialog = false },
            onPick = { c ->
                contactDialog = false
                vm.sendRich(MediaType.CONTACT, "👤 " + c.title, com.chatua.app.ui.chat.Rich.encodeContact(c.peerUid.orEmpty(), c.title))
            },
        )
    }
    if (showAttach) {
        com.chatua.app.ui.chat.AttachDialog(
            onDismiss = { showAttach = false },
            onPhoto = { showAttach = false; photoPicker.launch("image/*") },
            onVideo = { showAttach = false; videoPicker.launch("video/*") },
            onFile = { showAttach = false; filePicker.launch("*/*") },
            rich = chat?.remoteId != null,
            once = onceMode,
            onOnce = { onceMode = !onceMode },
            onPoll = { showAttach = false; pollDialog = true },
            onLocation = {
                showAttach = false
                val go = {
                    scope.launch {
                        Toast.makeText(context, R.string.loc_searching, Toast.LENGTH_SHORT).show()
                        val loc = com.chatua.app.ui.chat.currentLocation(context)
                        if (loc == null) Toast.makeText(context, R.string.loc_failed, Toast.LENGTH_LONG).show()
                        else vm.sendRich(MediaType.LOCATION, "📍 " + context.getString(R.string.loc_title), "${loc.latitude},${loc.longitude}")
                    }
                    Unit
                }
                if (ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) go()
                else { pendingLoc = go; locPermission.launch(Manifest.permission.ACCESS_FINE_LOCATION) }
            },
            onContact = { showAttach = false; contactDialog = true },
            onDictate = {
                showAttach = false
                val i = Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE, appLang.ifBlank { "uk" })
                runCatching { dictation.launch(i) }.onFailure { Toast.makeText(context, R.string.dict_unavailable, Toast.LENGTH_LONG).show() }
            },
        )
    }
    val gifPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            if (com.chatua.app.media.GifLibrary.add(context, uri)) gifs = com.chatua.app.media.GifLibrary.list(context)
            else Toast.makeText(context, R.string.gif_too_big, Toast.LENGTH_SHORT).show()
        }
    }
    val linkPreviewsOn by (context.applicationContext as com.chatua.app.ChatUaApp).container.settings.linkPreviews.collectAsStateWithLifecycle()
    var ttlDialog by remember { mutableStateOf(false) }
    var confirmBlock by remember { mutableStateOf(false) }
    val blockedSet by vm.blocked.collectAsStateWithLifecycle()
    var pendingCall by remember { mutableStateOf<(() -> Unit)?>(null) }
    val callPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) pendingCall?.invoke() else Toast.makeText(context, R.string.call_need_mic, Toast.LENGTH_SHORT).show()
        pendingCall = null
    }

    fun startRecording(type: Int): Boolean {
        val needed = if (type == MediaType.VIDEO) {
            arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)
        } else {
            arrayOf(Manifest.permission.RECORD_AUDIO)
        }
        if (needed.any { ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED }) {
            permissionLauncher.launch(needed)
            Toast.makeText(context, context.getString(R.string.rec_permission), Toast.LENGTH_SHORT).show()
            return false
        }
        VoicePlayer.stop()
        if (type == MediaType.VOICE) {
            if (!voiceRecorder.start()) return false
        } else {
            videoStop = 0
        }
        cancelHint = false
        elapsedMs = 0
        recording = type
        return true
    }

    fun endRecording(cancel: Boolean) {
        when (recording) {
            MediaType.VOICE -> {
                if (cancel) {
                    voiceRecorder.cancel()
                } else {
                    voiceRecorder.stop()?.let { (file, ms) -> vm.sendMedia(MediaType.VOICE, file, ms, showError) }
                }
                recording = null
            }
            MediaType.VIDEO -> videoStop = if (cancel) 2 else 1
        }
    }

    LaunchedEffect(recording) {
        val type = recording ?: return@LaunchedEffect
        val limit = if (type == MediaType.VIDEO) 10_000L else 120_000L
        while (recording == type) {
            delay(100)
            elapsedMs += 100
            if (elapsedMs >= limit) endRecording(false)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            voiceRecorder.cancel()
            VoicePlayer.stop()
        }
    }

    DisposableEffect(Unit) {
        vm.onOpen()
        onDispose { vm.onClose() }
    }

    // Строки идут от новых к старым (список перевёрнут), заголовок дня — над первым сообщением дня.
    var topic by remember { mutableStateOf("") }
    val isTopicChat = chat?.kind == ChatKind.GROUP
    androidx.compose.runtime.LaunchedEffect(topic, chat?.id) { vm.setActiveTopic(topic) }
    val rows = remember(messages, topic, isTopicChat) {
        buildList<ChatRow> {
            var lastDay = Long.MIN_VALUE
            for (m in messages.filter { !isTopicChat || it.topic == topic }) {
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
        if (rows.isNotEmpty() && !chatSearch) listState.animateScrollToItem(0)
    }

    // Поиск внутри чата: совпадения идут от новых к старым, стрелка «вверх» ведёт к более старым.
    val matches = remember(rows, chatQuery) {
        if (chatQuery.isBlank()) emptyList()
        else rows.filterIsInstance<ChatRow.Msg>().map { it.message }
            .filter { it.mediaType == MediaType.TEXT && it.text.contains(chatQuery.trim(), ignoreCase = true) }
    }
    LaunchedEffect(chatQuery) { matchIdx = 0 }
    LaunchedEffect(matches, matchIdx) {
        val m = matches.getOrNull(matchIdx) ?: return@LaunchedEffect
        highlightId = m.id
        val idx = rows.indexOfFirst { it is ChatRow.Msg && it.message.id == m.id }
        if (idx >= 0) listState.animateScrollToItem(idx)
    }
    // Переход из общего поиска: прокрутить к найденному сообщению и подсветить.
    val jump by vm.jumpTo.collectAsStateWithLifecycle()
    LaunchedEffect(jump, rows.size) {
        val id = jump ?: return@LaunchedEffect
        val idx = rows.indexOfFirst { it is ChatRow.Msg && it.message.id == id }
        if (idx < 0) return@LaunchedEffect
        highlightId = id
        listState.scrollToItem(idx)
        vm.clearJump()
        kotlinx.coroutines.delay(2500)
        if (!chatSearch) highlightId = null
    }
    androidx.activity.compose.BackHandler(enabled = chatSearch) { chatSearch = false; chatQuery = ""; highlightId = null }

    // Сообщаем собеседнику «печатает…» только при наборе нового сообщения.
    LaunchedEffect(input) {
        if (input.isNotBlank() && editing == null) vm.onTyping()
    }

    val current = chat
    val pinnedIds = remember(current?.pinsJson) { com.chatua.app.data.Pins.parse(current?.pinsJson.orEmpty()).map { it.id }.toSet() }
    val cloud = current?.remoteId != null
    val groupLike = current?.isGroupLike == true
    val isBlocked = current?.kind == ChatKind.CONTACT && current.peerUid != null && current.peerUid in blockedSet
    val readOnly = current != null && (current.kind == ChatKind.CHANNEL || (groupLike && !current.canPost()))
    val subtitle = when {
        groupLike -> context.resources.getQuantityString(
            if (current?.kind == ChatKind.BROADCAST) R.plurals.subscribers_count else R.plurals.members_count,
            current?.memberCount ?: 0, current?.memberCount ?: 0,
        )
        cloud && status.typing -> context.getString(R.string.status_typing)
        !cloud && botTyping -> context.getString(R.string.status_typing)
        cloud -> statusLine(context, status)
        current?.kind == ChatKind.CHANNEL -> context.getString(R.string.status_channel)
        current?.kind == ChatKind.SAVED -> context.getString(R.string.status_notes)
        else -> context.getString(R.string.status_online)
    }

    if (ttlDialog) {
        com.chatua.app.ui.TtlDialog(
            current = current?.ttl ?: 0,
            onSelect = { vm.setTtl(it); ttlDialog = false },
            onDismiss = { ttlDialog = false },
        )
    }
    if (wallpaperDialog && current != null) {
        com.chatua.app.ui.media.ChatWallpaperDialog(
            chatId = current.id,
            hasWallpaper = wallpaperPath != null,
            onDismiss = { wallpaperDialog = false },
            onSet = { path -> prefsStore.setWallpaper(current.id, path); wallpaperDialog = false },
        )
    }
    if (confirmBlock && current != null) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { confirmBlock = false },
            text = { Text(stringResource(R.string.confirm_block, current.title)) },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = {
                    confirmBlock = false
                    vm.setBlocked(current.peerUid.orEmpty(), true)
                }) { Text(stringResource(R.string.block_user), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { confirmBlock = false }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }

    Scaffold(
        modifier = Modifier.imePadding(),
        topBar = {
          Column {
            Box {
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
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = when {
                            groupLike && current != null -> Modifier.clickable { onOpenInfo(current.id) }
                            current != null && current.kind == ChatKind.CONTACT && cloud && !current.peerUid.isNullOrBlank() ->
                                Modifier.clickable { onOpenUser(current.peerUid.orEmpty(), current.id, current.title) }
                            else -> Modifier
                        },
                    ) {
                        if (current != null) {
                            Avatar(current.title, current.id, current.kind, size = 40.dp, uid = current.peerUid)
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
                actions = {
                    if (current?.remoteId != null && (current.kind == ChatKind.CONTACT || (groupLike && current.can(Rights.CHANGE_INFO)))) {
                        androidx.compose.foundation.layout.Box {
                            IconButton(onClick = { moreMenu = true }) {
                                Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.more))
                            }
                            DropdownMenu(expanded = moreMenu, onDismissRequest = { moreMenu = false }) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.srch_in_chat)) },
                                    onClick = { moreMenu = false; chatSearch = true },
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.cn_title)) },
                                    onClick = { moreMenu = false; notifDialog = true },
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.sh_title)) },
                                    onClick = { moreMenu = false; onOpenShared(current.id) },
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.ttl_title)) },
                                    onClick = { moreMenu = false; ttlDialog = true },
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.wallpaper_title)) },
                                    onClick = { moreMenu = false; wallpaperDialog = true },
                                )
                                if (current.kind == ChatKind.CONTACT && !current.peerUid.isNullOrBlank()) {
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                stringResource(if (isBlocked) R.string.unblock_user else R.string.block_user),
                                                color = if (isBlocked) androidx.compose.ui.graphics.Color.Unspecified else MaterialTheme.colorScheme.error,
                                            )
                                        },
                                        onClick = {
                                            moreMenu = false
                                            if (isBlocked) vm.setBlocked(current.peerUid.orEmpty(), false) else confirmBlock = true
                                        },
                                    )
                                }
                            }
                        }
                    }
                    if (current != null && current.kind == ChatKind.GROUP && cloud && current.remoteId != null) {
                        IconButton(onClick = { voiceDialog = true }) {
                            Icon(Icons.Filled.Mic, contentDescription = stringResource(R.string.vc_title))
                        }
                    }
                    if (current != null && current.kind == ChatKind.CONTACT && cloud && !current.peerUid.isNullOrBlank()) {
                        IconButton(onClick = {
                            val peer = current.peerUid.orEmpty()
                            val name = current.title
                            val go = { (context.applicationContext as com.chatua.app.ChatUaApp).container.calls.start(peer, name) }
                            if (androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.RECORD_AUDIO) ==
                                android.content.pm.PackageManager.PERMISSION_GRANTED
                            ) go() else {
                                pendingCall = go
                                callPermission.launch(android.Manifest.permission.RECORD_AUDIO)
                            }
                        }) {
                            Icon(Icons.Filled.Call, contentDescription = stringResource(R.string.call))
                        }
                    }
                },
            )
            if (selected.isNotEmpty()) {
                val chosen = rows.filterIsInstance<ChatRow.Msg>().map { it.message }.filter { it.id in selected }
                com.chatua.app.ui.chat.SelectionBar(
                    count = selected.size,
                    canDelete = true,
                    onClose = { selected = emptySet() },
                    onForward = { forwardItems = chosen },
                    onCopy = {
                        clipboardManager.setText(AnnotatedString(chosen.sortedBy { it.timestamp }.joinToString("\n") { it.text }))
                        selected = emptySet()
                    },
                    onDelete = { deleteItems = chosen },
                )
            }
            if (chatSearch && selected.isEmpty()) {
                com.chatua.app.ui.chat.ChatSearchBar(
                    query = chatQuery,
                    onQuery = { chatQuery = it },
                    position = if (matches.isEmpty()) 0 else matchIdx.coerceIn(0, matches.size - 1) + 1,
                    total = matches.size,
                    onOlder = { if (matches.isNotEmpty()) matchIdx = (matchIdx + 1).coerceAtMost(matches.size - 1) },
                    onNewer = { if (matches.isNotEmpty()) matchIdx = (matchIdx - 1).coerceAtLeast(0) },
                    onClose = { chatSearch = false; chatQuery = ""; highlightId = null },
                )
            }
            }
            deleteItems?.let { items ->
                val forAll = items.all { m -> m.isOutgoing || m.remoteId == null || (groupLike && current?.can(Rights.DELETE) == true) }
                com.chatua.app.ui.chat.DeleteDialog(
                    count = items.size,
                    canForAll = forAll,
                    localOnly = items.all { it.remoteId == null },
                    onForMe = { items.forEach { vm.deleteForMe(it) }; deleteItems = null; selected = emptySet() },
                    onForAll = { items.forEach { vm.delete(it) }; deleteItems = null; selected = emptySet() },
                    onDismiss = { deleteItems = null },
                )
            }
            if (current != null && current.kind == ChatKind.GROUP && current.remoteId != null) {
                com.chatua.app.ui.chat.TopicBar(
                    topics = com.chatua.app.data.Topics.parse(current.topics),
                    selected = topic,
                    canEdit = current.can(Rights.CHANGE_INFO),
                    onSelect = { topic = it },
                    onAdd = { vm.addTopic(it) },
                    onDelete = { vm.deleteTopic(it); if (topic == it) topic = "" },
                )
            }
            if (current != null && current.kind == ChatKind.GROUP && current.remoteId != null) {
                com.chatua.app.ui.chat.VoiceBanner(
                    chat = current,
                    onOpen = { voiceDialog = true },
                )
            }
            if (voiceDialog && current != null) {
                com.chatua.app.ui.chat.VoiceDialog(
                    chat = current,
                    onDismiss = { voiceDialog = false },
                    onStarted = { if (current.canPost()) vm.send(context.getString(R.string.vc_started), null) },
                )
            }
            val pinnedId = current?.pinnedRemoteId
            if (pinnedId != null) {
                Surface(
                    color = colors.inputBar,
                    modifier = Modifier.fillMaxWidth().clickable {
                        if (pinnedIds.size > 1) {
                            pinsDialog = true
                        } else {
                            val index = rows.indexOfFirst { it is ChatRow.Msg && it.message.remoteId == pinnedId }
                            if (index >= 0) scope.launch { listState.animateScrollToItem(index) }
                        }
                    },
                ) {
                    Row(Modifier.padding(horizontal = 14.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.width(3.dp).height(30.dp).background(colors.accentText, RoundedCornerShape(2.dp)))
                        Column(Modifier.padding(start = 10.dp).weight(1f)) {
                            Text(
                                if (pinnedIds.size > 1) stringResource(R.string.pinned_count, pinnedIds.size) else stringResource(R.string.pinned_message),
                                color = colors.accentText, fontSize = 12.sp, fontWeight = FontWeight.Medium,
                            )
                            Text(com.chatua.app.text.Markup.strip(current?.pinnedText.orEmpty()), maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 13.sp)
                        }
                    }
                }
            }
            if (pinsDialog && current != null) {
                com.chatua.app.ui.chat.PinnedListDialog(
                    items = com.chatua.app.data.Pins.parse(current.pinsJson).asReversed(),
                    canUnpin = !groupLike || current.can(Rights.PIN),
                    onJump = { id ->
                        pinsDialog = false
                        val index = rows.indexOfFirst { it is ChatRow.Msg && it.message.remoteId == id }
                        if (index >= 0) scope.launch { listState.animateScrollToItem(index) }
                    },
                    onUnpin = { id -> vm.unpin(id) },
                    onDismiss = { pinsDialog = false },
                )
            }
          }
        },
        bottomBar = {
            if (isBlocked) {
                Surface(color = colors.inputBar, modifier = Modifier.fillMaxWidth()) {
                    Row(
                        Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(stringResource(R.string.blocked_strip), color = colors.meta, fontSize = 14.sp, modifier = Modifier.weight(1f))
                        androidx.compose.material3.TextButton(onClick = { vm.setBlocked(current?.peerUid.orEmpty(), false) }) {
                            Text(stringResource(R.string.unblock_user))
                        }
                    }
                }
            } else if (readOnly) {
                Surface(color = colors.inputBar, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        stringResource(if (current?.kind == ChatKind.GROUP) R.string.group_admins_only else R.string.channel_readonly),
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
                    if (groupLike && current != null) {
                        val groupInfo by remember(current.remoteId) { vm.members(current) }.collectAsStateWithLifecycle(initialValue = null)
                        val q = Regex("(?:^|\\s)@([A-Za-z0-9_]*)$").find(input)?.groupValues?.get(1)
                        if (q != null) {
                            com.chatua.app.ui.chat.MentionBar(groupInfo?.members.orEmpty(), q, vm.myUid) { uname ->
                                input = input.dropLast(q.length) + uname + " "
                            }
                        }
                    }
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
                            text = replyFragment?.takeIf { it.first == replyTarget.id }?.second ?: replyTarget.text,
                            onClose = { replyTo = null; replyFragment = null },
                        )
                    }
                    if (recording == MediaType.VIDEO) {
                        Box(Modifier.fillMaxWidth().padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
                            VideoNoteRecorder(
                                size = 220.dp,
                                stopRequest = videoStop,
                                onResult = { file, ms ->
                                    recording = null
                                    videoStop = 0
                                    if (file != null) vm.sendMedia(MediaType.VIDEO, file, ms, showError)
                                },
                            )
                        }
                    }
                    if (scheduledMsgs.isNotEmpty()) {
                        Surface(color = colors.inputBar, modifier = Modifier.fillMaxWidth().clickable { showScheduledList = true }) {
                            Text(
                                stringResource(R.string.org_scheduled_count, scheduledMsgs.size),
                                color = colors.accentText,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                            )
                        }
                    }
                    InputBar(
                        onSchedule = { if (input.isNotBlank() && editing == null) showSchedule = true },
                        recording = recording,
                        elapsedMs = elapsedMs,
                        cancelHint = cancelHint,
                        recMode = recMode,
                        onToggleMode = {
                            recMode = if (recMode == MediaType.VOICE) MediaType.VIDEO else MediaType.VOICE
                        },
                        onRecordStart = {
                            if (current?.canSendMedia() == false) {
                                android.widget.Toast.makeText(context, context.getString(R.string.media_off), android.widget.Toast.LENGTH_SHORT).show()
                                false
                            } else startRecording(recMode)
                        },
                        onRecordDrag = { cancelHint = it },
                        onRecordEnd = { endRecording(it) },
                        value = input,
                        onValueChange = { input = it },
                        navPadding = !showEmoji,
                        onEmoji = { showEmoji = !showEmoji },
                        onSend = {
                            val target = editing
                            if (target != null) vm.edit(target, input) else vm.send(input, replyTo, replyFragment?.takeIf { it.first == replyTo?.id }?.second)
                            input = ""
                            editing = null
                            replyTo = null
                        },
                        onSoon = { showAttach = true },
                    )
                    if (showEmoji) {
                        com.chatua.app.ui.chat.ChatMediaPanel(
                            emojis = emojis,
                            onEmoji = { input += it },
                            onSticker = { vm.sendSticker(it) },
                            gifs = gifs,
                            onGif = { f ->
                                val tmp = java.io.File(context.cacheDir, "gif_${System.currentTimeMillis()}.gif")
                                f.copyTo(tmp, overwrite = true)
                                vm.sendMedia(MediaType.GIF, tmp, 0, showError)
                            },
                            onAddGif = { gifPicker.launch("image/gif") },
                            onDeleteGif = { f -> f.delete(); gifs = com.chatua.app.media.GifLibrary.list(context) },
                            myStickers = myStickers,
                            onMySticker = { f ->
                                val tmp = java.io.File(context.cacheDir, "stk_${System.currentTimeMillis()}.webp")
                                f.copyTo(tmp, overwrite = true)
                                vm.sendMedia(MediaType.IMAGE_STICKER, tmp, 0, showError)
                            },
                            onRemoteSticker = { f ->
                                val tmp = java.io.File(context.cacheDir, "rstk_${System.currentTimeMillis()}.gif")
                                f.copyTo(tmp, overwrite = true)
                                vm.sendMedia(MediaType.GIF_STICKER, tmp, 0, showError)
                            },
                            onAddMySticker = { stickerPicker.launch("image/*") },
                            onDeleteMySticker = { f -> f.delete(); myStickers = com.chatua.app.media.StickerLibrary.list(context) },
                        )
                    }
                }
            }
        },
    ) { padding ->
        EmbroideryBackground(Modifier.fillMaxSize(), wallpaper = wallpaperBmp) {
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
                                canEdit = message.mediaType == MediaType.TEXT && ((message.isOutgoing && current?.kind != ChatKind.CHANNEL) ||
                                    (groupLike && current?.can(Rights.EDIT) == true)),
                                pinState = when {
                                    message.remoteId == null || (groupLike && current?.can(Rights.PIN) != true) -> 0
                                    pinnedIds.contains(message.remoteId) -> 2
                                    else -> 1
                                },
                                onPin = { vm.pin(message) },
                                showSender = current?.kind == ChatKind.GROUP,
                                chatTitle = current?.title.orEmpty(),
                                linkPreviews = linkPreviewsOn,
                                modifier = Modifier.animateItem(),
                                canDelete = message.isOutgoing || message.remoteId == null ||
                                    (groupLike && current?.can(Rights.DELETE) == true),
                                onReply = {
                                    replyTo = message
                                    editing = null
                                },
                                onEdit = {
                                    editing = message
                                    replyTo = null
                                    input = message.text
                                },
                                onDelete = { deleteItems = listOf(message) },
                                highlight = message.id == highlightId,
                                selected = message.id in selected,
                                selectionMode = selected.isNotEmpty(),
                                onToggleSelect = { selected = if (message.id in selected) selected - message.id else selected + message.id },
                                onForward = { forwardItems = listOf(message) },
                                onReplyFragment = { fragmentTarget = message },
                                onTranslate = { translateText = message.text },
                                myUid = vm.myUid,
                                onReact = { vm.react(message, it) },
                                onOpenUser = { uid, name -> onOpenUser(uid, 0L, name) },
                                progress = p2pProgress[message.remoteId],
                                onSaveSticker = {
                                    val bmp = message.mediaPath?.let { com.chatua.app.media.StickerLibrary.loadFile(it) }
                                    if (bmp != null && com.chatua.app.media.StickerLibrary.save(context, bmp) != null) {
                                        myStickers = com.chatua.app.media.StickerLibrary.list(context)
                                        Toast.makeText(context, R.string.stk_saved, Toast.LENGTH_SHORT).show()
                                    }
                                },
                                onDownload = { vm.download(message, showError) },
                                onQuoteClick = {
                                    val target = message.replyToRemoteId
                                    val index = rows.indexOfFirst {
                                        it is ChatRow.Msg && it.message.remoteId == target
                                    }
                                    if (target != null && index >= 0) {
                                        scope.launch { listState.animateScrollToItem(index) }
                                    }
                                },
                                onCallBack = {
                                    val peer = current?.peerUid
                                    if (!peer.isNullOrBlank()) {
                                        val name = current.title
                                        val go = { (context.applicationContext as com.chatua.app.ChatUaApp).container.calls.start(peer, name) }
                                        if (androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.RECORD_AUDIO) ==
                                            android.content.pm.PackageManager.PERMISSION_GRANTED
                                        ) go() else {
                                            pendingCall = go
                                            callPermission.launch(android.Manifest.permission.RECORD_AUDIO)
                                        }
                                    }
                                },
                                onOpenGame = onOpenGame,
                                onOpenTrack = { detailTrack = it },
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
    pinState: Int,
    onPin: () -> Unit,
    showSender: Boolean,
    chatTitle: String = "",
    canDelete: Boolean,
    linkPreviews: Boolean,
    modifier: Modifier = Modifier,
    onReply: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    selected: Boolean,
    highlight: Boolean,
    selectionMode: Boolean,
    onToggleSelect: () -> Unit,
    onForward: () -> Unit,
    onReplyFragment: () -> Unit,
    onTranslate: () -> Unit,
    myUid: String?,
    onReact: (String?) -> Unit,
    onOpenUser: (String, String) -> Unit,
    progress: Int?,
    onSaveSticker: () -> Unit,
    onDownload: () -> Unit,
    onQuoteClick: () -> Unit,
    onCallBack: () -> Unit = {},
    onOpenGame: (String) -> Unit = {},
    onOpenTrack: (com.chatua.app.media.Track) -> Unit = {},
) {
    val colors = LocalChatColors.current
    val clipboard = LocalClipboardManager.current
    var menu by remember { mutableStateOf(false) }

    val shape = if (message.isOutgoing) {
        RoundedCornerShape(20.dp, 20.dp, 5.dp, 20.dp)
    } else {
        RoundedCornerShape(20.dp, 20.dp, 20.dp, 5.dp)
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(if (highlight) colors.accentText.copy(alpha = 0.3f) else if (selected) colors.accentText.copy(alpha = 0.18f) else Color.Transparent)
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
                shadowElevation = if (message.mediaType == MediaType.STICKER || message.mediaType == MediaType.IMAGE_STICKER || message.mediaType == MediaType.GIF_STICKER) 0.dp else 1.dp,
                modifier = Modifier
                    .widthIn(max = 300.dp)
                    .background(if (message.mediaType == MediaType.STICKER || message.mediaType == MediaType.IMAGE_STICKER || message.mediaType == MediaType.GIF_STICKER) SolidColor(Color.Transparent) else bubbleBrush, shape)
                    .combinedClickable(onClick = { if (selectionMode) onToggleSelect() }, onLongClick = { if (selectionMode) onToggleSelect() else menu = true }),
            ) {
                Column(Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
                    if (showSender && !message.isOutgoing && (message.anon || !message.senderName.isNullOrBlank())) {
                        Text(
                            if (message.anon) chatTitle else message.senderName.orEmpty(),
                            color = colors.accentText,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                        )
                    }
                    if (message.forwardFrom != null) {
                        Text(
                            stringResource(R.string.ms_fwd_from, message.forwardFrom.orEmpty()),
                            color = quoteColor,
                            fontSize = 12.sp,
                            fontStyle = androidx.compose.ui.text.font.FontStyle.Italic,
                            maxLines = 1,
                        )
                    }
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
                                    com.chatua.app.text.Markup.strip(quote),
                                    fontSize = 13.sp,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    color = textColor.copy(alpha = 0.8f),
                                )
                            }
                        }
                    }
                    when (message.mediaType) {
                        MediaType.STICKER -> Text(message.text, fontSize = 72.sp)
                        MediaType.GIF_STICKER -> message.mediaPath?.let { com.chatua.app.ui.chat.GifView(it, Modifier.size(160.dp)) }
                        MediaType.IMAGE_STICKER -> message.mediaPath?.let { com.chatua.app.ui.chat.StickerImage(it) }
                        MediaType.GIF -> {
                            val path = message.mediaPath
                            if (path != null) {
                                com.chatua.app.ui.chat.GifView(path, Modifier.width(220.dp))
                            } else Text(message.text, fontSize = 16.sp, color = textColor)
                        }
                        MediaType.IMAGE, MediaType.VIDEO_FILE, MediaType.FILE ->
                            if (com.chatua.app.ui.chat.isOnce(message)) com.chatua.app.ui.chat.OnceContent(message, textColor, quoteColor, progress, onDownload)
                            else com.chatua.app.ui.chat.FileContent(message, textColor, quoteColor, progress, onDownload)
                        MediaType.POLL -> com.chatua.app.ui.chat.PollContent(message, myUid, textColor, quoteColor, onReact)
                        MediaType.LOCATION -> com.chatua.app.ui.chat.LocationContent(message, textColor, quoteColor)
                        MediaType.CONTACT -> com.chatua.app.ui.chat.ContactContent(message, textColor, quoteColor, onOpenUser)
                        MediaType.CALL -> com.chatua.app.ui.chat.CallLogContent(message, textColor, quoteColor, onCallBack)
                        MediaType.GAME_TTT -> com.chatua.app.ui.chat.GameInviteContent(message, textColor, quoteColor, onOpenGame)
                        MediaType.MUSIC -> com.chatua.app.ui.chat.MusicShareContent(message, textColor, quoteColor, onOpenTrack)
                        MediaType.VOICE -> VoiceContent(message, textColor)
                        MediaType.VIDEO -> {
                            val path = message.mediaPath
                            if (path != null) {
                                VideoNotePlayer(path, message.durationMs, 190.dp)
                            } else {
                                Text(message.text, fontSize = 16.sp, color = textColor)
                            }
                        }
                        else -> {
                            Text(
                                text = com.chatua.app.text.Markup.render(
                                    message.text,
                                    linkColor = if (message.isOutgoing) colors.onOutgoing else colors.accentText,
                                    codeBackground = textColor.copy(alpha = 0.12f),
                                ),
                                fontSize = 16.sp,
                                color = textColor,
                            )
                            val url = if (linkPreviews) com.chatua.app.text.Markup.firstUrl(message.text) else null
                            if (url != null) {
                                com.chatua.app.ui.chat.LinkPreviewCard(url, textColor, quoteColor)
                            }
                        }
                    }
                    if (message.mediaType != MediaType.POLL) com.chatua.app.ui.chat.ReactionChips(
                        reactions = com.chatua.app.data.Reactions.parse(message.reactions),
                        myUid = myUid,
                        textColor = textColor,
                        onReact = onReact,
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
                if (message.remoteId != null) {
                    val mine = com.chatua.app.data.Reactions.parse(message.reactions)[myUid]
                    Row(Modifier.padding(horizontal = 8.dp)) {
                        com.chatua.app.ui.chat.quickReactions.forEach { e ->
                            Text(
                                e,
                                fontSize = 24.sp,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(if (e == mine) colors.accentText.copy(alpha = 0.25f) else Color.Transparent)
                                    .clickable { onReact(if (e == mine) null else e); menu = false }
                                    .padding(6.dp),
                            )
                        }
                    }
                }
                if ((message.mediaType == MediaType.IMAGE || message.mediaType == MediaType.IMAGE_STICKER) && message.mediaPath != null) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.stk_save_from_chat)) },
                        onClick = { onSaveSticker(); menu = false },
                    )
                }
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.ms_forward)) },
                    onClick = { onForward(); menu = false },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.ms_select)) },
                    onClick = { onToggleSelect(); menu = false },
                )
                if (message.mediaType == MediaType.TEXT) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.frag_title)) },
                        onClick = { onReplyFragment(); menu = false },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.tr_title)) },
                        onClick = { onTranslate(); menu = false },
                    )
                }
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
                if (pinState != 0) {
                    DropdownMenuItem(
                        text = { Text(stringResource(if (pinState == 2) R.string.menu_unpin else R.string.menu_pin)) },
                        onClick = {
                            onPin()
                            menu = false
                        },
                    )
                }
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
                run {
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

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun InputBar(
    onSchedule: () -> Unit,
    recording: Int?,
    elapsedMs: Long,
    cancelHint: Boolean,
    recMode: Int,
    onToggleMode: () -> Unit,
    onRecordStart: () -> Boolean,
    onRecordDrag: (Boolean) -> Unit,
    onRecordEnd: (Boolean) -> Unit,
    value: String,
    onValueChange: (String) -> Unit,
    navPadding: Boolean,
    onEmoji: () -> Unit,
    onSend: () -> Unit,
    onSoon: () -> Unit,
) {
    val colors = LocalChatColors.current
    var tfv by remember { mutableStateOf(androidx.compose.ui.text.input.TextFieldValue(value)) }
    var focused by remember { mutableStateOf(false) }
    // Внешнее изменение текста (очистка после отправки, эмодзи, правка) подтягиваем в поле.
    androidx.compose.runtime.LaunchedEffect(value) {
        if (tfv.text != value) tfv = androidx.compose.ui.text.input.TextFieldValue(value, androidx.compose.ui.text.TextRange(value.length))
    }
    val toolbar = remember { com.chatua.app.ui.chat.FormatToolbar() }
    toolbar.onFormat = { marker ->
        val sel = tfv.selection
        val t = tfv.text
        val a = sel.min
        val b = sel.max
        val updated = androidx.compose.ui.text.input.TextFieldValue(
            t.substring(0, a) + marker + t.substring(a, b) + marker + t.substring(b),
            androidx.compose.ui.text.TextRange(a + marker.length, b + marker.length),
        )
        tfv = updated
        onValueChange(updated.text)
    }
    Surface(color = colors.inputBar, modifier = Modifier.fillMaxWidth()) {
      Column {
        toolbar.Menu()
        Row(
            modifier = Modifier
                .then(if (navPadding) Modifier.navigationBarsPadding() else Modifier)
                .padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (recording != null) {
                RecordingStrip(elapsedMs, cancelHint, Modifier.weight(1f))
            } else {
                IconButton(onClick = onEmoji) {
                    Icon(Icons.Filled.EmojiEmotions, contentDescription = stringResource(R.string.emoji), tint = colors.meta)
                }
                androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalTextToolbar provides toolbar) {
                TextField(
                    value = tfv,
                    onValueChange = { tfv = it; onValueChange(it.text) },
                    modifier = Modifier.weight(1f).onFocusChanged { focused = it.isFocused },
                    placeholder = { Text(stringResource(R.string.message_hint), color = colors.meta) },
                    maxLines = 5,
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Color.Transparent,
                        unfocusedContainerColor = Color.Transparent,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                    ),
                )
                }
                IconButton(onClick = onSoon) {
                    Icon(Icons.Filled.AttachFile, contentDescription = stringResource(R.string.attach), tint = colors.meta)
                }
            }
            if (value.isNotBlank()) {
                Box(
                    Modifier.size(48.dp).clip(CircleShape).combinedClickable(onClick = onSend, onLongClick = onSchedule),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.Send,
                        contentDescription = stringResource(R.string.send),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            } else {
                RecordButton(
                    mode = recMode,
                    recording = recording != null,
                    onToggleMode = onToggleMode,
                    onStart = onRecordStart,
                    onDrag = onRecordDrag,
                    onEnd = onRecordEnd,
                )
            }
        }
      }
    }
}

/** Полоска записи вместо поля ввода: пульсирующая точка, таймер и подсказка. */
@Composable
private fun RecordingStrip(elapsedMs: Long, cancelHint: Boolean, modifier: Modifier) {
    val colors = LocalChatColors.current
    val pulse = androidx.compose.animation.core.rememberInfiniteTransition(label = "rec")
    val alpha by pulse.animateFloat(
        initialValue = 0.3f,
        targetValue = 1f,
        animationSpec = androidx.compose.animation.core.infiniteRepeatable(
            androidx.compose.animation.core.tween(600),
            androidx.compose.animation.core.RepeatMode.Reverse,
        ),
        label = "dot",
    )
    val seconds = (elapsedMs / 1000).toInt()
    Row(modifier.padding(start = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(Color(0xFFE5484D).copy(alpha = alpha)),
        )
        Text(
            "%d:%02d".format(seconds / 60, seconds % 60),
            modifier = Modifier.padding(start = 8.dp),
            fontSize = 16.sp,
        )
        Spacer(Modifier.weight(1f))
        Text(
            stringResource(if (cancelHint) R.string.rec_release_cancel else R.string.rec_slide_cancel),
            fontSize = 13.sp,
            color = if (cancelHint) Color(0xFFE5484D) else colors.meta,
            modifier = Modifier.padding(end = 8.dp),
        )
    }
}

/**
 * Кнопка записи как в Telegram: короткий тап переключает «голосовое / кружок»,
 * удержание записывает, отпустил — отправилось, увёл палец влево — отмена.
 */
@Composable
private fun RecordButton(
    mode: Int,
    recording: Boolean,
    onToggleMode: () -> Unit,
    onStart: () -> Boolean,
    onDrag: (Boolean) -> Unit,
    onEnd: (Boolean) -> Unit,
) {
    val colors = LocalChatColors.current
    val toggle = rememberUpdatedState(onToggleMode)
    val start = rememberUpdatedState(onStart)
    val drag = rememberUpdatedState(onDrag)
    val end = rememberUpdatedState(onEnd)
    val cancelPx = with(androidx.compose.ui.platform.LocalDensity.current) { 90.dp.toPx() }
    Box(
        Modifier
            .size(48.dp)
            .clip(CircleShape)
            .background(if (recording) MaterialTheme.colorScheme.primary.copy(alpha = 0.25f) else Color.Transparent)
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val up = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) { waitForUpOrCancellation() }
                    if (up != null) {
                        toggle.value()
                        return@awaitEachGesture
                    }
                    if (!start.value()) {
                        // Нет разрешения или ошибка: дожидаемся, пока палец поднимут.
                        do {
                            val e = awaitPointerEvent()
                        } while (e.changes.any { it.pressed })
                        return@awaitEachGesture
                    }
                    var cancel = false
                    do {
                        val event = awaitPointerEvent()
                        val change = event.changes.first()
                        val now = change.position.x - down.position.x < -cancelPx
                        if (now != cancel) {
                            cancel = now
                            drag.value(cancel)
                        }
                        change.consume()
                    } while (event.changes.any { it.pressed })
                    end.value(cancel)
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            if (mode == MediaType.VIDEO) Icons.Filled.Videocam else Icons.Filled.Mic,
            contentDescription = stringResource(if (mode == MediaType.VIDEO) R.string.video_note else R.string.voice),
            tint = if (recording) MaterialTheme.colorScheme.primary else colors.meta,
        )
    }
}
