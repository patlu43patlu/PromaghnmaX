package com.promagh.parent.ui

import android.content.Context
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore

/**
 * Builds the common bottom action row used by Remote Camera and Screen.
 * Feature-specific camera controls may replace its children after creation.
 */
internal class RemoteViewerControlBar(
    private val context: Context,
    private val db: FirebaseFirestore,
    private val dp: (Int) -> Int,
    private val button: (String, () -> Unit) -> Button,
    private val sessionCode: () -> String?,
    private val audioEnabled: () -> Boolean,
    private val setAudioEnabled: (Boolean) -> Unit,
    private val setAudioButtonText: (String) -> Unit,
    private val flashEnabled: () -> Boolean,
    private val setFlashEnabled: (Boolean) -> Unit,
    private val setFlashButtonText: (String) -> Unit,
    private val setStatus: (String) -> Unit,
    private val toast: (String) -> Unit,
    private val closeRoom: () -> Unit,
    private val showDashboard: () -> Unit
) {
    data class Views(
        val layout: LinearLayout,
        val audioButton: Button,
        val flashButton: Button
    )

    fun create(feature: String): Views {
        val controls = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER
            setPadding(dp(8), dp(12), dp(8), dp(16))
            setBackgroundColor(android.graphics.Color.rgb(20, 24, 32))
        }
        val cameraButton = button("⇄ Kamera") {
            val code = sessionCode() ?: return@button
            db.collection("pairingCodes").document(code).update(
                mapOf(
                    "remoteCameraCommand" to "switch_camera",
                    "remoteCameraCommandAt" to FieldValue.serverTimestamp()
                )
            ).addOnFailureListener {
                toast("Gagal mengganti kamera: ${it.localizedMessage}")
            }
        }
        if (feature == "screen") cameraButton.visibility = View.GONE
        controls.addView(cameraButton, LinearLayout.LayoutParams(0, dp(54), 1f).apply {
            setMargins(dp(4), 0, dp(4), 0)
        })

        val audioButton = button("Audio Mati") {
            val code = sessionCode() ?: return@button
            val nextEnabled = !audioEnabled()
            val command = if (nextEnabled) "audio_on" else "audio_off"
            db.collection("pairingCodes").document(code).update(
                mapOf(
                    "remoteAudioCommand" to command,
                    "remoteAudioCommandAt" to FieldValue.serverTimestamp()
                )
            ).addOnSuccessListener {
                setAudioEnabled(nextEnabled)
                setAudioButtonText(if (nextEnabled) "Audio Aktif" else "Audio Mati")
                setStatus(
                    if (nextEnabled) {
                        "Permintaan mikrofon dikirim ke Child..."
                    } else {
                        "Mikrofon Child dimatikan. Video tetap berjalan."
                    }
                )
            }.addOnFailureListener {
                toast("Perintah mikrofon gagal dikirim: ${it.localizedMessage}")
            }
        }
        if (feature == "screen") audioButton.visibility = View.GONE
        controls.addView(audioButton, LinearLayout.LayoutParams(0, dp(54), 1f).apply {
            setMargins(dp(3), 0, dp(3), 0)
        })

        val flashButton = button("Flash Mati") {
            val code = sessionCode() ?: return@button
            val nextEnabled = !flashEnabled()
            db.collection("pairingCodes").document(code).update(
                mapOf(
                    "remoteCameraCommand" to if (nextEnabled) "flash_on" else "flash_off",
                    "remoteCameraCommandAt" to FieldValue.serverTimestamp()
                )
            ).addOnSuccessListener {
                setFlashEnabled(nextEnabled)
                setFlashButtonText(if (nextEnabled) "Flash Aktif" else "Flash Mati")
            }.addOnFailureListener {
                toast("Perintah flash gagal dikirim: ${it.localizedMessage}")
            }
        }
        if (feature == "screen") flashButton.visibility = View.GONE
        controls.addView(flashButton, LinearLayout.LayoutParams(0, dp(54), 1f).apply {
            setMargins(dp(3), 0, dp(3), 0)
        })

        val closeButton = button("Tutup") {
            closeRoom()
            showDashboard()
        }
        if (feature == "screen") {
            controls.addView(closeButton, LinearLayout.LayoutParams(-1, dp(54)))
        } else {
            controls.addView(closeButton, LinearLayout.LayoutParams(0, dp(54), 1f).apply {
                setMargins(dp(4), 0, dp(4), 0)
            })
        }
        return Views(controls, audioButton, flashButton)
    }
}
