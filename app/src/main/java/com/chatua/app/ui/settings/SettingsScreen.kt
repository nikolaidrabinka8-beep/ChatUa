package com.chatua.app.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.chatua.app.data.ChatKind
import com.chatua.app.ui.Avatar
import com.chatua.app.ui.theme.LocalChatColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(onBack: () -> Unit, vm: SettingsViewModel = viewModel()) {
    val mode by vm.themeMode.collectAsStateWithLifecycle()
    val localName by vm.userName.collectAsStateWithLifecycle()
    val cloudUser by vm.cloudUser.collectAsStateWithLifecycle()
    val profile by vm.profile.collectAsStateWithLifecycle()
    var showUsernameDialog by remember { mutableStateOf(false) }
    val name = cloudUser?.name ?: localName
    val colors = LocalChatColors.current

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Настройки") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = colors.appBar,
                    titleContentColor = colors.onAppBar,
                    navigationIconContentColor = colors.onAppBar,
                ),
            )
        },
    ) { padding ->
        if (showUsernameDialog) {
            ChangeUsernameDialog(
                current = profile?.username.orEmpty(),
                onDismiss = { showUsernameDialog = false },
                onSave = { name, onError ->
                    vm.changeUsername(name) { problem ->
                        if (problem == null) showUsernameDialog = false else onError(problem)
                    }
                },
            )
        }
        Column(Modifier.fillMaxSize().padding(padding)) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Avatar(title = name.ifBlank { "Вы" }, seed = 3, kind = ChatKind.CONTACT, size = 64.dp)
                Spacer(Modifier.width(16.dp))
                val account = cloudUser
                if (account != null) {
                    Column(Modifier.weight(1f)) {
                        Text(account.name, fontSize = 18.sp)
                        profile?.username?.takeIf { it.isNotBlank() }?.let {
                            Text("@$it", color = colors.badge, fontSize = 15.sp)
                        }
                        Text(account.email, color = colors.meta, fontSize = 14.sp)
                    }
                } else {
                    OutlinedTextField(
                        value = localName,
                        onValueChange = vm::setUserName,
                        singleLine = true,
                        label = { Text("Ваше имя") },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            if (cloudUser != null) {
                TextButton(
                    onClick = { showUsernameDialog = true },
                    modifier = Modifier.padding(horizontal = 8.dp),
                ) { Text("Изменить @username") }
                TextButton(
                    onClick = vm::signOut,
                    modifier = Modifier.padding(horizontal = 8.dp),
                ) { Text("Выйти из аккаунта") }
            }
            HorizontalDivider()

            Text(
                "Тема оформления",
                color = colors.badge,
                fontSize = 14.sp,
                modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp),
            )
            listOf("Как в системе", "Светлая", "Тёмная").forEachIndexed { index, label ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .selectable(
                            selected = mode == index,
                            onClick = { vm.setThemeMode(index) },
                            role = Role.RadioButton,
                        )
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected = mode == index, onClick = null)
                    Spacer(Modifier.width(12.dp))
                    Text(label)
                }
            }
            HorizontalDivider(Modifier.padding(top = 8.dp))

            Text(
                if (cloudUser != null) "ChatUa 1.1 — сообщения синхронизируются через Firebase."
                else "ChatUa 1.1 — демо-режим. Сообщения хранятся только на этом устройстве.",
                color = colors.meta,
                fontSize = 13.sp,
                modifier = Modifier.padding(16.dp),
            )
        }
    }
}

@Composable
private fun ChangeUsernameDialog(
    current: String,
    onDismiss: () -> Unit,
    onSave: (String, (String) -> Unit) -> Unit,
) {
    var value by remember { mutableStateOf(current) }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Имя пользователя") },
        text = {
            Column {
                OutlinedTextField(
                    value = value,
                    onValueChange = { value = it.removePrefix("@"); error = null },
                    prefix = { Text("@") },
                    singleLine = true,
                    supportingText = { Text("Латиница, цифры и _, от 5 символов") },
                )
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, fontSize = 13.sp) }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(value) { error = it } },
                enabled = value.isNotBlank(),
            ) { Text("Сохранить") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}
