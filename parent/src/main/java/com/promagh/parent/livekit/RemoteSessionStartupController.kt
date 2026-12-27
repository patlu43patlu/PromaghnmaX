package com.promagh.parent.livekit

import io.livekit.android.renderer.TextureViewRenderer
import io.livekit.android.room.Room
import io.livekit.android.room.track.VideoTrack
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout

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
                // Camera retries always align to fixed groups: 1–3, 4–6, 7–9,
                // 10–12, and 13–15. A preferred slot inside a group must never
                // shift that group's boundaries (for example, slot 2 still means 1–3).
                batchStart = if (feature == "camera") {
                    val preferred = preferredServerSlot().coerceIn(1, 15)
                    ((preferred - 1) / 3) * 3 + 1
                } else {
                    1
                }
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

                    if (feature == "camera") {
                        // First prove that Parent can connect to this exact LiveKit slot.
                        // A failed slot must never receive a Child START command.
                        var candidateRoom: Room? = null
                        try {
                            withTimeout(CAMERA_SLOT_CONNECT_TIMEOUT_MS) {
                                candidateRoom = connectRoom(
                                    pairingCode, session, feature, renderer, selectedServerSlot
                                )
                            }

                            // Only the first slot that accepts Parent's connection is
                            // selected. Promagh then tells nmaX to follow that exact slot.
                            startCommand["remoteCameraServerSlot"] = selectedServerSlot
                            sendStartCommand(pairingCode, startCommand)

                            withTimeout(CAMERA_CHILD_RESPONSE_TIMEOUT_MS) {
                                awaitChildParticipant(candidateRoom!!)
                            }
                        } catch (error: Throwable) {
                            candidateRoom?.let(disconnectRoom)
                            throw error
                        }
                        candidateRoom ?: throw IllegalStateException(
                            "Promagh gagal menyiapkan room pada Server $selectedServerSlot."
                        )
                    } else {
                        connectRoom(pairingCode, session, feature, renderer, selectedServerSlot)
                    }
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
                    val nextBatch = batchStart + 3
                    onBatchExhausted(nextBatch)
                    val message = if (nextBatch <= 15) {
                        val nextEnd = minOf(nextBatch + 2, 15)
                        "Server $batchStart–$batchEnd tidak berhasil. Tekan Coba Lagi untuk melanjutkan ke Server $nextBatch–$nextEnd."
                    } else {
                        "Semua 15 server LiveKit telah dicoba dan tidak ada yang dapat digunakan."
                    }
                    onFailure(feature, IllegalStateException(message, error))
                } else {
                    onFailure(feature, error)
                }
            }
        }

    private suspend fun awaitChildParticipant(room: Room) {
        while (true) {
            val childJoined = room.remoteParticipants.values.any { participant ->
                participant.identity?.value?.startsWith("child-") == true
            }
            if (childJoined) return
            delay(CHILD_PARTICIPANT_POLL_MS)
        }
    }

    private companion object {
        const val CAMERA_SLOT_CONNECT_TIMEOUT_MS = 10_000L
        const val CAMERA_CHILD_RESPONSE_TIMEOUT_MS = 10_000L
        const val CHILD_PARTICIPANT_POLL_MS = 250L
    }

}
