package com.chatua.app.ui.chat

import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.widget.ImageView
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import kotlinx.coroutines.launch
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.chatua.app.R
import androidx.compose.ui.focus.focusRequester
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.shape.CircleShape
import com.chatua.app.data.can
import androidx.compose.foundation.verticalScroll
import com.chatua.app.ui.displayTitle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Close
import com.chatua.app.data.LinkPreview
import com.chatua.app.data.LinkPreviews
import com.chatua.app.ui.theme.LocalChatColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

// ---------- Панель форматирования над полем ввода ----------

/** Кнопки «жирный / курсив / зачёркнутый / код»: оборачивают выделенный текст знаками разметки. */
@Composable
fun FormatBar(onFormat: (String) -> Unit) {
    val colors = LocalChatColors.current
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp)) {
        FormatButton("B", stringResource(R.string.fmt_bold), colors.accentText, FontWeight.Bold) { onFormat("**") }
        FormatButton("I", stringResource(R.string.fmt_italic), colors.accentText, fontStyle = FontStyle.Italic) { onFormat("__") }
        FormatButton("S", stringResource(R.string.fmt_strike), colors.accentText, decoration = TextDecoration.LineThrough) { onFormat("~~") }
        FormatButton("</>", stringResource(R.string.fmt_code), colors.accentText, family = FontFamily.Monospace) { onFormat("`") }
    }
}

@Composable
private fun FormatButton(
    label: String,
    description: String,
    color: Color,
    weight: FontWeight? = null,
    fontStyle: FontStyle? = null,
    decoration: TextDecoration? = null,
    family: FontFamily? = null,
    onClick: () -> Unit,
) {
    Box(
        Modifier.padding(end = 6.dp).clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 6.dp),
    ) {
        Text(
            label, color = color, fontSize = 16.sp, fontWeight = weight, fontStyle = fontStyle,
            textDecoration = decoration, fontFamily = family,
        )
    }
}

// ---------- Предпросмотр ссылки ----------

@Composable
fun LinkPreviewCard(url: String, textColor: Color, accent: Color) {
    val preview by produceState<LinkPreview?>(null, url) { value = LinkPreviews.load(url) }
    val p = preview ?: return
    val uri = LocalUriHandler.current
    Column(
        Modifier.padding(top = 6.dp).fillMaxWidth().clip(RoundedCornerShape(8.dp))
            .clickable { runCatching { uri.openUri(p.url) } },
    ) {
        Row {
            Box(Modifier.width(3.dp).height(IntrinsicHeight(p)).background(accent, RoundedCornerShape(2.dp)))
            Column(Modifier.padding(start = 8.dp)) {
                Text(p.site, color = accent, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1)
                if (p.title.isNotEmpty()) {
                    Text(p.title, color = textColor, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                if (p.description.isNotEmpty()) {
                    Text(p.description, color = textColor.copy(alpha = 0.85f), fontSize = 13.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        p.image?.let {
            Image(
                bitmap = it.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.padding(top = 6.dp).fillMaxWidth().height(150.dp).clip(RoundedCornerShape(8.dp)),
            )
        }
    }
}

private fun IntrinsicHeight(p: LinkPreview) = (if (p.description.isNotEmpty()) 64 else 44).dp

// ---------- GIF ----------

/** Анимированная GIF в сообщении (Android 9+ — с анимацией, ниже — первый кадр). */
@Composable
fun GifView(path: String, modifier: Modifier = Modifier) {
    val drawable by produceState<Drawable?>(null, path) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                if (Build.VERSION.SDK_INT >= 28) {
                    ImageDecoder.decodeDrawable(ImageDecoder.createSource(File(path)))
                } else {
                    Drawable.createFromPath(path)
                }
            }.getOrNull()
        }
    }
    AndroidView(
        factory = { ctx -> ImageView(ctx).apply { adjustViewBounds = true; scaleType = ImageView.ScaleType.FIT_CENTER } },
        update = { view ->
            view.setImageDrawable(drawable)
            if (Build.VERSION.SDK_INT >= 28) {
                (drawable as? AnimatedImageDrawable)?.let {
                    it.repeatCount = AnimatedImageDrawable.REPEAT_INFINITE
                    it.start()
                }
            }
        },
        modifier = modifier,
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GifThumb(file: File, onClick: () -> Unit, onLongClick: () -> Unit) {
    val bitmap by produceState<android.graphics.Bitmap?>(null, file.path) {
        value = withContext(Dispatchers.IO) {
            runCatching { BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = 4 }) }.getOrNull()
        }
    }
    Box(
        Modifier.padding(3.dp).size(100.dp).clip(RoundedCornerShape(10.dp))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
    ) {
        bitmap?.let { Image(it.asImageBitmap(), null, contentScale = ContentScale.Crop, modifier = Modifier.size(100.dp)) }
    }
}

// ---------- Панель: эмодзи, стикеры, GIF ----------

@Composable
private fun RemoteThumb(gif: com.chatua.app.media.RemoteGif, onClick: () -> Unit) {
    val bmp by produceState<android.graphics.Bitmap?>(null, gif.thumbUrl) { value = com.chatua.app.media.GifSearch.thumbnail(gif.thumbUrl) }
    Box(
        Modifier.padding(3.dp).size(100.dp).clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant).clickable(onClick = onClick),
    ) {
        bmp?.let { Image(it.asImageBitmap(), null, contentScale = ContentScale.Crop, modifier = Modifier.size(100.dp)) }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MyStickerThumb(file: File, onClick: () -> Unit, onLongClick: () -> Unit) {
    val bmp by produceState<android.graphics.Bitmap?>(null, file.path) {
        value = withContext(Dispatchers.IO) { runCatching { BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = 4 }) }.getOrNull() }
    }
    Box(Modifier.padding(6.dp).size(76.dp).clip(RoundedCornerShape(10.dp)).combinedClickable(onClick = onClick, onLongClick = onLongClick)) {
        bmp?.let { Image(it.asImageBitmap(), null, contentScale = ContentScale.Fit, modifier = Modifier.size(76.dp)) }
    }
}

private val stickerPacks = listOf(
    listOf("😀", "😂", "🥹", "😍", "🥰", "😎", "🤩", "🤔", "😴", "😭", "😡", "🥳", "🤯", "😱", "🤗", "🙄", "😏", "🤪"),
    listOf("🐶", "🐱", "🐭", "🐹", "🐰", "🦊", "🐻", "🐼", "🐨", "🐯", "🦁", "🐮", "🐷", "🐸", "🐵", "🐔", "🐧", "🦄", "🐢", "🦋"),
    listOf("🍕", "🍔", "🍟", "🌭", "🍿", "🍩", "🍪", "🎂", "🍫", "🍎", "🍓", "🍉", "🍺", "☕", "🍷", "🥂"),
    listOf("👍", "👎", "👏", "🙏", "🤝", "💪", "👌", "✌️", "🤞", "🫶", "❤️", "🔥", "💯", "🎉", "✨", "💔"),
    listOf("🚀", "🎁", "🏆", "🎮", "⚽", "🎵", "💡", "📌", "🌈", "☀️", "🌙", "⭐"),
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ChatMediaPanel(
    emojis: List<String>,
    onEmoji: (String) -> Unit,
    onSticker: (String) -> Unit,
    gifs: List<File>,
    onGif: (File) -> Unit,
    onAddGif: () -> Unit,
    onDeleteGif: (File) -> Unit,
    myStickers: List<File>,
    onMySticker: (File) -> Unit,
    onAddMySticker: () -> Unit,
    onRemoteSticker: (File) -> Unit,
    onDeleteMySticker: (File) -> Unit,
) {
    val colors = LocalChatColors.current
    var tab by remember { mutableIntStateOf(0) }
    var pack by remember { mutableIntStateOf(0) }
    var query by remember { mutableStateOf("") }
    var stickerQuery by remember { mutableStateOf("") }
    var remoteStickers by remember { mutableStateOf<List<com.chatua.app.media.RemoteGif>>(emptyList()) }
    var remote by remember { mutableStateOf<List<com.chatua.app.media.RemoteGif>>(emptyList()) }
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    androidx.compose.runtime.LaunchedEffect(tab, pack, stickerQuery) {
        if (tab == 1 && pack == stickerPacks.size + 1 && com.chatua.app.media.GifSearch.enabled) {
            if (stickerQuery.isNotEmpty()) kotlinx.coroutines.delay(450)
            remoteStickers = com.chatua.app.media.GifSearch.search(stickerQuery, stickers = true)
        }
    }
    androidx.compose.runtime.LaunchedEffect(tab, query) {
        if (tab == 2 && com.chatua.app.media.GifSearch.enabled) {
            if (query.isNotEmpty()) kotlinx.coroutines.delay(450)
            remote = com.chatua.app.media.GifSearch.search(query)
        }
    }
    Surface(color = colors.inputBar, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.navigationBarsPadding()) {
            Row(Modifier.padding(horizontal = 8.dp)) {
                listOf("😀", stringResource(R.string.stickers), "GIF").forEachIndexed { i, label ->
                    Box(
                        Modifier.padding(horizontal = 4.dp, vertical = 4.dp).clip(RoundedCornerShape(12.dp))
                            .background(if (tab == i) colors.accentText.copy(alpha = 0.18f) else Color.Transparent)
                            .clickable { tab = i }.padding(horizontal = 14.dp, vertical = 6.dp),
                    ) {
                        Text(label, color = if (tab == i) colors.accentText else colors.meta, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }
            Box(Modifier.height(220.dp)) {
                when (tab) {
                    0 -> LazyVerticalGrid(columns = GridCells.Fixed(8), modifier = Modifier.fillMaxWidth()) {
                        items(emojis) { e ->
                            Box(Modifier.clickable { onEmoji(e) }.padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                                Text(e, fontSize = 24.sp)
                            }
                        }
                    }
                    1 -> Column {
                        Row(Modifier.padding(horizontal = 8.dp)) {
                            (stickerPacks.map { it.first() } + "⭐" + "🔍").forEachIndexed { i, first ->
                                Box(
                                    Modifier.padding(2.dp).clip(RoundedCornerShape(10.dp))
                                        .background(if (pack == i) colors.accentText.copy(alpha = 0.18f) else Color.Transparent)
                                        .clickable { pack = i }.padding(horizontal = 10.dp, vertical = 4.dp),
                                ) { Text(first, fontSize = 22.sp) }
                            }
                        }
                        if (pack == stickerPacks.size + 1) {
                            if (com.chatua.app.media.GifSearch.enabled) {
                                androidx.compose.material3.OutlinedTextField(
                                    value = stickerQuery,
                                    onValueChange = { stickerQuery = it },
                                    singleLine = true,
                                    placeholder = { Text(stringResource(R.string.stk_search)) },
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                                    shape = RoundedCornerShape(14.dp),
                                )
                                LazyVerticalGrid(columns = GridCells.Adaptive(96.dp), modifier = Modifier.fillMaxWidth()) {
                                    items(remoteStickers, key = { "s" + it.id }) { r ->
                                        RemoteThumb(r) {
                                            scope.launch {
                                                val file = com.chatua.app.media.GifSearch.download(context, r)
                                                if (file != null) { onRemoteSticker(file); file.delete() }
                                            }
                                        }
                                    }
                                }
                            } else {
                                Text(stringResource(R.string.stk_no_key), modifier = Modifier.padding(16.dp))
                            }
                        } else if (pack == stickerPacks.size) {
                            LazyVerticalGrid(columns = GridCells.Fixed(4), modifier = Modifier.fillMaxWidth()) {
                                item {
                                    Box(
                                        Modifier.padding(6.dp).size(76.dp).clip(RoundedCornerShape(14.dp))
                                            .background(MaterialTheme.colorScheme.surfaceVariant).clickable(onClick = onAddMySticker),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                            Icon(Icons.Filled.Add, contentDescription = null)
                                            Text(stringResource(R.string.stk_create), fontSize = 11.sp)
                                        }
                                    }
                                }
                                items(myStickers, key = { it.path }) { f -> MyStickerThumb(f, onClick = { onMySticker(f) }, onLongClick = { onDeleteMySticker(f) }) }
                            }
                        } else LazyVerticalGrid(columns = GridCells.Fixed(4), modifier = Modifier.fillMaxWidth()) {
                            items(stickerPacks.getOrElse(pack) { emptyList() }) { e ->
                                Box(Modifier.clickable { onSticker(e) }.padding(vertical = 6.dp), contentAlignment = Alignment.Center) {
                                    Text(e, fontSize = 44.sp)
                                }
                            }
                        }
                    }
                    else -> Column {
                    if (com.chatua.app.media.GifSearch.enabled) {
                        androidx.compose.material3.OutlinedTextField(
                            value = query,
                            onValueChange = { query = it },
                            singleLine = true,
                            placeholder = { Text(stringResource(R.string.gif_search)) },
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                            shape = RoundedCornerShape(14.dp),
                        )
                    }
                    LazyVerticalGrid(columns = GridCells.Adaptive(106.dp), modifier = Modifier.fillMaxWidth()) {
                        item {
                            Box(
                                Modifier.padding(3.dp).size(100.dp).clip(RoundedCornerShape(10.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant).clickable(onClick = onAddGif),
                                contentAlignment = Alignment.Center,
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.gif_add))
                                    Text(stringResource(R.string.gif_add), fontSize = 12.sp)
                                }
                            }
                        }
                        items(gifs, key = { it.path }) { f ->
                            GifThumb(f, onClick = { onGif(f) }, onLongClick = { onDeleteGif(f) })
                        }
                        items(remote, key = { "r" + it.id }) { r ->
                            RemoteThumb(r) {
                                scope.launch {
                                    val file = com.chatua.app.media.GifSearch.download(context, r)
                                    if (file != null) { onGif(file); file.delete() }
                                }
                            }
                        }
                    }
                    }
                }
            }
        }
    }
}

// ---------- Всплывающее меню при выделении текста (как в Telegram) ----------

/** Заменяет стандартное меню выделения: форматирование + копировать/вырезать/вставить. */
class FormatToolbar : androidx.compose.ui.platform.TextToolbar {
    var onFormat: (String) -> Unit = {}
    private var rect by androidx.compose.runtime.mutableStateOf<androidx.compose.ui.geometry.Rect?>(null)
    private var copy: (() -> Unit)? = null
    private var cut: (() -> Unit)? = null
    private var paste: (() -> Unit)? = null
    private var selectAll: (() -> Unit)? = null

    override val status: androidx.compose.ui.platform.TextToolbarStatus
        get() = if (rect != null) androidx.compose.ui.platform.TextToolbarStatus.Shown
        else androidx.compose.ui.platform.TextToolbarStatus.Hidden

    override fun hide() { rect = null }

    override fun showMenu(
        rect: androidx.compose.ui.geometry.Rect,
        onCopyRequested: (() -> Unit)?,
        onPasteRequested: (() -> Unit)?,
        onCutRequested: (() -> Unit)?,
        onSelectAllRequested: (() -> Unit)?,
    ) {
        copy = onCopyRequested; paste = onPasteRequested; cut = onCutRequested; selectAll = onSelectAllRequested
        this.rect = rect
    }

    @Composable
    fun Menu() {
        val r = rect ?: return
        val colors = LocalChatColors.current
        val provider = remember(r) {
            object : androidx.compose.ui.window.PopupPositionProvider {
                override fun calculatePosition(
                    anchorBounds: androidx.compose.ui.unit.IntRect,
                    windowSize: androidx.compose.ui.unit.IntSize,
                    layoutDirection: androidx.compose.ui.unit.LayoutDirection,
                    popupContentSize: androidx.compose.ui.unit.IntSize,
                ): androidx.compose.ui.unit.IntOffset {
                    val x = (r.left.toInt()).coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0))
                    val above = r.top.toInt() - popupContentSize.height - 16
                    val y = if (above >= 0) above else r.bottom.toInt() + 16
                    return androidx.compose.ui.unit.IntOffset(x, y)
                }
            }
        }
        androidx.compose.ui.window.Popup(popupPositionProvider = provider) {
            Surface(shape = RoundedCornerShape(14.dp), color = colors.inputBar, shadowElevation = 8.dp) {
                Row(Modifier.widthIn(max = 300.dp).horizontalScroll(androidx.compose.foundation.rememberScrollState()).padding(horizontal = 4.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    fun act(f: (() -> Unit)?) { f?.invoke(); rect = null }
                    MenuItem(stringResource(com.chatua.app.R.string.fmt_bold), weight = FontWeight.Bold) { onFormat("**"); rect = null }
                    MenuItem(stringResource(com.chatua.app.R.string.fmt_italic), style = FontStyle.Italic) { onFormat("__"); rect = null }
                    MenuItem(stringResource(com.chatua.app.R.string.fmt_strike), decoration = TextDecoration.LineThrough) { onFormat("~~"); rect = null }
                    MenuItem(stringResource(com.chatua.app.R.string.fmt_code), family = FontFamily.Monospace) { onFormat("`"); rect = null }
                    copy?.let { f -> MenuItem(stringResource(android.R.string.copy)) { act(f) } }
                    cut?.let { f -> MenuItem(stringResource(android.R.string.cut)) { act(f) } }
                    paste?.let { f -> MenuItem(stringResource(android.R.string.paste)) { act(f) } }
                    selectAll?.let { f -> MenuItem(stringResource(android.R.string.selectAll)) { f() } }
                }
            }
        }
    }

    @Composable
    private fun MenuItem(
        label: String,
        weight: FontWeight? = null,
        style: FontStyle? = null,
        decoration: TextDecoration? = null,
        family: FontFamily? = null,
        onClick: () -> Unit,
    ) {
        Box(Modifier.clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 10.dp)) {
            Text(
                label, color = LocalChatColors.current.accentText, fontSize = 15.sp, fontWeight = weight,
                fontStyle = style, textDecoration = decoration, fontFamily = family, maxLines = 1,
            )
        }
    }
}

// ---------- Отправка по расписанию ----------

@Composable
fun ScheduleDialog(onDismiss: () -> Unit, onPick: (Long) -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.org_schedule_title)) },
        text = {
            Column {
                androidx.compose.material3.TextButton(onClick = { onPick(System.currentTimeMillis() + 3_600_000L) }) {
                    Text(stringResource(R.string.org_sched_hour))
                }
                androidx.compose.material3.TextButton(onClick = {
                    val c = java.util.Calendar.getInstance()
                    c.add(java.util.Calendar.DAY_OF_YEAR, 1)
                    c.set(java.util.Calendar.HOUR_OF_DAY, 9)
                    c.set(java.util.Calendar.MINUTE, 0)
                    c.set(java.util.Calendar.SECOND, 0)
                    onPick(c.timeInMillis)
                }) { Text(stringResource(R.string.org_sched_tomorrow)) }
                androidx.compose.material3.TextButton(onClick = {
                    val now = java.util.Calendar.getInstance()
                    android.app.DatePickerDialog(context, { _, y, m, d ->
                        android.app.TimePickerDialog(context, { _, h, min ->
                            val c = java.util.Calendar.getInstance()
                            c.set(y, m, d, h, min, 0)
                            onPick(c.timeInMillis)
                        }, now.get(java.util.Calendar.HOUR_OF_DAY), now.get(java.util.Calendar.MINUTE), true).show()
                    }, now.get(java.util.Calendar.YEAR), now.get(java.util.Calendar.MONTH), now.get(java.util.Calendar.DAY_OF_MONTH)).show()
                }) { Text(stringResource(R.string.org_sched_pick)) }
            }
        },
        confirmButton = {},
        dismissButton = { androidx.compose.material3.TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
fun ScheduledListDialog(items: List<com.chatua.app.data.Scheduled>, onCancel: (Long) -> Unit, onDismiss: () -> Unit) {
    val fmt = remember { java.text.SimpleDateFormat("d MMM, HH:mm", java.util.Locale.getDefault()) }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.org_scheduled_title)) },
        text = {
            Column {
                if (items.isEmpty()) Text(stringResource(R.string.org_scheduled_none))
                items.forEach { item ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(fmt.format(java.util.Date(item.at)), fontSize = 12.sp, color = LocalChatColors.current.accentText)
                            Text(com.chatua.app.text.Markup.strip(item.text), maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                        androidx.compose.material3.TextButton(onClick = { onCancel(item.id) }) { Text("✕") }
                    }
                }
            }
        },
        confirmButton = { androidx.compose.material3.TextButton(onClick = onDismiss) { Text("OK") } },
    )
}

// ---------- Выбор сообщений, пересылка, реакции ----------

val quickReactions = listOf("👍", "❤️", "😂", "😮", "😢", "🔥")

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun SelectionBar(
    count: Int,
    canDelete: Boolean,
    onClose: () -> Unit,
    onForward: () -> Unit,
    onCopy: () -> Unit,
    onDelete: () -> Unit,
) {
    val colors = LocalChatColors.current
    androidx.compose.material3.TopAppBar(
        colors = androidx.compose.material3.TopAppBarDefaults.topAppBarColors(
            containerColor = colors.appBar,
            titleContentColor = colors.onAppBar,
            navigationIconContentColor = colors.onAppBar,
            actionIconContentColor = colors.onAppBar,
        ),
        navigationIcon = {
            androidx.compose.material3.IconButton(onClick = onClose) {
                Icon(androidx.compose.material.icons.Icons.Filled.Close, contentDescription = null)
            }
        },
        title = { Text(stringResource(R.string.ms_selected, count), fontSize = 18.sp) },
        actions = {
            androidx.compose.material3.IconButton(onClick = onForward) {
                Icon(androidx.compose.material.icons.Icons.Filled.Share, contentDescription = stringResource(R.string.ms_forward))
            }
            androidx.compose.material3.IconButton(onClick = onCopy) {
                Icon(androidx.compose.material.icons.Icons.Filled.ContentCopy, contentDescription = stringResource(R.string.menu_copy))
            }
            if (canDelete) {
                androidx.compose.material3.IconButton(onClick = onDelete) {
                    Icon(androidx.compose.material.icons.Icons.Filled.Delete, contentDescription = stringResource(R.string.menu_delete))
                }
            }
        },
    )
}

/** Выбор чатов, куда переслать сообщения. */
@Composable
fun ForwardDialog(
    chats: List<com.chatua.app.data.ChatEntity>,
    onDismiss: () -> Unit,
    onSend: (List<Long>) -> Unit,
) {
    var picked by remember { mutableStateOf(setOf<Long>()) }
    val targets = remember(chats) {
        chats.filter {
            it.kind != com.chatua.app.data.ChatKind.CHANNEL &&
                !(it.kind == com.chatua.app.data.ChatKind.BROADCAST && !it.can(com.chatua.app.data.Rights.POST))
        }
    }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.ms_forward)) },
        text = {
            Column(Modifier.height(320.dp).verticalScroll(androidx.compose.foundation.rememberScrollState())) {
                targets.forEach { c ->
                    Row(
                        Modifier.fillMaxWidth().clickable { picked = if (c.id in picked) picked - c.id else picked + c.id },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        androidx.compose.material3.Checkbox(checked = c.id in picked, onCheckedChange = { picked = if (it) picked + c.id else picked - c.id })
                        Text(c.displayTitle(), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        },
        confirmButton = {
            androidx.compose.material3.TextButton(onClick = { onSend(picked.toList()) }, enabled = picked.isNotEmpty()) {
                Text(stringResource(R.string.send))
            }
        },
        dismissButton = { androidx.compose.material3.TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** Строка реакций под сообщением: «👍 2». Своя реакция подсвечена. */
@Composable
fun ReactionChips(reactions: Map<String, String>, myUid: String?, textColor: Color, onReact: (String?) -> Unit) {
    if (reactions.isEmpty()) return
    val mine = reactions[myUid]
    Row(Modifier.padding(top = 4.dp).horizontalScroll(androidx.compose.foundation.rememberScrollState())) {
        reactions.values.groupingBy { it }.eachCount().forEach { (emoji, count) ->
            val isMine = emoji == mine
            Surface(
                shape = RoundedCornerShape(50),
                color = textColor.copy(alpha = if (isMine) 0.32f else 0.12f),
                modifier = Modifier.padding(end = 4.dp).clip(RoundedCornerShape(50)).clickable { onReact(if (isMine) null else emoji) },
            ) {
                Text(
                    if (count > 1) "$emoji $count" else emoji,
                    fontSize = 14.sp,
                    color = textColor,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                )
            }
        }
    }
}

// ---------- Фото, видео и файлы в сообщении ----------

private fun formatSize(bytes: Long): String =
    if (bytes >= 1_000_000) "%.1f MB".format(bytes / 1_000_000.0) else "${maxOf(1L, bytes / 1000)} KB"

private fun openFile(context: android.content.Context, path: String, fallbackMime: String) {
    runCatching {
        val file = File(path)
        val uri = androidx.core.content.FileProvider.getUriForFile(context, context.packageName + ".fileprovider", file)
        val ext = file.extension.lowercase()
        val mime = android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: fallbackMime
        val intent = android.content.Intent(android.content.Intent.ACTION_VIEW)
            .setDataAndType(uri, mime)
            .addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
        context.startActivity(android.content.Intent.createChooser(intent, null))
    }.onFailure {
        android.widget.Toast.makeText(context, R.string.fl_open_failed, android.widget.Toast.LENGTH_SHORT).show()
    }
}

@Composable
fun FileContent(message: com.chatua.app.data.MessageEntity, textColor: Color, accent: Color, progress: Int?, onDownload: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val path = message.mediaPath?.takeIf { File(it).exists() }
    var busy by remember { mutableStateOf(false) }
    val name = message.fileName ?: message.text
    if (path == null) {
        Row(
            Modifier.widthIn(min = 200.dp).clip(RoundedCornerShape(10.dp)).clickable(enabled = !busy && progress == null) { if (message.chunks != -1) busy = true; onDownload() }.padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(44.dp).clip(CircleShape).background(accent.copy(alpha = 0.25f)), contentAlignment = Alignment.Center) {
                Text(if (progress != null) "$progress%" else if (busy) "…" else "⬇", fontSize = if (progress != null) 13.sp else 20.sp, color = textColor)
            }
            Column(Modifier.padding(start = 10.dp)) {
                Text(name, color = textColor, fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    formatSize(message.fileSize) + " · " + stringResource(R.string.fl_download),
                    color = textColor.copy(alpha = 0.7f),
                    fontSize = 12.sp,
                )
                if (message.chunks == -1) {
                    Text(stringResource(R.string.fl_p2p_hint), color = textColor.copy(alpha = 0.6f), fontSize = 11.sp)
                }
            }
        }
        return
    }
    when (message.mediaType) {
        com.chatua.app.data.MediaType.IMAGE -> {
            val bmp by produceState<android.graphics.Bitmap?>(null, path) {
                value = withContext(Dispatchers.IO) {
                    runCatching {
                        val o = BitmapFactory.Options().apply { inSampleSize = 2 }
                        BitmapFactory.decodeFile(path, o)
                    }.getOrNull()
                }
            }
            bmp?.let {
                Image(
                    bitmap = it.asImageBitmap(),
                    contentDescription = name,
                    contentScale = ContentScale.FillWidth,
                    modifier = Modifier.width(240.dp).clip(RoundedCornerShape(12.dp)).clickable { openFile(context, path, "image/*") },
                )
            }
        }
        com.chatua.app.data.MediaType.VIDEO_FILE -> {
            val frame by produceState<android.graphics.Bitmap?>(null, path) {
                value = withContext(Dispatchers.IO) {
                    runCatching {
                        val r = android.media.MediaMetadataRetriever()
                        try { r.setDataSource(path); r.getFrameAtTime(0) } finally { r.release() }
                    }.getOrNull()
                }
            }
            Box(
                Modifier.width(240.dp).height(150.dp).clip(RoundedCornerShape(12.dp)).background(Color.Black.copy(alpha = 0.35f))
                    .clickable { openFile(context, path, "video/*") },
                contentAlignment = Alignment.Center,
            ) {
                frame?.let { Image(it.asImageBitmap(), null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize()) }
                Box(Modifier.size(52.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)), contentAlignment = Alignment.Center) {
                    Text("▶", color = Color.White, fontSize = 22.sp)
                }
                Text(
                    formatSize(message.fileSize),
                    color = Color.White,
                    fontSize = 11.sp,
                    modifier = Modifier.align(Alignment.BottomStart).padding(8.dp),
                )
            }
        }
        else -> Row(
            Modifier.widthIn(min = 200.dp).clip(RoundedCornerShape(10.dp)).clickable { openFile(context, path, "*/*") }.padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(44.dp).clip(CircleShape).background(accent.copy(alpha = 0.25f)), contentAlignment = Alignment.Center) {
                Text("📄", fontSize = 20.sp)
            }
            Column(Modifier.padding(start = 10.dp)) {
                Text(name, color = textColor, fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(formatSize(message.fileSize), color = textColor.copy(alpha = 0.7f), fontSize = 12.sp)
            }
        }
    }
}

/** Выбор, что прикрепить: фото, видео или файл. */
@Composable
fun AttachDialog(
    onDismiss: () -> Unit, onPhoto: () -> Unit, onVideo: () -> Unit, onFile: () -> Unit,
    rich: Boolean = false, onPoll: () -> Unit = {}, onLocation: () -> Unit = {}, onContact: () -> Unit = {},
    onDictate: () -> Unit = {},
    once: Boolean = false, onOnce: () -> Unit = {},
) {
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.fl_attach)) },
        text = {
            Column {
                if (rich) {
                    androidx.compose.foundation.layout.Row(
                        Modifier.clickable(onClick = onOnce).padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        androidx.compose.material3.Checkbox(checked = once, onCheckedChange = { onOnce() })
                        Text("🔥 " + stringResource(R.string.once_toggle))
                    }
                }
                androidx.compose.material3.TextButton(onClick = onPhoto) { Text("📷  " + stringResource(R.string.fl_photo)) }
                androidx.compose.material3.TextButton(onClick = onVideo) { Text("🎬  " + stringResource(R.string.fl_video)) }
                androidx.compose.material3.TextButton(onClick = onFile) { Text("📎  " + stringResource(R.string.fl_file)) }
                androidx.compose.material3.TextButton(onClick = onDictate) { Text("🎤  " + stringResource(R.string.dict_title)) }
                if (rich) {
                    androidx.compose.material3.TextButton(onClick = onPoll) { Text("📊  " + stringResource(R.string.poll_new)) }
                    androidx.compose.material3.TextButton(onClick = onLocation) { Text("📍  " + stringResource(R.string.loc_title)) }
                    androidx.compose.material3.TextButton(onClick = onContact) { Text("👤  " + stringResource(R.string.contact_title)) }
                }
            }
        },
        confirmButton = {},
        dismissButton = { androidx.compose.material3.TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

// ---------- Создание своего стикера ----------

/** Редактор нового стикера: обрезка, масштаб, поворот, форма, контур, подпись, удаление фона. */
@Composable
fun StickerEditorDialog(uri: android.net.Uri, onDismiss: () -> Unit, onSave: (android.graphics.Bitmap) -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var p by remember { mutableStateOf(com.chatua.app.media.StickerLibrary.Params()) }
    val source by produceState<android.graphics.Bitmap?>(null, uri) {
        value = withContext(Dispatchers.IO) { runCatching { com.chatua.app.media.StickerLibrary.decode(context, uri) }.getOrNull() }
    }
    val result by produceState<android.graphics.Bitmap?>(null, source, p) {
        val src = source
        value = if (src == null) null else {
            kotlinx.coroutines.delay(80)
            withContext(Dispatchers.Default) { runCatching { com.chatua.app.media.StickerLibrary.render(src, p) }.getOrNull() }
        }
    }
    val swatches = listOf(android.graphics.Color.WHITE, android.graphics.Color.BLACK, 0xFFFFD600.toInt(), 0xFFFF4081.toInt(), 0xFF40C4FF.toInt())

    @Composable
    fun Swatches(selected: Int, onPick: (Int) -> Unit) {
        Row {
            swatches.forEach { c ->
                Box(
                    Modifier.padding(end = 8.dp).size(if (selected == c) 30.dp else 24.dp).clip(CircleShape)
                        .background(Color(c)).clickable { onPick(c) },
                )
            }
        }
    }

    @Composable
    fun Label(text: String) = Text(text, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))

    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.stk_new)) },
        text = {
            Column(Modifier.heightIn(max = 460.dp).verticalScroll(androidx.compose.foundation.rememberScrollState())) {
                Box(
                    Modifier.align(Alignment.CenterHorizontally).size(200.dp).clip(RoundedCornerShape(16.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center,
                ) {
                    result?.let { Image(it.asImageBitmap(), null, modifier = Modifier.size(200.dp)) }
                }
                Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.material3.FilterChip(selected = !p.crop, onClick = { p = p.copy(crop = false) }, label = { Text(stringResource(R.string.stk_fit)) })
                    Spacer(Modifier.width(6.dp))
                    androidx.compose.material3.FilterChip(selected = p.crop, onClick = { p = p.copy(crop = true) }, label = { Text(stringResource(R.string.stk_crop)) })
                    Spacer(Modifier.width(6.dp))
                    androidx.compose.material3.FilterChip(selected = false, onClick = { p = p.copy(rotation = (p.rotation + 90) % 360) }, label = { Text("↻") })
                    Spacer(Modifier.width(6.dp))
                    androidx.compose.material3.FilterChip(selected = p.flip, onClick = { p = p.copy(flip = !p.flip) }, label = { Text("⇋") })
                }
                Label(stringResource(R.string.stk_zoom))
                androidx.compose.material3.Slider(value = p.zoom, onValueChange = { p = p.copy(zoom = it) }, valueRange = 0.5f..3f)
                Label(stringResource(R.string.stk_move_x))
                androidx.compose.material3.Slider(value = p.offsetX, onValueChange = { p = p.copy(offsetX = it) }, valueRange = -1f..1f)
                Label(stringResource(R.string.stk_move_y))
                androidx.compose.material3.Slider(value = p.offsetY, onValueChange = { p = p.copy(offsetY = it) }, valueRange = -1f..1f)
                Label(stringResource(R.string.stk_shape))
                Row {
                    listOf("■", "▢", "●").forEachIndexed { i, sym ->
                        androidx.compose.material3.FilterChip(
                            selected = p.shape == i, onClick = { p = p.copy(shape = i) }, label = { Text(sym) },
                            modifier = Modifier.padding(end = 6.dp),
                        )
                    }
                }
                Label(stringResource(R.string.stk_outline))
                androidx.compose.material3.Slider(value = p.outline.toFloat(), onValueChange = { p = p.copy(outline = it.toInt()) }, valueRange = 0f..24f)
                if (p.outline > 0) Swatches(p.outlineColor) { p = p.copy(outlineColor = it) }
                Label(stringResource(R.string.stk_text))
                androidx.compose.material3.OutlinedTextField(
                    value = p.text, onValueChange = { p = p.copy(text = it.take(40)) }, singleLine = true,
                    placeholder = { Text(stringResource(R.string.stk_text_hint)) }, modifier = Modifier.fillMaxWidth(),
                )
                if (p.text.isNotBlank()) {
                    Swatches(p.textColor) { p = p.copy(textColor = it) }
                    Row(Modifier.padding(top = 6.dp)) {
                        listOf("⬆", "⬍", "⬇").forEachIndexed { i, sym ->
                            androidx.compose.material3.FilterChip(
                                selected = p.textPos == i, onClick = { p = p.copy(textPos = i) }, label = { Text(sym) },
                                modifier = Modifier.padding(end = 6.dp),
                            )
                        }
                    }
                    Label(stringResource(R.string.stk_text_size))
                    androidx.compose.material3.Slider(value = p.textSize, onValueChange = { p = p.copy(textSize = it) }, valueRange = 0.06f..0.25f)
                }
                Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.material3.Switch(checked = p.removeBg, onCheckedChange = { p = p.copy(removeBg = it) })
                    Text(stringResource(R.string.stk_remove_bg), modifier = Modifier.padding(start = 10.dp), fontSize = 14.sp)
                }
                if (p.removeBg) {
                    androidx.compose.material3.Slider(value = p.tolerance.toFloat(), onValueChange = { p = p.copy(tolerance = it.toInt()) }, valueRange = 5f..120f)
                }
            }
        },
        confirmButton = {
            androidx.compose.material3.TextButton(onClick = { result?.let(onSave) }, enabled = result != null) {
                Text(stringResource(R.string.stk_add))
            }
        },
        dismissButton = { androidx.compose.material3.TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** Картинка-стикер в сообщении (без пузыря). */
@Composable
fun StickerImage(path: String) {
    val bmp by produceState<android.graphics.Bitmap?>(null, path) {
        value = withContext(Dispatchers.IO) { runCatching { BitmapFactory.decodeFile(path) }.getOrNull() }
    }
    bmp?.let { Image(it.asImageBitmap(), null, modifier = Modifier.size(160.dp)) }
}

// ---------- Поиск в чате и удаление «у себя / у всех» ----------

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun ChatSearchBar(
    query: String,
    onQuery: (String) -> Unit,
    position: Int,
    total: Int,
    onOlder: () -> Unit,
    onNewer: () -> Unit,
    onClose: () -> Unit,
) {
    val colors = LocalChatColors.current
    val focus = remember { androidx.compose.ui.focus.FocusRequester() }
    androidx.compose.runtime.LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    androidx.compose.material3.TopAppBar(
        colors = androidx.compose.material3.TopAppBarDefaults.topAppBarColors(
            containerColor = colors.appBar,
            titleContentColor = colors.onAppBar,
            navigationIconContentColor = colors.onAppBar,
            actionIconContentColor = colors.onAppBar,
        ),
        navigationIcon = {
            androidx.compose.material3.IconButton(onClick = onClose) {
                Icon(androidx.compose.material.icons.Icons.Filled.Close, contentDescription = null)
            }
        },
        title = {
            androidx.compose.material3.TextField(
                value = query,
                onValueChange = onQuery,
                singleLine = true,
                placeholder = { Text(stringResource(R.string.srch_hint), color = colors.onAppBar.copy(alpha = 0.6f)) },
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
                colors = androidx.compose.material3.TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                    focusedTextColor = colors.onAppBar,
                    unfocusedTextColor = colors.onAppBar,
                    cursorColor = colors.onAppBar,
                ),
            )
        },
        actions = {
            if (query.isNotBlank()) {
                Text(if (total == 0) "0" else "$position/$total", color = colors.onAppBar, fontSize = 13.sp)
            }
            androidx.compose.material3.IconButton(onClick = onOlder, enabled = total > 0) {
                Icon(androidx.compose.material.icons.Icons.Filled.KeyboardArrowUp, contentDescription = null)
            }
            androidx.compose.material3.IconButton(onClick = onNewer, enabled = total > 0) {
                Icon(androidx.compose.material.icons.Icons.Filled.KeyboardArrowDown, contentDescription = null)
            }
        },
    )
}

/** Выбор: удалить только у себя или у всех. */
@Composable
fun DeleteDialog(
    count: Int,
    canForAll: Boolean,
    localOnly: Boolean,
    onForMe: () -> Unit,
    onForAll: () -> Unit,
    onDismiss: () -> Unit,
) {
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (count > 1) R.string.del_title_many else R.string.del_title)) },
        text = {
            Column {
                if (localOnly) {
                    androidx.compose.material3.TextButton(onClick = onForAll) { Text(stringResource(R.string.menu_delete), color = MaterialTheme.colorScheme.error) }
                } else {
                    androidx.compose.material3.TextButton(onClick = onForMe) { Text(stringResource(R.string.del_me)) }
                    if (canForAll) {
                        androidx.compose.material3.TextButton(onClick = onForAll) { Text(stringResource(R.string.del_all), color = MaterialTheme.colorScheme.error) }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { androidx.compose.material3.TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
