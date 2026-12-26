package com.promagh.parent.ui
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.net.Uri
import android.view.View
import android.view.animation.Animation
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

internal fun showCameraDiagnosticsDialog(
    context: Context,
    report: String,
    dp: (Int) -> Int,
    rounded: (Int, Int) -> Drawable,
    styleDialog: (AlertDialog) -> Unit,
    onClear: () -> Unit,
    onCopy: () -> Unit,
    onWhatsApp: () -> Unit,
    playEntrance: (View) -> Unit
) {
    var diagnosticsDialog: AlertDialog? = null
    val panel = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(10), dp(16), dp(8))
    }
    panel.addView(TextView(context).apply {
        text = "Hapus riwayat diagnostik"
        textSize = 13f
        typeface = android.graphics.Typeface.DEFAULT_BOLD
        setTextColor(Color.rgb(190, 55, 55))
        setPadding(dp(10), dp(8), dp(10), dp(10))
        setOnClickListener {
            AlertDialog.Builder(context)
                .setTitle("Hapus riwayat diagnostik?")
                .setMessage("Semua catatan Live Camera yang tersimpan di HP Promagh ini akan dihapus. Laporan yang sudah dikirim tidak terpengaruh.")
                .setNegativeButton("Batal", null)
                .setPositiveButton("Hapus") { _, _ ->
                    diagnosticsDialog?.dismiss()
                    onClear()
                }
                .show().also { styleDialog(it) }
        }
    })
    panel.addView(TextView(context).apply {
        text = report
        textSize = 12f
        setTextColor(Color.rgb(32, 42, 58))
        setPadding(dp(10), dp(10), dp(10), dp(10))
        background = rounded(Color.rgb(245, 247, 250), 12)
    })
    val scroll = ScrollView(context).apply { addView(panel) }
    val dialog = AlertDialog.Builder(context)
        .setTitle("Diagnostik Live Camera")
        .setView(scroll)
        .setNegativeButton("Tutup", null)
        .create()
    diagnosticsDialog = dialog
    dialog.setButton(AlertDialog.BUTTON_NEUTRAL, "Salin") { _, _ -> onCopy() }
    dialog.setButton(AlertDialog.BUTTON_POSITIVE, "WhatsApp") { _, _ -> onWhatsApp() }
    dialog.show()
    styleDialog(dialog)
    playEntrance(scroll)
}
