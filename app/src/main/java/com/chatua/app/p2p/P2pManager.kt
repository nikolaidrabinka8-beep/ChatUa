package com.chatua.app.p2p

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import com.chatua.app.R
import com.chatua.app.data.ChatDao
import com.chatua.app.data.FirebaseBackend
import com.chatua.app.data.MessageEntity
import com.chatua.app.media.MediaFiles
import com.google.firebase.firestore.DocumentChange
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.ListenerRegistration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.tasks.await
import org.webrtc.DataChannel
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.MediaStream
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Передача больших файлов напрямую между телефонами (WebRTC data channel), без хранения на сервере.
 * Получатель создаёт запрос `p2p/{id}` с offer; отправитель, если он в сети, отвечает answer и
 * отдаёт файл кусками. ICE-кандидаты лежат в `p2p/{id}/candidates`.
 */
class P2pManager(
    private val context: Context,
    private val backend: FirebaseBackend,
    private val dao: ChatDao,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val ui = Handler(Looper.getMainLooper())

    private val _progress = MutableStateFlow<Map<String, Int>>(emptyMap())
    /** Идущие загрузки: id сообщения → проценты (0..100). */
    val progress: StateFlow<Map<String, Int>> = _progress.asStateFlow()

    private var requestsReg: ListenerRegistration? = null
    private val served = HashSet<String>()

    private val factory: PeerConnectionFactory by lazy {
        PeerConnectionFactory.initialize(
            PeerConnectionFactory.InitializationOptions.builder(context.applicationContext).createInitializationOptions(),
        )
        PeerConnectionFactory.builder().createPeerConnectionFactory()
    }

    init {
        scope.launch { backend.user.collect { watch(it?.uid) } }
    }

    private fun toast(res: Int) {
        ui.post { Toast.makeText(context, res, Toast.LENGTH_LONG).show() }
    }

    private fun setProgress(id: String, percent: Int?) {
        _progress.update { if (percent == null) it - id else it + (id to percent) }
    }

    private fun iceServers() = listOf(
        PeerConnection.IceServer.builder(listOf("stun:stun.l.google.com:19302", "stun:stun1.l.google.com:19302")).createIceServer(),
        PeerConnection.IceServer.builder(
            listOf("turn:openrelay.metered.ca:80", "turn:openrelay.metered.ca:443", "turns:openrelay.metered.ca:443?transport=tcp"),
        ).setUsername("openrelayproject").setPassword("openrelayproject").createIceServer(),
    )

    // ---------- Отправитель: слушаем запросы на мои файлы ----------
    private fun watch(uid: String?) {
        requestsReg?.remove()
        requestsReg = null
        val db = backend.firestore ?: return
        if (uid == null) return
        requestsReg = db.collection("p2p")
            .whereEqualTo("toId", uid)
            .whereEqualTo("state", "requested")
            .addSnapshotListener { snap, _ ->
                snap?.documentChanges?.filter { it.type == DocumentChange.Type.ADDED }?.forEach { serve(it.document) }
            }
    }

    private fun serve(doc: DocumentSnapshot) {
        val created = doc.getTimestamp("createdAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            ?.toDate()?.time ?: System.currentTimeMillis()
        if (System.currentTimeMillis() - created > 10 * 60_000) return
        if (!served.add(doc.id)) return
        val msgId = doc.getString("msgId") ?: return
        val offerSdp = (doc.get("offer") as? Map<*, *>)?.get("sdp") as? String ?: return
        scope.launch {
            val me = backend.user.value ?: return@launch
            val message = dao.getMessageByRemoteId(msgId)
            val path = message?.mediaPath
            if (message == null || !message.isOutgoing || path == null || !File(path).exists()) {
                doc.reference.update("state", "unavailable")
                return@launch
            }
            val session = Session(doc.reference, me.uid, msgId, receiver = false)
            session.serveFile = File(path)
            try {
                val conn = session.createPeer()
                conn.setRemoteAwait(SessionDescription(SessionDescription.Type.OFFER, offerSdp))
                session.remoteSet = true
                session.drainRemote()
                val answer = conn.createAnswerAwait()
                conn.setLocalAwait(answer)
                doc.reference.update(
                    mapOf("answer" to mapOf("type" to "answer", "sdp" to answer.description), "state" to "answered"),
                ).await()
                session.listenCandidates()
            } catch (e: Exception) {
                session.close()
            }
        }
    }

    // ---------- Получатель: запрос файла ----------
    fun request(message: MessageEntity) {
        val id = message.remoteId ?: return
        if (id in _progress.value) return
        val me = backend.user.value
        val db = backend.firestore
        val sender = message.senderUid
        if (me == null || db == null || sender == null) {
            toast(R.string.p2p_unavailable)
            return
        }
        setProgress(id, 0)
        scope.launch {
            val ref = db.collection("p2p").document()
            val session = Session(ref, me.uid, id, receiver = true)
            session.message = message
            try {
                val conn = session.createPeer()
                val channel = conn.createDataChannel("file", DataChannel.Init())
                session.attachReceiver(channel)
                val offer = conn.createOfferAwait()
                conn.setLocalAwait(offer)
                ref.set(
                    mapOf(
                        "fromId" to me.uid,
                        "toId" to sender,
                        "msgId" to id,
                        "state" to "requested",
                        "offer" to mapOf("type" to "offer", "sdp" to offer.description),
                        "createdAt" to FieldValue.serverTimestamp(),
                    ),
                ).await()
                session.listenAnswer()
                session.listenCandidates()
                delay(60_000)
                if (!session.connected && !session.closed) session.fail(R.string.p2p_offline)
            } catch (e: Exception) {
                session.fail(R.string.p2p_failed)
            }
        }
    }

    private inner class Session(
        val ref: DocumentReference,
        val myUid: String,
        val msgId: String,
        val receiver: Boolean,
    ) {
        var pc: PeerConnection? = null
        var channel: DataChannel? = null
        var message: MessageEntity? = null
        var serveFile: File? = null
        var remoteSet = false
        @Volatile var connected = false
        @Volatile var closed = false
        private val pendingRemote = mutableListOf<IceCandidate>()
        private var answerReg: ListenerRegistration? = null
        private var candReg: ListenerRegistration? = null
        private var out: FileOutputStream? = null
        private var part: File? = null
        private var received = 0L
        private var lastPercent = -1

        fun createPeer(): PeerConnection {
            val config = PeerConnection.RTCConfiguration(iceServers()).apply {
                sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
            }
            val conn = factory.createPeerConnection(config, object : PeerConnection.Observer {
                override fun onSignalingChange(p0: PeerConnection.SignalingState?) {}
                override fun onIceConnectionChange(p0: PeerConnection.IceConnectionState?) {
                    when (p0) {
                        PeerConnection.IceConnectionState.CONNECTED, PeerConnection.IceConnectionState.COMPLETED -> connected = true
                        PeerConnection.IceConnectionState.FAILED -> if (receiver) fail(R.string.p2p_failed) else close()
                        else -> {}
                    }
                }
                override fun onIceConnectionReceivingChange(p0: Boolean) {}
                override fun onIceGatheringChange(p0: PeerConnection.IceGatheringState?) {}
                override fun onIceCandidate(p0: IceCandidate?) {
                    if (p0 == null) return
                    ref.collection("candidates").add(
                        mapOf("from" to myUid, "candidate" to p0.sdp, "sdpMid" to p0.sdpMid, "sdpMLineIndex" to p0.sdpMLineIndex),
                    )
                }
                override fun onIceCandidatesRemoved(p0: Array<out IceCandidate>?) {}
                override fun onAddStream(p0: MediaStream?) {}
                override fun onRemoveStream(p0: MediaStream?) {}
                override fun onDataChannel(p0: DataChannel?) {
                    if (p0 != null && !receiver) attachSender(p0)
                }
                override fun onRenegotiationNeeded() {}
            }) ?: error("PeerConnection")
            pc = conn
            return conn
        }

        fun listenAnswer() {
            answerReg = ref.addSnapshotListener { snap, _ ->
                if (snap == null || !snap.exists()) return@addSnapshotListener
                if (snap.getString("state") == "unavailable") { fail(R.string.p2p_unavailable); return@addSnapshotListener }
                val sdp = (snap.get("answer") as? Map<*, *>)?.get("sdp") as? String
                if (sdp != null && !remoteSet) {
                    remoteSet = true
                    scope.launch {
                        try {
                            pc?.setRemoteAwait(SessionDescription(SessionDescription.Type.ANSWER, sdp))
                            drainRemote()
                        } catch (e: Exception) {
                            fail(R.string.p2p_failed)
                        }
                    }
                }
            }
        }

        fun listenCandidates() {
            candReg = ref.collection("candidates").addSnapshotListener { snap, _ ->
                snap?.documentChanges?.filter { it.type == DocumentChange.Type.ADDED }?.forEach { change ->
                    val d = change.document
                    if (d.getString("from") == myUid) return@forEach
                    val c = IceCandidate(d.getString("sdpMid"), (d.getLong("sdpMLineIndex") ?: 0L).toInt(), d.getString("candidate").orEmpty())
                    if (remoteSet) pc?.addIceCandidate(c) else synchronized(pendingRemote) { pendingRemote += c }
                }
            }
        }

        fun drainRemote() {
            synchronized(pendingRemote) {
                pendingRemote.forEach { pc?.addIceCandidate(it) }
                pendingRemote.clear()
            }
        }

        // --- получатель ---
        fun attachReceiver(dc: DataChannel) {
            channel = dc
            val m = message ?: return
            val target = MediaFiles.target(context, msgId, m.mediaType, MediaFiles.extOf(m.fileName))
            part = File(target.parentFile, "$msgId.part").also { it.parentFile?.mkdirs() }
            out = FileOutputStream(part)
            dc.registerObserver(object : DataChannel.Observer {
                override fun onBufferedAmountChange(p0: Long) {}
                override fun onStateChange() {}
                override fun onMessage(buffer: DataChannel.Buffer?) {
                    if (buffer == null || closed) return
                    val bytes = ByteArray(buffer.data.remaining())
                    buffer.data.get(bytes)
                    if (buffer.binary) {
                        runCatching { out?.write(bytes) }
                        received += bytes.size
                        val total = m.fileSize.coerceAtLeast(1)
                        val pct = (received * 100 / total).toInt().coerceIn(0, 99)
                        if (pct != lastPercent) { lastPercent = pct; setProgress(msgId, pct) }
                    } else if (String(bytes) == "DONE") {
                        scope.launch { finishReceive(target) }
                    }
                }
            })
        }

        private suspend fun finishReceive(target: File) {
            if (closed) return
            try {
                out?.flush(); out?.close(); out = null
                val p = part ?: return
                if (received < (message?.fileSize ?: 0L)) { fail(R.string.p2p_failed); return }
                if (target.exists()) target.delete()
                if (!p.renameTo(target)) { p.copyTo(target, overwrite = true); p.delete() }
                val current = dao.getMessageByRemoteId(msgId)
                if (current != null) dao.updateMessage(current.copy(mediaPath = target.absolutePath))
                ref.update("state", "ended")
                setProgress(msgId, null)
                close()
            } catch (e: Exception) {
                fail(R.string.p2p_failed)
            }
        }

        // --- отправитель ---
        fun attachSender(dc: DataChannel) {
            channel = dc
            dc.registerObserver(object : DataChannel.Observer {
                override fun onBufferedAmountChange(p0: Long) {}
                override fun onMessage(buffer: DataChannel.Buffer?) {}
                override fun onStateChange() {
                    if (dc.state() == DataChannel.State.OPEN) scope.launch(Dispatchers.IO) { stream(dc) }
                }
            })
        }

        private suspend fun stream(dc: DataChannel) {
            val file = serveFile ?: return
            try {
                file.inputStream().use { input ->
                    while (!closed) {
                        val buf = ByteArray(16_000)
                        val n = input.read(buf)
                        if (n <= 0) break
                        while (dc.bufferedAmount() > 4_000_000 && !closed) delay(10)
                        val data = if (n == buf.size) buf else buf.copyOf(n)
                        dc.send(DataChannel.Buffer(ByteBuffer.wrap(data), true))
                    }
                }
                var waited = 0
                while (dc.bufferedAmount() > 0 && waited < 60_000) { delay(50); waited += 50 }
                dc.send(DataChannel.Buffer(ByteBuffer.wrap("DONE".toByteArray()), false))
                delay(3_000)
            } catch (e: Exception) {
                // получатель отвалился — просто закрываем
            }
            close()
        }

        fun fail(res: Int) {
            if (closed) return
            toast(res)
            part?.delete()
            setProgress(msgId, null)
            runCatching { ref.update("state", "ended") }
            close()
        }

        fun close() {
            if (closed) return
            closed = true
            answerReg?.remove(); candReg?.remove()
            runCatching { out?.close() }
            runCatching { channel?.close() }
            runCatching { pc?.close() }
            setProgress(msgId, null)
            served.remove(ref.id)
        }
    }
}

private open class P2pSdp : SdpObserver {
    override fun onCreateSuccess(p0: SessionDescription?) {}
    override fun onSetSuccess() {}
    override fun onCreateFailure(p0: String?) {}
    override fun onSetFailure(p0: String?) {}
}

private val noConstraints = MediaConstraints()

private suspend fun PeerConnection.createOfferAwait(): SessionDescription = suspendCancellableCoroutine { c ->
    createOffer(object : P2pSdp() {
        override fun onCreateSuccess(p0: SessionDescription?) { if (p0 != null) c.resume(p0) }
        override fun onCreateFailure(p0: String?) { c.resumeWithException(IllegalStateException(p0)) }
    }, noConstraints)
}

private suspend fun PeerConnection.createAnswerAwait(): SessionDescription = suspendCancellableCoroutine { c ->
    createAnswer(object : P2pSdp() {
        override fun onCreateSuccess(p0: SessionDescription?) { if (p0 != null) c.resume(p0) }
        override fun onCreateFailure(p0: String?) { c.resumeWithException(IllegalStateException(p0)) }
    }, noConstraints)
}

private suspend fun PeerConnection.setLocalAwait(d: SessionDescription): Unit = suspendCancellableCoroutine { c ->
    setLocalDescription(object : P2pSdp() {
        override fun onSetSuccess() { c.resume(Unit) }
        override fun onSetFailure(p0: String?) { c.resumeWithException(IllegalStateException(p0)) }
    }, d)
}

private suspend fun PeerConnection.setRemoteAwait(d: SessionDescription): Unit = suspendCancellableCoroutine { c ->
    setRemoteDescription(object : P2pSdp() {
        override fun onSetSuccess() { c.resume(Unit) }
        override fun onSetFailure(p0: String?) { c.resumeWithException(IllegalStateException(p0)) }
    }, d)
}
