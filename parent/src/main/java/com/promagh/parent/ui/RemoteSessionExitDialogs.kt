package com.promagh.parent.ui

import android.app.AlertDialog
import android.content.Context

/** Confirmation prompts for ending active Remote Camera and one-way audio sessions. */
internal class RemoteSessionExitDialogs(
    private val context: Context,
    private val styleDialog: (AlertDialog) -> Unit
) {
    fun confirmAudio(onConfirm: () -> Unit) {
        AlertDialog.Builder(context)
            .setTitle("Keluar dari Audio Satu Arah?")
            .setMessage("Sesi audio akan dihentikan dan mikrofon nmaX akan dilepas.")
            .setNegativeButton("Batal", null)
            .setPositiveButton("Keluar") { _, _ -> onConfirm() }
            .show().also(styleDialog)
    }

    fun confirmCamera(onConfirm: () -> Unit) {
        AlertDialog.Builder(context)
            .setTitle("Akhiri Live Camera?")
            .setMessage("Apakah ingin mengakhiri sesi kamera nmaX?")
            .setNegativeButton("Batal", null)
            .setPositiveButton("Keluar") { _, _ -> onConfirm() }
            .show().also(styleDialog)
    }
}
