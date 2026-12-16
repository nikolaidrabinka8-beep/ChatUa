package com.chatua.app.ui.chat

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chatua.app.R
import com.chatua.app.data.GroupMember
import com.chatua.app.text.Translator
import com.chatua.app.ui.theme.LocalChatColors

/** Ответ на фрагмент: выделите часть текста, и в ответе процитируется только она. */
@Composable
fun FragmentReplyDialog(text: String, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    var value by remember { mutableStateOf(TextFieldValue(text, TextRange(0, text.length))) }
    val selected = value.text.substring(value.selection.min, value.selection.max)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.frag_title)) },
        text = {
            Column {
                Text(stringResource(R.string.frag_hint), fontSize = 13.sp, color = LocalChatColors.current.meta)
                OutlinedTextField(
                    value = value,
                    onValueChange = { value = it.copy(text = text) },
                    readOnly = true,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                )
            }
        },
        confirmButton = {
            TextButton(enabled = selected.isNotBlank(), onClick = { onPick(selected) }) { Text(stringResource(R.string.menu_reply)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** Перевод сообщения на язык приложения. */
@Composable
fun TranslateDialog(text: String, target: String, onDismiss: () -> Unit) {
    val result by produceState<String?>(null, text, target) { value = Translator.translate(text, target) ?: "" }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.tr_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                SelectionContainer {
                    Text(
                        when (result) {
                            null -> stringResource(R.string.tr_loading)
                            "" -> stringResource(R.string.tr_failed)
                            else -> result.orEmpty()
                        },
                        fontSize = 16.sp,
                    )
                }
                Text(text, fontSize = 13.sp, color = LocalChatColors.current.meta, modifier = Modifier.padding(top = 12.dp))
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) } },
    )
}

/** Настройки уведомлений одного чата. */
@Composable
fun ChatNotifDialog(
    muted: Boolean, quiet: Boolean, preview: Boolean,
    onMute: () -> Unit, onQuiet: () -> Unit, onPreview: () -> Unit, onDismiss: () -> Unit,
) {
    @Composable
    fun Row2(label: String, hint: String, on: Boolean, enabled: Boolean = true, toggle: () -> Unit) {
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(label, fontSize = 16.sp)
                Text(hint, fontSize = 12.sp, color = LocalChatColors.current.meta)
            }
            Switch(checked = on, onCheckedChange = { toggle() }, enabled = enabled)
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.cn_title)) },
        text = {
            Column {
                Row2(stringResource(R.string.cn_mute), stringResource(R.string.cn_mute_hint), muted, toggle = onMute)
                Row2(stringResource(R.string.cn_quiet), stringResource(R.string.cn_quiet_hint), quiet, enabled = !muted, toggle = onQuiet)
                Row2(stringResource(R.string.cn_preview), stringResource(R.string.cn_preview_hint), preview, enabled = !muted, toggle = onPreview)
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) } },
    )
}

/** Подсказки участников при наборе «@» в группе. */
@Composable
fun MentionBar(members: List<GroupMember>, query: String, myUid: String?, onPick: (String) -> Unit) {
    val list = members.filter { it.username.isNotBlank() && it.uid != myUid && it.username.startsWith(query, ignoreCase = true) }.take(12)
    if (list.isEmpty()) return
    Surface(color = LocalChatColors.current.inputBar, modifier = Modifier.fillMaxWidth()) {
        LazyRow(contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 6.dp)) {
            items(list, key = { it.uid }) { m ->
                Column(Modifier.clickable { onPick(m.username) }.padding(horizontal = 10.dp, vertical = 4.dp)) {
                    Text(m.name, fontSize = 14.sp, maxLines = 1)
                    Text("@${m.username}", fontSize = 12.sp, color = LocalChatColors.current.accentText)
                }
            }
        }
    }
}
