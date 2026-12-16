package com.chatua.app.data

/** Правила для @username — как в Telegram: латиница, цифры и «_», 5–32 символа, первая — буква. */
object Usernames {
    private val pattern = Regex("^[a-z][a-z0-9_]{4,31}$")

    fun normalize(raw: String): String = raw.trim().removePrefix("@").lowercase()

    fun isValid(username: String): Boolean = pattern.matches(username)
}

/** Мой профиль в облаке. */
data class MyProfile(val username: String, val name: String, val bio: String = "")

/** Что известно о собеседнике: имя, @username, присутствие и набор текста. */
/** Карточка пользователя для экрана профиля. */
data class UserCard(
    val name: String = "",
    val username: String = "",
    val bio: String = "",
    val online: Boolean = false,
    val lastSeen: Long = 0,
    val loaded: Boolean = false,
)

data class PeerInfo(
    val name: String? = null,
    val username: String? = null,
    val online: Boolean = false,
    val lastSeen: Long = 0,
    val typingAt: Long = 0,
)
