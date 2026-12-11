package com.chatua.app.call

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.Build
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.chatua.app.MainActivity
import com.chatua.app.R
import com.chatua.app.data.FirebaseBackend
import com.google.firebase.firestore.DocumentChange
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.ListenerRegistration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.tasks.await
import org.webrtc.AudioTrack
import org.webrtc.DataChannel
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.MediaStream
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

enum class CallPhase { IDLE, OUTGOING, INCOMING, CONNECTING, ACTIVE }

data class CallState(
    val phase: CallPhase = CallPhase.IDLE,
    val peerName: String = "",
    val peerUid: String = "",
    val muted: Boolean = false,
    val speaker: Boolean = false,
    val startedAt: Long = 0,
)

/**
 * Аудиозвонки 1 на 1: WebRTC для звука, Firestore (`calls/{id}`) как сигнальный канал.
 * Звонящий пишет offer, получатель отвечает answer; ICE-кандидаты лежат в `calls/{id}/candidates`.
 * Входящие ловит слушатель на `calls where calleeId == я and state == ringing`.
 */
class CallManager(private val context: Context, private val backend: FirebaseBackend) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val _state = MutableStateFlow(CallState())
    val state: StateFlow<CallState> = _state.asStateFlow()

    private var incomingReg: ListenerRegistration? = null
    private var callReg: ListenerRegistration? = null
    private var candidatesReg: ListenerRegistration? = null
    private var callRef: DocumentReference? = null
    private var isCaller = false
    private var pc: PeerConnection? = null
    private var track: AudioTrack? = null
    private var pendingOffer: SessionDescription? = null
    private var remoteSet = false
    private val pendingRemote = mutableListOf<IceCandidate>()
    private val pendingLocal = mutableListOf<IceCandidate>()
    private var timeoutJob: Job? = null
    private var ringtone: Ringtone? = null

    private val factory: PeerConnectionFactory by lazy {
        PeerConnectionFactory.initialize(
            PeerConnectionFactory.InitializationOptions.builder(context.applicationContext).createInitializationOptions(),
        )
        PeerConnectionFactory.builder().createPeerConnectionFactory()
    }

    init {
        scope.launch { backend.user.collect { watch(it?.uid) } }
    }

    private fun toast(res: Int) = Toast.makeText(context, res, Toast.LENGTH_SHORT).show()

    // ---------- Входящие ----------
    private fun watch(uid: String?) {
        incomingReg?.remove()
        incomingReg = null
        val db = backend.firestore ?: return
        if (uid == null) return
        incomingReg = db.collection("calls")
            .whereEqualTo("calleeId", uid)
            .whereEqualTo("state", "ringing")
            .addSnapshotListener { snap, _ ->
                snap?.documentChanges?.filter { it.type == DocumentChange.Type.ADDED }?.forEach { onIncoming(it.document) }
            }
    }

    private fun onIncoming(doc: DocumentSnapshot) {
        val created = doc.getTimestamp("createdAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            ?.toDate()?.time ?: System.currentTimeMillis()
        if (System.currentTimeMillis() - created > 45_000) return
        if (_state.value.phase != CallPhase.IDLE) {
            doc.reference.update("state", "busy")
            return
        }
        val offer = doc.get("offer") as? Map<*, *> ?: return
        val sdp = offer["sdp"] as? String ?: return
        pendingOffer = SessionDescription(SessionDescription.Type.OFFER, sdp)
        callRef = doc.reference
        isCaller = false
        val name = doc.getString("callerName").orEmpty().ifBlank { context.getString(R.string.default_user) }
        _state.value = CallState(CallPhase.INCOMING, name, doc.getString("callerId").orEmpty())
        listenCall(doc.reference)
        startRinging(name)
        timeoutJob = scope.launch {
            delay(45_000)
            if (_state.value.phase == CallPhase.INCOMING) finish(null)
        }
    }

    // ---------- Исходящий ----------
    fun start(peerUid: String, peerName: String) {
        val me = backend.user.value
        val db = backend.firestore
        if (me == null || db == null) {
            toast(R.string.call_unavailable)
            return
        }
        if (_state.value.phase != CallPhase.IDLE) return
        isCaller = true
        _state.value = CallState(CallPhase.OUTGOING, peerName, peerUid)
        scope.launch {
            try {
                beginAudio()
                val conn = createPeer()
                val offer = conn.createOfferAwait()
                conn.setLocalAwait(offer)
                val ref = db.collection("calls").document()
                ref.set(
                    mapOf(
                        "callerId" to me.uid,
                        "calleeId" to peerUid,
                        "callerName" to me.name,
                        "state" to "ringing",
                        "offer" to mapOf("type" to "offer", "sdp" to offer.description),
                        "createdAt" to FieldValue.serverTimestamp(),
                    ),
                ).await()
                callRef = ref
                listenCall(ref)
                listenCandidates(ref, me.uid)
                flushLocal()
                timeoutJob = launchTimeout()
            } catch (e: Exception) {
                finish(R.string.call_unavailable)
            }
        }
    }

    private fun launchTimeout(): Job = scope.launch {
        delay(45_000)
        if (_state.value.phase == CallPhase.OUTGOING) hangup(R.string.call_no_answer)
    }

    // ---------- Ответ ----------
    fun accept() {
        val offer = pendingOffer ?: return
        val ref = callRef ?: return
        val me = backend.user.value ?: return
        if (_state.value.phase != CallPhase.INCOMING) return
        stopRinging()
        timeoutJob?.cancel()
        _state.value = _state.value.copy(phase = CallPhase.CONNECTING)
        startService()
        scope.launch {
            try {
                beginAudio()
                val conn = createPeer()
                conn.setRemoteAwait(offer)
                remoteSet = true
                val answer = conn.createAnswerAwait()
                conn.setLocalAwait(answer)
                ref.update(
                    mapOf(
                        "answer" to mapOf("type" to "answer", "sdp" to answer.description),
                        "state" to "accepted",
                    ),
                ).await()
                listenCandidates(ref, me.uid)
                flushLocal()
                drainRemote()
            } catch (e: Exception) {
                hangup(R.string.call_unavailable)
            }
        }
    }

    fun decline() {
        callRef?.update("state", "declined")
        finish(null)
    }

    fun hangup(note: Int? = null) {
        callRef?.update("state", "ended")
        finish(note)
    }

    fun toggleMute() {
        val muted = !_state.value.muted
        track?.setEnabled(!muted)
        _state.value = _state.value.copy(muted = muted)
    }

    fun toggleSpeaker() {
        val on = !_state.value.speaker
        audio().isSpeakerphoneOn = on
        _state.value = _state.value.copy(speaker = on)
    }

    // ---------- Сигналинг ----------
    private fun listenCall(ref: DocumentReference) {
        callReg?.remove()
        callReg = ref.addSnapshotListener { snap, _ ->
            if (snap == null || !snap.exists()) return@addSnapshotListener
            when (snap.getString("state")) {
                "ended" -> finish(R.string.call_ended)
                "declined" -> finish(R.string.call_declined)
                "busy" -> finish(R.string.call_busy)
            }
            val answer = snap.get("answer") as? Map<*, *>
            val sdp = answer?.get("sdp") as? String
            if (isCaller && sdp != null && !remoteSet) {
                remoteSet = true
                timeoutJob?.cancel()
                _state.value = _state.value.copy(phase = CallPhase.CONNECTING)
                startService()
                scope.launch {
                    try {
                        pc?.setRemoteAwait(SessionDescription(SessionDescription.Type.ANSWER, sdp))
                        drainRemote()
                    } catch (e: Exception) {
                        hangup(R.string.call_unavailable)
                    }
                }
            }
        }
    }

    private fun listenCandidates(ref: DocumentReference, myUid: String) {
        candidatesReg?.remove()
        candidatesReg = ref.collection("candidates").addSnapshotListener { snap, _ ->
            snap?.documentChanges?.filter { it.type == DocumentChange.Type.ADDED }?.forEach { change ->
                val d = change.document
                if (d.getString("from") == myUid) return@forEach
                val candidate = IceCandidate(
                    d.getString("sdpMid"),
                    (d.getLong("sdpMLineIndex") ?: 0L).toInt(),
                    d.getString("candidate").orEmpty(),
                )
                if (remoteSet) pc?.addIceCandidate(candidate) else pendingRemote += candidate
            }
        }
    }

    private fun drainRemote() {
        pendingRemote.forEach { pc?.addIceCandidate(it) }
        pendingRemote.clear()
    }

    private fun onLocalCandidate(c: IceCandidate) {
        if (callRef == null) pendingLocal += c else writeCandidate(c)
    }

    private fun flushLocal() {
        pendingLocal.forEach { writeCandidate(it) }
        pendingLocal.clear()
    }

    private fun writeCandidate(c: IceCandidate) {
        val me = backend.user.value ?: return
        callRef?.collection("candidates")?.add(
            mapOf("from" to me.uid, "candidate" to c.sdp, "sdpMid" to c.sdpMid, "sdpMLineIndex" to c.sdpMLineIndex),
        )
    }

    // ---------- WebRTC ----------
    private fun iceServers(): List<PeerConnection.IceServer> = listOf(
        PeerConnection.IceServer.builder(
            listOf("stun:stun.l.google.com:19302", "stun:stun1.l.google.com:19302"),
        ).createIceServer(),
        // Бесплатный публичный TURN (Open Relay) — запасной путь, когда прямое соединение невозможно.
        PeerConnection.IceServer.builder(
            listOf(
                "turn:openrelay.metered.ca:80",
                "turn:openrelay.metered.ca:443",
                "turns:openrelay.metered.ca:443?transport=tcp",
            ),
        ).setUsername("openrelayproject").setPassword("openrelayproject").createIceServer(),
    )

    private fun createPeer(): PeerConnection {
        remoteSet = false
        pendingRemote.clear()
        pendingLocal.clear()
        val config = PeerConnection.RTCConfiguration(iceServers()).apply {
            sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
        }
        val conn = factory.createPeerConnection(config, object : PeerConnection.Observer {
            override fun onSignalingChange(p0: PeerConnection.SignalingState?) {}
            override fun onIceConnectionChange(p0: PeerConnection.IceConnectionState?) {
                scope.launch {
                    when (p0) {
                        PeerConnection.IceConnectionState.CONNECTED, PeerConnection.IceConnectionState.COMPLETED ->
                            if (_state.value.phase == CallPhase.CONNECTING || _state.value.phase == CallPhase.OUTGOING) {
                                _state.value = _state.value.copy(phase = CallPhase.ACTIVE, startedAt = System.currentTimeMillis())
                            }
                        PeerConnection.IceConnectionState.FAILED -> hangup(R.string.call_unavailable)
                        else -> {}
                    }
                }
            }
            override fun onIceConnectionReceivingChange(p0: Boolean) {}
            override fun onIceGatheringChange(p0: PeerConnection.IceGatheringState?) {}
            override fun onIceCandidate(p0: IceCandidate?) {
                if (p0 != null) scope.launch { onLocalCandidate(p0) }
            }
            override fun onIceCandidatesRemoved(p0: Array<out IceCandidate>?) {}
            override fun onAddStream(p0: MediaStream?) {}
            override fun onRemoveStream(p0: MediaStream?) {}
            override fun onDataChannel(p0: DataChannel?) {}
            override fun onRenegotiationNeeded() {}
        }) ?: error("PeerConnection")
        val source = factory.createAudioSource(MediaConstraints())
        val audio = factory.createAudioTrack("audio0", source)
        audio.setEnabled(!_state.value.muted)
        conn.addTrack(audio, listOf("stream0"))
        track = audio
        pc = conn
        return conn
    }

    private fun audio() = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    private fun beginAudio() {
        audio().mode = AudioManager.MODE_IN_COMMUNICATION
        audio().isSpeakerphoneOn = _state.value.speaker
    }

    private fun finish(note: Int?) {
        if (_state.value.phase == CallPhase.IDLE && pc == null) return
        timeoutJob?.cancel()
        callReg?.remove(); callReg = null
        candidatesReg?.remove(); candidatesReg = null
        runCatching { pc?.close() }
        pc = null
        track = null
        callRef = null
        pendingOffer = null
        remoteSet = false
        pendingRemote.clear()
        pendingLocal.clear()
        stopRinging()
        runCatching {
            audio().mode = AudioManager.MODE_NORMAL
            audio().isSpeakerphoneOn = false
        }
        context.stopService(Intent(context, CallService::class.java))
        NotificationManagerCompat.from(context).cancel(NOTIF_ID)
        _state.value = CallState()
        if (note != null) toast(note)
    }

    // ---------- Звонок и уведомление ----------
    private fun startRinging(name: String) {
        runCatching {
            ringtone = RingtoneManager.getRingtone(context, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE))
            ringtone?.play()
        }
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        if (Build.VERSION.SDK_INT >= 26) {
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(CALL_CHANNEL, context.getString(R.string.call_incoming), NotificationManager.IMPORTANCE_HIGH)
                    .apply { setSound(null, null) },
            )
        }
        val open = PendingIntent.getActivity(
            context, 1,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val declineIntent = PendingIntent.getBroadcast(
            context, 2,
            Intent(context, CallActionReceiver::class.java).setAction(CallActionReceiver.ACTION_DECLINE),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, CALL_CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_chat)
            .setContentTitle(name)
            .setContentText(context.getString(R.string.call_incoming))
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setOngoing(true)
            .setContentIntent(open)
            .setFullScreenIntent(open, true)
            .addAction(0, context.getString(R.string.call_decline), declineIntent)
            .addAction(0, context.getString(R.string.call_answer), open)
            .build()
        NotificationManagerCompat.from(context).notify(NOTIF_ID, notification)
    }

    private fun stopRinging() {
        runCatching { ringtone?.stop() }
        ringtone = null
    }

    private fun startService() {
        runCatching { ContextCompat.startForegroundService(context, Intent(context, CallService::class.java)) }
    }

    companion object {
        const val CALL_CHANNEL = "calls"
        const val NOTIF_ID = 4242
    }
}

// ---------- Обёртки над колбэками WebRTC ----------
private open class SdpAdapter : SdpObserver {
    override fun onCreateSuccess(p0: SessionDescription?) {}
    override fun onSetSuccess() {}
    override fun onCreateFailure(p0: String?) {}
    override fun onSetFailure(p0: String?) {}
}

private val audioOnly = MediaConstraints().apply {
    mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveAudio", "true"))
    mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveVideo", "false"))
}

private suspend fun PeerConnection.createOfferAwait(): SessionDescription = suspendCancellableCoroutine { c ->
    createOffer(object : SdpAdapter() {
        override fun onCreateSuccess(p0: SessionDescription?) { if (p0 != null) c.resume(p0) }
        override fun onCreateFailure(p0: String?) { c.resumeWithException(IllegalStateException(p0)) }
    }, audioOnly)
}

private suspend fun PeerConnection.createAnswerAwait(): SessionDescription = suspendCancellableCoroutine { c ->
    createAnswer(object : SdpAdapter() {
        override fun onCreateSuccess(p0: SessionDescription?) { if (p0 != null) c.resume(p0) }
        override fun onCreateFailure(p0: String?) { c.resumeWithException(IllegalStateException(p0)) }
    }, audioOnly)
}

private suspend fun PeerConnection.setLocalAwait(d: SessionDescription): Unit = suspendCancellableCoroutine { c ->
    setLocalDescription(object : SdpAdapter() {
        override fun onSetSuccess() { c.resume(Unit) }
        override fun onSetFailure(p0: String?) { c.resumeWithException(IllegalStateException(p0)) }
    }, d)
}

private suspend fun PeerConnection.setRemoteAwait(d: SessionDescription): Unit = suspendCancellableCoroutine { c ->
    setRemoteDescription(object : SdpAdapter() {
        override fun onSetSuccess() { c.resume(Unit) }
        override fun onSetFailure(p0: String?) { c.resumeWithException(IllegalStateException(p0)) }
    }, d)
}
