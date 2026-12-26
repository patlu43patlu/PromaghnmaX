package com.promagh.parent.livekit

import io.livekit.android.room.track.RemoteAudioTrack

/**
 * Owns subscribed remote audio tracks and applies the current mute state to
 * newly subscribed and already active tracks consistently.
 */
internal class RemoteAudioTrackRegistry {
    private val tracks = mutableListOf<RemoteAudioTrack>()

    var isEnabled: Boolean = false
        private set

    fun add(track: RemoteAudioTrack) {
        if (tracks.none { it === track }) tracks.add(track)
        track.setVolume(if (isEnabled) 1.0 else 0.0)
    }

    fun setEnabled(enabled: Boolean) {
        isEnabled = enabled
        val volume = if (enabled) 1.0 else 0.0
        tracks.forEach { it.setVolume(volume) }
    }

    fun reset() {
        tracks.clear()
        isEnabled = false
    }
}
