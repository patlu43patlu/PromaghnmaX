package com.promagh.parent.livekit

import com.google.firebase.firestore.FieldValue

/**
 * Builds the existing Child stop commands for standalone audio and screen sessions.
 * Camera sessions intentionally return null: their shutdown remains local to Parent.
 */
internal object RemoteSessionStopCommand {
    fun create(feature: String): Map<String, Any>? = when (feature) {
        "audio" -> mapOf(
            "remoteAudioSessionCommand" to "stop",
            "remoteAudioSessionCommandAt" to FieldValue.serverTimestamp()
        )
        "screen" -> mapOf(
            "remoteScreenCommand" to "screen_off",
            "remoteScreenCommandAt" to FieldValue.serverTimestamp(),
            "remoteScreenAudioCommand" to "audio_off",
            "remoteScreenAudioCommandAt" to FieldValue.serverTimestamp()
        )
        else -> null
    }
}
