package com.promagh.parent.livekit

import io.livekit.android.renderer.TextureViewRenderer
import io.livekit.android.room.Room
import io.livekit.android.room.track.VideoTrack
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
    private val onFailure: (String, Throwable) -> Unit
) {
    fun start(pairingCode: String, feature: String, renderer: TextureViewRenderer): Job =
        scope.launch {
            try {
                if (feature == "camera") onConnectionStarted()
                var selectedServerSlot = 0
                val startCommand = RemoteSessionStartCommand.create(feature)
                val room = RemoteTokenClient.connectWithFailover(
                    pairingCode = pairingCode,
                    role = "parent",
                    feature = feature,
                    preferredServerSlot = preferredServerSlot()
                ) { session ->
                    selectedServerSlot = session.serverSlot

                    // Start nmaX before Parent joins. A successful Parent Room.connect()
                    // alone is not proof that the Child can join this server: LiveKit
                    // may still answer RoomService APIs after its participant-minute
                    // allowance has been exhausted.
                    if (feature == "camera") {
                        startCommand["remoteCameraServerSlot"] = selectedServerSlot
                        sendStartCommand(pairingCode, startCommand)
                    }

                    val candidateRoom = connectRoom(
                        pairingCode, session, feature, renderer, selectedServerSlot
                    )
                    if (feature == "camera") {
                        try {
                            // Treat the slot as usable only when the Child's actual
                            // camera track is visible in this same Room. If nmaX has
                            // failed over to another slot, this candidate is rejected
                            // and Parent's failover advances to the matching slot.
                            val childVideo = awaitChildVideo(candidateRoom, selectedServerSlot)
                            onVideoTrack(childVideo, renderer)
                        } catch (error: Throwable) {
                            disconnectRoom(candidateRoom)
                            throw error
                        }
                    }
                    candidateRoom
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
                onFailure(feature, error)
            }
        }

    private suspend fun awaitChildVideo(room: Room, serverSlot: Int): VideoTrack {
        val track = withTimeoutOrNull(CHILD_VIDEO_WAIT_MS) {
            while (true) {
                subscribePublishedTracks(room)?.let { return@withTimeoutOrNull it }
                delay(CHILD_VIDEO_POLL_MS)
            }
        }
        return track ?: throw IllegalStateException(
            "nmaX tidak memublikasikan kamera pada Server $serverSlot. Mencoba server berikutnya."
        )
    }

    private companion object {
        const val CHILD_VIDEO_WAIT_MS = 45_000L
        const val CHILD_VIDEO_POLL_MS = 250L
    }

}
