package com.promagh.parent.livekit

import io.livekit.android.renderer.TextureViewRenderer
import io.livekit.android.room.Room
import io.livekit.android.room.track.VideoTrack
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Coordinates the complete Parent startup handoff: token failover, Child command,
 * LiveKit room connection, and the post-connect publication safety sweep.
 */
internal class RemoteSessionStartupController(
    private val scope: CoroutineScope,
    private val preferredServerSlot: () -> Int,
    private val onConnectionStarted: () -> Unit,
    private val sendStartCommand: suspend (String, MutableMap<String, Any>) -> Unit,
    private val connectRoom: suspend (
        String,
        RemoteTokenClient.Session,
        String,
        TextureViewRenderer,
        Int
    ) -> Room,
    private val disconnectRoom: (Room) -> Unit,
    private val subscribePublishedTracks: (Room) -> VideoTrack?,
    private val onVideoTrack: (VideoTrack, TextureViewRenderer) -> Unit,
    private val onWaiting: (String, Int) -> Unit,
    private val onFailure: (String, Throwable) -> Unit,
    private val onBatchExhausted: (Int) -> Unit
) {
    fun start(pairingCode: String, feature: String, renderer: TextureViewRenderer): Job =
        scope.launch {
            var batchStart = 1
            var batchEnd = 3
            try {
                if (feature == "camera") onConnectionStarted()
                var selectedServerSlot = 0
                batchStart = if (feature == "camera") preferredServerSlot().coerceIn(1, 15) else 1
                batchEnd = if (feature == "camera") minOf(batchStart + 2, 15) else 15
                val startCommand = RemoteSessionStartCommand.create(feature)
                val room = RemoteTokenClient.connectWithFailover(
                    pairingCode = pairingCode,
                    role = "parent",
                    feature = feature,
                    preferredServerSlot = if (feature == "camera") batchStart else preferredServerSlot(),
                    maxAttempts = if (feature == "camera") 3 else Int.MAX_VALUE,
                    initialExcludedServerSlots = if (feature == "camera") (1 until batchStart).toList() else emptyList(),
                    serverSlotStart = if (feature == "camera") batchStart else 1,
                    serverSlotEnd = batchEnd
                ) { session ->
                    selectedServerSlot = session.serverSlot

                    // Start nmaX before Parent joins. A successful Parent Room.connect()
                    // alone is not proof that the Child can join this server: LiveKit
                    // may still answer RoomService APIs after its participant-minute
                    // allowance has been exhausted.
                    if (feature == "camera") {
                        val sessionId = java.util.UUID.randomUUID().toString()
                        startCommand["remoteCameraServerSlot"] = selectedServerSlot
                        startCommand["remoteCameraSessionId"] = sessionId
                        sendStartCommand(pairingCode, startCommand)
                        awaitChildCameraReady(
                            pairingCode = pairingCode,
                            sessionId = sessionId,
                            serverSlot = selectedServerSlot,
                            roomName = session.room
                        )
                    }

                    connectRoom(pairingCode, session, feature, renderer, selectedServerSlot)
                }

                // Screen mirroring keeps its existing start ordering.
                if (feature != "camera") {
                    sendStartCommand(pairingCode, startCommand)
                }

                // Final publication sweep covers a track event racing with startup.
                val publishedVideo = subscribePublishedTracks(room)
                if (publishedVideo != null) {
                    onVideoTrack(publishedVideo, renderer)
                } else {
                    onWaiting(feature, selectedServerSlot)
                }
            } catch (error: Throwable) {
                if (error is CancellationException) return@launch
                if (feature == "camera" && error.localizedMessage.orEmpty().contains("livekit_batch_exhausted")) {
                    val nextBatch = if (batchStart + 3 > 15) 1 else batchStart + 3
                    onBatchExhausted(nextBatch)
                    val nextEnd = minOf(nextBatch + 2, 15)
                    onFailure(
                        feature,
                        IllegalStateException(
                            "Server $batchStart–$batchEnd tidak berhasil. Tekan Coba lagi untuk melanjutkan ke Server $nextBatch–$nextEnd.",
                            error
                        )
                    )
                } else {
                    onFailure(feature, error)
                }
            }
        }

    private suspend fun awaitChildCameraReady(
        pairingCode: String,
        sessionId: String,
        serverSlot: Int,
        roomName: String
    ) {
        val ready = withTimeoutOrNull(CHILD_CAMERA_READY_WAIT_MS) {
            suspendCancellableCoroutine<Boolean> { continuation ->
                val registration = FirebaseFirestore.getInstance()
                    .collection("pairingCodes")
                    .document(pairingCode)
                    .addSnapshotListener { snapshot, error ->
                        if (error != null) {
                            if (continuation.isActive) continuation.resumeWithException(error)
                            return@addSnapshotListener
                        }
                        if (snapshot == null || !snapshot.exists()) return@addSnapshotListener
                        val reportedSession = snapshot.getString("remoteCameraConnectionSessionId")
                        val reportedSlot = snapshot.getLong("remoteCameraConnectionServerSlot")?.toInt() ?: 0
                        val reportedRoom = snapshot.getString("remoteCameraConnectionRoom")
                        val status = snapshot.getString("remoteCameraConnectionStatus")
                        if (reportedSession == sessionId && reportedSlot == serverSlot) {
                            when (status) {
                                "ready" -> if (reportedRoom == roomName && continuation.isActive) {
                                    continuation.resume(true)
                                }
                                "failed" -> if (continuation.isActive) continuation.resume(false)
                            }
                        }
                    }
                continuation.invokeOnCancellation { registration.remove() }
            }
        }
        if (ready != true) {
            throw IllegalStateException(
                "nmaX belum mengonfirmasi kamera aktif pada Server $serverSlot dan room yang sama. Mencoba server berikutnya."
            )
        }
    }

    private companion object {
        const val CHILD_CAMERA_READY_WAIT_MS = 35_000L
    }

}
