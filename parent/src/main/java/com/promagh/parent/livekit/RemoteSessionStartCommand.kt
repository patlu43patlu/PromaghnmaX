package com.promagh.parent.livekit

import com.google.firebase.firestore.FieldValue
import com.google.firebase.Timestamp

/**
 * Creates the existing Firestore start payload for the selected remote feature.
 */
internal object RemoteSessionStartCommand {
    fun create(feature: String): MutableMap<String, Any> {
        val command = mutableMapOf<String, Any>()
        if (feature == "screen") {
            command.putAll(mapOf(
                "remoteScreenCommand" to "screen_on",
                "remoteScreenCommandAt" to FieldValue.serverTimestamp(),
                "remoteScreenAudioCommand" to "audio_off",
                "remoteScreenAudioCommandAt" to FieldValue.serverTimestamp(),
                "remoteScreenResolutionCommand" to "240p",
                "remoteScreenResolutionCommandAt" to FieldValue.serverTimestamp()
            ))
        } else {
            command.putAll(mapOf(
                "remoteCameraCommand" to "start",
                "remoteCameraCommandAt" to FieldValue.serverTimestamp(),
                "remoteCameraSessionId" to RemoteCameraSessionId.newLiveKit(),
                // Shared start time for both Promagh and nmaX session timers.
                "remoteCameraSessionStartedAt" to Timestamp.now()
            ))
        }
        return command
    }
}
