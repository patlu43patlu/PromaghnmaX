package com.promagh.parent

import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration

/**
 * Mengamati status Remote Media dari dokumen pairingCodes.
 * Skema dan nama field Firestore dipertahankan seperti sebelumnya.
 */
internal data class RemoteMediaStatusUpdate(
    val commandAt: Long,
    val statusAt: Long,
    val status: String,
    val message: String
)

internal class RemoteMediaStatusWatcher(
    private val firestore: FirebaseFirestore
) {
    fun watch(
        code: String,
        onUpdate: (RemoteMediaStatusUpdate) -> Unit
    ): ListenerRegistration {
        return firestore.collection("pairingCodes")
            .document(code)
            .addSnapshotListener { snapshot, error ->
                if (error != null || snapshot == null || !snapshot.exists()) return@addSnapshotListener

                val commandAt = snapshot.getTimestamp("remoteMediaCommandAt")?.toDate()?.time ?: 0L
                val statusAt = snapshot.getTimestamp("remoteMediaStatusAt")?.toDate()?.time ?: 0L
                val status = snapshot.getString("remoteMediaStatus").orEmpty()
                if (statusAt == 0L || statusAt < commandAt) return@addSnapshotListener

                onUpdate(
                    RemoteMediaStatusUpdate(
                        commandAt = commandAt,
                        statusAt = statusAt,
                        status = status,
                        message = snapshot.getString("remoteMediaStatusMessage").orEmpty()
                    )
                )
            }
    }
}
