package com.promagh.parent.ui

import android.app.Activity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInOptions

/** Owns the Parent Google sign-in button state and launches the Google flow. */
internal class ParentGoogleSignInController(
    private val activity: Activity,
    private val webClientId: String,
    private val requestCode: Int
) {
    private var busy = false
    private var button: LinearLayout? = null
    private var label: TextView? = null
    private var error: TextView? = null

    fun bind(signInButton: LinearLayout, signInLabel: TextView, errorLabel: TextView) {
        button = signInButton
        label = signInLabel
        error = errorLabel
        setBusy(false)
    }

    fun reset() {
        busy = false
        button = null
        label = null
        error = null
    }

    fun setBusy(value: Boolean) {
        busy = value
        button?.isEnabled = !value
        button?.alpha = if (value) 0.72f else 1f
        label?.text = if (value) "Menghubungkan..." else "Lanjutkan dengan Google"
    }

    fun showError(message: String) {
        error?.apply {
            text = message
            visibility = View.VISIBLE
        }
    }

    fun start() {
        if (busy) return
        error?.visibility = View.GONE
        setBusy(true)
        try {
            val options = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
                .requestIdToken(webClientId)
                .requestEmail()
                .build()
            activity.startActivityForResult(GoogleSignIn.getClient(activity, options).signInIntent, requestCode)
        } catch (_: Exception) {
            setBusy(false)
            showError("Tidak dapat membuka layanan Google. Silakan coba lagi.")
        }
    }
}
