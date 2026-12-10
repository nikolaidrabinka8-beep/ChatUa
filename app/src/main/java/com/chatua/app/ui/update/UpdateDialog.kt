package com.chatua.app.ui.update

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.chatua.app.R
import com.chatua.app.ui.theme.LocalChatColors
import com.chatua.app.update.UpdateState
import com.chatua.app.update.Updater

/** Окно «Доступно обновление»: версия, что нового, прогресс и кнопка «Оновити». */
@Composable
fun UpdateDialog(updater: Updater) {
    val state by updater.state.collectAsStateWithLifecycle()
    val info by updater.info.collectAsStateWithLifecycle()
    val progress by updater.progress.collectAsStateWithLifecycle()
    val dismissed by updater.dismissed.collectAsStateWithLifecycle()
    val update = info ?: return
    val visible = !dismissed && state in setOf(
        UpdateState.AVAILABLE, UpdateState.DOWNLOADING, UpdateState.READY,
        UpdateState.NEED_PERMISSION, UpdateState.ERROR,
    )
    if (!visible) return

    val colors = LocalChatColors.current
    val busy = state == UpdateState.DOWNLOADING

    Dialog(onDismissRequest = { if (!busy) updater.dismiss() }) {
        Column(
            Modifier
                .clip(RoundedCornerShape(28.dp))
                .background(colors.card)
                .border(1.dp, colors.meta.copy(alpha = 0.14f), RoundedCornerShape(28.dp)),
        ) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .background(Brush.linearGradient(listOf(colors.outgoing, colors.outgoingEnd)))
                    .padding(vertical = 26.dp),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier
                        .size(68.dp)
                        .clip(RoundedCornerShape(percent = 32))
                        .background(Color.White.copy(alpha = 0.22f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Filled.SystemUpdate, contentDescription = null, tint = Color.White, modifier = Modifier.size(36.dp))
                }
            }
            Column(Modifier.padding(horizontal = 22.dp, vertical = 18.dp)) {
                Text(
                    stringResource(R.string.update_title),
                    fontSize = 20.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(4.dp))
                val size = if (update.sizeBytes > 0) " · " + stringResource(R.string.update_size, "%.1f".format(update.sizeBytes / 1_048_576.0)) else ""
                Text(
                    stringResource(R.string.update_version, update.versionName) + size,
                    fontSize = 13.sp,
                    color = colors.meta,
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = TextAlign.Center,
                )
                if (update.notes.isNotBlank()) {
                    Spacer(Modifier.height(14.dp))
                    Text(stringResource(R.string.update_whats_new), fontSize = 13.sp, color = colors.accentText, fontWeight = FontWeight.Medium)
                    Column(Modifier.padding(top = 4.dp).height(96.dp).verticalScroll(rememberScrollState())) {
                        Text(update.notes, fontSize = 14.sp)
                    }
                }
                Spacer(Modifier.height(16.dp))
                when (state) {
                    UpdateState.DOWNLOADING -> {
                        LinearProgressIndicator(
                            progress = { progress },
                            modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
                        )
                        Text(
                            stringResource(R.string.update_downloading, (progress * 100).toInt()),
                            fontSize = 13.sp,
                            color = colors.meta,
                            modifier = Modifier.padding(top = 8.dp).fillMaxWidth(),
                            textAlign = TextAlign.Center,
                        )
                    }
                    UpdateState.NEED_PERMISSION -> HintAndButton(
                        stringResource(R.string.update_allow), stringResource(R.string.update_install), updater::install,
                    )
                    UpdateState.READY -> HintAndButton(null, stringResource(R.string.update_install), updater::install)
                    UpdateState.ERROR -> HintAndButton(
                        stringResource(R.string.update_error), stringResource(R.string.update_btn), updater::startDownload,
                    )
                    else -> HintAndButton(null, stringResource(R.string.update_btn), updater::startDownload)
                }
                if (!busy) {
                    TextButton(onClick = updater::dismiss, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.update_later), color = colors.meta)
                    }
                }
            }
        }
    }
}

@Composable
private fun HintAndButton(hint: String?, label: String, onClick: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (hint != null) {
            Text(hint, fontSize = 13.sp, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        }
        Button(
            onClick = onClick,
            modifier = Modifier.fillMaxWidth().height(50.dp),
            shape = RoundedCornerShape(18.dp),
            colors = ButtonDefaults.buttonColors(),
        ) {
            Text(label, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}
