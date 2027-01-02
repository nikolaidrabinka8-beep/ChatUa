package com.chatua.app.ui.music

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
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
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.chatua.app.ChatUaApp
import com.chatua.app.R
import com.chatua.app.data.MusicFavoriteEntity
import com.chatua.app.data.MusicPlaylistEntity
import com.chatua.app.data.recordPlay
import com.chatua.app.media.HybridPlayer
import com.chatua.app.media.MusicSearch
import com.chatua.app.media.Track
import com.chatua.app.ui.theme.LocalChatColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Канонні жанри/підбірки: натискання просто підставляє готовий пошуковий запит. */
private val GENRES = listOf(
    "Українська хвиля" to "українська музика",
    "Поп" to "поп хіти",
    "Рок" to "рок",
    "Реп" to "український реп",
    "Інді" to "інді україна",
    "Патріотичні" to "патріотичні пісні",
    "Клубна" to "клубна музика",
)

private enum class Section { FAVORITES, COLLECTIONS, PLAYLISTS, HISTORY }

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
    var section by remember { mutableIntStateOf(Section.FAVORITES.ordinal) }
    var detailTrack by remember { mutableStateOf<Track?>(null) }
    var detailQueue by remember { mutableStateOf<List<Track>>(emptyList()) }
    var openPlaylist by remember { mutableStateOf<MusicPlaylistEntity?>(null) }

    fun openDetail(t: Track, queue: List<Track>) {
        detailTrack = t
        detailQueue = queue
    }

    val favorites by musicDao.observeFavorites().collectAsStateWithLifecycle(initialValue = emptyList())
    val favoriteIds = favorites.map { it.id }.toSet()
    val playlists by musicDao.observePlaylists().collectAsStateWithLifecycle(initialValue = emptyList())
    val history by musicDao.observeHistory().collectAsStateWithLifecycle(initialValue = emptyList())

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

    // Прев'ю грає лише поки відкрита ця вкладка (повне відтворення в застосунку Spotify не зупиняємо).
    DisposableEffect(Unit) { onDispose { HybridPlayer.stopPreviewOnly() } }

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
        Column(Modifier.fillMaxSize().padding(padding)) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                placeholder = { Text(stringResource(R.string.music_search_hint)) },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            )

            if (query.isBlank()) {
                TabRow(selectedTabIndex = section) {
                    Tab(section == Section.FAVORITES.ordinal, { section = Section.FAVORITES.ordinal }, text = { Text(stringResource(R.string.music_tab_favorites)) })
                    Tab(section == Section.COLLECTIONS.ordinal, { section = Section.COLLECTIONS.ordinal }, text = { Text(stringResource(R.string.music_tab_collections)) })
                    Tab(section == Section.PLAYLISTS.ordinal, { section = Section.PLAYLISTS.ordinal }, text = { Text(stringResource(R.string.music_tab_playlists)) })
                    Tab(section == Section.HISTORY.ordinal, { section = Section.HISTORY.ordinal }, text = { Text(stringResource(R.string.music_tab_history)) })
                }
                when (Section.entries[section]) {
                    Section.FAVORITES -> {
                        val favoriteTracks = favorites.map { Track(it.id, it.title, it.artist, it.artworkUrl, it.previewUrl) }
                        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = bottomInset + 16.dp)) {
                            if (favoriteTracks.isEmpty()) {
                                item { EmptyHint(stringResource(R.string.music_favorites_empty)) }
                            } else {
                                items(favoriteTracks, key = { "f" + it.id }) { t ->
                                    TrackRow(track = t, queue = favoriteTracks, isFavorite = true, onToggleFavorite = { toggleFavorite(t) }, onOpenDetail = { openDetail(t, favoriteTracks) })
                                }
                            }
                        }
                    }
                    Section.COLLECTIONS -> Column(Modifier.weight(1f).padding(horizontal = 16.dp)) {
                        Text(stringResource(R.string.music_tab_collections), color = colors.accentText, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(8.dp))
                        Row(Modifier.horizontalScroll(rememberScrollState())) {
                            GENRES.forEach { (label, term) ->
                                SuggestionChip(onClick = { query = term }, label = { Text(label) }, modifier = Modifier.padding(end = 8.dp))
                            }
                        }
                    }
                    Section.PLAYLISTS -> LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = bottomInset + 16.dp)) {
                        item {
                            NewPlaylistRow(onCreate = { name ->
                                scope.launch { musicDao.createPlaylist(MusicPlaylistEntity(name = name, createdAt = System.currentTimeMillis())) }
                            })
                        }
                        if (playlists.isEmpty()) {
                            item { EmptyHint(stringResource(R.string.music_playlists_empty)) }
                        } else {
                            items(playlists, key = { it.id }) { p ->
                                Row(
                                    Modifier.fillMaxWidth().clickable { openPlaylist = p }.padding(horizontal = 16.dp, vertical = 14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(Icons.Filled.MusicNote, contentDescription = null, tint = colors.meta)
                                    Spacer(Modifier.width(12.dp))
                                    Text(p.name, modifier = Modifier.weight(1f), fontWeight = FontWeight.Medium)
                                }
                            }
                        }
                    }
                    Section.HISTORY -> {
                        val historyTracks = history.map { Track(it.id, it.title, it.artist, it.artworkUrl, it.previewUrl) }
                        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = bottomInset + 16.dp)) {
                            if (historyTracks.isNotEmpty()) {
                                item {
                                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
                                        Spacer(Modifier.weight(1f))
                                        TextButton(onClick = { scope.launch { musicDao.clearHistory() } }) {
                                            Text(stringResource(R.string.music_clear_history))
                                        }
                                    }
                                }
                            }
                            if (historyTracks.isEmpty()) {
                                item { EmptyHint(stringResource(R.string.music_history_empty)) }
                            } else {
                                items(historyTracks, key = { "h" + it.id }) { t ->
                                    TrackRow(
                                        track = t,
                                        queue = historyTracks,
                                        isFavorite = favoriteIds.contains(t.id),
                                        onToggleFavorite = { toggleFavorite(t) },
                                        onOpenDetail = { openDetail(t, historyTracks) },
                                    )
                                }
                            }
                        }
                    }
                }
            } else {
                LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = bottomInset + 16.dp)) {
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
                                queue = results,
                                isFavorite = favoriteIds.contains(t.id),
                                onToggleFavorite = { toggleFavorite(t) },
                                onOpenDetail = { openDetail(t, results) },
                            )
                        }
                    }
                }
            }
        }
    }

    detailTrack?.let { t ->
        TrackDetailSheet(track = t, queue = detailQueue, onDismiss = { detailTrack = null })
    }
    openPlaylist?.let { p ->
        PlaylistContentsSheet(
            playlist = p,
            onDismiss = { openPlaylist = null },
            onOpenTrack = { tracks, t -> openDetail(t, tracks) },
        )
    }
}

@Composable
private fun NewPlaylistRow(onCreate: (String) -> Unit) {
    val colors = LocalChatColors.current
    var showDialog by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().clickable { showDialog = true }.padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.MusicNote, contentDescription = null, tint = colors.accentText)
        Spacer(Modifier.width(12.dp))
        Text(stringResource(R.string.music_new_playlist), color = colors.accentText, fontWeight = FontWeight.Medium)
    }
    if (showDialog) {
        NewPlaylistDialog(onDismiss = { showDialog = false }, onCreate = { onCreate(it); showDialog = false })
    }
}

@Composable
private fun NewPlaylistDialog(onDismiss: () -> Unit, onCreate: (String) -> Unit) {
    var name by remember { mutableStateOf("") }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.music_new_playlist)) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it.take(60) },
                placeholder = { Text(stringResource(R.string.music_playlist_name_hint)) },
                singleLine = true,
            )
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank(), onClick = { onCreate(name.trim()) }) { Text(stringResource(R.string.music_create)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun EmptyHint(text: String) {
    val colors = LocalChatColors.current
    Column(Modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(Icons.Filled.MusicNote, contentDescription = null, tint = colors.meta, modifier = Modifier.size(40.dp))
        Text(text, color = colors.meta, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp))
    }
}

@Composable
fun TrackRow(track: Track, queue: List<Track>, isFavorite: Boolean, onToggleFavorite: () -> Unit, onOpenDetail: () -> Unit = {}) {
    val colors = LocalChatColors.current
    val playingId by HybridPlayer.playingId.collectAsStateWithLifecycle()
    val usingSpotify by HybridPlayer.usingSpotify.collectAsStateWithLifecycle()
    val buffering by HybridPlayer.buffering.collectAsStateWithLifecycle()
    val previewPos by com.chatua.app.media.MusicPlayer.positionMs.collectAsStateWithLifecycle()
    val previewDur by com.chatua.app.media.MusicPlayer.durationMs.collectAsStateWithLifecycle()
    val spotifyPos by com.chatua.app.media.SpotifyRemoteController.positionMs.collectAsStateWithLifecycle()
    val spotifyDur by com.chatua.app.media.SpotifyRemoteController.durationMs.collectAsStateWithLifecycle()
    val spotifyPaused by com.chatua.app.media.SpotifyRemoteController.isPaused.collectAsStateWithLifecycle()
    val isPlaying = playingId == track.id && (if (usingSpotify) !spotifyPaused else true)
    val isLoading = playingId == track.id && buffering
    val context = LocalContext.current
    val musicDao = (context.applicationContext as ChatUaApp).container.musicDao
    val scope = rememberCoroutineScope()

    val bmp by produceState<Bitmap?>(null, track.artworkUrl) { value = MusicSearch.thumbnail(track.artworkUrl) }

    Column(Modifier.fillMaxWidth().clickable { onOpenDetail() }.padding(horizontal = 16.dp, vertical = 6.dp)) {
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
            IconButton(onClick = {
                val starting = playingId != track.id
                HybridPlayer.toggle(context, queue, track)
                if (starting) scope.launch { musicDao.recordPlay(track) }
            }) {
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
        if (playingId == track.id && !buffering) {
            val pos: Long = if (usingSpotify) spotifyPos else previewPos.toLong()
            val dur: Long = if (usingSpotify) spotifyDur else previewDur.toLong()
            if (dur > 0) {
                LinearProgressIndicator(
                    progress = { (pos / dur.toFloat()).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                )
            }
        }
    }
}
