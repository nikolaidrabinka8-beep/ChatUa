package com.chatua.app.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.text.Html
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL

/** Предпросмотр ссылки: заголовок, описание и картинка страницы (Open Graph). Грузится на устройстве, кэшируется. */
data class LinkPreview(val url: String, val site: String, val title: String, val description: String, val image: Bitmap?)

object LinkPreviews {
    private val cache = HashMap<String, LinkPreview?>()
    private val metaTag = Regex("<meta\\s[^>]*>", setOf(RegexOption.IGNORE_CASE))
    private val keyAttr = Regex("(?:property|name)\\s*=\\s*[\"']([^\"']+)[\"']", RegexOption.IGNORE_CASE)
    private val contentAttr = Regex("content\\s*=\\s*[\"']([^\"']*)[\"']", RegexOption.IGNORE_CASE)
    private val titleTag = Regex("<title[^>]*>(.*?)</title>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))

    suspend fun load(url: String): LinkPreview? {
        synchronized(cache) { if (cache.containsKey(url)) return cache[url] }
        val result = withContext(Dispatchers.IO) { runCatching { fetch(url) }.getOrNull() }
        synchronized(cache) { cache[url] = result }
        return result
    }

    private fun open(url: String): HttpURLConnection = (URL(url).openConnection() as HttpURLConnection).apply {
        connectTimeout = 5_000
        readTimeout = 6_000
        instanceFollowRedirects = true
        setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) ChatUa/1.0 LinkPreview")
        setRequestProperty("Accept", "text/html,application/xhtml+xml")
    }

    private fun readLimited(input: InputStream, limit: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        while (out.size() < limit) {
            val n = input.read(buf)
            if (n < 0) break
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    private fun clean(s: String?): String =
        if (s.isNullOrBlank()) "" else Html.fromHtml(s.trim(), Html.FROM_HTML_MODE_LEGACY).toString().trim()

    private fun fetch(url: String): LinkPreview? {
        if (!url.startsWith("http://", true) && !url.startsWith("https://", true)) return null
        val conn = open(url)
        try {
            if (conn.responseCode !in 200..299) return null
            if (conn.contentType?.contains("html", true) != true) return null
            val html = conn.inputStream.use { readLimited(it, 300_000) }.toString(Charsets.UTF_8)
            val meta = HashMap<String, String>()
            for (tag in metaTag.findAll(html)) {
                val key = keyAttr.find(tag.value)?.groupValues?.get(1)?.lowercase() ?: continue
                val content = contentAttr.find(tag.value)?.groupValues?.get(1) ?: continue
                meta.putIfAbsent(key, content)
            }
            val title = clean(meta["og:title"] ?: meta["twitter:title"] ?: titleTag.find(html)?.groupValues?.get(1))
            val description = clean(meta["og:description"] ?: meta["twitter:description"] ?: meta["description"])
            if (title.isEmpty() && description.isEmpty()) return null
            val site = clean(meta["og:site_name"]).ifEmpty { URL(url).host.removePrefix("www.") }
            val imageUrl = (meta["og:image"] ?: meta["twitter:image"])?.let { runCatching { URL(URL(url), clean(it)).toString() }.getOrNull() }
            val image = imageUrl?.let { runCatching { fetchImage(it) }.getOrNull() }
            return LinkPreview(url, site, title, description.take(220), image)
        } finally {
            conn.disconnect()
        }
    }

    private fun fetchImage(url: String): Bitmap? {
        if (!url.startsWith("http", true)) return null
        val conn = open(url)
        try {
            if (conn.responseCode !in 200..299) return null
            val bytes = conn.inputStream.use { readLimited(it, 2_000_000) }
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= 640) sample *= 2
            return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
        } finally {
            conn.disconnect()
        }
    }
}
