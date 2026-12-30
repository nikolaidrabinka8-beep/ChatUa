package com.chatua.app.ui.music

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.chatua.app.ChatUaApp
import com.chatua.app.R
import com.chatua.app.data.MusicPlaylistEntity
import com.chatua.app.data.MusicPlaylistTrackEntity
import com.chatua.app.media.Track
import kotlinx.coroutines.launch

/** Діалог «Додати в плейлист»: список плейлистів з чекбоксами + створення нового прямо тут. */
@Composable
fun AddToPlaylistDialog(track: Track, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val musicDao = (context.applicationContext as ChatUaApp).container.musicDao
    val playlists by musicDao.observePlaylists().collectAsStateWithLifecycle(initialValue = emptyList())
    var memberOf by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var newName by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()

    LaunchedEffect(track.id) {
        memberOf = musicDao.playlistsContaining(track.id).toSet()
    }

    fun toggle(playlist: MusicPlaylistEntity) {
        scope.launch {
            if (playlist.id in memberOf) {
                musicDao.removeTrackFromPlaylist(playlist.id, track.id)
                memberOf = memberOf - playlist.id
            } else {
                musicDao.addTrackToPlaylist(
                    MusicPlaylistTrackEntity(
                        playlistId = playlist.id,
                        trackId = track.id,
                        title = track.title,
                        artist = track.artist,
                        artworkUrl = track.artworkUrl,
                        previewUrl = track.previewUrl,
                        addedAt = System.currentTimeMillis(),
                    ),
                )
                memberOf = memberOf + playlist.id
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.music_add_to_playlist)) },
        text = {
            Column {
                LazyColumn(Modifier.heightIn(max = 280.dp)) {
                    items(playlists, key = { it.id }) { p ->
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(checked = p.id in memberOf, onCheckedChange = { toggle(p) })
                            Text(p.name, modifier = Modifier.weight(1f))
                        }
                    }
                }
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { newName = it.take(60) },
                        modifier = Modifier.weight(1f),
                        placeholder = { Text(stringResource(R.string.music_playlist_name_hint)) },
                        singleLine = true,
                    )
                    TextButton(
                        enabled = newName.isNotBlank(),
                        onClick = {
                            val name = newName.trim()
                            scope.launch {
                                val id = musicDao.createPlaylist(MusicPlaylistEntity(name = name, createdAt = System.currentTimeMillis()))
                                musicDao.addTrackToPlaylist(
                                    MusicPlaylistTrackEntity(
                                        playlistId = id,
                                        trackId = track.id,
                                        title = track.title,
                                        artist = track.artist,
                                        artworkUrl = track.artworkUrl,
                                        previewUrl = track.previewUrl,
                                        addedAt = System.currentTimeMillis(),
                                    ),
                                )
                                memberOf = memberOf + id
                                newName = ""
                            }
                        },
                    ) { Text(stringResource(R.string.music_create)) }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.ok)) } },
    )
}
