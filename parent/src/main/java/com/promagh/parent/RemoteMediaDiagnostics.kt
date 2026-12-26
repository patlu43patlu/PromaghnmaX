package com.promagh.parent

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.view.View
import android.view.animation.AnimationUtils
import android.app.AlertDialog
import java.util.Date
import java.util.Locale

/**
 * Pengelola catatan dan laporan diagnostik Remote Media di perangkat Parent.
 * UI dialog tetap memakai gaya dialog milik MainActivity.
 */
internal class RemoteMediaDiagnostics(
    private val context: Context,
    private val toast: (String) -> Unit,
    private val styleDialog: (AlertDialog) -> Unit
) {
    fun record(event: String, detail: String = "") {
        try {
            val prefs = context.getSharedPreferences("remote_media_diagnostics", Context.MODE_PRIVATE)
            val stamp = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US).format(Date())
            val line = "[$stamp] $event" + if (detail.isBlank()) "" else " | $detail"
            val previous = prefs.getString("entries", "").orEmpty()
            val combined = (previous + (if (previous.isBlank()) "" else "\n") + line).takeLast(64000)
            prefs.edit().putString("entries", combined).apply()
            android.util.Log.i("Promagh-RemoteMedia-Diag", line)
        } catch (error: Exception) {
            android.util.Log.w("Promagh-RemoteMedia-Diag", "Gagal menyimpan diagnostik lokal", error)
        }
    }

    fun buildReport(): String {
        val entries = context.getSharedPreferences("remote_media_diagnostics", Context.MODE_PRIVATE)
            .getString("entries", "").orEmpty()
        return buildString {
            appendLine("PROMAGH REMOTE MEDIA DIAGNOSTIC")
            appendLine("Waktu laporan: " + java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date()))
            appendLine("Perangkat pengirim: Promagh")
            appendLine("Perangkat: ${Build.MANUFACTURER} ${Build.MODEL}; Android API ${Build.VERSION.SDK_INT}")
            appendLine("LiveKit Android SDK: 2.30.0")
            appendLine("Catatan lokal dan status penerima nmaX:")
            append(entries.ifBlank { "Belum ada aktivitas transfer yang tercatat." })
        }
    }

    fun copyReport() {
        val report = buildReport()
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("Remote Media Diagnostics", report))
        toast("Diagnostik berhasil disalin.")
    }

    fun showDialog() {
        val report = buildReport()
        val dialog = AlertDialog.Builder(context)
            .setTitle("Diagnostik Remote Media")
            .setMessage(report)
            .setNegativeButton("Tutup", null)
            .setNeutralButton("Salin") { _, _ -> copyReport() }
            .setPositiveButton("Kirim Admin") { _, _ ->
                val uri = Uri.parse("https://wa.me/6282233886876?text=" + Uri.encode(report))
                try {
                    context.startActivity(Intent(Intent.ACTION_VIEW, uri))
                } catch (_: Exception) {
                    toast("WhatsApp tidak tersedia.")
                }
            }
            .create()
        dialog.show()
        styleDialog(dialog)
        dialog.findViewById<View>(android.R.id.message)?.startAnimation(
            AnimationUtils.loadAnimation(context, R.anim.soft_enter)
        )
    }
}
