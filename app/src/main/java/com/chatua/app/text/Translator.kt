package com.chatua.app.text

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Перевод через бесплатный сервис MyMemory (без ключа; язык оригинала определяется сам). */
object Translator {
    private fun chunks(text: String, max: Int = 450): List<String> {
        if (text.length <= max) return listOf(text)
        val out = mutableListOf<String>()
        var cur = StringBuilder()
        for (part in text.split(Regex("(?<=[.!?\\n])\\s*"))) {
            if (cur.length + part.length > max && cur.isNotEmpty()) { out += cur.toString(); cur = StringBuilder() }
            if (part.length > max) part.chunked(max).forEach { out += it } else cur.append(part).append(' ')
        }
        if (cur.isNotBlank()) out += cur.toString().trim()
        return out
    }

    suspend fun translate(text: String, target: String): String? = withContext(Dispatchers.IO) {
        runCatching {
            chunks(text.trim()).joinToString(" ") { part ->
                val q = URLEncoder.encode(part, "UTF-8")
                val url = URL("https://api.mymemory.translated.net/get?q=$q&langpair=autodetect%7C$target")
                val c = url.openConnection() as HttpURLConnection
                c.connectTimeout = 8000
                c.readTimeout = 10000
                val body = c.inputStream.bufferedReader().use { it.readText() }
                val data = JSONObject(body).getJSONObject("responseData")
                val t = data.getString("translatedText")
                if (t.isBlank() || t.contains("MYMEMORY WARNING", true)) error("limit")
                t
            }
        }.getOrNull()
    }
}
