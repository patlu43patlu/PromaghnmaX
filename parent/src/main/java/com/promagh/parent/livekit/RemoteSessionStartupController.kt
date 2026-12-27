package com.promagh.parent.livekit

import io.livekit.android.renderer.TextureViewRenderer
import io.livekit.android.room.Room
import io.livekit.android.room.track.VideoTrack
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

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
                    connectRoom(pairingCode, session, feature, renderer, selectedServerSlot)
                }

                // Only tell nmaX to join after Parent has successfully connected.
                // Sending START before connectRoom succeeds lets nmaX begin joining
                // a slot that Parent is about to reject and fail over from. nmaX
                // ignores later START commands while its first connection job runs,
                // leaving Parent and Child on different LiveKit clusters.
                if (feature == "camera") {
                    startCommand["remoteCameraServerSlot"] = selectedServerSlot
                }
                sendStartCommand(pairingCode, startCommand)

                // Recheck publications after connection to cover events that raced
                // with event-collector startup or a Child republish.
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
}
