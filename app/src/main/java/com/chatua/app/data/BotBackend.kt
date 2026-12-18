package com.chatua.app.data

import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.tasks.await
import kotlin.random.Random

data class BotCommand(val command: String, val description: String)

data class Bot(
    val username: String,
    val name: String,
    val about: String,
    val description: String,
    val commands: List<BotCommand>,
    val inline: Boolean,
    val ownerUid: String,
)

/**
 * Реєстр ботів: BotFather тут — не окремий віддалений бот, а локальний «чат» (BotFatherScreen),
 * який напряму керує документами bots/{username}. Токен бота зберігається в підколекції
 * bots/{username}/private/token, читати яку можуть лише правила для власника.
 *
 * Сам бот (прийом і надсилання повідомлень через токен) вимагає окремого сервера-ретранслятора,
 * що слухає Firestore і виконує виклики за Bot API — тут лише керування обліковими записами ботів.
 */
class BotBackend(private val backend: FirebaseBackend) {
    private fun db() = backend.firestore

    /** uid, під яким бот видний у users/ і з яким дружить звичайний @username-пошук і чат. */
    fun mirrorUid(username: String) = "bot_$username"

    suspend fun isUsernameFree(username: String): Boolean {
        val d = db() ?: return false
        return !d.collection("bots").document(username).get().await().exists() &&
            !d.collection("usernames").document(username).get().await().exists()
    }

    suspend fun createBot(name: String, username: String): Result<String> {
        val me = backend.user.value ?: return Result.failure(IllegalStateException("no user"))
        val d = db() ?: return Result.failure(IllegalStateException("no db"))
        return runCatching {
            val ref = d.collection("bots").document(username)
            if (ref.get().await().exists()) error("taken")
            val token = newToken(username)
            // Спочатку bots/, щоб правила для usernames/ і users/ (перевіряють ownerUid) вже бачили цей документ.
            ref.set(
                mapOf(
                    "ownerUid" to me.uid,
                    "username" to username,
                    "name" to name,
                    "about" to "",
                    "description" to "",
                    "commands" to emptyList<Map<String, String>>(),
                    "inline" to false,
                ),
            ).await()
            ref.collection("private").document("token").set(mapOf("token" to token)).await()
            d.collection("bot_tokens").document(token).set(mapOf("username" to username)).await()
            val uid = mirrorUid(username)
            d.collection("usernames").document(username).set(mapOf("uid" to uid)).await()
            d.collection("users").document(uid).set(
                mapOf("name" to name, "username" to username, "bio" to "", "isBot" to true),
            ).await()
            token
        }
    }

    suspend fun myBots(): List<Bot> {
        val me = backend.user.value ?: return emptyList()
        val d = db() ?: return emptyList()
        return runCatching {
            d.collection("bots").whereEqualTo("ownerUid", me.uid).get().await().documents.mapNotNull { toBot(it.id, it.data) }
        }.getOrDefault(emptyList())
    }

    suspend fun bot(username: String): Bot? {
        val d = db() ?: return null
        return runCatching { d.collection("bots").document(username).get().await().let { toBot(it.id, it.data) } }.getOrNull()
    }

    suspend fun token(username: String): String? {
        val d = db() ?: return null
        return runCatching {
            d.collection("bots").document(username).collection("private").document("token").get().await().getString("token")
        }.getOrNull()
    }

    suspend fun regenerateToken(username: String): Result<String> {
        val d = db() ?: return Result.failure(IllegalStateException("no db"))
        return runCatching {
            val old = token(username)
            val token = newToken(username)
            d.collection("bots").document(username).collection("private").document("token").set(mapOf("token" to token)).await()
            d.collection("bot_tokens").document(token).set(mapOf("username" to username)).await()
            if (old != null) runCatching { d.collection("bot_tokens").document(old).delete().await() }
            token
        }
    }

    suspend fun setName(username: String, name: String): Result<Unit> {
        val r = update(username, mapOf("name" to name))
        if (r.isSuccess) runCatching { mirror(username, mapOf("name" to name)) }
        return r
    }

    suspend fun setAbout(username: String, about: String): Result<Unit> {
        val r = update(username, mapOf("about" to about))
        if (r.isSuccess) runCatching { mirror(username, mapOf("bio" to about)) }
        return r
    }
    suspend fun setDescription(username: String, description: String) = update(username, mapOf("description" to description))
    suspend fun setInline(username: String, on: Boolean) = update(username, mapOf("inline" to on))

    /** Рядки "cmd - опис", по одному на рядок, як у BotFather /setcommands. */
    suspend fun setCommandsText(username: String, text: String) = update(
        username,
        mapOf(
            "commands" to text.lines().mapNotNull { line ->
                val parts = line.split(" - ", limit = 2)
                if (parts.size == 2) mapOf("command" to parts[0].trim().removePrefix("/"), "description" to parts[1].trim()) else null
            },
        ),
    )

    suspend fun deleteBot(username: String): Result<Unit> {
        val d = db() ?: return Result.failure(IllegalStateException("no db"))
        return runCatching {
            // Дзеркала знімаємо, поки bots/{username} ще існує (правила перевіряють ownerUid саме там).
            val old = token(username)
            runCatching { d.collection("users").document(mirrorUid(username)).delete().await() }
            runCatching { d.collection("usernames").document(username).delete().await() }
            if (old != null) runCatching { d.collection("bot_tokens").document(old).delete().await() }
            d.collection("bots").document(username).collection("private").document("token").delete().await()
            d.collection("bots").document(username).delete().await()
        }
    }

    private suspend fun update(username: String, fields: Map<String, Any?>): Result<Unit> {
        val d = db() ?: return Result.failure(IllegalStateException("no db"))
        return runCatching { d.collection("bots").document(username).set(fields, SetOptions.merge()).await() }
    }

    private suspend fun mirror(username: String, fields: Map<String, Any?>) {
        val d = db() ?: return
        d.collection("users").document(mirrorUid(username)).set(fields, SetOptions.merge()).await()
    }

    private fun toBot(username: String, data: Map<String, Any?>?): Bot? {
        data ?: return null
        val cmds = (data["commands"] as? List<*>)?.mapNotNull {
            val m = it as? Map<*, *> ?: return@mapNotNull null
            BotCommand(m["command"] as? String ?: return@mapNotNull null, m["description"] as? String ?: "")
        }.orEmpty()
        return Bot(
            username = username,
            name = data["name"] as? String ?: username,
            about = data["about"] as? String ?: "",
            description = data["description"] as? String ?: "",
            commands = cmds,
            inline = data["inline"] == true,
            ownerUid = data["ownerUid"] as? String ?: "",
        )
    }

    private fun newToken(username: String): String {
        val id = Random.nextLong(10_000_000, 999_999_999)
        val chars = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789"
        val secret = (1..35).map { chars.random() }.joinToString("")
        return "$id:$secret"
    }

    companion object {
        fun validUsername(u: String): Boolean =
            u.length in 5..32 && u.endsWith("bot", ignoreCase = true) && u.matches(Regex("^[A-Za-z][A-Za-z0-9_]*$"))
    }
}
