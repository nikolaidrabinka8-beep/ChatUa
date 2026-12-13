package com.chatua.app.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.chatua.app.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class RemoteGif(val id: String, val thumbUrl: String, val url: String)

/** Поиск GIF через Giphy. Работает, только если при сборке задан секрет GIPHY_API_KEY. */
object GifSearch {
    private const val MAX_BYTES = 900_000
    val enabled: Boolean get() = BuildConfig.GIPHY_KEY.isNotBlank()
    private val thumbs = HashMap<String, Bitmap>()

    suspend fun search(query: String, stickers: Boolean = false): List<RemoteGif> = withContext(Dispatchers.IO) {
        runCatching {
            val q = query.trim()
            val base = "https://api.giphy.com/v1/" + (if (stickers) "stickers/" else "gifs/") + (if (q.isEmpty()) "trending?" else "search?q=${URLEncoder.encode(q, "UTF-8")}&")
            val json = JSONObject(readText(base + "api_key=${BuildConfig.GIPHY_KEY}&limit=30&rating=pg-13"))
            val data = json.getJSONArray("data")
            buildList {
                for (i in 0 until data.length()) {
                    val g = data.getJSONObject(i)
                    val images = g.optJSONObject("images") ?: continue
                    val pick = listOf("fixed_width", "fixed_width_small", "fixed_height_small").firstNotNullOfOrNull { key ->
                        val o = images.optJSONObject(key) ?: return@firstNotNullOfOrNull null
                        val size = o.optString("size").toIntOrNull() ?: return@firstNotNullOfOrNull null
                        if (size in 1..MAX_BYTES && o.optString("url").isNotEmpty()) o.getString("url") else null
                    } ?: continue
                    val thumb = images.optJSONObject("fixed_width_small_still")?.optString("url").orEmpty().ifEmpty { pick }
                    add(RemoteGif(g.optString("id"), thumb, pick))
                }
            }.distinctBy { it.id }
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

    suspend fun download(context: Context, gif: RemoteGif): File? = withContext(Dispatchers.IO) {
        runCatching {
            val bytes = readBytes(gif.url)
            if (bytes.size > MAX_BYTES) return@runCatching null
            File(context.cacheDir, "remote_${System.currentTimeMillis()}.gif").also { it.writeBytes(bytes) }
        }.getOrNull()
    }

    private fun readText(url: String) = String(readBytes(url), Charsets.UTF_8)

    private fun readBytes(url: String): ByteArray {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 8000
        c.readTimeout = 10000
        return try { c.inputStream.use { it.readBytes() } } finally { c.disconnect() }
    }
}
