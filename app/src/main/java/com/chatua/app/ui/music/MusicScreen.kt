package com.chatua.app.ui.music

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.chatua.app.ChatUaApp
import com.chatua.app.R
import com.chatua.app.data.MusicFavoriteEntity
import com.chatua.app.media.MusicPlayer
import com.chatua.app.media.MusicSearch
import com.chatua.app.media.Track
import com.chatua.app.ui.theme.LocalChatColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MusicScreen(bottomInset: Dp) {
    val colors = LocalChatColors.current
    val context = LocalContext.current
    val musicDao = (context.applicationContext as ChatUaApp).container.musicDao
    val scope = rememberCoroutineScope()

    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<Track>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }
    val favorites by musicDao.observeFavorites().collectAsStateWithLifecycle(initialValue = emptyList())
    val favoriteIds = favorites.map { it.id }.toSet()

    LaunchedEffect(query) {
        val q = query.trim()
        if (q.isEmpty()) {
            results = emptyList()
            searching = false
            return@LaunchedEffect
        }
        searching = true
        delay(400)
        results = MusicSearch.search(q)
        searching = false
    }

    // Прев'ю грає лише поки відкрита ця вкладка.
    DisposableEffect(Unit) { onDispose { MusicPlayer.stop() } }

    fun toggleFavorite(t: Track) {
        scope.launch {
            if (favoriteIds.contains(t.id)) {
                musicDao.removeFavorite(t.id)
            } else {
                musicDao.addFavorite(
                    MusicFavoriteEntity(
                        id = t.id,
                        title = t.title,
                        artist = t.artist,
                        artworkUrl = t.artworkUrl,
                        previewUrl = t.previewUrl,
                        addedAt = System.currentTimeMillis(),
                    ),
                )
            }
        }
    }

    Scaffold(
        containerColor = colors.screen,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.tab_music), fontWeight = FontWeight.SemiBold) },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = colors.appBar,
                    titleContentColor = colors.onAppBar,
                ),
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(bottom = bottomInset + 16.dp),
        ) {
            item {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                    placeholder = { Text(stringResource(R.string.music_search_hint)) },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                )
            }

            if (query.isBlank()) {
                item {
                    Text(
                        stringResource(R.string.music_favorites_title),
                        color = colors.accentText,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(start = 16.dp, top = 8.dp, bottom = 4.dp),
                    )
                }
                if (favorites.isEmpty()) {
                    item {
                        EmptyHint(stringResource(R.string.music_favorites_empty))
                    }
                } else {
                    items(favorites, key = { "f" + it.id }) { f ->
                        TrackRow(
                            track = Track(f.id, f.title, f.artist, f.artworkUrl, f.previewUrl),
                            isFavorite = true,
                            onToggleFavorite = { toggleFavorite(Track(f.id, f.title, f.artist, f.artworkUrl, f.previewUrl)) },
                        )
                    }
                }
            } else {
                if (searching) {
                    item {
                        Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                    }
                } else if (results.isEmpty()) {
                    item { EmptyHint(stringResource(R.string.music_no_results)) }
                } else {
                    items(results, key = { "r" + it.id }) { t ->
                        TrackRow(
                            track = t,
                            isFavorite = favoriteIds.contains(t.id),
                            onToggleFavorite = { toggleFavorite(t) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyHint(text: String) {
    val colors = LocalChatColors.current
    Column(Modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(Icons.Filled.MusicNote, contentDescription = null, tint = colors.meta, modifier = Modifier.size(40.dp))
        Spacer(Modifier.width(8.dp))
        Text(text, color = colors.meta, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp))
    }
}

@Composable
private fun TrackRow(track: Track, isFavorite: Boolean, onToggleFavorite: () -> Unit) {
    val colors = LocalChatColors.current
    val playingId by MusicPlayer.playingId.collectAsStateWithLifecycle()
    val buffering by MusicPlayer.buffering.collectAsStateWithLifecycle()
    val pos by MusicPlayer.positionMs.collectAsStateWithLifecycle()
    val dur by MusicPlayer.durationMs.collectAsStateWithLifecycle()
    val isPlaying = playingId == track.id
    val isLoading = isPlaying && buffering

    val bmp by produceState<Bitmap?>(null, track.artworkUrl) { value = MusicSearch.thumbnail(track.artworkUrl) }

    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(48.dp).clip(RoundedCornerShape(10.dp)).background(colors.badge),
                contentAlignment = Alignment.Center,
            ) {
                val b = bmp
                if (b != null) {
                    Image(b.asImageBitmap(), contentDescription = null, modifier = Modifier.size(48.dp).clip(RoundedCornerShape(10.dp)))
                } else {
                    Icon(Icons.Filled.MusicNote, contentDescription = null, tint = colors.onBadge)
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(track.title, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(track.artist, color = colors.meta, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            IconButton(onClick = { onToggleFavorite() }) {
                Icon(
                    if (isFavorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                    contentDescription = null,
                    tint = if (isFavorite) colors.accentText else colors.meta,
                )
            }
            IconButton(onClick = { MusicPlayer.toggle(track.id, track.previewUrl) }) {
                if (isLoading) {
                    CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                } else {
                    Icon(
                        if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        contentDescription = null,
                        tint = colors.accentText,
                    )
                }
            }
        }
        if (isPlaying && !buffering && dur > 0) {
            LinearProgressIndicator(
                progress = { (pos / dur.toFloat()).coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
            )
        }
    }
}
