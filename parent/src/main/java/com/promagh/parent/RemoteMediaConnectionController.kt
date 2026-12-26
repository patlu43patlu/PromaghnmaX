package com.promagh.parent

import android.content.Context
import android.os.SystemClock
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.promagh.parent.livekit.RemoteTokenClient
import io.livekit.android.LiveKit
import io.livekit.android.events.RoomEvent
import io.livekit.android.events.collect
import io.livekit.android.room.Room
import io.livekit.android.room.datastream.incoming.ByteStreamReceiver
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

/**
 * Owns the Remote Media handshake and LiveKit connection attempt.
 * Rendering and gallery state remain owned by MainActivity through callbacks.
 */
internal class RemoteMediaConnectionController(
    private val context: Context,
    private val db: FirebaseFirestore,
    private val scope: CoroutineScope,
    private val isPageOpen: () -> Boolean,
    private val getConnectJob: () -> Job?,
    private val setConnectJob: (Job?) -> Unit,
    private val stopSearchAnimation: () -> Unit,
    private val getRoom: () -> Room?,
    private val setRoom: (Room?) -> Unit,
    private val cancelGalleryEventJob: () -> Unit,
    private val setGalleryEventJob: (Job?) -> Unit,
    private val childName: () -> String,
    private val renderSearchPage: (Boolean, String) -> Unit,
    private val disconnectBarrier: () -> CompletableDeferred<Unit>?,
    private val setDisconnectBarrier: (CompletableDeferred<Unit>?) -> Unit,
    private val preferredServerSlot: () -> Int,
    private val receiveGalleryFile: suspend (ByteStreamReceiver) -> Unit,
    private val handleGalleryResponse: (ByteArray) -> Unit,
    private val recordDiagnostic: (String, String) -> Unit,
    private val updateSearchMessage: (String) -> Unit,
    private val setPendingCode: (String?) -> Unit,
    private val showOptions: () -> Unit,
    private val watchStatus: (String) -> Unit,
    private val closeSession: (Boolean) -> Unit
) {
    fun start(code: String) {
        if (!isPageOpen()) return
        getConnectJob()?.cancel()
        stopSearchAnimation()
        getRoom()?.let { room ->
            try { room.disconnect() } catch (_: Exception) { }
            try { room.release() } catch (_: Exception) { }
        }
        setRoom(null)
        cancelGalleryEventJob()
        setGalleryEventJob(null)

        val searchStartedAt = SystemClock.elapsedRealtime()
        val deviceName = childName().trim().ifBlank { "nmaX" }
        renderSearchPage(true, "Menyiapkan koneksi aman ke $deviceName…")
        setConnectJob(scope.launch {
            var candidate: Room? = null
            var childListener: ListenerRegistration? = null
            try {
                withTimeout(20_000L) {
                    disconnectBarrier()?.await()
                    val document = db.collection("pairingCodes").document(code)
                    val pairing = document.get(com.google.firebase.firestore.Source.SERVER).await()
                    if (!pairing.exists() || pairing.getString("status") != "connected") {
                        throw IllegalStateException("nmaX tidak sedang terhubung. Pastikan perangkat anak online.")
                    }

                    val previousStatusAt = pairing.getTimestamp("remoteMediaStatusAt")
                    val previousCommandAt = pairing.getTimestamp("remoteMediaCommandAt")
                    val childReady = CompletableDeferred<String>()
                    var activeCommandAt: Timestamp? = null
                    var commandWriteConfirmed = false
                    var latestCommandSnapshot: DocumentSnapshot? = null

                    fun acceptChildSnapshot(snapshot: DocumentSnapshot) {
                        val expectedCommandAt = activeCommandAt ?: return
                        if (snapshot.getString("remoteMediaCommand") != "connect") return
                        val commandAt = snapshot.getTimestamp("remoteMediaCommandAt") ?: return
                        if (commandAt != expectedCommandAt) return
                        val statusAt = snapshot.getTimestamp("remoteMediaStatusAt") ?: return
                        if (statusAt <= commandAt) return
                        if (previousStatusAt != null && statusAt <= previousStatusAt) return
                        val status = snapshot.getString("remoteMediaStatus").orEmpty()
                        val message = snapshot.getString("remoteMediaStatusMessage").orEmpty()
                        when (status) {
                            "connected" -> childReady.complete(message.ifBlank { "nmaX siap menerima media." })
                            "error" -> childReady.completeExceptionally(
                                IllegalStateException(message.ifBlank { "nmaX gagal menyiapkan Remote Media." })
                            )
                        }
                    }

                    childListener = document.addSnapshotListener { snapshot, error ->
                        if (error != null) {
                            childReady.completeExceptionally(error)
                        } else if (snapshot != null && snapshot.exists()) {
                            latestCommandSnapshot = snapshot
                            val observedCommandAt = snapshot.getTimestamp("remoteMediaCommandAt")
                            if (commandWriteConfirmed &&
                                snapshot.getString("remoteMediaCommand") == "connect" &&
                                observedCommandAt != null && observedCommandAt != previousCommandAt) {
                                activeCommandAt = observedCommandAt
                            }
                            acceptChildSnapshot(snapshot)
                        }
                    }

                    document.update(
                        mapOf(
                            "remoteMediaCommand" to "connect",
                            "remoteMediaCommandAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                    commandWriteConfirmed = true
                    latestCommandSnapshot?.let { snapshot ->
                        val observedCommandAt = snapshot.getTimestamp("remoteMediaCommandAt")
                        if (snapshot.getString("remoteMediaCommand") == "connect" &&
                            observedCommandAt != null && observedCommandAt != previousCommandAt) {
                            activeCommandAt = observedCommandAt
                        }
                        acceptChildSnapshot(snapshot)
                    }
                    withTimeout(10_000L) {
                        while (activeCommandAt == null) delay(50L)
                    }

                    updateSearchMessage("Menunggu $deviceName menyiapkan jalur media…")
                    val connected = RemoteTokenClient.connectWithFailover(
                        code, "parent", "media", preferredServerSlot(), maxAttempts = 3
                    ) { session ->
                        val room = LiveKit.create(context)
                        try {
                            withTimeout(25_000L) {
                                room.connect(session.serverUrl, session.participantToken)
                            }
                            room
                        } catch (error: Throwable) {
                            try { room.disconnect() } catch (_: Exception) { }
                            try { room.release() } catch (_: Exception) { }
                            throw error
                        }
                    }
                    candidate = connected
                    setRoom(connected)
                    connected.registerByteStreamHandler("promagh-gallery-file") { reader, _ ->
                        scope.launch(Dispatchers.IO) { receiveGalleryFile(reader) }
                    }
                    connected.registerByteStreamHandler("promagh-gallery-control-response") { reader, _ ->
                        scope.launch(Dispatchers.IO) {
                            try {
                                val output = java.io.ByteArrayOutputStream()
                                reader.flow.collect { chunk -> output.write(chunk) }
                                val payload = output.toByteArray()
                                withContext(Dispatchers.Main) {
                                    if (payload.isNotEmpty()) handleGalleryResponse(payload)
                                }
                            } catch (error: Throwable) {
                                if (error is CancellationException) throw error
                                withContext(Dispatchers.Main) {
                                    recordDiagnostic(
                                        "GALLERY_RESPONSE_STREAM_FAILED",
                                        "type=${error.javaClass.simpleName}; message=${error.localizedMessage}"
                                    )
                                }
                            }
                        }
                    }
                    cancelGalleryEventJob()
                    setGalleryEventJob(scope.launch {
                        connected.events.collect { event ->
                            if (event is RoomEvent.DataReceived) {
                                val topic = event.topic ?: "<null>"
                                recordDiagnostic(
                                    "GALLERY_LIVEKIT_DATA_RECEIVED",
                                    "topic=$topic; bytes=${event.data.size}; senderIdentity=${event.participant?.identity ?: "<unknown>"}; localIdentity=${connected.localParticipant.identity}; eventRoom=${event.room.hashCode()}; activeRoom=${getRoom()?.hashCode()}"
                                )
                                if (event.topic == "promagh-gallery-control") {
                                    val raw = try {
                                        org.json.JSONObject(event.data.toString(Charsets.UTF_8))
                                    } catch (_: Exception) {
                                        org.json.JSONObject()
                                    }
                                    recordDiagnostic(
                                        "GALLERY_LIVEKIT_CONTROL_DECODED",
                                        "action=${raw.optString("action")}; kind=${raw.optString("kind")}; requestId=${raw.optString("requestId")}; bytes=${event.data.size}"
                                    )
                                    handleGalleryResponse(event.data)
                                } else {
                                    recordDiagnostic(
                                        "GALLERY_LIVEKIT_DATA_IGNORED_TOPIC",
                                        "topic=$topic; bytes=${event.data.size}"
                                    )
                                }
                            }
                        }
                    })

                    updateSearchMessage("$deviceName sedang menyelesaikan koneksi…")
                    withTimeout(15_000L) { childReady.await() }
                    if (!isPageOpen()) throw CancellationException("Remote Media ditutup.")
                    updateSearchMessage("Koneksi berhasil. Menyiapkan menu media…")
                    val remainingAnimation = 5_000L - (SystemClock.elapsedRealtime() - searchStartedAt)
                    if (remainingAnimation > 0L) delay(remainingAnimation)
                    if (!isPageOpen()) throw CancellationException("Remote Media ditutup.")
                    stopSearchAnimation()
                    setPendingCode(code)
                    showOptions()
                    watchStatus(code)
                }
            } catch (error: Throwable) {
                if (error is CancellationException && error !is TimeoutCancellationException) {
                    try { candidate?.disconnect() } catch (_: Exception) { }
                    try { candidate?.release() } catch (_: Exception) { }
                    if (getRoom() === candidate) setRoom(null)
                    throw error
                }
                try { candidate?.disconnect() } catch (_: Exception) { }
                try { candidate?.release() } catch (_: Exception) { }
                if (getRoom() === candidate) setRoom(null)
                setConnectJob(null)
                closeSession(false)
                val disconnectBarrier = CompletableDeferred<Unit>()
                setDisconnectBarrier(disconnectBarrier)
                scope.launch {
                    try {
                        db.collection("pairingCodes").document(code).update(
                            mapOf(
                                "remoteMediaCommand" to "disconnect",
                                "remoteMediaCommandAt" to FieldValue.serverTimestamp()
                            )
                        ).await()
                        disconnectBarrier.complete(Unit)
                    } catch (cleanupError: Throwable) {
                        disconnectBarrier.completeExceptionally(cleanupError)
                    }
                }
                setPendingCode(code)
                if (isPageOpen()) {
                    val detail = error.message?.takeIf { it.isNotBlank() }
                        ?: "Periksa koneksi internet nmaX dan Promagh, lalu coba lagi."
                    renderSearchPage(false, "Koneksi gagal: $detail")
                }
            } finally {
                childListener?.remove()
            }
        })
    }
}
