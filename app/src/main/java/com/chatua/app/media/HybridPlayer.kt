package com.chatua.app.media

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/**
 * Єдина точка відтворення для вкладки «Музика»: спершу намагається знайти трек у каталозі Spotify
 * і програти його ПОВНІСТЮ через App Remote (потрібні встановлений застосунок Spotify і Premium),
 * а якщо це не вдалось (немає застосунку/Premium/трек не знайдено) — вмикає 30-секундне прев'ю.
 * Підтримує чергу треків для кнопок «наступний/попередній».
 */
object HybridPlayer {
    val playingId = MutableStateFlow<String?>(null)
    val usingSpotify = MutableStateFlow(false)
    val buffering = MutableStateFlow(false)
    /** true — останній показ був вимушеним переходом на прев'ю через недоступність Spotify. */
    val spotifyUnavailable = MutableStateFlow(false)

    private var queue: List<Track> = emptyList()
    private var index: Int = -1
    private var appContext: Context? = null
    private val scope = CoroutineScope(Dispatchers.Main.immediate + SupervisorJob())
    private var playJob: Job? = null

    /** Поставити чергу (список, у якому знаходиться трек) і почати відтворення з позиції [startIndex]. */
    fun play(context: Context, tracks: List<Track>, startIndex: Int) {
        appContext = context.applicationContext
        queue = tracks
        index = startIndex
        startCurrent()
    }

    /** Якщо натиснутий трек уже грає — пауза/відновлення; інакше запускає нову чергу з цього місця. */
    fun toggle(context: Context, tracks: List<Track>, track: Track) {
        if (playingId.value == track.id) {
            togglePause()
            return
        }
        val i = tracks.indexOfFirst { it.id == track.id }
        play(context, tracks, if (i >= 0) i else 0)
    }

    fun togglePause() {
        if (usingSpotify.value) {
            if (SpotifyRemoteController.isPaused.value) SpotifyRemoteController.resume() else SpotifyRemoteController.pause()
            return
        }
        val id = playingId.value ?: return
        val track = queue.getOrNull(index)?.takeIf { it.id == id } ?: queue.find { it.id == id } ?: return
        MusicPlayer.toggle(track.id, track.previewUrl) { onPreviewFinished() }
    }

    fun hasNext(): Boolean = index in queue.indices && index < queue.size - 1
    fun hasPrevious(): Boolean = index in queue.indices && index > 0

    fun next() {
        if (!hasNext()) return
        index++
        startCurrent()
    }

    fun previous() {
        if (!hasPrevious()) return
        index--
        startCurrent()
    }

    private fun onPreviewFinished() {
        if (hasNext()) next() else MusicPlayer.stop()
    }

    private fun startCurrent() {
        val track = queue.getOrNull(index) ?: return
        val ctx = appContext ?: return
        playJob?.cancel()
        MusicPlayer.stop()
        playingId.value = track.id
        buffering.value = true
        playJob = scope.launch {
            val uri = SpotifyWebApi.findTrackUri(track.id, track.title, track.artist)
            if (uri != null) {
                SpotifyRemoteController.connect(
                    ctx,
                    onReady = {
                        usingSpotify.value = true
                        spotifyUnavailable.value = false
                        SpotifyRemoteController.play(uri)
                        buffering.value = false
                    },
                    onFailed = {
                        usingSpotify.value = false
                        spotifyUnavailable.value = true
                        buffering.value = false
                        MusicPlayer.toggle(track.id, track.previewUrl) { onPreviewFinished() }
                    },
                )
            } else {
                usingSpotify.value = false
                buffering.value = false
                MusicPlayer.toggle(track.id, track.previewUrl) { onPreviewFinished() }
            }
        }
    }

    /** Зупиняє лише локальне прев'ю (не чіпає відтворення в самому застосунку Spotify). */
    fun stopPreviewOnly() {
        if (!usingSpotify.value) MusicPlayer.stop()
    }
}
