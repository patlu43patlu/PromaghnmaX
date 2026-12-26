package com.promagh.parent

import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

/** Closes a Remote Media room and serializes its disconnect command before the next session. */
internal class RemoteMediaSessionCloser(
    private val db: FirebaseFirestore,
    private val scope: CoroutineScope,
    private val cancelConnect: () -> Unit,
    private val stopSearch: () -> Unit,
    private val clearGallery: () -> Unit,
    private val disconnectRoom: () -> Unit,
    private val pendingCode: () -> String?,
    private val clearPendingCode: () -> Unit,
    private val setDisconnectBarrier: (CompletableDeferred<Unit>) -> Unit
) {
    fun close(sendDisconnect: Boolean = true) {
        cancelConnect()
        stopSearch()
        clearGallery()
        disconnectRoom()
        val code = pendingCode()
        clearPendingCode()
        if (sendDisconnect && !code.isNullOrBlank()) {
            // Prevent a newly opened session from overtaking this disconnect write.
            val barrier = CompletableDeferred<Unit>()
            setDisconnectBarrier(barrier)
            scope.launch {
                try {
                    db.collection("pairingCodes").document(code).update(
                        mapOf(
                            "remoteMediaCommand" to "disconnect",
                            "remoteMediaCommandAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                    barrier.complete(Unit)
                } catch (error: Exception) {
                    barrier.completeExceptionally(error)
                }
            }
        }
    }
}
