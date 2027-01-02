package com.chatua.app.ui.music

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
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
import com.chatua.app.data.MusicPlaylistEntity
import com.chatua.app.media.Track
import com.chatua.app.ui.theme.LocalChatColors
import kotlinx.coroutines.launch

/** Вміст одного плейлиста: список треків (з можливістю відкрити й прибрати), видалення плейлиста цілком. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaylistContentsSheet(playlist: MusicPlaylistEntity, onDismiss: () -> Unit, onOpenTrack: (List<Track>, Track) -> Unit) {
    val colors = LocalChatColors.current
    val context = LocalContext.current
    val musicDao = (context.applicationContext as ChatUaApp).container.musicDao
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val tracks by musicDao.observePlaylistTracks(playlist.id).collectAsStateWithLifecycle(initialValue = emptyList())
    var confirmDelete by remember { mutableStateOf(false) }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(playlist.name, fontWeight = FontWeight.Bold, fontSize = 18.sp, modifier = Modifier.weight(1f))
                IconButton(onClick = { confirmDelete = true }) {
                    Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.music_delete_playlist), tint = colors.meta)
                }
            }
            Spacer(Modifier.height(4.dp))

            if (tracks.isEmpty()) {
                Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                    Text(stringResource(R.string.music_playlist_empty), color = colors.meta)
                }
            } else {
                val playlistTracks = tracks.map { Track(it.trackId, it.title, it.artist, it.artworkUrl, it.previewUrl) }
                LazyColumn(contentPadding = PaddingValues(bottom = 16.dp)) {
                    items(tracks, key = { it.id }) { pt ->
                        val t = Track(pt.trackId, pt.title, pt.artist, pt.artworkUrl, pt.previewUrl)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.weight(1f).clickable { onOpenTrack(playlistTracks, t) }) {
                                Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                                    Text(t.title, fontWeight = FontWeight.Medium, maxLines = 1)
                                    Text(t.artist, color = colors.meta, fontSize = 13.sp, maxLines = 1)
                                }
                            }
                            IconButton(onClick = {
                                scope.launch { musicDao.removeTrackFromPlaylist(playlist.id, pt.trackId) }
                            }) {
                                Icon(Icons.Filled.Delete, contentDescription = null, tint = colors.meta)
                            }
                        }
                    }
                }
            }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.music_delete_playlist)) },
            text = { Text(playlist.name) },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        musicDao.clearPlaylistTracks(playlist.id)
                        musicDao.deletePlaylist(playlist.id)
                    }
                    confirmDelete = false
                    onDismiss()
                }) { Text(stringResource(R.string.music_delete_playlist)) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}
