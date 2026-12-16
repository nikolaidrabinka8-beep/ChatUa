package com.chatua.app.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.background
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.chatua.app.R
import com.chatua.app.ui.theme.LocalChatColors

/** Экран «Про ChatUa» с вкладками: о приложении, возможности, что нового, приватность. */
@Composable
fun AboutScreen(onDismiss: () -> Unit) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val colors = LocalChatColors.current
        var tab by rememberSaveable { mutableIntStateOf(0) }
        val context = LocalContext.current
        val version = remember {
            runCatching {
                val info = context.packageManager.getPackageInfo(context.packageName, 0)
                "${info.versionName} (${if (android.os.Build.VERSION.SDK_INT >= 28) info.longVersionCode else @Suppress("DEPRECATION") info.versionCode.toLong()})"
            }.getOrDefault("")
        }
        val titles = listOf(R.string.ab_tab_info, R.string.ab_tab_features, R.string.ab_tab_news, R.string.ab_tab_privacy)
        val bodies = listOf(R.string.ab_info_body, R.string.ab_features_body, R.string.ab_news_body, R.string.ab_privacy_body)
        Surface(Modifier.fillMaxSize(), color = MaterialTheme3Screen()) {
            Column(Modifier.fillMaxSize()) {
                Row(
                    Modifier.fillMaxWidth().background(colors.appBar).statusBarsPadding().padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null, tint = colors.onAppBar)
                    }
                    Column {
                        Text("ChatUa", color = colors.onAppBar, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                        Text(stringResource(R.string.ab_build, version), color = colors.onAppBar.copy(alpha = 0.7f), fontSize = 12.sp)
                    }
                }
                ScrollableTabRow(
                    selectedTabIndex = tab,
                    containerColor = colors.appBar,
                    contentColor = colors.accentText,
                    edgePadding = 8.dp,
                ) {
                    titles.forEachIndexed { i, t ->
                        Tab(
                            selected = tab == i,
                            onClick = { tab = i },
                            text = { Text(stringResource(t), color = if (tab == i) colors.badge else colors.onAppBar.copy(alpha = 0.75f)) },
                        )
                    }
                }
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 14.dp).navigationBarsPadding()) {
                    stringResource(bodies[tab]).lines().forEach { line ->
                        when {
                            line.isBlank() -> Spacer(Modifier.height(8.dp))
                            line.startsWith("# ") -> Text(
                                line.removePrefix("# "),
                                color = colors.accentText,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(top = 10.dp, bottom = 4.dp),
                            )
                            else -> Text(line, fontSize = 15.sp, lineHeight = 21.sp, modifier = Modifier.padding(bottom = 3.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MaterialTheme3Screen() = androidx.compose.material3.MaterialTheme.colorScheme.background
