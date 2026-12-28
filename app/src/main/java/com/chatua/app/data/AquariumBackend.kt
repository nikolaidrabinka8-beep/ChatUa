package com.chatua.app.data

import com.google.firebase.firestore.FieldPath
import com.google.firebase.firestore.FieldValue
import kotlinx.coroutines.tasks.await
import org.json.JSONObject

/** Прогрес у грі «Акваріум» одного гравця, для списку друзів. */
data class AquariumFriend(
    val uid: String,
    val name: String,
    val username: String,
    val coins: Int,
    val fishCount: Int,
)

/**
 * Прив'язує прогрес гри «Акваріум» до акаунта ChatUa і
 * дає побачити, хто з друзів теж грає, та «сходити в гості» — подарувати їм монет.
 */
class AquariumBackend(private val backend: FirebaseBackend) {
    private fun db() = backend.firestore
    private fun myUid() = backend.user.value?.uid

    /** Викликається з гри (cloudSet): зберігає стан у хмарі під акаунтом. */
    suspend fun saveState(json: String) {
        val uid = myUid() ?: return
        val d = db() ?: return
        val me = backend.user.value ?: return
        runCatching {
            d.collection("aquarium").document(uid).set(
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
        return runCatching { d.collection("aquarium").document(uid).get().await().getString("state") }.getOrNull()
    }

    /** Непрочитаний подарунок (монети від друга, який заходив у гості), і одразу забирає його (скидає лічильник). */
    suspend fun consumeGift(): Pair<Int, String>? {
        val uid = myUid() ?: return null
        val d = db() ?: return null
        return runCatching {
            val snap = d.collection("aquarium").document(uid).get().await()
            val amount = (snap.getLong("giftCoins") ?: 0L).toInt()
            if (amount <= 0) return null
            val from = snap.getString("giftFrom").orEmpty()
            d.collection("aquarium").document(uid).update(mapOf("giftCoins" to 0)).await()
            amount to from
        }.getOrNull()
    }

    /** Друзі (контакти, з якими є переписка), які вже грали в «Акваріум», з їхнім прогресом. */
    suspend fun friendsStatus(uids: List<String>): List<AquariumFriend> {
        val d = db() ?: return emptyList()
        if (uids.isEmpty()) return emptyList()
        val out = mutableListOf<AquariumFriend>()
        for (chunk in uids.chunked(10)) {
            runCatching {
                val snap = d.collection("aquarium").whereIn(FieldPath.documentId(), chunk).get().await()
                for (doc in snap.documents) {
                    val state = runCatching { JSONObject(doc.getString("state").orEmpty()) }.getOrNull() ?: continue
                    out += AquariumFriend(
                        uid = doc.id,
                        name = doc.getString("name").orEmpty(),
                        username = doc.getString("username").orEmpty(),
                        coins = state.optInt("coins", 0),
                        fishCount = state.optJSONArray("fish")?.length() ?: 0,
                    )
                }
            }
        }
        return out
    }

    /** «Сходити в гості»: подарувати другу монети — ляжуть йому в гру одразу, як він її відкриє. */
    suspend fun giftCoins(toUid: String, amount: Int = 20): String? {
        val uid = myUid() ?: return "no_auth"
        val d = db() ?: return "no_db"
        val me = backend.user.value ?: return "no_auth"
        return runCatching {
            d.collection("aquarium").document(toUid).update(
                mapOf(
                    "giftCoins" to FieldValue.increment(amount.toLong()),
                    "giftFrom" to me.name,
                ),
            ).await()
            null
        }.getOrElse { it.message }
    }
}
