package com.promagh.parent.livekit

import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration

/** Observes the selected Child's applied video resolution and screen state. */
internal class RemoteResolutionListener(
    private val db: FirebaseFirestore,
    private val onResolutionChanged: (String) -> Unit,
    private val onScreenStateChanged: (String) -> Unit
) {
    fun register(code: String, feature: String): ListenerRegistration =
        db.collection("pairingCodes").document(code).addSnapshotListener { snapshot, _ ->
            val applied = if (feature == "screen") {
                snapshot?.getString("remoteScreenResolutionCommand")
            } else {
                snapshot?.getString("remoteCameraResolution")
            }
            val allowed = if (feature == "screen") listOf("240p", "360p", "480p", "720p")
                else listOf("360p", "540p", "720p")
            if (applied in allowed) onResolutionChanged(applied!!)
            if (feature == "screen") {
                onScreenStateChanged(snapshot?.getString("screenDeviceState") ?: "unknown")
            }
        }
}
