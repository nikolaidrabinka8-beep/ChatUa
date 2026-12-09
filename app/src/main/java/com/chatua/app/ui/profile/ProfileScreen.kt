package com.chatua.app.ui.profile

import com.chatua.app.R
import androidx.compose.ui.res.stringResource
import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.chatua.app.data.ChatKind
import com.chatua.app.ui.Avatar
import com.chatua.app.ui.settings.ChangeUsernameDialog
import com.chatua.app.ui.settings.EditProfileDialog
import com.chatua.app.ui.settings.SettingsViewModel
import com.chatua.app.ui.theme.EmbroideryBackground
import com.chatua.app.ui.theme.LocalChatColors

@Composable
fun ProfileScreen(
    bottomInset: Dp,
    onOpenSettings: () -> Unit,
    vm: SettingsViewModel = viewModel(),
) {
    val cloudUser by vm.cloudUser.collectAsStateWithLifecycle()
    val profile by vm.profile.collectAsStateWithLifecycle()
    val localName by vm.userName.collectAsStateWithLifecycle()
    val colors = LocalChatColors.current
    val context = LocalContext.current

    var showEdit by remember { mutableStateOf(false) }
    var showUsername by remember { mutableStateOf(false) }

    val name = cloudUser?.name ?: localName
    val username = profile?.username?.takeIf { it.isNotBlank() }
    val bio = profile?.bio.orEmpty()

    val share = {
        val text = if (username != null) context.getString(R.string.share_text, username) else context.getString(R.string.share_text_plain)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        context.startActivity(Intent.createChooser(send, null))
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
    ) {
        EmbroideryBackground(Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(top = 28.dp, bottom = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Avatar(
                    title = name.ifBlank { stringResource(R.string.you) },
                    seed = (cloudUser?.uid ?: "me").hashCode().toLong(),
                    kind = ChatKind.CONTACT,
                    size = 112.dp,
                )
                Text(
                    name,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold,
                    color = colors.onIncoming,
                    modifier = Modifier.padding(top = 14.dp),
                )
                Text(
                    stringResource(if (cloudUser != null) R.string.status_online else R.string.status_demo),
                    color = colors.accentText,
                    fontSize = 14.sp,
                )
            }
        }

        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            ActionTile(Icons.Filled.Edit, stringResource(R.string.action_edit), { showEdit = true }, Modifier.weight(1f))
            ActionTile(Icons.Filled.Share, stringResource(R.string.action_share), share, Modifier.weight(1f))
            ActionTile(Icons.Filled.Settings, stringResource(R.string.tab_settings), onOpenSettings, Modifier.weight(1f))
        }

        Surface(
            shape = RoundedCornerShape(24.dp),
            color = colors.card,
            border = BorderStroke(1.dp, colors.meta.copy(alpha = 0.14f)),
            modifier = Modifier.padding(horizontal = 16.dp).fillMaxWidth(),
        ) {
            Column {
                cloudUser?.email?.takeIf { it.isNotBlank() }?.let {
                    InfoRow(value = it, label = stringResource(R.string.info_email))
                }
                if (cloudUser != null) {
                    HorizontalDivider(color = colors.meta.copy(alpha = 0.12f))
                    InfoRow(
                        value = username?.let { "@$it" } ?: stringResource(R.string.not_set),
                        label = stringResource(R.string.field_username),
                        onClick = { showUsername = true },
                    )
                }
                if (bio.isNotBlank()) {
                    HorizontalDivider(color = colors.meta.copy(alpha = 0.12f))
                    InfoRow(value = bio, label = stringResource(R.string.info_bio))
                }
                if (cloudUser == null) {
                    InfoRow(value = name, label = stringResource(R.string.field_name))
                }
            }
        }
        Spacer(Modifier.height(bottomInset + 16.dp))
    }

    if (showEdit) {
        EditProfileDialog(
            name = name,
            bio = bio,
            showBio = cloudUser != null,
            onDismiss = { showEdit = false },
            onSave = { newName, newBio, onError ->
                vm.saveProfile(newName, newBio) { problem ->
                    if (problem == null) showEdit = false else onError(problem)
                }
            },
        )
    }
    if (showUsername) {
        ChangeUsernameDialog(
            current = username.orEmpty(),
            onDismiss = { showUsername = false },
            onSave = { value, onError ->
                vm.changeUsername(value) { problem ->
                    if (problem == null) showUsername = false else onError(problem)
                }
            },
        )
    }
}

@Composable
private fun ActionTile(icon: ImageVector, label: String, onClick: () -> Unit, modifier: Modifier) {
    val colors = LocalChatColors.current
    Surface(
        modifier = modifier.clickable(onClick = onClick),
        shape = RoundedCornerShape(20.dp),
        color = colors.card,
        border = BorderStroke(1.dp, colors.meta.copy(alpha = 0.14f)),
    ) {
        Column(
            modifier = Modifier.padding(vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(icon, contentDescription = null, tint = colors.accentText)
            Text(label, fontSize = 13.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 6.dp))
        }
    }
}

@Composable
private fun InfoRow(value: String, label: String, onClick: (() -> Unit)? = null) {
    val colors = LocalChatColors.current
    Column(
        Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 18.dp, vertical = 13.dp)
    ) {
        Text(value, fontSize = 17.sp)
        Text(label, fontSize = 13.sp, color = colors.meta, modifier = Modifier.padding(top = 2.dp))
    }
}
