package com.chatua.app.ui.settings

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.material3.Switch
import androidx.compose.ui.res.stringResource
import com.chatua.app.R
import com.chatua.app.data.Locales
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Logout
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.launch
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.chatua.app.ui.theme.Accents
import com.chatua.app.ui.theme.LocalChatColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(bottomInset: Dp, onOpenBlocked: () -> Unit = {}, onOpenHelp: () -> Unit = {}, onOpenAdmin: () -> Unit = {}, vm: SettingsViewModel = viewModel()) {
    val mode by vm.themeMode.collectAsStateWithLifecycle()
    val accent by vm.accent.collectAsStateWithLifecycle()
    val localName by vm.userName.collectAsStateWithLifecycle()
    val cloudUser by vm.cloudUser.collectAsStateWithLifecycle()
    val profile by vm.profile.collectAsStateWithLifecycle()
    val colors = LocalChatColors.current
    val context = LocalContext.current

    var appearanceOpen by rememberSaveable { mutableStateOf(false) }
    var showEdit by remember { mutableStateOf(false) }
    var showAbout by remember { mutableStateOf(false) }
    var privacyOpen by rememberSaveable { mutableStateOf(false) }
    var notifOpen by rememberSaveable { mutableStateOf(false) }
    var languageOpen by rememberSaveable { mutableStateOf(false) }
    val language by vm.language.collectAsStateWithLifecycle()
    val showOnline by vm.showOnline.collectAsStateWithLifecycle()
    val showTyping by vm.showTyping.collectAsStateWithLifecycle()
    val sendRead by vm.sendReadReceipts.collectAsStateWithLifecycle()
    val linkPreviews by vm.linkPreviews.collectAsStateWithLifecycle()
    val notifEnabled by vm.notificationsEnabled.collectAsStateWithLifecycle()
    val notifPreview by vm.notificationPreview.collectAsStateWithLifecycle()
    val background by vm.backgroundService.collectAsStateWithLifecycle()
    var permissionGranted by remember {
        mutableStateOf(
            Build.VERSION.SDK_INT < 33 ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        permissionGranted = it
    }

    val name = (cloudUser?.name ?: localName).ifBlank { stringResource(R.string.you) }
    val username = profile?.username?.takeIf { it.isNotBlank() }
    
    Scaffold(
        containerColor = colors.screen,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.tab_settings), fontWeight = FontWeight.SemiBold) },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = colors.appBar,
                    titleContentColor = colors.onAppBar,
                ),
            )
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            SettingsCard {
                SettingsRow(
                    icon = Icons.Filled.Person,
                    tint = Color(0xFF4C9BF5),
                    title = stringResource(R.string.set_account),
                    subtitle = listOfNotNull(
                        username?.let { "@$it" },
                        cloudUser?.email,
                    ).joinToString(" · ").ifEmpty { name },
                    onClick = { showEdit = true },
                )
                SettingsRow(
                    icon = Icons.Filled.Palette,
                    tint = Color(0xFFF59E42),
                    title = stringResource(R.string.set_appearance),
                    subtitle = stringResource(R.string.set_appearance_sub),
                    onClick = { appearanceOpen = !appearanceOpen },
                )
                if (appearanceOpen) {
                    AppearanceBlock(
                        mode = mode,
                        accent = accent,
                        onMode = vm::setThemeMode,
                        onAccent = vm::setAccent,
                    )
                }
                SettingsRow(
                    icon = Icons.Filled.Notifications,
                    tint = Color(0xFFEF5B6B),
                    title = stringResource(R.string.set_notifications),
                    subtitle = null,
                    onClick = { notifOpen = !notifOpen },
                )
                if (notifOpen) {
                    Column(Modifier.padding(start = 70.dp, end = 16.dp, bottom = 8.dp)) {
                        SwitchLine(stringResource(R.string.notif_enable), notifEnabled, vm::setNotificationsEnabled)
                        SwitchLine(stringResource(R.string.notif_preview), notifPreview, vm::setNotificationPreview)
                        SwitchLine(stringResource(R.string.notif_background), background, vm::setBackgroundService, stringResource(R.string.notif_background_desc))
                        if (!permissionGranted && Build.VERSION.SDK_INT >= 33) {
                            Text(stringResource(R.string.notif_permission), fontSize = 13.sp, color = colors.meta)
                            TextButton(onClick = { permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }) {
                                Text(stringResource(R.string.notif_allow))
                            }
                        }
                    }
                }
                SettingsRow(
                    icon = Icons.Filled.Lock,
                    tint = Color(0xFF4CC38A),
                    title = stringResource(R.string.set_privacy),
                    subtitle = null,
                    onClick = { privacyOpen = !privacyOpen },
                )
                if (privacyOpen) {
                    Column(Modifier.padding(start = 70.dp, end = 16.dp, bottom = 8.dp)) {
                        SwitchLine(stringResource(R.string.priv_last_seen), showOnline, vm::setShowOnline, stringResource(R.string.priv_last_seen_desc))
                        SwitchLine(stringResource(R.string.priv_typing), showTyping, vm::setShowTyping, stringResource(R.string.priv_typing_desc))
                        SwitchLine(stringResource(R.string.priv_read), sendRead, vm::setSendReadReceipts, stringResource(R.string.priv_read_desc))
                        SwitchLine(stringResource(R.string.priv_links), linkPreviews, vm::setLinkPreviews, stringResource(R.string.priv_links_desc))
                        if (cloudUser != null) {
                            val calls = (context.applicationContext as com.chatua.app.ChatUaApp).container.calls
                            val camOn by calls.camMode.collectAsStateWithLifecycle()
                            var camDialog by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
                            val camPerms = androidx.activity.compose.rememberLauncherForActivityResult(
                                androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions(),
                            ) { res ->
                                if (res[android.Manifest.permission.CAMERA] == true && res[android.Manifest.permission.RECORD_AUDIO] == true) {
                                    calls.setCamMode(true)
                                }
                            }
                            SwitchLine(
                                stringResource(R.string.cam_mode),
                                camOn,
                                { on ->
                                    if (on) {
                                        val need = buildList {
                                            add(android.Manifest.permission.CAMERA)
                                            add(android.Manifest.permission.RECORD_AUDIO)
                                            if (android.os.Build.VERSION.SDK_INT >= 33) add(android.Manifest.permission.POST_NOTIFICATIONS)
                                        }
                                        camPerms.launch(need.toTypedArray())
                                    } else {
                                        camDialog = true
                                    }
                                },
                                stringResource(if (camOn) R.string.cam_mode_on else R.string.cam_mode_off),
                            )
                            if (camDialog) {
                                androidx.compose.material3.AlertDialog(
                                    onDismissRequest = { camDialog = false },
                                    title = { Text(stringResource(R.string.cam_mode)) },
                                    text = { Text(stringResource(R.string.cam_dialog_off)) },
                                    confirmButton = {
                                        androidx.compose.material3.TextButton(onClick = {
                                            camDialog = false
                                            calls.setCamMode(false)
                                        }) { Text(stringResource(R.string.cam_turn_off)) }
                                    },
                                    dismissButton = {
                                        androidx.compose.material3.TextButton(onClick = { camDialog = false }) { Text(stringResource(R.string.cancel)) }
                                    },
                                )
                            }
                        }
                    }
                }
                SettingsRow(
                    icon = Icons.Filled.Language,
                    tint = Color(0xFF9B7BEF),
                    title = stringResource(R.string.set_language),
                    subtitle = stringResource(if (language == Locales.EN) R.string.lang_en else R.string.lang_uk),
                    onClick = { languageOpen = !languageOpen },
                )
                if (languageOpen) {
                    Column(Modifier.padding(start = 70.dp, end = 16.dp, bottom = 8.dp)) {
                        listOf(Locales.UK to R.string.lang_uk, Locales.EN to R.string.lang_en).forEach { (code, label) ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .selectable(selected = language == code, onClick = { vm.setLanguage(code) }, role = Role.RadioButton)
                                    .padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                RadioButton(selected = language == code, onClick = null)
                                Spacer(Modifier.width(10.dp))
                                Text(stringResource(label), fontSize = 15.sp)
                            }
                        }
                    }
                }
            }

            if (cloudUser != null) {
                SettingsCard {
                    SettingsRow(
                        icon = Icons.Filled.Block,
                        tint = Color(0xFFE5484D),
                        title = stringResource(R.string.set_blocked),
                        subtitle = null,
                        onClick = onOpenBlocked,
                    )
                }
            }

            val adm = (androidx.compose.ui.platform.LocalContext.current.applicationContext as com.chatua.app.ChatUaApp).container.admin
            val isAdmin by adm.isAdmin.collectAsStateWithLifecycle()
            val adminsExist by adm.adminsExist.collectAsStateWithLifecycle()
            val unreadUser by adm.unreadUser.collectAsStateWithLifecycle()
            val unreadAdmin by adm.unreadAdmin.collectAsStateWithLifecycle()
                        val adminScope = androidx.compose.runtime.rememberCoroutineScope()
            if (cloudUser != null) {
                SettingsCard {
                    SettingsRow(
                        icon = Icons.Filled.Info,
                        tint = Color(0xFF4CAF7D),
                        title = stringResource(R.string.adm_help) + if (unreadUser) " ●" else "",
                        subtitle = stringResource(R.string.adm_help_sub),
                        onClick = onOpenHelp,
                    )
                    if (isAdmin) {
                        SettingsRow(
                            icon = Icons.Filled.Info,
                            tint = Color(0xFFE5A53D),
                            title = stringResource(R.string.adm_panel) + if (unreadAdmin > 0) " ($unreadAdmin)" else "",
                            subtitle = stringResource(R.string.adm_panel_sub),
                            onClick = onOpenAdmin,
                        )
                    } else if (!adminsExist) {
                        SettingsRow(
                            icon = Icons.Filled.Info,
                            tint = Color(0xFFE5A53D),
                            title = stringResource(R.string.adm_claim),
                            subtitle = stringResource(R.string.adm_claim_sub),
                            onClick = {
                                adminScope.launch {
                                    val err = adm.claimAdmin()
                                    android.widget.Toast.makeText(
                                        context,
                                        if (err == null) context.getString(R.string.adm_claimed) else context.getString(R.string.adm_claim_failed, err),
                                        android.widget.Toast.LENGTH_LONG,
                                    ).show()
                                }
                            },
                        )
                    }
                }
            }

            SettingsCard {
                SettingsRow(
                    icon = Icons.Filled.Info,
                    tint = Color(0xFF3FB8C9),
                    title = stringResource(R.string.set_about),
                    subtitle = stringResource(R.string.about_version),
                    onClick = { showAbout = true },
                )
                val updState by vm.updater.state.collectAsStateWithLifecycle()
                val updInfo by vm.updater.info.collectAsStateWithLifecycle()
                SettingsRow(
                    icon = Icons.Filled.SystemUpdate,
                    tint = Color(0xFF5B8DEF),
                    title = stringResource(R.string.update_check),
                    subtitle = when (updState) {
                        com.chatua.app.update.UpdateState.CHECKING -> stringResource(R.string.update_checking)
                        com.chatua.app.update.UpdateState.LATEST -> stringResource(R.string.update_latest)
                        com.chatua.app.update.UpdateState.AVAILABLE,
                        com.chatua.app.update.UpdateState.DOWNLOADING,
                        com.chatua.app.update.UpdateState.READY,
                        com.chatua.app.update.UpdateState.NEED_PERMISSION,
                        com.chatua.app.update.UpdateState.ERROR ->
                            updInfo?.let { stringResource(R.string.update_available_row, it.versionName) }
                        else -> null
                    },
                    onClick = {
                        if (updInfo != null) vm.updater.reopen() else vm.updater.check(force = true)
                    },
                )
                if (cloudUser != null) {
                    SettingsRow(
                        icon = Icons.Filled.Logout,
                        tint = Color(0xFFE5484D),
                        title = stringResource(R.string.sign_out),
                        subtitle = null,
                        titleColor = Color(0xFFE5484D),
                        onClick = vm::signOut,
                    )
                }
            }
            Spacer(Modifier.height(bottomInset))
        }
    }

    if (showEdit) {
        EditProfileDialog(
            name = name,
            bio = profile?.bio.orEmpty(),
            showBio = cloudUser != null,
            onDismiss = { showEdit = false },
            onSave = { newName, newBio, onError ->
                vm.saveProfile(newName, newBio) { problem ->
                    if (problem == null) showEdit = false else onError(problem)
                }
            },
        )
    }
    if (showAbout) com.chatua.app.ui.settings.AboutScreen(onDismiss = { showAbout = false })
}

@Composable
private fun SettingsCard(content: @Composable () -> Unit) {
    val colors = LocalChatColors.current
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = colors.card,
        border = BorderStroke(1.dp, colors.meta.copy(alpha = 0.14f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(vertical = 6.dp)) { content() }
    }
}

@Composable
private fun SettingsRow(
    icon: ImageVector,
    tint: Color,
    title: String,
    subtitle: String?,
    onClick: () -> Unit,
    titleColor: Color = Color.Unspecified,
) {
    val colors = LocalChatColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(percent = 32))
                .background(Brush.linearGradient(listOf(tint, tint.copy(alpha = 0.7f)))),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 16.sp, color = titleColor)
            if (subtitle != null) {
                Text(subtitle, fontSize = 13.sp, color = colors.meta, maxLines = 1)
            }
        }
    }
}

@Composable
private fun AppearanceBlock(
    mode: Int,
    accent: Int,
    onMode: (Int) -> Unit,
    onAccent: (Int) -> Unit,
) {
    val colors = LocalChatColors.current
    Column(Modifier.padding(start = 70.dp, end = 16.dp, bottom = 8.dp)) {
        Text(stringResource(R.string.theme), color = colors.accentText, fontSize = 13.sp, fontWeight = FontWeight.Medium)
        listOf(R.string.theme_system, R.string.theme_light, R.string.theme_dark).forEachIndexed { index, labelRes ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .selectable(selected = mode == index, onClick = { onMode(index) }, role = Role.RadioButton)
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = mode == index, onClick = null)
                Spacer(Modifier.width(10.dp))
                Text(stringResource(labelRes), fontSize = 15.sp)
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(stringResource(R.string.accent_color), color = colors.accentText, fontSize = 13.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.horizontalScroll(androidx.compose.foundation.rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Accents.forEachIndexed { index, item ->
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(RoundedCornerShape(percent = 32))
                        .background(Brush.linearGradient(listOf(item.start, item.end)))
                        .clickable { onAccent(index) },
                    contentAlignment = Alignment.Center,
                ) {
                    if (index == accent) {
                        Icon(Icons.Filled.Check, contentDescription = stringResource(item.nameRes), tint = item.onColor)
                    }
                }
            }
        }
        Text(
            stringResource(Accents[accent.coerceIn(0, Accents.lastIndex)].nameRes),
            color = colors.meta,
            fontSize = 12.sp,
            modifier = Modifier.padding(top = 6.dp),
        )
    }
}

@Composable
private fun SwitchLine(title: String, checked: Boolean, onChange: (Boolean) -> Unit, desc: String? = null) {
    val colors = LocalChatColors.current
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 15.sp)
            if (desc != null) Text(desc, fontSize = 12.sp, color = colors.meta)
        }
        Spacer(Modifier.width(10.dp))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
