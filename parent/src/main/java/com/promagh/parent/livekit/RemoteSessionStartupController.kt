package com.promagh.parent.livekit

import android.content.Context
import io.livekit.android.renderer.TextureViewRenderer
import io.livekit.android.room.Room
import io.livekit.android.room.track.VideoTrack
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.isActive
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
    private val onCameraSessionStarted: (String, Long) -> Unit,
    private val sendStartCommand: suspend (String, MutableMap<String, Any>) -> Unit,
    private val awaitChildConnectionStatus: suspend (String, String, Int, () -> Long) -> String?,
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
                var lastCameraAttemptError: Throwable? = null

                if (feature == "camera") {
                    // Fetch the latest health snapshot briefly. Known unusable slots
                    // are skipped; unknown slots remain eligible for an actual test.
                    val initialRemaining = deadline - android.os.SystemClock.elapsedRealtime()
                    val knownUnavailableSlots = if (initialRemaining > 0L) {
                        try {
                            withTimeoutOrNull(minOf(SERVER_STATUS_LOOKUP_TIMEOUT_MS, initialRemaining)) {
                                RemoteTokenClient.getServerStatuses(timeoutMs = minOf(SERVER_STATUS_LOOKUP_TIMEOUT_MS, initialRemaining))
                                    .filter { it.status.lowercase() in SKIPPABLE_SERVER_STATUSES }
                                    .map { it.slot }
                                    .toSet()
                            }.orEmpty()
                        } catch (cancelled: CancellationException) {
                            if (!kotlinx.coroutines.currentCoroutineContext().isActive) throw cancelled
                            emptySet()
                        } catch (_: Exception) {
                            // If health lookup is unavailable, the Worker still rejects
                            // unusable exact slots and the normal failover loop continues.
                            emptySet()
                        }
                    } else emptySet()

                    // One shared 20-second deadline covers status lookup, token request,
                    // Parent room connection, START delivery, and Child acknowledgement.
                    var inspectedSlots = 0
                    var connectedSession: RemoteTokenClient.Session? = null
                    while (connected == null && inspectedSlots < 15) {
                        val remaining = deadline - android.os.SystemClock.elapsedRealtime()
                        if (remaining <= 0L) break
                        val slot = nextSlot
                        nextSlot = if (slot == 15) 1 else slot + 1
                        inspectedSlots++
                        if (slot in knownUnavailableSlots) continue

                        connectedSession = null
                        val candidate = try {
                            withTimeoutOrNull(remaining) {
                                RemoteTokenClient.connectWithFailover(
                                    pairingCode = pairingCode,
                                    role = "parent",
                                    feature = feature,
                                    preferredServerSlot = slot,
                                    maxAttempts = 1,
                                    attemptTimeoutMs = remaining,
                                    serverSlotStart = slot,
                                    serverSlotEnd = slot
                                ) { session ->
                                    connectedSession = session
                                    connectRoom(pairingCode, session, feature, renderer, slot)
                                }
                            }
                        } catch (cancelled: CancellationException) {
                            if (!kotlinx.coroutines.currentCoroutineContext().isActive) throw cancelled
                            null
                        } catch (_: Exception) {
                            null
                        }

                        if (candidate == null) {
                            delay(150L)
                            continue
                        }

                        selectedServerSlot = slot
                        onBatchExhausted(nextSlot)
                        try {
                            val command = RemoteSessionStartCommand.create(feature)
                            command["remoteCameraServerSlot"] = slot
                            val sessionId = command["remoteCameraSessionId"] as? String
                                ?: throw IllegalStateException("Identitas sesi kamera tidak tersedia.")
                            val sessionClock = connectedSession
                                ?: throw IllegalStateException("Referensi waktu Worker tidak tersedia.")
                            val sessionServerNowMs = sessionClock.estimatedServerNowMs()
                            if (sessionServerNowMs <= 0L) {
                                throw IllegalStateException("Worker tidak mengirim waktu server yang valid.")
                            }
                            command["remoteCameraSessionStartedAt"] =
                                com.google.firebase.Timestamp(java.util.Date(sessionServerNowMs))
                            val sessionStartedAt = (command["remoteCameraSessionStartedAt"] as? com.google.firebase.Timestamp)
                                ?.toDate()?.time
                                ?: throw IllegalStateException("Waktu mulai sesi kamera tidak tersedia.")
                            val remainingForChild = deadline - android.os.SystemClock.elapsedRealtime()
                            if (remainingForChild <= 0L) {
                                disconnectRoom(candidate)
                                break
                            }
                            val acknowledgementWindowMs = minOf(CAMERA_CHILD_RESPONSE_TIMEOUT_MS, remainingForChild)
                            command["remoteCameraCommandExpiresAt"] =
                                com.google.firebase.Timestamp(
                                    java.util.Date(sessionServerNowMs + acknowledgementWindowMs)
                                )
                            val childStatus = withTimeoutOrNull(acknowledgementWindowMs) {
                                sendStartCommand(pairingCode, command)
                                awaitChildConnectionStatus(pairingCode, sessionId, slot, sessionClock::estimatedServerNowMs)
                            }
                            if (childStatus == "ready") {
                                connected = candidate
                                // Start the Parent warning timer only after nmaX confirms
                                // this exact session is ready. Its shared timestamp still
                                // preserves the original START time.
                                onCameraSessionStarted(sessionId, sessionStartedAt)
                            } else {
                                lastCameraAttemptError = if (childStatus == "failed") {
                                    IllegalStateException("nmaX gagal bergabung ke Server $slot.")
                                } else {
                                    IllegalStateException("nmaX tidak memberikan konfirmasi dalam 10 detik pada Server $slot.")
                                }
                                disconnectRoom(candidate)
                            }
                        } catch (cancelled: CancellationException) {
                            disconnectRoom(candidate)
                            throw cancelled
                        } catch (error: Throwable) {
                            disconnectRoom(candidate)
                            lastCameraAttemptError = error
                        }
                    }
                    if (connected == null) {
                        // Exhausting all 15 slots early does not end the search window.
                        // Keep the UI in its searching state until the shared 20-second
                        // deadline, then expose Coba Lagi through the normal failure path.
                        val remainingSearchWindow = deadline - android.os.SystemClock.elapsedRealtime()
                        if (remainingSearchWindow > 0L) delay(remainingSearchWindow)
                        onBatchExhausted(nextSlot)
                        val failureMessage = if (lastCameraAttemptError != null) {
                            "Server yang ditemukan belum berhasil menghubungkan nmaX. " +
                                "Tekan Coba Lagi untuk melanjutkan dari Server $nextSlot."
                        } else {
                            "Pencarian server selama 20 detik belum menemukan server aktif. " +
                                "Tekan Coba Lagi untuk melanjutkan dari Server $nextSlot."
                        }
                        throw IllegalStateException(failureMessage, lastCameraAttemptError)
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

    private companion object {
        const val CAMERA_CHILD_RESPONSE_TIMEOUT_MS = 10_000L
        const val CAMERA_SEARCH_WINDOW_MS = 20_000L
        const val SERVER_STATUS_LOOKUP_TIMEOUT_MS = 5_000L
        val SKIPPABLE_SERVER_STATUSES = setOf(
            "quota_exhausted",
            "invalid_credentials",
            "dead",
            "inactive",
            "not_configured",
            "unavailable"
        )
    }

}
