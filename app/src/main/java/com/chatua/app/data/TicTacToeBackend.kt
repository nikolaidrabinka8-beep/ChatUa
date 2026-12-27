package com.chatua.app.data

import com.google.firebase.firestore.FieldValue
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

/** Стан однієї партії в «Хрестики-нолики», що зберігається в колекції `ttt`. */
data class TttState(
    val id: String,
    /** 9 клітинок: 0 порожньо, 1 = хрестик (p1), 2 = нолик (p2). */
    val board: List<Int> = List(9) { 0 },
    val p1: String = "",
    val p1Name: String = "",
    val p2: String = "",
    val p2Name: String = "",
    /** uid гравця, чий зараз хід. */
    val turn: String = "",
    /** uid переможця, "draw" при нічиї, або null поки гра триває. */
    val winner: String? = null,
)

private val LINES = listOf(
    listOf(0, 1, 2), listOf(3, 4, 5), listOf(6, 7, 8),
    listOf(0, 3, 6), listOf(1, 4, 7), listOf(2, 5, 8),
    listOf(0, 4, 8), listOf(2, 4, 6),
)

/** Повертає 1 або 2, якщо на дошці є виграшна лінія, інакше null. */
private fun tttWinnerMark(board: List<Int>): Int? {
    for ((a, b, c) in LINES) {
        if (board[a] != 0 && board[a] == board[b] && board[b] == board[c]) return board[a]
    }
    return null
}

/**
 * Гра «Хрестики-нолики» 1 на 1 між двома акаунтами ChatUa: партія — документ у колекції
 * `ttt`, обидва гравці читають і пишуть його напряму (без власного сервера), запрошення
 * надсилається звичайним повідомленням у чат (MediaType.GAME_TTT).
 */
class TicTacToeBackend(private val backend: FirebaseBackend) {
    private fun db() = backend.firestore
    private fun myUid() = backend.user.value?.uid

    /** Створює нову партію (я хожу першим, хрестиком) і надсилає запрошення в чат із другом. */
    suspend fun challenge(peerUid: String, peerName: String): String? {
        val uid = myUid() ?: return null
        val d = db() ?: return null
        val me = backend.user.value ?: return null
        val ref = d.collection("ttt").document()
        val ok = runCatching {
            ref.set(
                mapOf(
                    "p1" to uid,
                    "p1Name" to me.name,
                    "p2" to peerUid,
                    "p2Name" to peerName,
                    "board" to List(9) { 0 },
                    "turn" to uid,
                    "winner" to null,
                    "createdAt" to FieldValue.serverTimestamp(),
                ),
            ).await()
        }.isSuccess
        if (!ok) return null
        backend.sendGameInvite(peerUid, ref.id)
        return ref.id
    }

    /** Жива підписка на стан партії; null — якщо гру не знайдено або нема мережі. */
    fun observe(gameId: String): Flow<TttState?> = callbackFlow {
        val d = db()
        if (d == null) {
            trySend(null)
            close()
            return@callbackFlow
        }
        val reg = d.collection("ttt").document(gameId).addSnapshotListener { snap, _ ->
            if (snap == null || !snap.exists()) {
                trySend(null)
            } else {
                @Suppress("UNCHECKED_CAST")
                val board = (snap.get("board") as? List<Long>)?.map { it.toInt() } ?: List(9) { 0 }
                trySend(
                    TttState(
                        id = snap.id,
                        board = board,
                        p1 = snap.getString("p1").orEmpty(),
                        p1Name = snap.getString("p1Name").orEmpty(),
                        p2 = snap.getString("p2").orEmpty(),
                        p2Name = snap.getString("p2Name").orEmpty(),
                        turn = snap.getString("turn").orEmpty(),
                        winner = snap.getString("winner"),
                    ),
                )
            }
        }
        awaitClose { reg.remove() }
    }

    /** Хід у клітинку [index]; клієнт сам перевіряє чергу й виграш перед записом. */
    suspend fun move(state: TttState, index: Int) {
        val uid = myUid() ?: return
        val d = db() ?: return
        if (state.winner != null || state.turn != uid || state.board.getOrNull(index) != 0) return
        val mark = if (uid == state.p1) 1 else 2
        val board = state.board.toMutableList().also { it[index] = mark }
        val win = tttWinnerMark(board)
        val winner = when {
            win != null -> uid
            board.none { it == 0 } -> "draw"
            else -> null
        }
        val next = if (uid == state.p1) state.p2 else state.p1
        runCatching {
            d.collection("ttt").document(state.id).update(
                mapOf("board" to board, "turn" to next, "winner" to winner),
            ).await()
        }
    }
}
