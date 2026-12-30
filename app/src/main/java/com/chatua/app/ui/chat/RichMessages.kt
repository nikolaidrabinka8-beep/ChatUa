package com.chatua.app.ui.chat

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.net.Uri
import android.os.Bundle
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chatua.app.R
import com.chatua.app.data.ChatEntity
import com.chatua.app.data.MessageEntity
import com.chatua.app.data.Reactions
import com.chatua.app.media.Track
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import kotlin.coroutines.resume

/** Опросы, геопозиция и контакты: данные лежат в `fileName` сообщения (JSON или «lat,lon»). */
object Rich {
    data class Poll(
        val question: String,
        val options: List<String>,
        val multi: Boolean,
        /** Вікторина: один правильний варіант, після голосу показуємо правильну/хибну відповідь і пояснення. */
        val quiz: Boolean = false,
        val correctIndex: Int = -1,
        val explanation: String = "",
    )

    fun encodePoll(p: Poll): String = JSONObject().apply {
        put("q", p.question)
        put("o", JSONArray(p.options))
        put("m", p.multi)
        if (p.quiz) {
            put("quiz", true)
            put("c", p.correctIndex)
            if (p.explanation.isNotBlank()) put("e", p.explanation)
        }
    }.toString()

    fun decodePoll(json: String?): Poll? = runCatching {
        val o = JSONObject(json.orEmpty())
        val arr = o.getJSONArray("o")
        Poll(
            o.getString("q"),
            (0 until arr.length()).map { arr.getString(it) },
            o.optBoolean("m"),
            quiz = o.optBoolean("quiz"),
            correctIndex = o.optInt("c", -1),
            explanation = o.optString("e"),
        )
    }.getOrNull()

    fun encodeContact(uid: String, name: String): String =
        JSONObject().apply { put("uid", uid); put("name", name) }.toString()

    fun decodeContact(json: String?): Pair<String, String>? = runCatching {
        val o = JSONObject(json.orEmpty())
        o.getString("uid") to o.getString("name")
    }.getOrNull()

    fun decodeLocation(s: String?): Pair<Double, Double>? = runCatching {
        val p = s.orEmpty().split(",")
        p[0].trim().toDouble() to p[1].trim().toDouble()
    }.getOrNull()

    data class CallLog(val outcome: String, val durationSec: Long, val video: Boolean)

    /** payload = "outcome:durationSec:video" (done/declined/no_answer/cancelled). */
    fun decodeCall(s: String?): CallLog? = runCatching {
        val p = s.orEmpty().split(":")
        CallLog(p[0], p[1].toLong(), p[2] == "1")
    }.getOrNull()

    /** Голоса лежат в реакциях: uid → индексы выбранных вариантов через запятую. */
    fun votes(reactions: String): Map<String, Set<Int>> =
        Reactions.parse(reactions).mapValues { (_, v) -> v.split(",").mapNotNull { it.trim().toIntOrNull() }.toSet() }
}

@SuppressLint("MissingPermission")
suspend fun currentLocation(context: Context): Location? {
    val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    val providers = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER)
        .filter { runCatching { lm.isProviderEnabled(it) }.getOrDefault(false) }
    val last = providers.mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }
        .filter { System.currentTimeMillis() - it.time < 2 * 60_000 }
        .maxByOrNull { it.time }
    if (last != null) return last
    val live = providers.firstOrNull { it != LocationManager.PASSIVE_PROVIDER } ?: return providers.firstOrNull()?.let {
        runCatching { lm.getLastKnownLocation(it) }.getOrNull()
    }
    return withTimeoutOrNull(15_000) {
        suspendCancellableCoroutine { c ->
            val l = object : LocationListener {
                override fun onLocationChanged(location: Location) { lm.removeUpdates(this); if (c.isActive) c.resume(location) }
                @Deprecated("Deprecated in Java")
                override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
                override fun onProviderEnabled(provider: String) {}
                override fun onProviderDisabled(provider: String) {}
            }
            runCatching { lm.requestLocationUpdates(live, 0L, 0f, l, android.os.Looper.getMainLooper()) }
                .onFailure { if (c.isActive) c.resume(null) }
            c.invokeOnCancellation { runCatching { lm.removeUpdates(l) } }
        }
    } ?: providers.firstNotNullOfOrNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }
}

@Composable
fun PollContent(
    message: MessageEntity,
    myUid: String?,
    textColor: Color,
    accent: Color,
    onVote: (String?) -> Unit,
) {
    val poll = remember(message.fileName) { Rich.decodePoll(message.fileName) }
    if (poll == null) {
        Text(message.text, fontSize = 16.sp, color = textColor)
        return
    }
    val votes = Rich.votes(message.reactions)
    val total = votes.size
    val mine = myUid?.let { votes[it] }.orEmpty()
    val answered = poll.quiz && mine.isNotEmpty()
    Column(Modifier.widthIn(min = 220.dp)) {
        Text((if (poll.quiz) "❓ " else "📊 ") + poll.question, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = textColor)
        Text(
            stringResource(if (poll.quiz) R.string.poll_quiz else if (poll.multi) R.string.poll_multi else R.string.poll_single),
            fontSize = 12.sp, color = textColor.copy(alpha = 0.6f), modifier = Modifier.padding(bottom = 6.dp),
        )
        poll.options.forEachIndexed { i, opt ->
            val count = votes.values.count { i in it }
            val frac = if (total == 0) 0f else count.toFloat() / total
            val picked = i in mine
            val isCorrect = poll.quiz && i == poll.correctIndex
            val barColor = when {
                !answered -> accent.copy(alpha = 0.28f)
                isCorrect -> Color(0xFF4CAF50).copy(alpha = 0.35f)
                picked -> Color(0xFFE5484D).copy(alpha = 0.35f)
                else -> accent.copy(alpha = 0.15f)
            }
            Box(
                Modifier.fillMaxWidth().padding(vertical = 3.dp).clip(RoundedCornerShape(10.dp))
                    .background(textColor.copy(alpha = 0.08f))
                    .clickable(enabled = !answered) {
                        if (poll.quiz) {
                            onVote(i.toString())
                        } else {
                            val next = if (poll.multi) (if (picked) mine - i else mine + i) else (if (picked) emptySet() else setOf(i))
                            onVote(if (next.isEmpty()) null else next.sorted().joinToString(","))
                        }
                    },
            ) {
                Box(Modifier.fillMaxWidth(frac).height(36.dp).background(barColor))
                Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    val mark = if (answered && isCorrect) "✔ " else if (answered && picked) "✘ " else if (!poll.quiz && picked) "✔ " else ""
                    Text(mark + opt, color = textColor, fontSize = 15.sp, modifier = Modifier.weight(1f))
                    Text("${(frac * 100).toInt()}%", color = textColor.copy(alpha = 0.7f), fontSize = 13.sp)
                }
            }
        }
        if (answered && poll.explanation.isNotBlank()) {
            Text(
                "💡 " + poll.explanation,
                fontSize = 13.sp, color = textColor.copy(alpha = 0.8f),
                modifier = Modifier.padding(top = 4.dp),
            )
        }
        Text(
            stringResource(R.string.poll_votes, total),
            fontSize = 12.sp, color = textColor.copy(alpha = 0.6f), modifier = Modifier.padding(top = 4.dp),
        )
    }
}

@Composable
fun LocationContent(message: MessageEntity, textColor: Color, accent: Color) {
    val context = LocalContext.current
    val loc = Rich.decodeLocation(message.fileName)
    Column(
        Modifier.widthIn(min = 200.dp).clickable(enabled = loc != null) {
            loc?.let { (lat, lon) ->
                val uri = Uri.parse("geo:$lat,$lon?q=$lat,$lon")
                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            }
        },
    ) {
        Text("📍 " + stringResource(R.string.loc_title), fontWeight = FontWeight.Bold, fontSize = 16.sp, color = textColor)
        if (loc != null) {
            Text("%.5f, %.5f".format(loc.first, loc.second), fontSize = 14.sp, color = textColor.copy(alpha = 0.8f))
            Text(stringResource(R.string.loc_open), fontSize = 13.sp, color = accent, modifier = Modifier.padding(top = 4.dp))
        }
    }
}

/** Плашка дзвінка в чаті (MediaType.CALL): іконка + напис, що залежить від напрямку й результату, і кнопка передзвонити. */
@Composable
fun CallLogContent(message: MessageEntity, textColor: Color, accent: Color, onRedial: () -> Unit) {
    val log = Rich.decodeCall(message.fileName)
    val out = message.isOutgoing
    val missed = log == null || log.outcome == "no_answer" || log.outcome == "cancelled"
    val declined = log?.outcome == "declined"
    val red = missed || declined
    val label = when {
        log == null -> message.text
        log.outcome == "done" -> stringResource(
            when {
                out && log.video -> R.string.call_bubble_out_video_done
                out -> R.string.call_bubble_out_done
                log.video -> R.string.call_bubble_in_video_done
                else -> R.string.call_bubble_in_done
            },
        )
        log.outcome == "declined" -> stringResource(if (out) R.string.call_bubble_declined_out else R.string.call_bubble_declined_in)
        log.outcome == "no_answer" && !out -> stringResource(if (log.video) R.string.call_bubble_missed_video else R.string.call_bubble_missed)
        log.outcome == "no_answer" -> stringResource(R.string.call_log_no_answer)
        !out -> stringResource(if (log.video) R.string.call_bubble_missed_video else R.string.call_bubble_missed)
        else -> stringResource(R.string.call_bubble_cancelled)
    }
    val duration = log?.takeIf { it.outcome == "done" }?.let { "%02d:%02d".format(it.durationSec / 60, it.durationSec % 60) }
    Row(
        Modifier.widthIn(min = 180.dp).clickable(onClick = onRedial),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            if (log?.video == true) "📹" else "📞",
            fontSize = 22.sp,
            color = if (red) Color(0xFFE53935) else accent,
            modifier = Modifier.padding(end = 10.dp),
        )
        Column {
            Text(label, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = if (red) Color(0xFFE53935) else textColor)
            if (duration != null) Text(duration, fontSize = 13.sp, color = textColor.copy(alpha = 0.7f))
        }
    }
}

/** Плашка запрошення у «Хрестики-нолики» (MediaType.GAME_TTT): payload (fileName) = id партії. */
@Composable
fun GameInviteContent(message: MessageEntity, textColor: Color, accent: Color, onOpen: (String) -> Unit) {
    val gameId = message.fileName
    Row(
        Modifier.widthIn(min = 200.dp).clickable(enabled = !gameId.isNullOrBlank()) { gameId?.let(onOpen) },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("⭕❌", fontSize = 22.sp, modifier = Modifier.padding(end = 10.dp))
        Column {
            Text(stringResource(R.string.ttt_bubble_title), fontWeight = FontWeight.Bold, fontSize = 15.sp, color = textColor)
            Text(stringResource(R.string.ttt_bubble_open), fontSize = 13.sp, color = accent)
        }
    }
}

/** Поділений трек із вкладки «Музика»: обкладинка, назва й виконавець, натискання відкриває картку треку. */
@Composable
fun MusicShareContent(message: MessageEntity, textColor: Color, accent: Color, onOpen: (Track) -> Unit) {
    val track = Track.fromJson(message.fileName)
    val bmp by produceState<Bitmap?>(null, track?.artworkUrl) {
        value = track?.artworkUrl?.let { com.chatua.app.media.MusicSearch.thumbnail(it) }
    }
    Row(
        Modifier.widthIn(min = 200.dp).clickable(enabled = track != null) { track?.let(onOpen) },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(44.dp).clip(RoundedCornerShape(8.dp)).background(textColor.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center,
        ) {
            val b = bmp
            if (b != null) {
                Image(b.asImageBitmap(), contentDescription = null, modifier = Modifier.size(44.dp).clip(RoundedCornerShape(8.dp)))
            } else {
                Icon(Icons.Filled.MusicNote, contentDescription = null, tint = textColor)
            }
        }
        Column(Modifier.padding(start = 10.dp)) {
            Text(track?.title ?: message.text, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = textColor, maxLines = 1)
            Text(track?.artist.orEmpty(), fontSize = 13.sp, color = textColor.copy(alpha = 0.7f), maxLines = 1)
            Text(stringResource(R.string.music_open_track), fontSize = 13.sp, color = accent)
        }
    }
}

@Composable
fun ContactContent(message: MessageEntity, textColor: Color, accent: Color, onOpen: (String, String) -> Unit) {
    val c = Rich.decodeContact(message.fileName)
    Column(Modifier.widthIn(min = 200.dp).clickable(enabled = c != null) { c?.let { onOpen(it.first, it.second) } }) {
        Text("👤 " + (c?.second ?: message.text), fontWeight = FontWeight.Bold, fontSize = 16.sp, color = textColor)
        Text(stringResource(R.string.contact_title), fontSize = 13.sp, color = textColor.copy(alpha = 0.7f))
        if (c != null) Text(stringResource(R.string.contact_open), fontSize = 13.sp, color = accent, modifier = Modifier.padding(top = 4.dp))
    }
}

@Composable
fun CreatePollDialog(onDismiss: () -> Unit, onCreate: (Rich.Poll) -> Unit) {
    var question by remember { mutableStateOf("") }
    val options = remember { mutableStateListOf("", "") }
    var multi by remember { mutableStateOf(false) }
    var quiz by remember { mutableStateOf(false) }
    var correct by remember { mutableStateOf(0) }
    var explanation by remember { mutableStateOf("") }
    val filled = options.map { it.trim() }.filter { it.isNotEmpty() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.poll_new)) },
        text = {
            Column(Modifier.androidxScroll()) {
                OutlinedTextField(question, { question = it.take(200) }, label = { Text(stringResource(R.string.poll_question)) }, modifier = Modifier.fillMaxWidth())
                options.forEachIndexed { i, v ->
                    Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (quiz) {
                            androidx.compose.material3.RadioButton(selected = correct == i, onClick = { correct = i })
                        }
                        OutlinedTextField(
                            v, { options[i] = it.take(100) },
                            label = { Text(stringResource(R.string.poll_option, i + 1)) },
                            modifier = Modifier.fillMaxWidth().weight(1f),
                        )
                    }
                }
                if (options.size < 10) {
                    TextButton(onClick = { options.add("") }) { Text("+ " + stringResource(R.string.poll_add_option)) }
                }
                Row(Modifier.clickable { quiz = !quiz; if (quiz) multi = false }, verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(quiz, { quiz = it; if (it) multi = false })
                    Text(stringResource(R.string.poll_quiz_mode))
                }
                if (quiz) {
                    OutlinedTextField(
                        explanation, { explanation = it.take(200) },
                        label = { Text(stringResource(R.string.poll_explanation)) },
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    )
                } else {
                    Row(Modifier.clickable { multi = !multi }, verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(multi, { multi = it })
                        Text(stringResource(R.string.poll_multi))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = question.isNotBlank() && filled.size >= 2 && (!quiz || correct < filled.size),
                onClick = {
                    onCreate(
                        Rich.Poll(
                            question.trim(), filled, multi && !quiz,
                            quiz = quiz, correctIndex = if (quiz) correct else -1,
                            explanation = if (quiz) explanation.trim() else "",
                        ),
                    )
                },
            ) { Text(stringResource(R.string.poll_send)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun Modifier.androidxScroll(): Modifier =
    this.then(Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState()))

@Composable
fun ContactPickDialog(chats: List<ChatEntity>, onDismiss: () -> Unit, onPick: (ChatEntity) -> Unit) {
    val people = chats.filter { it.kind == com.chatua.app.data.ChatKind.CONTACT && !it.peerUid.isNullOrBlank() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.contact_pick)) },
        text = {
            if (people.isEmpty()) Text(stringResource(R.string.contact_none))
            else Column(Modifier.androidxScroll()) {
                people.forEach {
                    Text(
                        it.title, fontSize = 17.sp,
                        modifier = Modifier.fillMaxWidth().clickable { onPick(it) }.padding(vertical = 12.dp),
                    )
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
