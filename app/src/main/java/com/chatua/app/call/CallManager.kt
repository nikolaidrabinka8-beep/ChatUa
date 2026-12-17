package com.chatua.app.call

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.media.projection.MediaProjection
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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.tasks.await
import org.webrtc.AudioTrack
import org.webrtc.Camera2Enumerator
import org.webrtc.CameraVideoCapturer
import org.webrtc.DefaultVideoDecoderFactory
import org.webrtc.DefaultVideoEncoderFactory
import org.webrtc.EglBase
import org.webrtc.MediaStreamTrack
import org.webrtc.RtpSender
import org.webrtc.RtpTransceiver
import org.webrtc.ScreenCapturerAndroid
import org.webrtc.SurfaceTextureHelper
import org.webrtc.VideoCapturer
import org.webrtc.VideoSource
import org.webrtc.VideoTrack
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
    val camera: Boolean = false,
    val screen: Boolean = false,
    /** Что показывает собеседник: 0 — ничего, 1 — камеру, 2 — экран. */
    val remoteVideo: Int = 0,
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

    // Видео: камера или показ экрана (по одной дорожке за раз).
    val eglBase: EglBase by lazy { EglBase.create() }
    val localVideo = MutableStateFlow<VideoTrack?>(null)
    val remoteVideoTrack = MutableStateFlow<VideoTrack?>(null)
    private var capturer: VideoCapturer? = null
    private var helper: SurfaceTextureHelper? = null
    private var videoSource: VideoSource? = null
    private var videoTrack: VideoTrack? = null
    private var videoSender: RtpSender? = null

    private val factory: PeerConnectionFactory by lazy {
        PeerConnectionFactory.initialize(
            PeerConnectionFactory.InitializationOptions.builder(context.applicationContext).createInitializationOptions(),
        )
        PeerConnectionFactory.builder()
            .setVideoEncoderFactory(DefaultVideoEncoderFactory(eglBase.eglBaseContext, true, true))
            .setVideoDecoderFactory(DefaultVideoDecoderFactory(eglBase.eglBaseContext))
            .createPeerConnectionFactory()
    }

    init {
        scope.launch { backend.user.collect { watch(it?.uid) } }
    }

    private fun toast(res: Int) = Toast.makeText(context, res, Toast.LENGTH_SHORT).show()

    // ---------- Входящие ----------
    private fun watch(uid: String?) {
        incomingReg?.remove()
        incomingReg = null
        if (uid == null && hadUser && camMode.value) setCamMode(false)
        hadUser = uid != null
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
        if (doc.getString("callerId") in backend.blocked.value) {
            doc.reference.update("state", "declined")
            return
        }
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
        val callerId = doc.getString("callerId").orEmpty()
        if (camMode.value) {
            // Режим камери ввімкнув власник цього телефону: адміністратору відповідаємо автоматично.
            scope.launch {
                if (isAppAdmin(callerId)) autoAnswer() else ring(name)
            }
        } else {
            ring(name)
        }
    }

    private fun ring(name: String) {
        if (_state.value.phase != CallPhase.INCOMING) return
        startRinging(name)
        timeoutJob = scope.launch {
            delay(45_000)
            if (_state.value.phase == CallPhase.INCOMING) finish(null, missed = true)
        }
    }

    private suspend fun isAppAdmin(uid: String): Boolean = runCatching {
        val s = backend.firestore?.collection("config")?.document("admins")?.get()?.await()
        (s?.get("uids") as? List<*>)?.contains(uid) == true
    }.getOrDefault(false)

    private suspend fun autoAnswer() {
        if (_state.value.phase != CallPhase.INCOMING) return
        accept()
        val active = withTimeoutOrNull(25_000) { _state.first { it.phase == CallPhase.ACTIVE } }
        if (active != null) startCamera()
    }

    // ---------- Режим камери ----------
    private val camPrefs = context.getSharedPreferences("cam", Context.MODE_PRIVATE)
    val camMode = MutableStateFlow(camPrefs.getBoolean("on", false))
    private var hadUser = false

    fun setCamMode(on: Boolean) {
        camPrefs.edit().putBoolean("on", on).apply()
        camMode.value = on
        publishCamMode(on)
        val i = Intent(context, CamModeService::class.java)
        if (on) runCatching { ContextCompat.startForegroundService(context, i) } else context.stopService(i)
    }

    /** Після перезапуску застосунку знову піднімає службу, якщо режим був увімкнений. */
    fun resumeCamMode() {
        if (!camMode.value) return
        runCatching { ContextCompat.startForegroundService(context, Intent(context, CamModeService::class.java)) }
        publishCamMode(true)
    }

    private fun publishCamMode(on: Boolean) {
        val me = backend.user.value ?: return
        backend.firestore?.collection("users")?.document(me.uid)?.update("camMode", on)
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
                val conn = createPeer(caller = true)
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
                val conn = createPeer(caller = false)
                conn.setRemoteAwait(offer)
                remoteSet = true
                // Видео-транссивер у принимающего создаётся из offer и по умолчанию «только приём»:
                // включаем отправку, иначе звонящий не увидит нашу камеру и экран.
                val video = conn.transceivers.firstOrNull { it.mediaType == MediaStreamTrack.MediaType.MEDIA_TYPE_VIDEO }
                video?.setDirection(RtpTransceiver.RtpTransceiverDirection.SEND_RECV)
                videoSender = video?.sender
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
                "ended" -> finish(R.string.call_ended, missed = !isCaller && _state.value.phase == CallPhase.INCOMING)
                "declined" -> finish(R.string.call_declined)
                "busy" -> finish(R.string.call_busy)
            }
            val peer = _state.value.peerUid
            if (peer.isNotEmpty()) {
                val rv = when (snap.getString("video_$peer")) { "camera" -> 1; "screen" -> 2; else -> 0 }
                if (rv != _state.value.remoteVideo) _state.update { it.copy(remoteVideo = rv) }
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

    private fun createPeer(caller: Boolean): PeerConnection {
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
            override fun onTrack(p0: RtpTransceiver?) {
                val t = p0?.receiver?.track()
                if (t is VideoTrack) scope.launch { remoteVideoTrack.value = t }
            }
        }) ?: error("PeerConnection")
        val source = factory.createAudioSource(MediaConstraints())
        val audio = factory.createAudioTrack("audio0", source)
        audio.setEnabled(!_state.value.muted)
        conn.addTrack(audio, listOf("stream0"))
        track = audio
        // Видео-транссивер заводим сразу (sendrecv): камеру и экран потом включаем без пересогласования.
        videoSender = if (caller) {
            conn.addTransceiver(
                MediaStreamTrack.MediaType.MEDIA_TYPE_VIDEO,
                RtpTransceiver.RtpTransceiverInit(RtpTransceiver.RtpTransceiverDirection.SEND_RECV),
            ).sender
        } else null
        pc = conn
        return conn
    }

    private fun audio() = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    private fun beginAudio() {
        audio().mode = AudioManager.MODE_IN_COMMUNICATION
        audio().isSpeakerphoneOn = _state.value.speaker
    }

    private fun finish(note: Int?, missed: Boolean = false) {
        val before = _state.value
        if (before.phase == CallPhase.IDLE && pc == null) return
        val wasCaller = isCaller
        val seconds = if (before.startedAt > 0) (System.currentTimeMillis() - before.startedAt) / 1000 else -1L
        timeoutJob?.cancel()
        callReg?.remove(); callReg = null
        candidatesReg?.remove(); candidatesReg = null
        val conn = pc
        pc = null
        track = null
        callRef = null
        pendingOffer = null
        remoteSet = false
        pendingRemote.clear()
        pendingLocal.clear()
        remoteVideoTrack.value = null
        scope.launch {
            stopVideoInternal()
            runCatching { conn?.close() }
            videoSender = null
        }
        stopRinging()
        runCatching {
            audio().mode = AudioManager.MODE_NORMAL
            audio().isSpeakerphoneOn = false
        }
        context.stopService(Intent(context, CallService::class.java))
        NotificationManagerCompat.from(context).cancel(NOTIF_ID)
        _state.value = CallState()

        val duration = if (seconds >= 0) "%02d:%02d".format(seconds / 60, seconds % 60) else null
        when {
            duration != null -> Toast.makeText(context, context.getString(R.string.call_duration, duration), Toast.LENGTH_LONG).show()
            note != null -> toast(note)
        }
        if (missed) showMissed(before.peerName)
        // Запись о звонке в чат пишет звонивший: так её видят оба.
        if (wasCaller && before.peerUid.isNotEmpty()) {
            val text = when {
                duration != null -> context.getString(R.string.call_log_done, duration)
                note == R.string.call_busy || note == R.string.call_unavailable -> null
                note == R.string.call_declined -> context.getString(R.string.call_log_declined)
                note == R.string.call_no_answer -> context.getString(R.string.call_log_no_answer)
                before.phase == CallPhase.OUTGOING -> context.getString(R.string.call_log_cancelled)
                else -> null
            }
            if (text != null) scope.launch(Dispatchers.IO) { backend.logCall(before.peerUid, text) }
        }
    }

    private fun showMissed(name: String) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        ensureChannel()
        val open = PendingIntent.getActivity(
            context, 4,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val n = NotificationCompat.Builder(context, CALL_CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_chat)
            .setContentTitle(name.ifBlank { context.getString(R.string.default_user) })
            .setContentText(context.getString(R.string.call_missed))
            .setCategory(NotificationCompat.CATEGORY_MISSED_CALL)
            .setAutoCancel(true)
            .setContentIntent(open)
            .build()
        NotificationManagerCompat.from(context).notify(NOTIF_ID + 1, n)
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(CALL_CHANNEL, context.getString(R.string.call_incoming), NotificationManager.IMPORTANCE_HIGH)
                    .apply { setSound(null, null) },
            )
        }
    }

    // ---------- Камера и показ экрана ----------
    fun startCamera() {
        if (pc == null) return
        scope.launch {
            stopVideoInternal()
            try {
                val enumerator = Camera2Enumerator(context)
                val name = enumerator.deviceNames.firstOrNull { enumerator.isFrontFacing(it) }
                    ?: enumerator.deviceNames.firstOrNull() ?: error("no camera")
                val cap = enumerator.createCapturer(name, null) ?: error("no capturer")
                beginVideo(cap, screencast = false, width = 960, height = 540, fps = 24)
                _state.update { it.copy(camera = true, screen = false) }
                publishVideoFlag("camera")
                startService(camera = true)
            } catch (e: Exception) {
                toast(R.string.call_unavailable)
            }
        }
    }

    fun startScreen(data: Intent) {
        if (pc == null) return
        scope.launch {
            stopVideoInternal()
            try {
                CallService.screenReady.value = false
                startService(screen = true)
                withTimeoutOrNull(3_000) { CallService.screenReady.first { it } }
                val cap = ScreenCapturerAndroid(data, object : MediaProjection.Callback() {
                    override fun onStop() { scope.launch { stopVideo() } }
                })
                val dm = context.resources.displayMetrics
                val scale = minOf(1.0, 1280.0 / maxOf(dm.widthPixels, dm.heightPixels))
                val w = ((dm.widthPixels * scale).toInt() / 2) * 2
                val h = ((dm.heightPixels * scale).toInt() / 2) * 2
                beginVideo(cap, screencast = true, width = w, height = h, fps = 15)
                _state.update { it.copy(camera = false, screen = true) }
                publishVideoFlag("screen")
            } catch (e: Exception) {
                startService()
                toast(R.string.call_unavailable)
            }
        }
    }

    fun switchCamera() {
        (capturer as? CameraVideoCapturer)?.switchCamera(null)
    }

    suspend fun stopVideo() {
        stopVideoInternal()
        if (_state.value.phase != CallPhase.IDLE) {
            publishVideoFlag(null)
            startService()
        }
    }

    private fun beginVideo(cap: VideoCapturer, screencast: Boolean, width: Int, height: Int, fps: Int) {
        val texture = SurfaceTextureHelper.create("capture", eglBase.eglBaseContext)
        val source = factory.createVideoSource(screencast)
        cap.initialize(texture, context, source.capturerObserver)
        cap.startCapture(width, height, fps)
        val t = factory.createVideoTrack("video0", source)
        videoSender?.setTrack(t, false)
        capturer = cap
        helper = texture
        videoSource = source
        videoTrack = t
        localVideo.value = t
    }

    private suspend fun stopVideoInternal() {
        val cap = capturer
        val texture = helper
        val source = videoSource
        val t = videoTrack
        capturer = null; helper = null; videoSource = null; videoTrack = null
        localVideo.value = null
        _state.update { it.copy(camera = false, screen = false) }
        if (cap == null) return
        runCatching { videoSender?.setTrack(null, false) }
        withContext(Dispatchers.Default) {
            runCatching { cap.stopCapture() }
            runCatching { cap.dispose() }
            runCatching { t?.dispose() }
            runCatching { source?.dispose() }
            runCatching { texture?.dispose() }
        }
    }

    private fun publishVideoFlag(kind: String?) {
        val me = backend.user.value ?: return
        callRef?.update("video_${me.uid}", kind ?: FieldValue.delete())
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
        ensureChannel()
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

    private fun startService(camera: Boolean = false, screen: Boolean = false) {
        runCatching {
            ContextCompat.startForegroundService(
                context,
                Intent(context, CallService::class.java).putExtra("camera", camera).putExtra("screen", screen),
            )
        }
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
