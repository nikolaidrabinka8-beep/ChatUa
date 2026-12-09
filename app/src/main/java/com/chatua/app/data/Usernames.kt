package com.chatua.app.data

/** Правила для @username — как в Telegram: латиница, цифры и «_», 5–32 символа, первая — буква. */
object Usernames {
    private val pattern = Regex("^[a-z][a-z0-9_]{4,31}$")

    fun normalize(raw: String): String = raw.trim().removePrefix("@").lowercase()

    /** Возвращает текст ошибки или null, если имя подходит. */
    fun validate(username: String): String? =
        if (pattern.matches(username)) null
        else "Имя пользователя: 5–32 символа, латиница, цифры и «_», начинается с буквы"
}

/** Мой профиль в облаке. */
data class MyProfile(val username: String, val name: String, val bio: String = "")

/** Что известно о собеседнике: имя, @username, присутствие и набор текста. */
data class PeerInfo(
    val name: String? = null,
    val username: String? = null,
    val online: Boolean = false,
    val lastSeen: Long = 0,
    val typingAt: Long = 0,
)
