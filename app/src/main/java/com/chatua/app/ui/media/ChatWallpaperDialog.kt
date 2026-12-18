package com.chatua.app.ui.media

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.chatua.app.R
import com.chatua.app.data.AvatarStore
import com.chatua.app.media.UnsplashSearch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Вибір фону для цього чату: фото з Unsplash, з галереї телефону, або прибрати власний фон.
 * Збережене зображення кладеться у files/wallpapers/{chatId}.jpg, шлях записує [onSet].
 */
@Composable
fun ChatWallpaperDialog(chatId: Long, hasWallpaper: Boolean, onDismiss: () -> Unit, onSet: (String?) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showUnsplash by remember { androidx.compose.runtime.mutableStateOf(false) }

    fun saveAndSet(bytes: ByteArray) {
        scope.launch {
            val dir = File(context.filesDir, "wallpapers").apply { mkdirs() }
            val file = File(dir, "$chatId.jpg")
            withContext(Dispatchers.IO) { file.writeBytes(bytes) }
            onSet(file.absolutePath)
        }
    }

    val galleryPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val bytes = withContext(Dispatchers.IO) { AvatarStore.process(context, uri) }
            if (bytes != null) saveAndSet(bytes)
        }
    }

    if (showUnsplash) {
        UnsplashPickerDialog(
            onDismiss = { showUnsplash = false; onDismiss() },
            onPick = { photo ->
                showUnsplash = false
                scope.launch {
                    val bytes = UnsplashSearch.download(photo)
                    if (bytes != null) saveAndSet(bytes)
                }
            },
        )
        return
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.wallpaper_title)) },
        text = {
            androidx.compose.foundation.layout.Column {
                TextButton(onClick = {
                    galleryPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }) { Text(stringResource(R.string.wallpaper_from_gallery)) }
                if (UnsplashSearch.enabled) {
                    TextButton(onClick = { showUnsplash = true }) { Text(stringResource(R.string.wallpaper_from_unsplash)) }
                }
                if (hasWallpaper) {
                    TextButton(onClick = { onSet(null); onDismiss() }) {
                        Text(stringResource(R.string.wallpaper_reset), color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
