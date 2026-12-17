package com.chatua.app.ui.profile

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.chatua.app.ChatUaApp
import com.chatua.app.R
import com.chatua.app.data.AvatarStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Фото профиля на весь экран: главное и до 4 дополнительных, листаются свайпом. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AvatarZoom(uid: String, name: String, editable: Boolean = false, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val backend = (context.applicationContext as ChatUaApp).container.backend
    val scope = rememberCoroutineScope()
    val version by AvatarStore.version.collectAsStateWithLifecycle()
    val main = remember(uid, version) { AvatarStore.bitmap(context, uid) }
    var reload by remember { mutableIntStateOf(0) }
    val extras by produceState<List<Pair<Int, android.graphics.Bitmap>>>(emptyList(), uid, reload) {
        value = withContext(Dispatchers.IO) {
            backend.extraPhotos(uid).mapNotNull { (n, b) ->
                android.graphics.BitmapFactory.decodeByteArray(b, 0, b.size)?.let { n to it }
            }
        }
    }
    val pages = buildList<Pair<Int, android.graphics.Bitmap?>> {
        add(0 to main)
        extras.forEach { add(it.first to it.second) }
    }
    val pager = rememberPagerState { pages.size }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            val bytes = withContext(Dispatchers.IO) { AvatarStore.process(context, uri) }
            val err = if (bytes == null) context.getString(R.string.photo_error) else backend.addExtraPhoto(bytes)
            if (err != null) android.widget.Toast.makeText(context, err, android.widget.Toast.LENGTH_LONG).show()
            reload++
        }
    }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.94f))) {
            HorizontalPager(pager, Modifier.fillMaxSize()) { i ->
                val bmp = pages[i].second
                Box(Modifier.fillMaxSize().clickable(onClick = onDismiss), contentAlignment = Alignment.Center) {
                    if (bmp != null) {
                        Image(bmp.asImageBitmap(), contentDescription = name, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxWidth())
                    } else {
                        Text(name, color = Color.White, modifier = Modifier.padding(24.dp))
                    }
                }
            }
            if (pages.size > 1) {
                Text(
                    "${pager.currentPage + 1} / ${pages.size}",
                    color = Color.White.copy(alpha = 0.8f),
                    modifier = Modifier.align(Alignment.TopCenter).padding(top = 40.dp),
                )
            }
            if (editable) {
                Row(
                    Modifier.align(Alignment.BottomCenter).padding(bottom = 32.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    if (pages.size < 5) {
                        TextButton(onClick = {
                            picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        }) { Text(stringResource(R.string.ph_add), color = Color.White) }
                    }
                    val slot = pages.getOrNull(pager.currentPage)?.first ?: 0
                    if (slot > 0) {
                        TextButton(onClick = { scope.launch { backend.removeExtraPhoto(slot); reload++ } }) {
                            Text(stringResource(R.string.photo_remove), color = Color(0xFFFF8A80))
                        }
                    }
                }
            }
        }
    }
}
