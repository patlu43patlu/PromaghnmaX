package com.promagh.parent.ui

import android.app.Activity
import android.content.Intent
import android.net.Uri

class ParentAdminContactLauncher(
    private val activity: Activity,
    private val showToast: (String) -> Unit
) {
    fun openWhatsApp() {
        val message = Uri.encode("Hallo admin, saya mempunyai kendala terkait aplikasimu")
        val uri = Uri.parse("https://wa.me/6282233886876?text=$message")
        try {
            activity.startActivity(Intent(Intent.ACTION_VIEW, uri))
        } catch (_: Exception) {
            showToast("WhatsApp atau browser tidak tersedia.")
        }
    }
}
