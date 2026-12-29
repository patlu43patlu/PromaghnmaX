package com.promagh.parent.camera

import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore

/** Owns Firestore commands and local state transitions for Parent Live Camera controls. */
internal class RemoteCameraControlActions(
    private val db: FirebaseFirestore,
    private val sessionCode: () -> String?,
    private val audioEnabled: () -> Boolean,
    private val setAudioEnabled: (Boolean) -> Unit,
    private val setAudioVolume: (Boolean) -> Unit,
    private val flashEnabled: () -> Boolean,
    private val setFlashEnabled: (Boolean) -> Unit,
    private val status: (String) -> Unit,
    private val toast: (String) -> Unit
) {
    private var usingFrontCamera = true

    /** Flash is only available on the back camera. */
    val isFrontCamera: Boolean get() = usingFrontCamera

    fun toggleAudio() {
        val code = sessionCode() ?: return
        val nextEnabled = !audioEnabled()
        db.collection("pairingCodes").document(code).update(mapOf(
            "remoteAudioCommand" to if (nextEnabled) "audio_on" else "audio_off",
            "remoteAudioCommandAt" to FieldValue.serverTimestamp()
        )).addOnSuccessListener {
            setAudioEnabled(nextEnabled)
            setAudioVolume(nextEnabled)
            status(if (nextEnabled) "Permintaan mikrofon dikirim ke nmaX…" else "Audio Child dimatikan.")
        }.addOnFailureListener {
            toast("Perintah audio gagal dikirim: ${it.localizedMessage ?: "coba lagi"}")
        }
    }

    fun toggleFlash() {
        if (usingFrontCamera) {
            toast("Flash hanya tersedia saat kamera belakang aktif.")
            return
        }
        val code = sessionCode() ?: return
        val nextEnabled = !flashEnabled()
        db.collection("pairingCodes").document(code).update(mapOf(
            "remoteCameraCommand" to if (nextEnabled) "flash_on" else "flash_off",
            "remoteCameraCommandAt" to FieldValue.serverTimestamp()
        )).addOnSuccessListener {
            setFlashEnabled(nextEnabled)
        }.addOnFailureListener {
            toast("Perintah flash gagal dikirim: ${it.localizedMessage ?: "coba lagi"}")
        }
    }

    fun switchCamera() {
        val code = sessionCode() ?: return
        val nextFront = !usingFrontCamera

        fun sendSwitch() {
            db.collection("pairingCodes").document(code).update(mapOf(
                "remoteCameraCommand" to "switch_camera",
                "remoteCameraCommandAt" to FieldValue.serverTimestamp()
            )).addOnSuccessListener {
                usingFrontCamera = nextFront
                if (nextFront) setFlashEnabled(false)
            }.addOnFailureListener {
                toast("Gagal mengganti kamera: ${it.localizedMessage ?: "coba lagi"}")
            }
        }

        if (nextFront && flashEnabled()) {
            db.collection("pairingCodes").document(code).update(mapOf(
                "remoteCameraCommand" to "flash_off",
                "remoteCameraCommandAt" to FieldValue.serverTimestamp()
            )).addOnSuccessListener {
                setFlashEnabled(false)
                sendSwitch()
            }.addOnFailureListener {
                toast("Flash belum dapat dimatikan: ${it.localizedMessage ?: "coba lagi"}")
            }
        } else {
            sendSwitch()
        }
    }
}
