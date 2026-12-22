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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Group
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Alignment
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.chatua.app.ChatUaApp
import com.chatua.app.data.YolkaBackend
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.json.JSONObject

private const val GAME_HOST = "appassets.androidplatform.net"
private const val GAME_URL = "https://$GAME_HOST/yolka/index.html"
private val GameBg = Color(0xFF0B1D3A)

/**
 * Міні-гра «Ялинка» (HTML5) всередині застосунку. Усі файли лежать у assets/yolka/ і віддаються
 * WebView локально, інтернет не потрібен. Прогрес зберігається в localStorage, а також під акаунтом
 * у хмарі (YolkaBackend) — це дає доступ до списку друзів, які теж грають.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun GameScreen(bottomInset: Dp, onExit: () -> Unit) {
    var web by remember { mutableStateOf<WebView?>(null) }
    var friendsOpen by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val yolka = (context.applicationContext as ChatUaApp).container.yolka
    val scope = rememberCoroutineScope()

    // «Назад»: спершу гра закриває своє вікно/рівень, і лише потім виходимо з вкладки.
    BackHandler {
        val w = web
        if (w == null) onExit()
        else w.evaluateJavascript("(window.__back&&window.__back())===true") { if (it != "true") onExit() }
    }

    // Музика і таймери зупиняються, коли застосунок згортається.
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
            // Плаваюча панель вкладок у грі схована (більше місця для гри), але системну
            // навігаційну панель все одно треба обходити, інакше нижні кнопки гри підуть під неї.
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
                        // Гра має власну піксель-арт розкладку в CSS-пікселях: якщо не зафіксувати
                        // textZoom, системний розмір шрифту (Samsung "Розмір шрифту", та ін.) масштабує
                        // лише текст/em-розміри, а не border-image кнопок — вийде розʼїжджена розкладка.
                        textZoom = 100
                    }
                    webViewClient = AssetClient(ctx.applicationContext)
                    addJavascriptInterface(GameBridge(ctx.applicationContext, this, yolka, scope), "ChatUaBridge")
                    loadUrl(GAME_URL)
                    web = this
                }
            },
        )
        // Друзі, які теж грають: список і можливість «сходити в гості».
        // Знизу (не зверху!) — там, угорі, в самій грі вже є свій рядок іконок і місяць з фону,
        // кнопка на їхньому тлі губилась.
        Box(
            Modifier
                .padding(bottom = 16.dp, end = 14.dp)
                .align(Alignment.BottomEnd)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.18f))
                .clickable { friendsOpen = true }
                .padding(12.dp),
        ) {
            Icon(Icons.Filled.Group, contentDescription = null, tint = Color.White)
        }
    }
    if (friendsOpen) {
        com.chatua.app.ui.game.YolkaFriendsDialog(yolka = yolka, onDismiss = { friendsOpen = false })
    }
}

/** Віддає файли гри з assets так, ніби це сайт на https://appassets.androidplatform.net/ , а чужі адреси блокує. */
private class AssetClient(private val ctx: Context) : WebViewClient() {
    override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
        val uri = request.url
        if (uri.host != GAME_HOST) return null
        val path = uri.path?.removePrefix("/").orEmpty()
        if (!path.startsWith("yolka/") || path.contains("..")) return notFound()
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

/** Міст JS → Android: поділитися текстом і вібровідгук. */
private class GameBridge(
    private val ctx: Context,
    private val view: WebView,
    private val yolka: YolkaBackend,
    private val scope: CoroutineScope,
) {
    /** JS escape простих значень, що йдуть назад у evaluateJavascript. */
    private fun jsString(s: String): String = JSONObject.quote(s)

    @JavascriptInterface
    fun cloudSet(json: String) {
        scope.launch { yolka.saveState(json) }
    }

    @JavascriptInterface
    fun cloudGet(reqId: String) {
        scope.launch {
            val state = yolka.loadState()
            val arg = if (state != null) jsString(state) else "null"
            view.post { view.evaluateJavascript("window.__onCloudGet && window.__onCloudGet(${jsString(reqId)}, $arg)", null) }
        }
    }

    /** Подарунок від друга, який заходив «у гості», поки нас не було: віддаємо один раз при старті гри. */
    @JavascriptInterface
    fun checkGifts() {
        scope.launch {
            val gift = yolka.consumeGift() ?: return@launch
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
