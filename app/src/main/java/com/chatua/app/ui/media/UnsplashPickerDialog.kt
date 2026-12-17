package com.chatua.app.ui.media

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chatua.app.R
import com.chatua.app.media.UnsplashPhoto
import com.chatua.app.media.UnsplashSearch
import com.chatua.app.ui.theme.LocalChatColors
import kotlinx.coroutines.delay

/**
 * Вибір фото з Unsplash: пошук + сітка прев'ю. Обов'язкова атрибуція автора під кожним фото —
 * умова використання Unsplash API.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UnsplashPickerDialog(onDismiss: () -> Unit, onPick: (UnsplashPhoto) -> Unit) {
    val colors = LocalChatColors.current
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<UnsplashPhoto>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }

    LaunchedEffect(query) {
        loading = true
        delay(350)
        results = UnsplashSearch.search(query)
        loading = false
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheet) {
        Column(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
            Text(
                stringResource(R.string.unsplash_title),
                fontSize = 18.sp,
                color = colors.onIncoming,
                modifier = Modifier.padding(bottom = 8.dp),
            )
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                placeholder = { Text(stringResource(R.string.unsplash_search_hint)) },
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
            )
            if (loading) {
                Box(Modifier.fillMaxWidth().height(200.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            } else if (results.isEmpty()) {
                Box(Modifier.fillMaxWidth().height(200.dp), contentAlignment = Alignment.Center) {
                    Text(stringResource(R.string.unsplash_empty), color = colors.meta)
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth().height(420.dp),
                ) {
                    items(results, key = { it.id }) { photo ->
                        val bmp by produceState<android.graphics.Bitmap?>(null, photo.thumbUrl) {
                            value = UnsplashSearch.thumbnail(photo.thumbUrl)
                        }
                        Box(
                            Modifier
                                .aspectRatio(0.7f)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onPick(photo) },
                        ) {
                            bmp?.let {
                                Image(
                                    it.asImageBitmap(),
                                    contentDescription = photo.authorName,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                        }
                    }
                }
            }
            Text(
                stringResource(R.string.unsplash_credit),
                fontSize = 11.sp,
                color = colors.meta,
                modifier = Modifier.padding(vertical = 10.dp),
            )
        }
    }
}
