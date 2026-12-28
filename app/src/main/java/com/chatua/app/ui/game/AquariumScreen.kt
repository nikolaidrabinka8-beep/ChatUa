package com.chatua.app.ui.game

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.os.Build
import android.view.HapticFeedbackConstants
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.chatua.app.ChatUaApp
import com.chatua.app.data.AquariumBackend
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.json.JSONObject

private const val GAME_HOST = "appassets.androidplatform.net"
private const val GAME_URL = "https://$GAME_HOST/aquarium/index.html"
private val GameBg = Color(0xFF09335C)

/**
 * Міні-гра «Акваріум» (HTML5) всередині застосунку, за тим самим принципом, що й «Ялинка»:
 * файли лежать у assets/aquarium/ і віддаються WebView локально, інтернет не потрібен.
 * Прогрес зберігається в localStorage, а також під акаунтом у хмарі (AquariumBackend) —
 * це дає доступ до списку друзів, які теж грають.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun AquariumScreen(bottomInset: Dp, onExit: () -> Unit) {
    var web by remember { mutableStateOf<WebView?>(null) }
    var friendsOpen by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val aquarium = (context.applicationContext as ChatUaApp).container.aquarium
    val scope = rememberCoroutineScope()

    // «Назад»: спершу гра закриває своє вікно (магазин), і лише потім виходимо з вкладки.
    BackHandler {
        val w = web
        if (w == null) onExit()
        else w.evaluateJavascript("(window.__back&&window.__back())===true") { if (it != "true") onExit() }
    }

    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> web?.onPause()
                Lifecycle.Event.ON_RESUME -> web?.onResume()
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    DisposableEffect(Unit) {
        onDispose {
            web?.let {
                it.stopLoading()
                it.destroy()
            }
            web = null
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(GameBg)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(bottom = bottomInset),
    ) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                WebView(ctx).apply {
                    setBackgroundColor(GameBg.toArgb())
                    overScrollMode = WebView.OVER_SCROLL_NEVER
                    isVerticalScrollBarEnabled = false
                    settings.apply {
                        javaScriptEnabled = true
                        domStorageEnabled = true
                        mediaPlaybackRequiresUserGesture = false
                        allowFileAccess = false
                        allowContentAccess = false
                        setSupportZoom(false)
                        builtInZoomControls = false
                        textZoom = 100
                    }
                    webViewClient = AquariumAssetClient(ctx.applicationContext)
                    addJavascriptInterface(
                        AquariumBridge(ctx.applicationContext, this, aquarium, scope) { friendsOpen = true },
                        "ChatUaBridge",
                    )
                    loadUrl(GAME_URL)
                    web = this
                }
            },
        )
    }
    if (friendsOpen) {
        AquariumFriendsDialog(aquarium = aquarium, onDismiss = { friendsOpen = false })
    }
}

/** Віддає файли гри з assets так, ніби це сайт на https://appassets.androidplatform.net/ , а чужі адреси блокує. */
private class AquariumAssetClient(private val ctx: Context) : WebViewClient() {
    override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
        val uri = request.url
        if (uri.host != GAME_HOST) return null
        val path = uri.path?.removePrefix("/").orEmpty()
        if (!path.startsWith("aquarium/") || path.contains("..")) return notFound()
        return try {
            WebResourceResponse(mimeOf(path), "utf-8", ctx.assets.open(path))
        } catch (e: Exception) {
            notFound()
        }
    }

    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
        request.url.host != GAME_HOST

    private fun notFound() = WebResourceResponse("text/plain", "utf-8", 404, "Not Found", emptyMap(), "".byteInputStream())

    private fun mimeOf(path: String) = when (path.substringAfterLast('.').lowercase()) {
        "html" -> "text/html"
        "js" -> "text/javascript"
        "css" -> "text/css"
        "png" -> "image/png"
        "mp3" -> "audio/mpeg"
        "ogg" -> "audio/ogg"
        else -> "application/octet-stream"
    }
}

/** Міст JS → Android: поділитися текстом, вібровідгук і відкриття списку друзів. */
private class AquariumBridge(
    private val ctx: Context,
    private val view: WebView,
    private val aquarium: AquariumBackend,
    private val scope: CoroutineScope,
    private val onOpenFriends: () -> Unit,
) {
    private fun jsString(s: String): String = JSONObject.quote(s)

    @JavascriptInterface
    fun cloudSet(json: String) {
        scope.launch { aquarium.saveState(json) }
    }

    @JavascriptInterface
    fun cloudGet(reqId: String) {
        scope.launch {
            val state = aquarium.loadState()
            val arg = if (state != null) jsString(state) else "null"
            view.post { view.evaluateJavascript("window.__onCloudGet && window.__onCloudGet(${jsString(reqId)}, $arg)", null) }
        }
    }

    /** Подарунок від друга, який заходив «у гості», поки нас не було: віддаємо один раз при старті гри. */
    @JavascriptInterface
    fun checkGifts() {
        scope.launch {
            val gift = aquarium.consumeGift() ?: return@launch
            val (amount, from) = gift
            view.post { view.evaluateJavascript("window.__onGift && window.__onGift($amount, ${jsString(from)})", null) }
        }
    }

    @JavascriptInterface
    fun share(text: String) {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        ctx.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    @JavascriptInterface
    fun openFriends() {
        view.post { onOpenFriends() }
    }

    @JavascriptInterface
    fun haptic(kind: String) {
        val type = when (kind) {
            "success" -> if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.VIRTUAL_KEY
            "error" -> if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.REJECT else HapticFeedbackConstants.LONG_PRESS
            "medium" -> HapticFeedbackConstants.VIRTUAL_KEY
            else -> HapticFeedbackConstants.KEYBOARD_TAP
        }
        view.post { view.performHapticFeedback(type) }
    }
}
