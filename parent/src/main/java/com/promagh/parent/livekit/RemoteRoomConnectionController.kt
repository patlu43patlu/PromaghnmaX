package com.promagh.parent.livekit

import android.content.Context
import io.livekit.android.LiveKit
import io.livekit.android.events.RoomEvent
import io.livekit.android.events.collect
import io.livekit.android.renderer.TextureViewRenderer
import io.livekit.android.room.Room
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

/**
 * Owns creation, initialization, connection, and failed-start cleanup for a LiveKit room.
 * Session-specific UI behavior is supplied by callbacks from the owning screen.
 */
internal class RemoteRoomConnectionController(
    private val context: Context,
    private val scope: CoroutineScope,
    private val setRoom: (Room?) -> Unit,
    private val getRoom: () -> Room?,
    private val getEventJob: () -> Job?,
    private val setEventJob: (Job?) -> Unit,
    private val recordDiagnostic: (String, String) -> Unit
) {
    private val eventDispatcher = RemoteRoomEventDispatcher()

    /**
     * Releases a connected candidate that Parent rejected because the Child
     * did not publish its camera in the same LiveKit room.
     */
    fun discard(candidateRoom: Room) {
        if (getRoom() === candidateRoom) {
            getEventJob()?.cancel()
            setEventJob(null)
            setRoom(null)
        }
        try { candidateRoom.disconnect() } catch (_: Throwable) {}
        try { candidateRoom.release() } catch (_: Throwable) {}
    }

    suspend fun connect(
        serverUrl: String,
        participantToken: String,
        renderer: TextureViewRenderer,
        feature: String,
        serverSlot: Int,
        onRoomEvent: (RoomEvent, Room) -> Unit,
        initializeScreenScaling: (TextureViewRenderer) -> Unit
    ): Room {
        val candidateRoom = LiveKit.create(context)
        try {
            setRoom(candidateRoom)
            // The same renderer is reused across failover attempts, so drop any
            // EGL state left by an earlier room before initializing it again.
            renderer.release()
            candidateRoom.initVideoRenderer(renderer)
            initializeScreenScaling(renderer)
            setEventJob(scope.launch {
                candidateRoom.events.collect { event ->
                    eventDispatcher.dispatch(event) { roomEvent ->
                        onRoomEvent(roomEvent, candidateRoom)
                    }
                }
            })
            if (feature == "camera") {
                recordDiagnostic("PARENT_LIVEKIT_CONNECTING", "serverSlot=$serverSlot")
            }
            withTimeout(25_000L) {
                candidateRoom.connect(serverUrl, participantToken)
            }
            if (feature == "camera") {
                recordDiagnostic("PARENT_LIVEKIT_CONNECTED", "serverSlot=$serverSlot")
            }
            return candidateRoom
        } catch (error: Throwable) {
            getEventJob()?.cancel()
            setEventJob(null)
            try { candidateRoom.disconnect() } catch (_: Throwable) {}
            try { candidateRoom.release() } catch (_: Throwable) {}
            if (getRoom() === candidateRoom) setRoom(null)
            throw error
        }
    }
}
