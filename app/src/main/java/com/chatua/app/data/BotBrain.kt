package com.chatua.app.data

import android.content.Context
import com.chatua.app.R
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/**
 * Demo companion used while no real server is configured, so the chat can be tried right away.
 * Replies follow the language chosen in settings.
 */
object BotBrain {
    private val greetings = setOf("привіт", "вітаю", "хай", "добрий", "hello", "hi", "hey")
    private val timeWords = setOf("час", "time")
    private val jokeWords = setOf("жарт", "joke")

    fun reply(context: Context, input: String): String {
        val res = Locales.wrap(context).resources
        val text = input.trim().lowercase()
        val words = text.split(Regex("[^\\p{L}]+")).filter { it.isNotEmpty() }
        return when {
            text.startsWith("/help") -> res.getString(R.string.bot_help)
            text.startsWith("/time") || words.any { it in timeWords } ->
                res.getString(R.string.bot_time, LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm")))
            text.startsWith("/joke") || words.any { it in jokeWords } ->
                res.getStringArray(R.array.bot_jokes).random()
            words.any { it in greetings } -> res.getString(R.string.bot_greeting)
            text.endsWith("?") -> res.getString(R.string.bot_question)
            else -> res.getStringArray(R.array.bot_fallback).random()
        }
    }
}
