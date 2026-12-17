package com.chatua.app.media

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.chatua.app.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Одна фотография Unsplash: прев'ю, повнорозмірне фото та дані для обов'язкової атрибуції. */
data class UnsplashPhoto(
    val id: String,
    val thumbUrl: String,
    val fullUrl: String,
    val authorName: String,
    val authorLink: String,
    val downloadLocation: String,
)

/**
 * Пошук фото через Unsplash (https://unsplash.com/developers).
 * Працює, лише якщо при збірці заданий секрет UNSPLASH_API_KEY.
 */
object UnsplashSearch {
    val enabled: Boolean get() = BuildConfig.UNSPLASH_KEY.isNotBlank()
    private val thumbs = HashMap<String, Bitmap>()

    suspend fun search(query: String, page: Int = 1): List<UnsplashPhoto> = withContext(Dispatchers.IO) {
        runCatching {
            val q = query.trim().ifEmpty { "wallpaper" }
            val url = "https://api.unsplash.com/search/photos" +
                "?query=${URLEncoder.encode(q, "UTF-8")}&page=$page&per_page=30&orientation=portrait"
            val json = JSONObject(readText(url))
            val data = json.getJSONArray("results")
            buildList {
                for (i in 0 until data.length()) {
                    val p = data.getJSONObject(i)
                    val urls = p.optJSONObject("urls") ?: continue
                    val user = p.optJSONObject("user")
                    val links = p.optJSONObject("links")
                    add(
                        UnsplashPhoto(
                            id = p.optString("id"),
                            thumbUrl = urls.optString("small"),
                            fullUrl = urls.optString("regular"),
                            authorName = user?.optString("name").orEmpty(),
                            authorLink = user?.optJSONObject("links")?.optString("html").orEmpty(),
                            downloadLocation = links?.optString("download_location").orEmpty(),
                        ),
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    suspend fun thumbnail(url: String): Bitmap? {
        thumbs[url]?.let { return it }
        return withContext(Dispatchers.IO) {
            runCatching {
                val bytes = readBytes(url)
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.also { thumbs[url] = it }
            }.getOrNull()
        }
    }

    suspend fun download(photo: UnsplashPhoto): ByteArray? = withContext(Dispatchers.IO) {
        runCatching {
            // Unsplash вимагає зареєструвати факт завантаження для статистики автора.
            if (photo.downloadLocation.isNotBlank()) runCatching { readText(withKey(photo.downloadLocation)) }
            readBytes(photo.fullUrl)
        }.getOrNull()
    }

    private fun withKey(url: String) = url + (if ("?" in url) "&" else "?") + "client_id=${BuildConfig.UNSPLASH_KEY}"

    private fun readText(url: String) = String(readBytes(url), Charsets.UTF_8)

    private fun readBytes(url: String): ByteArray {
        val full = if ("client_id=" in url) url else withKey(url)
        val c = URL(full).openConnection() as HttpURLConnection
        c.connectTimeout = 8000
        c.readTimeout = 12000
        return try { c.inputStream.use { it.readBytes() } } finally { c.disconnect() }
    }
}
