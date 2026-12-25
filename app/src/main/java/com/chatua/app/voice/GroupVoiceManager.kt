package com.chatua.app.voice

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.chatua.app.R
import com.chatua.app.call.CallPhase
import com.chatua.app.call.CallService
import com.chatua.app.data.ChatEntity
import com.chatua.app.data.FirebaseBackend
import com.google.firebase.firestore.DocumentChange
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.ListenerRegistration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.webrtc.AudioTrack
import org.webrtc.Camera2Enumerator
import org.webrtc.CameraVideoCapturer
import org.webrtc.DefaultVideoDecoderFactory
import org.webrtc.DefaultVideoEncoderFactory
import org.webrtc.EglBase
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.MediaStream
import org.webrtc.MediaStreamTrack
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.RtpSender
import org.webrtc.RtpTransceiver
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription
import org.webrtc.SurfaceTextureHelper
import org.webrtc.VideoCapturer
import org.webrtc.VideoSource
import org.webrtc.VideoTrack
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class VoiceParticipant(val uid: String, val name: String, val muted: Boolean, val camera: Boolean = false)

data class VoiceState(
    val chatId: Long,
    val chatRemoteId: String,
    val title: String,
    val muted: Boolean = false,
    val speaker: Boolean = true,
    val audioRoute: com.chatua.app.audio.AudioRoute = com.chatua.app.audio.AudioRoute.SPEAKER,
    /** Включена ли у меня камера в этом групповом чате. */
    val camera: Boolean = false,
    /** uid → установлено ли аудио-соединение. */
    val peers: Map<String, Boolean> = emptyMap(),
)

/**
 * Голосовой (и, опционально, видео-) чат в группе: полносвязная сеть WebRTC (каждый с каждым), до 10 человек.
 * Присутствие: `chats/{id}/voice/{uid}` (с пульсом), сигналы: `chats/{id}/voiceSignals`.
 * Новичок звонит всем, кто уже в комнате; при одновременном входе спор решается по uid.
 * У каждого peer-соединения видео-транссивер заводится сразу (sendrecv) — камеру потом
 * включают/выключают без пересогласования, просто подменяя дорожку у отправителя.
 */
class GroupVoiceManager(
    private val context: Context,
    private val backend: FirebaseBackend,
    private val calls: com.chatua.app.call.CallManager,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val ui = Handler(Looper.getMainLooper())

    private val _state = MutableStateFlow<VoiceState?>(null)
    val state: StateFlow<VoiceState?> = _state.asStateFlow()

    private val _members = MutableStateFlow<List<VoiceParticipant>>(emptyList())
    /** Участники комнаты, в которой я сейчас нахожусь. */
    val members: StateFlow<List<VoiceParticipant>> = _members.asStateFlow()

    private val _speaking = MutableStateFlow<Set<String>>(emptySet())
    /** uid тех, кто прямо сейчас говорит (по уровню звука WebRTC-статистики) — для подсветки аватарки. */
    val speaking: StateFlow<Set<String>> = _speaking.asStateFlow()
    private var speakJob: Job? = null

    init {
        // Обычный звонок 1:1 забирает микрофон и аудио-режим: из голосового чата выходим.
        scope.launch {
            calls.state.collect { if (it.phase != CallPhase.IDLE && _state.value != null) ui.post { leave() } }
        }
    }

    // Видео: своя камера, общая для всех peer-соединений комнаты.
    val eglBase: EglBase by lazy { EglBase.create() }
    val localVideo = MutableStateFlow<VideoTrack?>(null)
    /** uid → его видеодорожка (если он сейчас шарит камеру). */
    val remoteVideos = MutableStateFlow<Map<String, VideoTrack>>(emptyMap())
    private var capturer: VideoCapturer? = null
    private var videoHelper: SurfaceTextureHelper? = null
    private var videoSource: VideoSource? = null
    private var videoTrack: VideoTrack? = null

    private val factory: PeerConnectionFactory by lazy {
        PeerConnectionFactory.initialize(
            PeerConnectionFactory.InitializationOptions.builder(context.applicationContext).createInitializationOptions(),
        )
        PeerConnectionFactory.builder()
            .setVideoEncoderFactory(DefaultVideoEncoderFactory(eglBase.eglBaseContext, true, true))
            .setVideoDecoderFactory(DefaultVideoDecoderFactory(eglBase.eglBaseContext))
            .createPeerConnectionFactory()
    }

    private class Peer(val uid: String, val pc: PeerConnection, val offerer: Boolean) {
        var remoteSet = false
        var videoSender: RtpSender? = null
        val pending = mutableListOf<IceCandidate>()
    }

    private val peers = HashMap<String, Peer>()
    private val early = java.util.concurrent.ConcurrentHashMap<String, MutableList<IceCandidate>>()
    private var audioTrack: AudioTrack? = null
    private var audioSource: org.webrtc.AudioSource? = null
    private var signalsReg: ListenerRegistration? = null
    private var presenceReg: ListenerRegistration? = null
    private var heartbeat: Job? = null
    private var myUid = ""
    private var myName = ""

    private fun toast(res: Int) = ui.post { Toast.makeText(context, res, Toast.LENGTH_LONG).show() }
    private fun audio() = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    private fun iceServers() = listOf(
        PeerConnection.IceServer.builder(listOf("stun:stun.l.google.com:19302", "stun:stun1.l.google.com:19302")).createIceServer(),
        PeerConnection.IceServer.builder(
            listOf("turn:openrelay.metered.ca:80", "turn:openrelay.metered.ca:443", "turns:openrelay.metered.ca:443?transport=tcp"),
        ).setUsername("openrelayproject").setPassword("openrelayproject").createIceServer(),
    )

    private fun voiceCol(chatRemote: String) =
        backend.firestore!!.collection("chats").document(chatRemote).collection("voice")

    private fun signalCol(chatRemote: String) =
        backend.firestore!!.collection("chats").document(chatRemote).collection("voiceSignals")

    // ---------- Комната: кто сейчас говорит (для баннера в чате) ----------
    fun room(chatRemote: String): Flow<List<VoiceParticipant>> {
        val db = backend.firestore ?: return flow { emit(emptyList()) }
        val snapshots = callbackFlow<List<DocumentSnapshot>> {
            val reg = db.collection("chats").document(chatRemote).collection("voice")
                .addSnapshotListener { snap, _ -> if (snap != null) trySend(snap.documents) }
            awaitClose { reg.remove() }
        }
        val ticker = flow { while (true) { emit(System.currentTimeMillis()); delay(10_000) } }
        return combine(snapshots, ticker) { docs, now -> docs.mapNotNull { activeOrNull(it, now) } }
    }

    private fun activeOrNull(d: DocumentSnapshot, now: Long): VoiceParticipant? {
        val ts = d.getTimestamp("ts", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)?.toDate()?.time ?: now
        if (now - ts > STALE_MS) return null
        return VoiceParticipant(d.id, d.getString("name").orEmpty(), d.getBoolean("muted") ?: false, d.getBoolean("camera") ?: false)
    }

    // ---------- Вход и выход ----------
    fun join(chat: ChatEntity) {
        val chatRemote = chat.remoteId ?: return
        val me = backend.user.value
        if (me == null || backend.firestore == null) return
        if (_state.value != null) return
        if (calls.state.value.phase != CallPhase.IDLE) {
            toast(R.string.vc_busy)
            return
        }
        myUid = me.uid
        myName = me.name
        _state.value = VoiceState(chat.id, chatRemote, chat.title)
        scope.launch {
            try {
                val existing = voiceCol(chatRemote).get().await().documents
                    .mapNotNull { activeOrNull(it, System.currentTimeMillis()) }.filter { it.uid != myUid }
                if (existing.size >= MAX_PEOPLE - 1) {
                    toast(R.string.vc_full)
                    _state.value = null
                    return@launch
                }
                startAudio()
                startService()
                // Сначала объявляем себя в комнате, потом звоним тем, кто уже там.
                voiceCol(chatRemote).document(myUid).set(
                    mapOf("name" to myName, "muted" to false, "camera" to false, "ts" to FieldValue.serverTimestamp()),
                ).await()
                listenSignals(chatRemote)
                listenPresence(chatRemote)
                existing.forEach { connect(chatRemote, it.uid, offerer = true) }
                heartbeat = scope.launch {
                    while (true) {
                        delay(20_000)
                        runCatching {
                            voiceCol(chatRemote).document(myUid).update("ts", FieldValue.serverTimestamp())
                        }
                    }
                }
                startSpeakingMonitor()
            } catch (e: Exception) {
                toast(R.string.vc_failed)
                leave()
            }
        }
    }

    fun leave() {
        val st = _state.value ?: return
        _state.value = null
        heartbeat?.cancel(); heartbeat = null
        speakJob?.cancel(); speakJob = null
        _speaking.value = emptySet()
        signalsReg?.remove(); signalsReg = null
        presenceReg?.remove(); presenceReg = null
        runCatching { voiceCol(st.chatRemoteId).document(myUid).delete() }
        synchronized(peers) {
            peers.values.forEach { runCatching { it.pc.close() } }
            peers.clear()
        }
        early.clear()
        remoteVideos.value = emptyMap()
        runCatching { audioTrack?.setEnabled(false); audioTrack?.dispose() }
        runCatching { audioSource?.dispose() }
        audioTrack = null; audioSource = null
        val cap = capturer; val texture = videoHelper; val source = videoSource; val t = videoTrack
        capturer = null; videoHelper = null; videoSource = null; videoTrack = null
        localVideo.value = null
        if (cap != null) {
            scope.launch(Dispatchers.Default) {
                runCatching { cap.stopCapture() }
                runCatching { cap.dispose() }
                runCatching { t?.dispose() }
                runCatching { source?.dispose() }
                runCatching { texture?.dispose() }
            }
        }
        runCatching {
            audio().mode = AudioManager.MODE_NORMAL
            audio().isSpeakerphoneOn = false
        }
        context.stopService(Intent(context, CallService::class.java))
        _members.value = emptyList()
    }

    // ---------- Камера ----------
    fun startCamera() {
        if (_state.value == null || _state.value?.camera == true) return
        scope.launch {
            try {
                val enumerator = Camera2Enumerator(context)
                val name = enumerator.deviceNames.firstOrNull { enumerator.isFrontFacing(it) }
                    ?: enumerator.deviceNames.firstOrNull() ?: error("no camera")
                val cap = enumerator.createCapturer(name, null) ?: error("no capturer")
                val texture = SurfaceTextureHelper.create("vc_capture", eglBase.eglBaseContext)
                val source = factory.createVideoSource(false)
                cap.initialize(texture, context, source.capturerObserver)
                cap.startCapture(640, 480, 24)
                val t = factory.createVideoTrack("vcvideo_$myUid", source)
                capturer = cap; videoHelper = texture; videoSource = source; videoTrack = t
                localVideo.value = t
                synchronized(peers) { peers.values.toList() }.forEach { it.videoSender?.setTrack(t, false) }
                _state.update { it?.copy(camera = true) }
                _state.value?.chatRemoteId?.let { runCatching { voiceCol(it).document(myUid).update("camera", true) } }
                startService(camera = true)
            } catch (e: Exception) {
                toast(R.string.call_unavailable)
            }
        }
    }

    fun switchCamera() {
        (capturer as? CameraVideoCapturer)?.switchCamera(null)
    }

    fun stopCamera() {
        scope.launch {
            stopCameraInternal()
            if (_state.value != null) startService()
        }
    }

    private suspend fun stopCameraInternal() {
        val cap = capturer; val texture = videoHelper; val source = videoSource; val t = videoTrack
        capturer = null; videoHelper = null; videoSource = null; videoTrack = null
        localVideo.value = null
        val chatRemote = _state.value?.chatRemoteId
        _state.update { it?.copy(camera = false) }
        if (chatRemote != null) runCatching { voiceCol(chatRemote).document(myUid).update("camera", false) }
        synchronized(peers) { peers.values.toList() }.forEach { runCatching { it.videoSender?.setTrack(null, false) } }
        if (cap == null) return
        withContext(Dispatchers.Default) {
            runCatching { cap.stopCapture() }
            runCatching { cap.dispose() }
            runCatching { t?.dispose() }
            runCatching { source?.dispose() }
            runCatching { texture?.dispose() }
        }
    }

    private fun startService(camera: Boolean = false) {
        runCatching {
            ContextCompat.startForegroundService(
                context,
                Intent(context, CallService::class.java).putExtra("camera", camera),
            )
        }
    }

    /** Раз в ~700мс опрашивает уровень звука входящего аудио у каждого собеседника — кто говорит, у того подсветка. */
    private fun startSpeakingMonitor() {
        speakJob?.cancel()
        speakJob = scope.launch {
            while (true) {
                delay(700)
                val current = synchronized(peers) { peers.values.toList() }
                if (current.isEmpty()) {
                    if (_speaking.value.isNotEmpty()) _speaking.value = emptySet()
                    continue
                }
                val talking = mutableSetOf<String>()
                current.forEach { p ->
                    val level = runCatching { audioLevelOf(p.pc) }.getOrNull()
                    if (level != null && level > SPEAKING_THRESHOLD) talking += p.uid
                }
                _speaking.value = talking
            }
        }
    }

    private suspend fun audioLevelOf(pc: PeerConnection): Double? = suspendCancellableCoroutine { cont ->
        try {
            pc.getStats { report ->
                var level: Double? = null
                report.statsMap.values.forEach { stat ->
                    if (stat.type == "inbound-rtp" && stat.members["kind"] == "audio") {
                        (stat.members["audioLevel"] as? Double)?.let { level = it }
                    }
                }
                if (cont.isActive) cont.resume(level)
            }
        } catch (e: Exception) {
            if (cont.isActive) cont.resume(null)
        }
    }

    fun toggleMute() {
        val st = _state.value ?: return
        val muted = !st.muted
        audioTrack?.setEnabled(!muted)
        _state.update { it?.copy(muted = muted) }
        runCatching { voiceCol(st.chatRemoteId).document(myUid).update("muted", muted) }
    }

    fun toggleSpeaker() {
        val st = _state.value ?: return
        selectAudioRoute(if (st.audioRoute == com.chatua.app.audio.AudioRoute.SPEAKER) com.chatua.app.audio.AudioRoute.EARPIECE else com.chatua.app.audio.AudioRoute.SPEAKER)
    }

    fun availableAudioRoutes(): List<com.chatua.app.audio.AudioRoute> = com.chatua.app.audio.AudioRouter.available(audio())

    fun selectAudioRoute(route: com.chatua.app.audio.AudioRoute) {
        if (_state.value == null) return
        com.chatua.app.audio.AudioRouter.select(audio(), route)
        _state.update { it?.copy(audioRoute = route, speaker = route == com.chatua.app.audio.AudioRoute.SPEAKER) }
    }

    private fun startAudio() {
        audio().mode = AudioManager.MODE_IN_COMMUNICATION
        audio().isSpeakerphoneOn = true
        val source = factory.createAudioSource(MediaConstraints())
        audioSource = source
        audioTrack = factory.createAudioTrack("voice0", source).also { it.setEnabled(true) }
    }

    // ---------- Присутствие ----------
    private fun listenPresence(chatRemote: String) {
        presenceReg = voiceCol(chatRemote).addSnapshotListener { snap, _ ->
            if (snap == null) return@addSnapshotListener
            val now = System.currentTimeMillis()
            val active = snap.documents.mapNotNull { activeOrNull(it, now) }
            _members.value = active
            val ids = active.map { it.uid }.toSet()
            // Тех, кто ушёл, отключаем.
            val gone = synchronized(peers) { peers.keys.filter { it !in ids } }
            gone.forEach { closePeer(it) }
        }
    }

    private fun closePeer(uid: String) {
        val p = synchronized(peers) { peers.remove(uid) } ?: return
        runCatching { p.pc.close() }
        _state.update { st -> st?.copy(peers = st.peers - uid) }
        remoteVideos.update { it - uid }
    }

    // ---------- Сигналы ----------
    private fun listenSignals(chatRemote: String) {
        signalsReg = signalCol(chatRemote).whereEqualTo("to", myUid).addSnapshotListener { snap, _ ->
            snap?.documentChanges?.filter { it.type == DocumentChange.Type.ADDED }?.forEach { change ->
                val d = change.document
                val from = d.getString("from") ?: return@forEach
                val kind = d.getString("kind") ?: return@forEach
                val sentAt = d.getTimestamp("ts", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)?.toDate()?.time
                if (sentAt != null && System.currentTimeMillis() - sentAt > SIGNAL_TTL_MS) {
                    // Сигнал из прошлой сессии: выбрасываем.
                    runCatching { d.reference.delete() }
                    return@forEach
                }
                scope.launch {
                    try {
                        when (kind) {
                            "offer" -> handleOffer(chatRemote, from, d.getString("sdp").orEmpty())
                            "answer" -> {
                                val p = synchronized(peers) { peers[from] }
                                if (p != null && !p.remoteSet) {
                                    p.pc.setRemoteAwait(SessionDescription(SessionDescription.Type.ANSWER, d.getString("sdp").orEmpty()))
                                    p.remoteSet = true
                                    drain(p)
                                }
                            }
                            "cand" -> {
                                val c = IceCandidate(d.getString("sdpMid"), (d.getLong("sdpMLineIndex") ?: 0L).toInt(), d.getString("candidate").orEmpty())
                                val p = synchronized(peers) { peers[from] }
                                if (p != null && p.remoteSet) p.pc.addIceCandidate(c)
                                else if (p != null) synchronized(p.pending) { p.pending += c }
                                else early.getOrPut(from) { java.util.Collections.synchronizedList(mutableListOf()) }.add(c)
                            }
                        }
                    } catch (e: Exception) {
                        // единичный сбой сигнала не должен ронять комнату
                    }
                    runCatching { d.reference.delete() }
                }
            }
        }
    }

    private fun drain(p: Peer) {
        synchronized(p.pending) {
            p.pending.forEach { p.pc.addIceCandidate(it) }
            p.pending.clear()
        }
    }

    private fun send(chatRemote: String, to: String, data: Map<String, Any?>) {
        signalCol(chatRemote).add(
            data + mapOf("from" to myUid, "to" to to, "ts" to FieldValue.serverTimestamp()),
        )
    }

    private fun newPeer(chatRemote: String, uid: String, offerer: Boolean): Peer {
        val config = PeerConnection.RTCConfiguration(iceServers()).apply {
            sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
        }
        val pc = factory.createPeerConnection(config, object : PeerConnection.Observer {
            override fun onSignalingChange(p0: PeerConnection.SignalingState?) {}
            override fun onIceConnectionChange(p0: PeerConnection.IceConnectionState?) {
                when (p0) {
                    PeerConnection.IceConnectionState.CONNECTED, PeerConnection.IceConnectionState.COMPLETED ->
                        _state.update { st -> st?.copy(peers = st.peers + (uid to true)) }
                    PeerConnection.IceConnectionState.FAILED, PeerConnection.IceConnectionState.CLOSED ->
                        _state.update { st -> st?.copy(peers = st.peers + (uid to false)) }
                    else -> {}
                }
            }
            override fun onIceConnectionReceivingChange(p0: Boolean) {}
            override fun onIceGatheringChange(p0: PeerConnection.IceGatheringState?) {}
            override fun onIceCandidate(p0: IceCandidate?) {
                if (p0 == null) return
                send(chatRemote, uid, mapOf("kind" to "cand", "candidate" to p0.sdp, "sdpMid" to p0.sdpMid, "sdpMLineIndex" to p0.sdpMLineIndex))
            }
            override fun onIceCandidatesRemoved(p0: Array<out IceCandidate>?) {}
            override fun onAddStream(p0: MediaStream?) {}
            override fun onRemoveStream(p0: MediaStream?) {}
            override fun onDataChannel(p0: org.webrtc.DataChannel?) {}
            override fun onRenegotiationNeeded() {}
            override fun onTrack(p0: RtpTransceiver?) {
                val t = p0?.receiver?.track()
                if (t is VideoTrack) remoteVideos.update { it + (uid to t) }
            }
        }) ?: error("PeerConnection")
        audioTrack?.let { pc.addTrack(it, listOf("voice")) }
        val peer = Peer(uid, pc, offerer)
        // Видео-транссивер заводим сразу (sendrecv): камеру потом включают/выключают без пересогласования.
        val videoTx = pc.addTransceiver(
            MediaStreamTrack.MediaType.MEDIA_TYPE_VIDEO,
            RtpTransceiver.RtpTransceiverInit(RtpTransceiver.RtpTransceiverDirection.SEND_RECV),
        )
        peer.videoSender = videoTx.sender
        videoTrack?.let { peer.videoSender?.setTrack(it, false) }
        synchronized(peers) { peers[uid] = peer }
        _state.update { st -> st?.copy(peers = st.peers + (uid to false)) }
        return peer
    }

    private suspend fun connect(chatRemote: String, uid: String, offerer: Boolean) {
        val peer = newPeer(chatRemote, uid, offerer)
        val offer = peer.pc.createOfferAwait()
        peer.pc.setLocalAwait(offer)
        send(chatRemote, uid, mapOf("kind" to "offer", "sdp" to offer.description))
    }

    private suspend fun handleOffer(chatRemote: String, from: String, sdp: String) {
        val existing = synchronized(peers) { peers[from] }
        if (existing != null) {
            // Оба позвонили друг другу одновременно: уступает тот, у кого uid больше.
            if (existing.offerer && myUid < from) return
            closePeer(from)
        }
        val peer = newPeer(chatRemote, from, offerer = false)
        peer.pc.setRemoteAwait(SessionDescription(SessionDescription.Type.OFFER, sdp))
        peer.remoteSet = true
        early.remove(from)?.forEach { peer.pc.addIceCandidate(it) }
        drain(peer)
        val answer = peer.pc.createAnswerAwait()
        peer.pc.setLocalAwait(answer)
        send(chatRemote, from, mapOf("kind" to "answer", "sdp" to answer.description))
    }

    private companion object {
        // Сетка «каждый с каждым»: больше людей — больше одновременных P2P-соединений на телефон
        // (при 10 — по 9 на каждого). Для голоса это ещё терпимо, поэтому поднимаем потолок с 6 до 10;
        // по-настоящему "без лимита", как в Telegram, можно только через свой медиа-сервер (SFU).
        const val MAX_PEOPLE = 10
        const val STALE_MS = 90_000L
        const val SIGNAL_TTL_MS = 60_000L
        const val SPEAKING_THRESHOLD = 0.03
    }
}

private open class VcSdp : SdpObserver {
    override fun onCreateSuccess(p0: SessionDescription?) {}
    override fun onSetSuccess() {}
    override fun onCreateFailure(p0: String?) {}
    override fun onSetFailure(p0: String?) {}
}

private val noConstraints = MediaConstraints()

private suspend fun PeerConnection.createOfferAwait(): SessionDescription = suspendCancellableCoroutine { c ->
    createOffer(object : VcSdp() {
        override fun onCreateSuccess(p0: SessionDescription?) { if (p0 != null) c.resume(p0) }
        override fun onCreateFailure(p0: String?) { c.resumeWithException(IllegalStateException(p0)) }
    }, noConstraints)
}

private suspend fun PeerConnection.createAnswerAwait(): SessionDescription = suspendCancellableCoroutine { c ->
    createAnswer(object : VcSdp() {
        override fun onCreateSuccess(p0: SessionDescription?) { if (p0 != null) c.resume(p0) }
        override fun onCreateFailure(p0: String?) { c.resumeWithException(IllegalStateException(p0)) }
    }, noConstraints)
}

private suspend fun PeerConnection.setLocalAwait(d: SessionDescription): Unit = suspendCancellableCoroutine { c ->
    setLocalDescription(object : VcSdp() {
        override fun onSetSuccess() { c.resume(Unit) }
        override fun onSetFailure(p0: String?) { c.resumeWithException(IllegalStateException(p0)) }
    }, d)
}

private suspend fun PeerConnection.setRemoteAwait(d: SessionDescription): Unit = suspendCancellableCoroutine { c ->
    setRemoteDescription(object : VcSdp() {
        override fun onSetSuccess() { c.resume(Unit) }
        override fun onSetFailure(p0: String?) { c.resumeWithException(IllegalStateException(p0)) }
    }, d)
}
