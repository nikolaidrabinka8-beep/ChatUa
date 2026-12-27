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
    /** Рахунок перемог за весь час спілкування цієї пари в цій партії (переживає «Зіграти знову»). */
    val p1Score: Int = 0,
    val p2Score: Int = 0,
    /** Лічильник раундів: використовується лише щоб по черзі міняти, хто ходить першим. */
    val round: Int = 0,
    /** true — гру завершено остаточно (хтось натиснув «Завершити гру»), далі вона лише для перегляду. */
    val finished: Boolean = false,
    /** Індекси 3 клітинок виграшної лінії, щоб підсвітити їх; порожньо, якщо нічия або гра триває. */
    val winLine: List<Int> = emptyList(),
)

private val LINES = listOf(
    listOf(0, 1, 2), listOf(3, 4, 5), listOf(6, 7, 8),
    listOf(0, 3, 6), listOf(1, 4, 7), listOf(2, 5, 8),
    listOf(0, 4, 8), listOf(2, 4, 6),
)

/** Якщо на дошці є виграшна лінія — повертає її мітку (1 або 2) і індекси 3 клітинок, інакше null. */
private fun tttWinner(board: List<Int>): Pair<Int, List<Int>>? {
    for (line in LINES) {
        val (a, b, c) = line
        if (board[a] != 0 && board[a] == board[b] && board[b] == board[c]) return board[a] to line
    }
    return null
}

/**
 * Гра «Хрестики-нолики» 1 на 1 між двома акаунтами ChatUa: партія — документ у колекції
 * `ttt`, обидва гравці читають і пишуть його напряму (без власного сервера), запрошення
 * надсилається звичайним повідомленням у чат (MediaType.GAME_TTT), а підсумок кожного
 * раунду (хто переміг і загальний рахунок) — окремим текстовим повідомленням.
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
                    "p1Score" to 0,
                    "p2Score" to 0,
                    "round" to 0,
                    "finished" to false,
                    "winLine" to emptyList<Int>(),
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
                        p1Score = (snap.getLong("p1Score") ?: 0L).toInt(),
                        p2Score = (snap.getLong("p2Score") ?: 0L).toInt(),
                        round = (snap.getLong("round") ?: 0L).toInt(),
                        finished = snap.getBoolean("finished") ?: false,
                        winLine = (snap.get("winLine") as? List<Long>)?.map { it.toInt() } ?: emptyList(),
                    ),
                )
            }
        }
        awaitClose { reg.remove() }
    }

    /**
     * Хід у клітинку [index]; клієнт сам перевіряє чергу й виграш перед записом. Якщо хід
     * завершує партію (перемога чи нічия), той самий клієнт одразу пише в чат підсумок —
     * хто переміг і загальний рахунок цієї пари.
     */
    suspend fun move(state: TttState, index: Int) {
        val uid = myUid() ?: return
        val d = db() ?: return
        if (state.finished || state.winner != null || state.turn != uid || state.board.getOrNull(index) != 0) return
        val mark = if (uid == state.p1) 1 else 2
        val board = state.board.toMutableList().also { it[index] = mark }
        val result = tttWinner(board)
        val win = result?.first
        val draw = win == null && board.none { it == 0 }
        val winner = when {
            win != null -> uid
            draw -> "draw"
            else -> null
        }
        val next = if (uid == state.p1) state.p2 else state.p1
        var p1Score = state.p1Score
        var p2Score = state.p2Score
        if (win != null) {
            if (uid == state.p1) p1Score++ else p2Score++
        }
        val ok = runCatching {
            d.collection("ttt").document(state.id).update(
                mapOf(
                    "board" to board,
                    "turn" to next,
                    "winner" to winner,
                    "p1Score" to p1Score,
                    "p2Score" to p2Score,
                    "winLine" to (result?.second ?: emptyList<Int>()),
                ),
            ).await()
        }.isSuccess
        if (ok && winner != null) {
            val peer = if (uid == state.p1) state.p2 else state.p1
            val winnerName = if (win != null) (if (uid == state.p1) state.p1Name else state.p2Name) else null
            backend.sendGameResult(peer, state.p1Name, p1Score, state.p2Name, p2Score, winnerName)
        }
    }

    /** «Зіграти знову»: та сама пара й рахунок, чиста дошка; першим ходить той, хто минулого разу був другим. */
    suspend fun restart(state: TttState) {
        if (state.finished) return
        val d = db() ?: return
        val round = state.round + 1
        val starter = if (round % 2 == 0) state.p1 else state.p2
        runCatching {
            d.collection("ttt").document(state.id).update(
                mapOf(
                    "board" to List(9) { 0 },
                    "turn" to starter,
                    "winner" to null,
                    "round" to round,
                    "winLine" to emptyList<Int>(),
                ),
            ).await()
        }
    }

    /** «Завершити гру» остаточно: далі партія лише для перегляду, у чат пишеться підсумковий рахунок. */
    suspend fun finish(state: TttState) {
        if (state.finished) return
        val uid = myUid() ?: return
        val d = db() ?: return
        val ok = runCatching {
            d.collection("ttt").document(state.id).update(mapOf("finished" to true)).await()
        }.isSuccess
        if (ok) {
            val peer = if (uid == state.p1) state.p2 else state.p1
            backend.sendGameOver(peer, state.p1Name, state.p1Score, state.p2Name, state.p2Score)
        }
    }
}
