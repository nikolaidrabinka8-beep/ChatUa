package com.chatua.app.media

import android.content.Context
import com.spotify.android.appremote.api.ConnectionParams
import com.spotify.android.appremote.api.Connector
import com.spotify.android.appremote.api.SpotifyAppRemote
import com.spotify.protocol.client.Subscription
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Обгортка над Spotify App Remote: під'єднання до встановленого застосунку Spotify й керування відтворенням
 * повних треків. Працює лише якщо на пристрої встановлено Spotify і є Spotify Premium.
 */
object SpotifyRemoteController {
    val connected = MutableStateFlow(false)
    /** null, поки не під'єднано/нічого не грає не через нас. */
    val isPaused = MutableStateFlow(true)
    val positionMs = MutableStateFlow(0L)
    val durationMs = MutableStateFlow(0L)
    /** Останнє повідомлення про помилку (для показу користувачу, що саме пішло не так). */
    val lastError = MutableStateFlow<String?>(null)

    private var appRemote: SpotifyAppRemote? = null
    private var connecting = false
    private var stateSub: Subscription<*>? = null

    fun connect(context: Context, onReady: () -> Unit, onFailed: (Throwable) -> Unit) {
        val remote = appRemote
        if (remote != null && remote.isConnected) {
            onReady()
            return
        }
        if (connecting) return
        if (!SpotifyConfig.isConfigured) {
            onFailed(IllegalStateException("Spotify Client ID/Secret не налаштовані"))
            return
        }
        connecting = true
        val params = ConnectionParams.Builder(SpotifyConfig.CLIENT_ID)
            .setRedirectUri(SpotifyConfig.REDIRECT_URI)
            .showAuthView(true)
            .build()
        SpotifyAppRemote.connect(
            context.applicationContext,
            params,
            object : Connector.ConnectionListener {
                override fun onConnected(spotifyAppRemote: SpotifyAppRemote) {
                    appRemote = spotifyAppRemote
                    connecting = false
                    connected.value = true
                    lastError.value = null
                    subscribeState()
                    onReady()
                }

                override fun onFailure(error: Throwable) {
                    connecting = false
                    connected.value = false
                    lastError.value = error.message
                    onFailed(error)
                }
            },
        )
    }

    private fun subscribeState() {
        stateSub?.cancel()
        stateSub = appRemote?.playerApi?.subscribeToPlayerState()?.setEventCallback { state ->
            isPaused.value = state.isPaused
            durationMs.value = state.track?.duration ?: 0L
            positionMs.value = state.playbackPosition
        }
    }

    fun play(uri: String) {
        appRemote?.playerApi?.play(uri)
    }

    fun pause() {
        appRemote?.playerApi?.pause()
    }

    fun resume() {
        appRemote?.playerApi?.resume()
    }

    fun skipNext() {
        appRemote?.playerApi?.skipNext()
    }

    fun skipPrevious() {
        appRemote?.playerApi?.skipPrevious()
    }

    fun disconnect() {
        stateSub?.cancel()
        stateSub = null
        appRemote?.let { runCatching { SpotifyAppRemote.disconnect(it) } }
        appRemote = null
        connected.value = false
        isPaused.value = true
        positionMs.value = 0L
        durationMs.value = 0L
    }
}
