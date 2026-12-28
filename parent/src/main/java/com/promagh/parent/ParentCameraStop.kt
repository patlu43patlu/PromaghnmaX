package com.promagh.parent

import com.google.firebase.firestore.FieldValue

/** Tells nmaX to switch its camera off, and replaces any earlier stored "start". */
internal fun MainActivity.sendRemoteCameraStop() {
    val code = remoteSessionCode ?: return
    db.collection("pairingCodes").document(code).update(
        mapOf(
            "remoteCameraCommand" to "stop",
            "remoteCameraCommandAt" to FieldValue.serverTimestamp()
        )
    ).addOnFailureListener {
        toast("Perintah matikan kamera gagal dikirim: ${it.localizedMessage ?: "coba lagi"}")
    }
}
