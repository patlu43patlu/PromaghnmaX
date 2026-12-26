package com.promagh.parent.ui

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.view.animation.AnimationUtils
import com.promagh.parent.camera.CameraDiagnostics
import com.promagh.parent.R

/** Owns the Parent-side Live Camera diagnostics report and its sharing actions. */
internal class ParentCameraDiagnosticsManager(
    private val activity: Activity,
    private val dp: (Int) -> Int,
    private val rounded: (Int, Int) -> android.graphics.drawable.Drawable,
    private val styleDialog: (android.app.AlertDialog) -> Unit,
    private val toast: (String) -> Unit
) {
    fun show() {
        val report = CameraDiagnostics.report(activity, "PARENT Promagh")
        showCameraDiagnosticsDialog(
            context = activity,
            report = report,
            dp = dp,
            rounded = rounded,
            styleDialog = styleDialog,
            onClear = {
                CameraDiagnostics.clear(activity)
                toast("Riwayat diagnostik berhasil dibersihkan.")
                show()
            },
            onCopy = {
                val clipboard = activity.getSystemService(Activity.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("Diagnostik Live Camera Promagh", report))
                toast("Laporan Live Camera disalin.")
            },
            onWhatsApp = {
                val uri = Uri.parse("https://wa.me/6282233886876?text=" + Uri.encode(report))
                try {
                    activity.startActivity(Intent(Intent.ACTION_VIEW, uri))
                } catch (_: Exception) {
                    toast("WhatsApp atau browser tidak tersedia.")
                }
            },
            playEntrance = { view ->
                view.startAnimation(AnimationUtils.loadAnimation(activity, R.anim.soft_enter))
            }
        )
    }
}
