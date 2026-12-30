package com.chatua.app.media

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Трек із 30-секундним превью для прослуховування в застосунку. */
data class Track(
    val id: String,
    val title: String,
    val artist: String,
    val artworkUrl: String,
    val previewUrl: String,
) {
    fun toJson(): String = JSONObject().apply {
        put("id", id); put("title", title); put("artist", artist)
        put("artworkUrl", artworkUrl); put("previewUrl", previewUrl)
    }.toString()

    companion object {
        /** Розбирає JSON, записаний у повідомлення-«поділитися треком» (MediaType.MUSIC). */
        fun fromJson(json: String?): Track? {
            if (json.isNullOrBlank()) return null
            return runCatching {
                val o = JSONObject(json)
                Track(
                    id = o.getString("id"),
                    title = o.optString("title"),
                    artist = o.optString("artist"),
                    artworkUrl = o.optString("artworkUrl"),
                    previewUrl = o.getString("previewUrl"),
                )
            }.getOrNull()
        }
    }
}

/** Літери, що трапляються лише в українській кирилиці (і, ї, є, ґ) — ознака україномовного треку. */
private val UA_LETTERS = Regex("[іІїЇєЄґҐ]")

/** Пошук музики через публічний iTunes Search API — без ключів і реєстрації. */
object MusicSearch {
    private val thumbs = HashMap<String, Bitmap>()

    suspend fun search(query: String): List<Track> = withContext(Dispatchers.IO) {
        runCatching {
            val q = query.trim()
            if (q.isEmpty()) return@runCatching emptyList()
            // country=UA — каталог/видача налаштовані на український «вітринний» регіон,
            // а далі ще підіймаємо вище треки з україномовними словами в назві чи виконавці.
            val url = "https://itunes.apple.com/search?" +
                "term=${URLEncoder.encode(q, "UTF-8")}&media=music&entity=song&limit=30&country=UA"
            val json = JSONObject(readText(url))
            val arr = json.getJSONArray("results")
            buildList {
                for (i in 0 until arr.length()) {
                    val r = arr.getJSONObject(i)
                    val preview = r.optString("previewUrl")
                    if (preview.isBlank()) continue
                    add(
                        Track(
                            id = r.optLong("trackId").toString(),
                            title = r.optString("trackName").ifBlank { "—" },
                            artist = r.optString("artistName"),
                            artworkUrl = r.optString("artworkUrl100"),
                            previewUrl = preview,
                        ),
                    )
                }
            }.distinctBy { it.id }.sortedByDescending { isUkrainian(it) }
        }.getOrDefault(emptyList())
    }

    private fun isUkrainian(t: Track) = UA_LETTERS.containsMatchIn(t.title) || UA_LETTERS.containsMatchIn(t.artist)

    suspend fun thumbnail(url: String): Bitmap? {
        if (url.isBlank()) return null
        thumbs[url]?.let { return it }
        return withContext(Dispatchers.IO) {
            runCatching {
                val bytes = readBytes(url)
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.also { thumbs[url] = it }
            }.getOrNull()
        }
    }

    private fun readText(url: String) = String(readBytes(url), Charsets.UTF_8)

    private fun readBytes(url: String): ByteArray {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 8000
        c.readTimeout = 10000
        return try { c.inputStream.use { it.readBytes() } } finally { c.disconnect() }
    }
}
