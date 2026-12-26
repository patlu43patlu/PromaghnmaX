package com.promagh.parent.ui

import android.app.Activity
import android.content.Intent
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.common.api.ApiException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider

/** Handles the Google sign-in activity result and Firebase credential exchange. */
internal class ParentGoogleSignInResultHandler(
    private val auth: FirebaseAuth,
    private val setBusy: (Boolean) -> Unit,
    private val showError: (String) -> Unit,
    private val onSignedIn: () -> Unit
) {
    fun handle(
        requestCode: Int,
        resultCode: Int,
        data: Intent?,
        signInRequest: Int
    ): Boolean {
        if (requestCode != signInRequest) return false

        try {
            if (resultCode != Activity.RESULT_OK) {
                setBusy(false)
                showError("Login Google dibatalkan. Silakan coba lagi.")
                return true
            }

            val account = GoogleSignIn.getSignedInAccountFromIntent(data)
                .getResult(ApiException::class.java)
            val credential = GoogleAuthProvider.getCredential(account.idToken, null)
            auth.signInWithCredential(credential).addOnCompleteListener { task ->
                if (task.isSuccessful) {
                    onSignedIn()
                } else {
                    setBusy(false)
                    showError(
                        "Login gagal. ${task.exception?.localizedMessage ?: "Periksa koneksi lalu coba lagi."}"
                    )
                }
            }
        } catch (error: ApiException) {
            setBusy(false)
            val message = if (error.statusCode == 12501) {
                "Login Google dibatalkan. Silakan coba lagi."
            } else {
                "Tidak dapat masuk dengan Google. Periksa akun dan koneksi internet."
            }
            showError(message)
        } catch (_: Exception) {
            setBusy(false)
            showError("Terjadi kendala saat login. Silakan coba lagi.")
        }
        return true
    }
}
