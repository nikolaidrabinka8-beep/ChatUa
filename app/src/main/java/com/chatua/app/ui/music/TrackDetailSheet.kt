package com.chatua.app.ui.music

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.chatua.app.ChatUaApp
import com.chatua.app.data.MusicFavoriteEntity
import com.chatua.app.data.recordPlay
import com.chatua.app.media.HybridPlayer
import com.chatua.app.media.MusicPlayer
import com.chatua.app.media.MusicSearch
import com.chatua.app.media.SpotifyRemoteController
import com.chatua.app.media.Track
import com.chatua.app.ui.theme.LocalChatColors
import kotlinx.coroutines.launch

/** Картка треку на весь низ екрана: велика обкладинка, відтворення (Spotify повністю або прев'ю), наступний/попередній, улюблене, плейлист, поділитися. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrackDetailSheet(track: Track, queue: List<Track> = emptyList(), onDismiss: () -> Unit) {
    val colors = LocalChatColors.current
    val context = LocalContext.current
    val musicDao = (context.applicationContext as ChatUaApp).container.musicDao
    val scope = rememberCoroutineScope()
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val effectiveQueue = queue.ifEmpty { listOf(track) }
    var current by remember(track) { mutableStateOf(track) }
    val currentIndex = effectiveQueue.indexOfFirst { it.id == current.id }.let { if (it >= 0) it else 0 }

    val favorites by musicDao.observeFavorites().collectAsStateWithLifecycle(initialValue = emptyList())
    val isFavorite = favorites.any { it.id == current.id }
    var showAddToPlaylist by remember { mutableStateOf(false) }
    var showShare by remember { mutableStateOf(false) }

    val playingId by HybridPlayer.playingId.collectAsStateWithLifecycle()
    val usingSpotify by HybridPlayer.usingSpotify.collectAsStateWithLifecycle()
    val buffering by HybridPlayer.buffering.collectAsStateWithLifecycle()
    val previewPos by MusicPlayer.positionMs.collectAsStateWithLifecycle()
    val previewDur by MusicPlayer.durationMs.collectAsStateWithLifecycle()
    val spotifyPos by SpotifyRemoteController.positionMs.collectAsStateWithLifecycle()
    val spotifyDur by SpotifyRemoteController.durationMs.collectAsStateWithLifecycle()
    val spotifyPaused by SpotifyRemoteController.isPaused.collectAsStateWithLifecycle()

    val isThisPlaying = playingId == current.id
    val isPlaying = isThisPlaying && (if (usingSpotify) !spotifyPaused else true)
    val isLoading = isThisPlaying && buffering

    fun playCurrent() {
        HybridPlayer.play(context, effectiveQueue, currentIndex)
        scope.launch { musicDao.recordPlay(current) }
    }

    val bmp by produceState<Bitmap?>(null, current.artworkUrl) { value = MusicSearch.thumbnail(current.artworkUrl) }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheet) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                Modifier.size(180.dp).clip(RoundedCornerShape(16.dp)).background(colors.badge),
                contentAlignment = Alignment.Center,
            ) {
                val b = bmp
                if (b != null) {
                    Image(b.asImageBitmap(), contentDescription = null, modifier = Modifier.size(180.dp).clip(RoundedCornerShape(16.dp)))
                } else {
                    Icon(Icons.Filled.MusicNote, contentDescription = null, tint = colors.onBadge, modifier = Modifier.size(64.dp))
                }
            }
            Spacer(Modifier.height(16.dp))
            Text(current.title, fontWeight = FontWeight.Bold, fontSize = 18.sp, textAlign = TextAlign.Center)
            Text(current.artist, color = colors.meta, fontSize = 14.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 2.dp))
            if (isThisPlaying && usingSpotify) {
                Text(
                    "▶ Spotify",
                    color = colors.accentText,
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }

            Spacer(Modifier.height(18.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                IconButton(
                    onClick = { if (currentIndex > 0) { current = effectiveQueue[currentIndex - 1]; HybridPlayer.play(context, effectiveQueue, currentIndex - 1); scope.launch { musicDao.recordPlay(effectiveQueue[currentIndex - 1]) } } },
                    enabled = currentIndex > 0,
                ) {
                    Icon(Icons.Filled.SkipPrevious, contentDescription = null, tint = if (currentIndex > 0) colors.onAppBar else colors.meta, modifier = Modifier.size(28.dp))
                }
                IconButton(
                    onClick = {
                        if (isThisPlaying) HybridPlayer.togglePause() else playCurrent()
                    },
                    modifier = Modifier.size(64.dp).clip(RoundedCornerShape(50)).background(colors.badge),
                ) {
                    if (isLoading) {
                        CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 2.dp, color = colors.onBadge)
                    } else {
                        Icon(
                            if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                            contentDescription = null,
                            tint = colors.onBadge,
                            modifier = Modifier.size(32.dp),
                        )
                    }
                }
                IconButton(
                    onClick = {
                        if (currentIndex < effectiveQueue.size - 1) {
                            current = effectiveQueue[currentIndex + 1]
                            HybridPlayer.play(context, effectiveQueue, currentIndex + 1)
                            scope.launch { musicDao.recordPlay(effectiveQueue[currentIndex + 1]) }
                        }
                    },
                    enabled = currentIndex < effectiveQueue.size - 1,
                ) {
                    Icon(
                        Icons.Filled.SkipNext,
                        contentDescription = null,
                        tint = if (currentIndex < effectiveQueue.size - 1) colors.onAppBar else colors.meta,
                        modifier = Modifier.size(28.dp),
                    )
                }
            }

            Spacer(Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                IconButton(onClick = {
                    scope.launch {
                        if (isFavorite) {
                            musicDao.removeFavorite(current.id)
                        } else {
                            musicDao.addFavorite(
                                MusicFavoriteEntity(
                                    id = current.id,
                                    title = current.title,
                                    artist = current.artist,
                                    artworkUrl = current.artworkUrl,
                                    previewUrl = current.previewUrl,
                                    addedAt = System.currentTimeMillis(),
                                ),
                            )
                        }
                    }
                }) {
                    Icon(
                        if (isFavorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                        contentDescription = null,
                        tint = if (isFavorite) colors.accentText else colors.meta,
                        modifier = Modifier.size(28.dp),
                    )
                }
                IconButton(onClick = { showAddToPlaylist = true }) {
                    Icon(Icons.Filled.PlaylistAdd, contentDescription = null, tint = colors.meta, modifier = Modifier.size(28.dp))
                }
                IconButton(onClick = { showShare = true }) {
                    Icon(Icons.Filled.Share, contentDescription = null, tint = colors.meta, modifier = Modifier.size(26.dp))
                }
            }

            val pos: Long = if (usingSpotify) spotifyPos else previewPos.toLong()
            val dur: Long = if (usingSpotify) spotifyDur else previewDur.toLong()
            if (isThisPlaying && !buffering && dur > 0) {
                LinearProgressIndicator(
                    progress = { (pos / dur.toFloat()).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 8.dp),
                )
            } else {
                Spacer(Modifier.height(24.dp))
            }
        }
    }

    if (showAddToPlaylist) {
        AddToPlaylistDialog(track = current, onDismiss = { showAddToPlaylist = false })
    }
    if (showShare) {
        ShareTrackDialog(track = current, onDismiss = { showShare = false })
    }
}
