package com.chatua.app.media

import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Пошук треку в каталозі Spotify по назві/виконавцю, щоб отримати spotify:track:... URI для відтворення
 * через App Remote. Працює через Client Credentials flow (app-only токен, без входу користувача).
 */
object SpotifyWebApi {
    private var cachedToken: String? = null
    private var tokenExpiresAt: Long = 0L

    /** uri-кеш по id треку з iTunes-пошуку, щоб не питати Spotify повторно. */
    private val uriCache = HashMap<String, String?>()

    private suspend fun appToken(): String? = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        cachedToken?.let { if (now < tokenExpiresAt) return@withContext it }
        if (!SpotifyConfig.isConfigured) return@withContext null
        runCatching {
            val conn = (URL("https://accounts.spotify.com/api/token").openConnection() as HttpURLConnection)
            conn.requestMethod = "POST"
            conn.doOutput = true
            conn.connectTimeout = 8000
            conn.readTimeout = 10000
            val basic = Base64.encodeToString(
                "${SpotifyConfig.CLIENT_ID}:${SpotifyConfig.CLIENT_SECRET}".toByteArray(Charsets.UTF_8),
                Base64.NO_WRAP,
            )
            conn.setRequestProperty("Authorization", "Basic $basic")
            conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            conn.outputStream.use { it.write("grant_type=client_credentials".toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream.bufferedReader().use { it.readText() }
            if (code !in 200..299) return@withContext null
            val obj = JSONObject(text)
            val token = obj.getString("access_token")
            val expiresInSec = obj.optLong("expires_in", 3600)
            cachedToken = token
            tokenExpiresAt = now + (expiresInSec - 60).coerceAtLeast(30) * 1000
            token
        }.getOrNull()
    }

    /** Знаходить spotify:track:... URI, що найкраще відповідає [title]/[artist]; кешує результат по [trackId]. */
    suspend fun findTrackUri(trackId: String, title: String, artist: String): String? = withContext(Dispatchers.IO) {
        if (uriCache.containsKey(trackId)) return@withContext uriCache[trackId]
        val token = appToken() ?: return@withContext null
        val uri = runCatching {
            val q = URLEncoder.encode("$title $artist", "UTF-8")
            val conn = (URL("https://api.spotify.com/v1/search?q=$q&type=track&limit=1").openConnection() as HttpURLConnection)
            conn.setRequestProperty("Authorization", "Bearer $token")
            conn.connectTimeout = 8000
            conn.readTimeout = 10000
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream.bufferedReader().use { it.readText() }
            if (code !in 200..299) return@runCatching null
            val items = JSONObject(text).getJSONObject("tracks").getJSONArray("items")
            if (items.length() == 0) null else items.getJSONObject(0).getString("uri")
        }.getOrNull()
        uriCache[trackId] = uri
        uri
    }
}
