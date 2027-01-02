package com.promagh.parent.livekit

import android.content.Context
import io.livekit.android.renderer.TextureViewRenderer
import io.livekit.android.room.Room
import io.livekit.android.room.track.VideoTrack
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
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
            val firstSlot = preferredServerSlot().takeIf { it in 1..15 } ?: 1
            var nextSlot = firstSlot
            val deadline = android.os.SystemClock.elapsedRealtime() + CAMERA_SEARCH_WINDOW_MS
            try {
                if (feature == "camera") onConnectionStarted()
                var selectedServerSlot = 0
                var connected: Room? = null

                if (feature == "camera") {
                    // Search continuously in numeric order, wrapping 15 -> 1.
                    // The 20-second deadline covers token request, Parent join,
                    // START command, and waiting for the Child to join.
                    while (connected == null) {
                        val remaining = deadline - android.os.SystemClock.elapsedRealtime()
                        if (remaining <= 0L) break
                        val slot = nextSlot
                        nextSlot = if (slot == 15) 1 else slot + 1

                        try {
                            val candidate = withTimeoutOrNull(remaining) {
                                val room = RemoteTokenClient.connectWithFailover(
                                    pairingCode = pairingCode,
                                    role = "parent",
                                    feature = feature,
                                    preferredServerSlot = slot,
                                    maxAttempts = 1,
                                    serverSlotStart = slot,
                                    serverSlotEnd = slot
                                ) { session ->
                                    connectRoom(pairingCode, session, feature, renderer, slot)
                                }
                                val command = RemoteSessionStartCommand.create(feature)
                                command["remoteCameraServerSlot"] = slot
                                sendStartCommand(pairingCode, command)
                                val childJoined = withTimeoutOrNull(
                                    minOf(CAMERA_CHILD_RESPONSE_TIMEOUT_MS,
                                        (deadline - android.os.SystemClock.elapsedRealtime()).coerceAtLeast(1L))
                                ) {
                                    awaitChildParticipant(room)
                                    true
                                } == true
                                if (childJoined) room else {
                                    disconnectRoom(room)
                                    null
                                }
                            }
                            if (candidate != null) {
                                connected = candidate
                                selectedServerSlot = slot
                                onBatchExhausted(nextSlot)
                                break
                            }
                        } catch (cancelled: CancellationException) {
                            if (!kotlinx.coroutines.currentCoroutineContext().isActive) throw cancelled
                            // A slot-specific timeout/failure is local to this attempt.
                        } catch (error: IllegalArgumentException) {
                            throw error
                        } catch (_: Exception) {
                            // Continue with the next slot; never let one bad endpoint
                            // consume the entire search window.
                        }
                        if (connected == null) delay(150L)
                    }
                    if (connected == null) {
                        onBatchExhausted(nextSlot)
                        throw IllegalStateException(
                            "Pencarian server selama 20 detik belum menemukan server aktif. " +
                                "Tekan Coba Lagi untuk melanjutkan dari Server $nextSlot."
                        )
                    }
                }

                val room = if (feature == "camera") {
                    connected!!
                } else {
                    RemoteTokenClient.connectWithFailover(
                        pairingCode = pairingCode,
                        role = "parent",
                        feature = feature,
                        preferredServerSlot = preferredServerSlot()
                    ) { session ->
                        selectedServerSlot = session.serverSlot
                        connectRoom(pairingCode, session, feature, renderer, selectedServerSlot)
                    }.also {
                        sendStartCommand(pairingCode, RemoteSessionStartCommand.create(feature))
                    }
                }

                val publishedVideo = subscribePublishedTracks(room)
                if (publishedVideo != null) {
                    onVideoTrack(publishedVideo, renderer)
                } else {
                    onWaiting(feature, selectedServerSlot)
                }
            } catch (error: Throwable) {
                if (error is CancellationException) return@launch
                onFailure(feature, error)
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
        const val CAMERA_CHILD_RESPONSE_TIMEOUT_MS = 10_000L
        const val CAMERA_SEARCH_WINDOW_MS = 20_000L
        const val CHILD_PARTICIPANT_POLL_MS = 250L
        const val SERVER_MEMORY = "camera_server_memory"
        const val KEY_SLOT = "slot"
        const val KEY_SAVED_AT = "saved_at"
        const val SERVER_MEMORY_MS = 6 * 60 * 60 * 1000L
    }

}
