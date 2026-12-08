package com.chatua.app.data

import java.time.LocalTime
import java.time.format.DateTimeFormatter

/**
 * Демо-«собеседник». Нужен, пока нет настоящего сервера:
 * благодаря ему переписку можно попробовать сразу.
 */
object BotBrain {
    private val greetings = setOf("привет", "привіт", "здравствуй", "hello", "hi", "хай", "вітаю")

    private val jokes = listOf(
        "Программист ложится спать. Жена: «Закрой окно, холодно!» — «И что, если я закрою окно, станет тепло?»",
        "Есть всего 10 типов людей: те, кто понимает двоичную систему, и те, кто нет.",
        "— Почему программисты путают Хэллоуин и Рождество? — Потому что Oct 31 == Dec 25.",
    )

    private val fallback = listOf(
        "Понял тебя 👍",
        "Интересно! Расскажи подробнее.",
        "Записал. Что дальше?",
        "Хм, давай подумаем над этим вместе.",
        "Ага, продолжай 🙂",
    )

    fun reply(input: String): String {
        val text = input.trim().lowercase()
        val words = text.split(Regex("[^\\p{L}]+")).filter { it.isNotEmpty() }
        return when {
            text.startsWith("/help") ->
                "Что я умею:\n/help — список команд\n/time — текущее время\n/joke — шутка"
            text.startsWith("/time") || "время" in words ->
                "Сейчас ${LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm"))}"
            text.startsWith("/joke") || "шутка" in words -> jokes.random()
            words.any { it in greetings } ->
                "Привет! Я демо-бот ChatUa. Напиши /help, чтобы узнать, что я умею."
            text.endsWith("?") ->
                "Хороший вопрос! Это демо-версия, поэтому я пока отвечаю просто."
            else -> fallback.random()
        }
    }
}
