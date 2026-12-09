package com.chatua.app.ui.settings

import com.chatua.app.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Диалог «Изменить»: имя и «О себе». [showBio] = false в демо-режиме. */
@Composable
fun EditProfileDialog(
    name: String,
    bio: String,
    showBio: Boolean,
    onDismiss: () -> Unit,
    onSave: (name: String, bio: String, onError: (String) -> Unit) -> Unit,
) {
    var nameValue by remember { mutableStateOf(name) }
    var bioValue by remember { mutableStateOf(bio) }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.edit_profile)) },
        text = {
            Column {
                OutlinedTextField(
                    value = nameValue,
                    onValueChange = { nameValue = it; error = null },
                    label = { Text(stringResource(R.string.field_name)) },
                    singleLine = true,
                )
                if (showBio) {
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = bioValue,
                        onValueChange = { bioValue = it.take(140); error = null },
                        label = { Text(stringResource(R.string.info_bio)) },
                        supportingText = { Text("${bioValue.length}/140") },
                        maxLines = 3,
                    )
                }
                error?.let {
                    Text(
                        it,
                        color = MaterialTheme.colorScheme.error,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(nameValue, bioValue) { error = it } },
                enabled = nameValue.isNotBlank(),
            ) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
fun ChangeUsernameDialog(
    current: String,
    onDismiss: () -> Unit,
    onSave: (String, (String) -> Unit) -> Unit,
) {
    var value by remember { mutableStateOf(current) }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.field_username)) },
        text = {
            Column {
                OutlinedTextField(
                    value = value,
                    onValueChange = { value = it.removePrefix("@"); error = null },
                    prefix = { Text("@") },
                    singleLine = true,
                    supportingText = { Text(stringResource(R.string.username_hint)) },
                )
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, fontSize = 13.sp) }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(value) { error = it } },
                enabled = value.isNotBlank(),
            ) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
