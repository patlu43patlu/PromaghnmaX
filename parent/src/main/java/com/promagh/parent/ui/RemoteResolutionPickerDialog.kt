package com.promagh.parent.ui

import android.app.AlertDialog
import android.content.Context
import android.os.SystemClock
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore

/** Presents resolution choices and sends the matching camera or screen command. */
internal class RemoteResolutionPickerDialog(
    private val context: Context,
    private val db: FirebaseFirestore,
    private val activeFeature: () -> String,
    private val sessionCode: () -> String?,
    private val setSwitchUntil: (Long) -> Unit,
    private val onApplied: (String) -> Unit,
    private val toast: (String) -> Unit,
    private val styleDialog: (AlertDialog) -> Unit
) {
    fun show() {
        val screenMode = activeFeature() == "screen"
        val choices = if (screenMode) arrayOf(
            "240p  •  Paling ringan",
            "360p  •  Ringan",
            "480p  •  Lebih seimbang",
            "720p  •  Lebih jelas"
        ) else arrayOf(
            "360p  •  Jaringan lemah",
            "540p  •  Seimbang",
            "720p  •  Lebih jelas"
        )
        val values = if (screenMode) arrayOf("240p", "360p", "480p", "720p")
            else arrayOf("360p", "540p", "720p")
        AlertDialog.Builder(context)
            .setTitle(if (screenMode) "Kualitas pencerminan layar" else "Resolusi kamera Child")
            .setItems(choices) { _, which ->
                val resolution = values[which]
                val code = sessionCode() ?: return@setItems
                val command = if (screenMode) {
                    mapOf(
                        "remoteScreenResolutionCommand" to resolution,
                        "remoteScreenResolutionCommandAt" to FieldValue.serverTimestamp()
                    )
                } else {
                    mapOf(
                        "remoteCameraResolutionCommand" to resolution,
                        "remoteCameraResolutionCommandAt" to FieldValue.serverTimestamp()
                    )
                }
                if (!screenMode) setSwitchUntil(SystemClock.elapsedRealtime() + 15_000L)
                db.collection("pairingCodes").document(code).update(command)
                    .addOnSuccessListener {
                        onApplied(resolution)
                        toast("Perintah kualitas $resolution dikirim ke HP Child.")
                    }.addOnFailureListener {
                        toast("Gagal mengubah kualitas: ${it.localizedMessage}")
                    }
            }
            .setNegativeButton("Batal", null)
            .show().also(styleDialog)
    }
}
