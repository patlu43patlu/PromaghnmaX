package com.promagh.parent.ui

import android.app.Activity
import android.app.AlertDialog
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.tasks.await

/** Coordinates account sign-out after best-effort remote-session shutdown. */
internal class ParentAccountLogoutManager(
    private val activity: Activity,
    private val auth: FirebaseAuth,
    private val db: FirebaseFirestore,
    private val scope: CoroutineScope,
    private val captureSession: () -> Session,
    private val prepareLocalLogout: () -> Unit,
    private val clearLocalState: () -> Unit,
    private val onLoggedOut: () -> Unit,
    private val styleDialog: (AlertDialog) -> Unit
) {
    data class Session(
        val mediaCode: String?,
        val roomCode: String?,
        val roomFeature: String?
    )

    fun confirm() {
        AlertDialog.Builder(activity)
            .setTitle("Keluar dari akun Promagh?")
            .setMessage("Sesi pemantauan yang sedang berjalan akan diakhiri. Data keluarga, perangkat anak, dan cache Galeri tidak akan dihapus.")
            .setNegativeButton("Batal", null)
            .setPositiveButton("Keluar") { _, _ -> logout() }
            .show().also(styleDialog)
    }

    fun logout() {
        val session = captureSession()
        prepareLocalLogout()
        clearLocalState()

        scope.launch {
            try {
                withTimeoutOrNull(4_000L) {
                    if (!session.mediaCode.isNullOrBlank()) {
                        db.collection("pairingCodes").document(session.mediaCode).update(
                            mapOf(
                                "remoteMediaCommand" to "disconnect",
                                "remoteMediaCommandAt" to FieldValue.serverTimestamp()
                            )
                        ).await()
                    }
                    if (!session.roomCode.isNullOrBlank()) {
                        when (session.roomFeature) {
                            "audio" -> db.collection("pairingCodes").document(session.roomCode).update(
                                mapOf(
                                    "remoteAudioSessionCommand" to "stop",
                                    "remoteAudioSessionCommandAt" to FieldValue.serverTimestamp()
                                )
                            ).await()
                            "screen" -> db.collection("pairingCodes").document(session.roomCode).update(
                                mapOf(
                                    "remoteScreenCommand" to "screen_off",
                                    "remoteScreenCommandAt" to FieldValue.serverTimestamp(),
                                    "remoteScreenAudioCommand" to "audio_off",
                                    "remoteScreenAudioCommandAt" to FieldValue.serverTimestamp()
                                )
                            ).await()
                        }
                    }
                }
            } catch (error: Exception) {
                android.util.Log.w(
                    "Promagh-Logout",
                    "Perintah penghentian sesi tidak terkonfirmasi sebelum logout",
                    error
                )
            }

            auth.signOut()
            GoogleSignIn.getClient(activity, GoogleSignInOptions.DEFAULT_SIGN_IN).signOut()
            onLoggedOut()
        }
    }
}
