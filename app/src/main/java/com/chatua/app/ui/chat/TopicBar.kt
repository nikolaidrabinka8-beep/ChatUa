package com.chatua.app.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chatua.app.R
import com.chatua.app.ui.theme.LocalChatColors

/** Панель тем группы: «Загальне» и созданные админами темы; долгое нажатие на тему — удалить. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TopicBar(
    topics: List<Pair<String, String>>,
    selected: String,
    canEdit: Boolean,
    onSelect: (String) -> Unit,
    onAdd: (String) -> Unit,
    onDelete: (String) -> Unit,
) {
    if (topics.isEmpty() && !canEdit) return
    val colors = LocalChatColors.current
    var addDialog by remember { mutableStateOf(false) }
    var menuFor by remember { mutableStateOf<String?>(null) }
    Surface(color = colors.inputBar, modifier = Modifier.fillMaxWidth()) {
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            @Composable
            fun Chip(id: String, label: String, deletable: Boolean) {
                val sel = selected == id
                Box {
                    Box(
                        Modifier.padding(end = 6.dp).clip(RoundedCornerShape(50))
                            .background(if (sel) colors.accentText.copy(alpha = 0.2f) else colors.card)
                            .combinedClickable(onClick = { onSelect(id) }, onLongClick = { if (deletable && canEdit) menuFor = id })
                            .padding(horizontal = 14.dp, vertical = 7.dp),
                    ) {
                        Text(label, color = if (sel) colors.accentText else colors.meta, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    }
                    DropdownMenu(expanded = menuFor == id, onDismissRequest = { menuFor = null }) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.tp_delete)) },
                            onClick = { menuFor = null; onDelete(id) },
                        )
                    }
                }
            }
            Chip("", stringResource(R.string.tp_general), false)
            topics.forEach { Chip(it.first, it.second, true) }
            if (canEdit) {
                Box(
                    Modifier.clip(RoundedCornerShape(50)).background(colors.card)
                        .combinedClickable(onClick = { addDialog = true })
                        .padding(horizontal = 14.dp, vertical = 7.dp),
                ) { Text("+", color = colors.accentText, fontSize = 15.sp, fontWeight = FontWeight.Bold) }
            }
        }
    }
    if (addDialog) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { addDialog = false },
            title = { Text(stringResource(R.string.tp_new)) },
            text = {
                OutlinedTextField(name, { name = it.take(30) }, singleLine = true, label = { Text(stringResource(R.string.tp_name)) })
            },
            confirmButton = { TextButton(enabled = name.isNotBlank(), onClick = { onAdd(name); addDialog = false }) { Text(stringResource(R.string.create)) } },
            dismissButton = { TextButton(onClick = { addDialog = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}
