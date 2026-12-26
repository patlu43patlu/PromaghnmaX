package com.promagh.parent.livekit

import io.livekit.android.events.RoomEvent

/**
 * Centralizes LiveKit room-event delivery so session setup does not own the event stream.
 * Event-specific behavior remains injected by the owning Activity/controller.
 */
internal class RemoteRoomEventDispatcher {
    fun dispatch(event: RoomEvent, handler: (RoomEvent) -> Unit) {
        when (event) {
            is RoomEvent.Disconnected,
            is RoomEvent.Reconnecting,
            is RoomEvent.Reconnected,
            is RoomEvent.TrackPublished,
            is RoomEvent.TrackSubscribed,
            is RoomEvent.TrackUnsubscribed,
            is RoomEvent.TrackSubscriptionFailed -> handler(event)
            else -> Unit
        }
    }
}
