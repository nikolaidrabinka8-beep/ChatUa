package com.chatua.app.data

import com.google.firebase.firestore.FieldPath
import com.google.firebase.firestore.FieldValue
import kotlinx.coroutines.tasks.await
import org.json.JSONObject

/** Прогрес у грі «Ялинка» одного гравця, для списку друзів. */
data class YolkaFriend(
    val uid: String,
    val name: String,
    val username: String,
    val level: Int,
    val stage: Int,
    val coins: Int,
    val wins: Int,
    val decor: Int,
)

/**
 * Прив'язує прогрес гри «Ялинка» до акаунта (замість Telegram CloudStorage, якого тут нема) і
 * дає побачити, хто з друзів теж грає, та «сходити в гості» — подарувати їм воду.
 */
class YolkaBackend(private val backend: FirebaseBackend) {
    private fun db() = backend.firestore
    private fun myUid() = backend.user.value?.uid

    /** Викликається з гри (CloudStorage.setItem): зберігає стан у хмарі під акаунтом. */
    suspend fun saveState(json: String) {
        val uid = myUid() ?: return
        val d = db() ?: return
        val me = backend.user.value ?: return
        runCatching {
            d.collection("yolka").document(uid).set(
                mapOf(
                    "state" to json,
                    "updatedAt" to FieldValue.serverTimestamp(),
                    "name" to me.name,
                    "username" to backend.profile.value?.username.orEmpty(),
                ),
                com.google.firebase.firestore.SetOptions.merge(),
            ).await()
        }
    }

    /** Викликається з гри (CloudStorage.getItem): повертає раніше збережений стан, якщо є. */
    suspend fun loadState(): String? {
        val uid = myUid() ?: return null
        val d = db() ?: return null
        return runCatching { d.collection("yolka").document(uid).get().await().getString("state") }.getOrNull()
    }

    /** Непрочитаний подарунок (вода від друга, який заходив у гості), і одразу забирає його (скидає лічильник). */
    suspend fun consumeGift(): Pair<Int, String>? {
        val uid = myUid() ?: return null
        val d = db() ?: return null
        return runCatching {
            val snap = d.collection("yolka").document(uid).get().await()
            val amount = (snap.getLong("giftWater") ?: 0L).toInt()
            if (amount <= 0) return null
            val from = snap.getString("giftFrom").orEmpty()
            d.collection("yolka").document(uid).update(mapOf("giftWater" to 0)).await()
            amount to from
        }.getOrNull()
    }

    /** Друзі (контакти, з якими є переписка), які вже грали в «Ялинку», з їхнім прогресом. */
    suspend fun friendsStatus(uids: List<String>): List<YolkaFriend> {
        val d = db() ?: return emptyList()
        if (uids.isEmpty()) return emptyList()
        val out = mutableListOf<YolkaFriend>()
        for (chunk in uids.chunked(10)) {
            runCatching {
                val snap = d.collection("yolka").whereIn(FieldPath.documentId(), chunk).get().await()
                for (doc in snap.documents) {
                    val state = runCatching { JSONObject(doc.getString("state").orEmpty()) }.getOrNull() ?: continue
                    out += YolkaFriend(
                        uid = doc.id,
                        name = doc.getString("name").orEmpty(),
                        username = doc.getString("username").orEmpty(),
                        level = state.optInt("level", 1),
                        stage = state.optInt("stage", 0),
                        coins = state.optInt("coins", 0),
                        wins = state.optInt("wins", 0),
                        decor = state.optJSONObject("decor")?.length() ?: 0,
                    )
                }
            }
        }
        return out
    }

    /** «Сходити в гості»: подарувати другу воду — ляже йому в гру одразу, як він її відкриє. */
    suspend fun giftWater(toUid: String, amount: Int = 1): String? {
        val uid = myUid() ?: return "no_auth"
        val d = db() ?: return "no_db"
        val me = backend.user.value ?: return "no_auth"
        return runCatching {
            d.collection("yolka").document(toUid).update(
                mapOf(
                    "giftWater" to FieldValue.increment(amount.toLong()),
                    "giftFrom" to me.name,
                ),
            ).await()
            null
        }.getOrElse { it.message }
    }
}
