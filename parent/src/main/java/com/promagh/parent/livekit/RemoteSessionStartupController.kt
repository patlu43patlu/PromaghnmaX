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
            var batchStart = 1
            var batchEnd = 3
            val memory = renderer.context.getSharedPreferences(SERVER_MEMORY, Context.MODE_PRIVATE)
            try {
                if (feature == "camera") onConnectionStarted()
                var selectedServerSlot = 0
                // The camera server that worked last is tried first for a few hours,
                // so an exhausted earlier server does not delay every session.
                val remembered = if (
                    feature == "camera" &&
                    System.currentTimeMillis() - memory.getLong(KEY_SAVED_AT, 0L) < SERVER_MEMORY_MS
                ) {
                    memory.getInt(KEY_SLOT, 0).takeIf { it in 1..15 }
                } else {
                    null
                }
                val preferred = preferredServerSlot().coerceIn(1, 15)
                // Without a remembered server, ask the Worker which slots are active.
                val active = if (feature == "camera" && remembered == null) {
                    activeSlots(fromSlot = groupStart(preferred))
                } else {
                    emptyList()
                }
                // Camera retries align to fixed groups: 1–3, 4–6, 7–9, 10–12, and 13–15.
                val order: List<Int> = when {
                    remembered != null -> {
                        val first = groupStart(remembered)
                        listOf(remembered) + (first..first + 2).filter { it != remembered }
                    }
                    active.isNotEmpty() -> active.take(3)
                    else -> {
                        val first = groupStart(preferred)
                        (first..first + 2).toList()
                    }
                }
                batchStart = if (feature == "camera") groupStart(order.maxOf { it }) else 1
                batchEnd = if (feature == "camera") batchStart + 2 else 15
                val room: Room
                if (feature == "camera") {
                    var connected: Room? = null
                    // One slot at a time: Parent joins, sends START, then waits for
                    // the Child. Any of those failing moves on to the next slot.
                    for (slot in order) {
                        val candidate = try {
                            RemoteTokenClient.connectWithFailover(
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
                        } catch (error: IllegalStateException) {
                            // CancellationException is also an IllegalStateException;
                            // it lacks this marker and is therefore rethrown.
                            if (!error.message.orEmpty().contains("livekit_batch_exhausted")) throw error
                            continue
                        }
                        val command = RemoteSessionStartCommand.create(feature)
                        command["remoteCameraServerSlot"] = slot
                        sendStartCommand(pairingCode, command)
                        // withTimeoutOrNull, not withTimeout: a TimeoutCancellationException
                        // would be swallowed as a normal cancellation below.
                        val joined = withTimeoutOrNull(CAMERA_CHILD_RESPONSE_TIMEOUT_MS) {
                            awaitChildParticipant(candidate)
                            true
                        } == true
                        if (joined) {
                            connected = candidate
                            selectedServerSlot = slot
                            memory.edit()
                                .putInt(KEY_SLOT, slot)
                                .putLong(KEY_SAVED_AT, System.currentTimeMillis())
                                .apply()
                            break
                        }
                        disconnectRoom(candidate)
                    }
                    room = connected ?: throw IllegalStateException("livekit_batch_exhausted")
                } else {
                    room = RemoteTokenClient.connectWithFailover(
                        pairingCode = pairingCode,
                        role = "parent",
                        feature = feature,
                        preferredServerSlot = preferredServerSlot()
                    ) { session ->
                        selectedServerSlot = session.serverSlot
                        connectRoom(pairingCode, session, feature, renderer, selectedServerSlot)
                    }
                    sendStartCommand(pairingCode, RemoteSessionStartCommand.create(feature))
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
                    // Forget the remembered server so "Coba Lagi" can move to the next group.
                    memory.edit().clear().apply()
                    val nextBatch = batchStart + 3
                    onBatchExhausted(nextBatch)
                    val message = if (nextBatch <= 15) {
                        val nextEnd = minOf(nextBatch + 2, 15)
                        "Server sampai $batchEnd tidak berhasil. Tekan Coba Lagi untuk melanjutkan ke Server $nextBatch–$nextEnd."
                    } else {
                        "Semua 15 server LiveKit telah dicoba dan tidak ada yang dapat digunakan."
                    }
                    onFailure(feature, IllegalStateException(message, error))
                } else {
                    onFailure(feature, error)
                }
            }
        }

    private fun groupStart(slot: Int): Int = ((slot - 1) / 3) * 3 + 1

    /** Active slots in number order; empty if the Worker is slow or fails. */
    private suspend fun activeSlots(fromSlot: Int): List<Int> {
        // A separate job, because the blocking request cannot be interrupted by the timeout.
        val lookup = scope.async(Dispatchers.IO) {
            try {
                RemoteTokenClient.getServerStatuses()
            } catch (_: Exception) {
                emptyList()
            }
        }
        return withTimeoutOrNull(STATUS_LOOKUP_TIMEOUT_MS) { lookup.await() }
            .orEmpty()
            .filter { it.status == "active" && it.slot in fromSlot..15 }
            .map { it.slot }
            .sorted()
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
        const val CHILD_PARTICIPANT_POLL_MS = 250L
        const val STATUS_LOOKUP_TIMEOUT_MS = 3_000L
        const val SERVER_MEMORY = "camera_server_memory"
        const val KEY_SLOT = "slot"
        const val KEY_SAVED_AT = "saved_at"
        const val SERVER_MEMORY_MS = 6 * 60 * 60 * 1000L
    }

}
