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
 * Coordinates Child-led server selection and the Parent join to the exact reported room.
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
            var selectedServerSlot = 0
            try {
                if (feature == "camera") {
                    onConnectionStarted()
                    // Promagh only tells nmaX which three-slot batch to test.
                    // nmaX chooses the actual server by completing a real LiveKit join.
                    batchStart = preferredServerSlot().coerceIn(1, 15)
                    batchEnd = minOf(batchStart + 2, 15)
                    val sessionId = java.util.UUID.randomUUID().toString()
                    val startCommand = RemoteSessionStartCommand.create(feature).apply {
                        put("remoteCameraServerSlot", batchStart)
                        put("remoteCameraSessionId", sessionId)
                    }
                    sendStartCommand(pairingCode, startCommand)

                    val childReport = awaitChildCameraReady(
                        pairingCode = pairingCode,
                        sessionId = sessionId,
                        batchStart = batchStart,
                        batchEnd = batchEnd
                    )
                    selectedServerSlot = childReport.serverSlot

                    // Only after nmaX reports its real connected room does Promagh
                    // request a Parent token for that exact server and room.
                    val parentSession = RemoteTokenClient.request(
                        pairingCode = pairingCode,
                        role = "parent",
                        feature = feature,
                        preferredServerSlot = childReport.serverSlot,
                        serverSlotStart = childReport.serverSlot,
                        serverSlotEnd = childReport.serverSlot
                    )
                    if (parentSession.serverSlot != childReport.serverSlot ||
                        parentSession.room != childReport.roomName) {
                        throw IllegalStateException(
                            "Server atau room Promagh tidak sama dengan laporan nmaX."
                        )
                    }
                    val room = connectRoom(
                        pairingCode,
                        parentSession,
                        feature,
                        renderer,
                        childReport.serverSlot
                    )
                    finishStartup(room, feature, selectedServerSlot, renderer)
                } else {
                    val startCommand = RemoteSessionStartCommand.create(feature)
                    val room = RemoteTokenClient.connectWithFailover(
                        pairingCode = pairingCode,
                        role = "parent",
                        feature = feature,
                        preferredServerSlot = preferredServerSlot(),
                        maxAttempts = Int.MAX_VALUE,
                        serverSlotStart = 1,
                        serverSlotEnd = 15
                    ) { session ->
                        selectedServerSlot = session.serverSlot
                        connectRoom(pairingCode, session, feature, renderer, selectedServerSlot)
                    }
                    sendStartCommand(pairingCode, startCommand)
                    finishStartup(room, feature, selectedServerSlot, renderer)
                }
            } catch (error: Throwable) {
                if (error is CancellationException) return@launch
                if (feature == "camera" &&
                    error.localizedMessage.orEmpty().contains("livekit_batch_exhausted")) {
                    val nextBatch = if (batchStart + 3 > 15) 1 else batchStart + 3
                    onBatchExhausted(nextBatch)
                    val nextEnd = minOf(nextBatch + 2, 15)
                    onFailure(
                        feature,
                        IllegalStateException(
                            "nmaX belum menemukan server yang berhasil pada kelompok $batchStart–$batchEnd. Tekan Coba lagi untuk melanjutkan ke Server $nextBatch–$nextEnd.",
                            error
                        )
                    )
                } else {
                    onFailure(feature, error)
                }
            }
        }

    private fun finishStartup(
        room: Room,
        feature: String,
        selectedServerSlot: Int,
        renderer: TextureViewRenderer
    ) {
        // Final publication sweep covers a track event racing with startup.
        val publishedVideo = subscribePublishedTracks(room)
        if (publishedVideo != null) {
            onVideoTrack(publishedVideo, renderer)
        } else {
            onWaiting(feature, selectedServerSlot)
        }
    }

    private data class ChildCameraReport(
        val serverSlot: Int,
        val roomName: String
    )

    private suspend fun awaitChildCameraReady(
        pairingCode: String,
        sessionId: String,
        batchStart: Int,
        batchEnd: Int
    ): ChildCameraReport {
        val report = withTimeoutOrNull(CHILD_CAMERA_READY_WAIT_MS) {
            suspendCancellableCoroutine<ChildCameraReport?> { continuation ->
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
                        val reportedRoom = snapshot.getString("remoteCameraConnectionRoom").orEmpty()
                        val status = snapshot.getString("remoteCameraConnectionStatus")
                        if (reportedSession != sessionId || !continuation.isActive) return@addSnapshotListener

                        when (status) {
                            "ready" -> {
                                if (reportedSlot in batchStart..batchEnd && reportedRoom.isNotBlank()) {
                                    continuation.resume(ChildCameraReport(reportedSlot, reportedRoom))
                                } else {
                                    continuation.resumeWithException(
                                        IllegalStateException("Laporan server atau room dari nmaX tidak valid.")
                                    )
                                }
                            }
                            "failed" -> continuation.resume(null)
                        }
                    }
                continuation.invokeOnCancellation { registration.remove() }
            }
        }
        return report ?: throw IllegalStateException(
            "livekit_batch_exhausted: nmaX tidak berhasil mengaktifkan kamera pada Server $batchStart–$batchEnd."
        )
    }

    private companion object {
        const val CHILD_CAMERA_READY_WAIT_MS = 35_000L
    }

}
