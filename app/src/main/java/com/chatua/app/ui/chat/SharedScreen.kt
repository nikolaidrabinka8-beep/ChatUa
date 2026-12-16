package com.chatua.app.ui.chat

import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.chatua.app.ChatUaApp
import com.chatua.app.R
import com.chatua.app.data.MediaType
import com.chatua.app.data.MessageEntity
import com.chatua.app.text.Markup
import com.chatua.app.ui.theme.LocalChatColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Общие материалы чата: фото и видео, файлы, ссылки. [onJump] открывает чат на нужном сообщении. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SharedScreen(chatId: Long, onBack: () -> Unit, onJump: (Long) -> Unit) {
    val context = LocalContext.current
    val repo = (context.applicationContext as ChatUaApp).container.repository
    val all by remember(chatId) { repo.messages(chatId) }.collectAsStateWithLifecycle(initialValue = emptyList())
    val colors = LocalChatColors.current
    var tab by remember { mutableIntStateOf(0) }

    val media = all.filter { (it.mediaType == MediaType.IMAGE || it.mediaType == MediaType.GIF) && it.mediaPath != null && !isOnce(it) }.reversed()
    val files = all.filter { it.mediaType == MediaType.FILE || it.mediaType == MediaType.VIDEO_FILE }.reversed()
    val links = all.filter { it.mediaType == MediaType.TEXT && Markup.firstUrl(it.text) != null }.reversed()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.sh_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back)) }
                },
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            TabRow(selectedTabIndex = tab) {
                Tab(tab == 0, { tab = 0 }, text = { Text(stringResource(R.string.sh_media) + " ${media.size}") })
                Tab(tab == 1, { tab = 1 }, text = { Text(stringResource(R.string.sh_files) + " ${files.size}") })
                Tab(tab == 2, { tab = 2 }, text = { Text(stringResource(R.string.sh_links) + " ${links.size}") })
            }
            val empty = when (tab) { 0 -> media.isEmpty(); 1 -> files.isEmpty(); else -> links.isEmpty() }
            if (empty) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(stringResource(R.string.sh_empty), color = colors.meta)
                }
            } else when (tab) {
                0 -> LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    items(media, key = { it.id }) { m -> MediaCell(m) { onJump(m.id) } }
                }
                1 -> LazyColumn {
                    items(files, key = { it.id }) { m ->
                        Column(Modifier.fillMaxWidth().clickable { onJump(m.id) }.padding(16.dp, 12.dp)) {
                            Text((if (m.mediaType == MediaType.VIDEO_FILE) "🎬 " else "📎 ") + (m.fileName ?: m.text), fontSize = 16.sp, maxLines = 1)
                            Text(
                                android.text.format.Formatter.formatShortFileSize(context, m.fileSize) + " · " + com.chatua.app.ui.formatMessageTime(m.timestamp),
                                fontSize = 13.sp, color = colors.meta,
                            )
                        }
                        HorizontalDivider(color = colors.meta.copy(alpha = 0.1f))
                    }
                }
                else -> LazyColumn {
                    items(links, key = { it.id }) { m ->
                        val url = Markup.firstUrl(m.text).orEmpty()
                        Column(
                            Modifier.fillMaxWidth().clickable {
                                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                            }.padding(16.dp, 12.dp),
                        ) {
                            Text(url, fontSize = 15.sp, color = colors.accentText, maxLines = 1)
                            Text(Markup.strip(m.text).take(120), fontSize = 13.sp, color = colors.meta, maxLines = 2)
                        }
                        HorizontalDivider(color = colors.meta.copy(alpha = 0.1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun MediaCell(m: MessageEntity, onClick: () -> Unit) {
    val path = m.mediaPath.orEmpty()
    val bmp by produceState<android.graphics.Bitmap?>(null, path) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                if (!File(path).exists()) null
                else BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = 4 })
            }.getOrNull()
        }
    }
    Box(Modifier.aspectRatio(1f).background(LocalChatColors.current.meta.copy(alpha = 0.15f)).clickable(onClick = onClick)) {
        bmp?.let { Image(it.asImageBitmap(), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
    }
}
