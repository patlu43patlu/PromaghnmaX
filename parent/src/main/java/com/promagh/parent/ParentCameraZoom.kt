package com.promagh.parent

import com.google.firebase.firestore.FieldValue

/** Asks nmaX to zoom its physical camera using the same command path as flash. */
internal fun MainActivity.sendRemoteCameraZoom(ratio: Float) {
    val code = remoteSessionCode
    if (code == null) {
        toast("Kamera belum tersambung.")
        return
    }
    db.collection("pairingCodes").document(code).update(
        mapOf(
            "remoteCameraCommand" to "zoom_$ratio",
            "remoteCameraCommandAt" to FieldValue.serverTimestamp()
        )
    ).addOnSuccessListener {
        remoteStatusView?.text = "Zoom kamera nmaX: ${ratio}x"
    }.addOnFailureListener {
        toast("Perintah zoom gagal dikirim: ${it.localizedMessage ?: "coba lagi"}")
    }
}
