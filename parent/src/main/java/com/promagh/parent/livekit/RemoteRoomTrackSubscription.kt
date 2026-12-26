package com.promagh.parent.livekit

import io.livekit.android.room.Room
import io.livekit.android.room.track.RemoteTrackPublication
import io.livekit.android.room.track.VideoTrack

/**
 * Performs the post-connect publication sweep to avoid missing tracks published
 * while the event collector was starting.
 */
internal class RemoteRoomTrackSubscription {
    fun subscribePublishedTracks(room: Room): VideoTrack? {
        room.remoteParticipants.values.forEach { participant ->
            participant.trackPublications.values.forEach { publication ->
                (publication as? RemoteTrackPublication)?.setSubscribed(true)
            }
        }
        return room.remoteParticipants.values
            .flatMap { it.trackPublications.values }
            .mapNotNull { it.track as? VideoTrack }
            .firstOrNull()
    }
}
