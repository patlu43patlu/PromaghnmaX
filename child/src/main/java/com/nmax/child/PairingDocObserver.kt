package com.nmax.child

import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.ListenerRegistration

/**
 * Shared single-document listener hub for `pairingCodes/{code}` on the Child app.
 *
 * Consolidates multiple service/activity listeners into exactly one Firestore
 * snapshot subscription per active pairing code, reducing read fan-out and
 * duplicate listener overhead.
 */
internal object PairingDocObserver {
    private val lock = Any()
    private var activeCode: String? = null
    private var registration: ListenerRegistration? = null
    private var lastSnapshot: DocumentSnapshot? = null
    private var lastError: FirebaseFirestoreException? = null
    private val callbacks = linkedSetOf<(DocumentSnapshot?, FirebaseFirestoreException?) -> Unit>()

    fun subscribe(
        code: String,
        listener: (DocumentSnapshot?, FirebaseFirestoreException?) -> Unit
    ): ListenerRegistration {
        var replaySnapshot: DocumentSnapshot? = null
        var replayError: FirebaseFirestoreException? = null
        var shouldReplay = false

        synchronized(lock) {
            if (activeCode != code) {
                registration?.remove()
                registration = null
                activeCode = code
                lastSnapshot = null
                lastError = null
                callbacks.clear()
            } else {
                replaySnapshot = lastSnapshot
                replayError = lastError
                shouldReplay = replaySnapshot != null || replayError != null
            }

            callbacks.add(listener)

            if (registration == null) {
                registration = FirebaseFirestore.getInstance()
                    .collection("pairingCodes")
                    .document(code)
                    .addSnapshotListener { snapshot, error ->
                        val targets = synchronized(lock) {
                            if (activeCode != code) return@addSnapshotListener
                            lastSnapshot = snapshot
                            lastError = error
                            callbacks.toList()
                        }
                        targets.forEach { cb -> cb(snapshot, error) }
                    }
            }
        }

        if (shouldReplay) {
            listener(replaySnapshot, replayError)
        }

        return object : ListenerRegistration {
            override fun remove() {
                synchronized(lock) {
                    callbacks.remove(listener)
                    if (callbacks.isEmpty() && activeCode == code) {
                        registration?.remove()
                        registration = null
                        activeCode = null
                        lastSnapshot = null
                        lastError = null
                    }
                }
            }
        }
    }
}

