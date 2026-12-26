package com.nmax.child

import android.app.Activity
import com.nmax.child.MainActivity.PermissionStep
import android.app.Dialog
import android.app.DatePickerDialog
import android.app.ActivityManager
import android.accessibilityservice.AccessibilityServiceInfo
import android.app.AlarmManager
import android.app.AppOpsManager
import android.content.Context
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.media.projection.MediaProjectionManager
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.PowerManager
import android.os.Looper
import android.provider.Settings
import android.telephony.TelephonyManager
import android.view.Gravity
import android.view.View
import android.view.animation.AnimationUtils
import android.view.accessibility.AccessibilityManager
import android.widget.Button
import android.widget.GridLayout
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.ProgressBar
import android.widget.Toast
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration

internal fun MainActivity.showRemoteMediaDiagnostics() {
    childScreen = "remote_media_diagnostics"
    val entries = getSharedPreferences("remote_media_diagnostics", Context.MODE_PRIVATE)
        .getString("entries", "").orEmpty()
    val report = buildString {
        appendLine("NMAX REMOTE MEDIA DIAGNOSTIC")
        appendLine("Perangkat: ${Build.MANUFACTURER} ${Build.MODEL}")
        appendLine("Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
        appendLine("Waktu salin: ${diagnosticTime(System.currentTimeMillis())}")
        appendLine("Catatan penerimaan LiveKit:")
        append(entries.ifBlank { "Belum ada aktivitas Remote Media yang tercatat." })
    }
    content.removeAllViews()
    content.gravity = Gravity.TOP
    content.setPadding(dp(20), dp(18), dp(20), dp(20))
    content.addView(text("Diagnostik Remote Media nmaX", 21f, true))
    content.addView(text(
        "Catatan penerimaan, progres byte, hasil akhir, dan alasan stream terhenti. Salin laporan ini setelah percobaan transfer.",
        13f
    ).apply { setTextColor(0xFF7B8698.toInt()) })
    val reportView = text(report, 12f).apply {
        setTextColor(0xFF202A3A.toInt())
        setPadding(dp(12), dp(12), dp(12), dp(12))
        background = roundedBackground(0xFFFFFFFF.toInt(), 14)
    }
    content.addView(ScrollView(this).apply { addView(reportView) },
        LinearLayout.LayoutParams(-1, 0, 1f).apply { topMargin = dp(12) })
    content.addView(primaryButton("Salin Diagnostik Remote Media") {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
        clipboard.setPrimaryClip(android.content.ClipData.newPlainText("nmaX Remote Media Diagnostics", report))
        toast("Diagnostik Remote Media disalin. Tempelkan ke chat ini.")
    }, LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(10) })
    content.addView(secondaryButton("Perbarui laporan") { showRemoteMediaDiagnostics() },
        LinearLayout.LayoutParams(-1, dp(44)).apply { topMargin = dp(8) })
    content.addView(secondaryButton("Kembali") { showHome() },
        LinearLayout.LayoutParams(-1, dp(44)).apply { topMargin = dp(8) })
    animateScreenEntrance()
}

internal fun MainActivity.showRecoveryDiagnostics() {
    childScreen = "recovery_diagnostics"
    val prefs = NmaxPreferences.get(this)
    content.removeAllViews()
    content.gravity = Gravity.TOP
    content.setPadding(dp(20), dp(18), dp(20), dp(20))
    content.addView(text("Diagnostik layanan nmaX", 21f, true))
    content.addView(text(
        "Informasi lokal untuk mengetahui apakah watchdog berjalan, layanan berhasil dimulai, dan heartbeat Firebase berhasil dikirim.",
        13f
    ).apply { setTextColor(0xFF7B8698.toInt()) })

    val alarmManager = getSystemService(Context.ALARM_SERVICE) as AlarmManager
    val exactAllowed = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmManager.canScheduleExactAlarms()
    val powerManager = getSystemService(Context.POWER_SERVICE) as PowerManager
    val rows = listOf(
        "Alarm presisi diizinkan" to if (exactAllowed) "Ya" else "Tidak",
        "Bebas optimasi baterai" to if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M || powerManager.isIgnoringBatteryOptimizations(packageName)) "Ya" else "Tidak",
        "Hasil pemulihan boot" to (prefs.getString("diag_boot_result", "Belum ada data") ?: "Belum ada data"),
        "Detail kegagalan boot" to (prefs.getString("diag_boot_error", "-") ?: "-"),
        "Mode watchdog" to (prefs.getString("diag_watchdog_mode", "Belum ada data") ?: "Belum ada data"),
        "Watchdog berikutnya" to diagnosticTime(prefs.getLong("diag_watchdog_next_at", 0L)),
        "Kejadian terakhir" to (prefs.getString("diag_last_event", "-") ?: "-"),
        "Waktu kejadian terakhir" to diagnosticTime(prefs.getLong("diag_last_event_at", 0L)),
        "Layanan dibuat" to diagnosticTime(prefs.getLong("diag_last_service_created_at", 0L)),
        "Perintah mulai layanan" to diagnosticTime(prefs.getLong("diag_last_start_command_at", 0L)),
        "Heartbeat dicoba" to diagnosticTime(prefs.getLong("diag_last_heartbeat_attempt_at", 0L)),
        "Heartbeat berhasil" to diagnosticTime(prefs.getLong("diag_last_heartbeat_success_at", 0L)),
        "Heartbeat gagal" to diagnosticTime(prefs.getLong("diag_last_heartbeat_failure_at", 0L)),
        "Detail heartbeat" to (prefs.getString("diag_last_heartbeat_error", "-") ?: "-"),
        "Watchdog terpanggil" to diagnosticTime(prefs.getLong("diag_last_watchdog_fired_at", 0L)),
        "Pemulihan diminta" to diagnosticTime(prefs.getLong("diag_last_restart_requested_at", 0L)),
        "Pemulihan gagal" to diagnosticTime(prefs.getLong("diag_last_restart_failed_at", 0L)),
        "Detail pemulihan" to (prefs.getString("diag_last_restart_error", "-") ?: "-")
    )
    val list = verticalCard().apply { setPadding(dp(14), dp(12), dp(14), dp(12)) }
    rows.forEach { (label, value) ->
        list.addView(text(label, 12f, true).apply { setTextColor(0xFF778194.toInt()) })
        list.addView(text(value, 14f).apply {
            setTextColor(0xFF202A3A.toInt())
            setPadding(0, dp(2), 0, dp(9))
        })
    }
    val scroll = ScrollView(this).apply { addView(list) }
    content.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f).apply { topMargin = dp(14) })
    val report = buildString {
        appendLine("DIAGNOSTIK KONEKSI nmaX")
        appendLine("Perangkat: ${Build.MANUFACTURER} ${Build.MODEL}")
        appendLine("Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
        appendLine("Waktu laporan: ${diagnosticTime(System.currentTimeMillis())}")
        appendLine()
        rows.forEach { (label, value) ->
            appendLine("$label: $value")
        }
    }
    content.addView(primaryButton("Salin data diagnostik") {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
        clipboard.setPrimaryClip(android.content.ClipData.newPlainText("Diagnostik nmaX", report))
        toast("Data diagnostik disalin. Tempelkan ke chat atau WhatsApp.")
    }, LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(12) })
    content.addView(secondaryButton("Kirim / Bagikan diagnostik") {
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "Diagnostik koneksi nmaX")
            putExtra(Intent.EXTRA_TEXT, report)
        }
        try {
            startActivity(Intent.createChooser(shareIntent, "Kirim diagnostik nmaX"))
        } catch (_: Exception) {
            toast("Tidak ada aplikasi untuk membagikan teks.")
        }
    }, LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(8) })
    content.addView(secondaryButton("Kembali") { showHome() },
        LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(8) })
    animateScreenEntrance()
}

internal fun MainActivity.showCameraDiagnostics() {
    childScreen = "camera_diagnostics"
    content.removeAllViews()
    content.gravity = Gravity.TOP
    content.setPadding(dp(20), dp(18), dp(20), dp(20))
    content.addView(text("Diagnostik Live Camera nmaX", 21f, true))
    content.addView(text("Mencatat proses kamera, CameraX, publikasi video, koneksi LiveKit, perpindahan jaringan, dan pemulihan sesi. Data ini terpisah dari diagnostik ketahanan aplikasi.", 13f).apply {
        setTextColor(0xFF7B8698.toInt())
    })
    val report = CameraDiagnostics.report(this, "CHILD nmaX")
    val reportView = text(report, 12f).apply {
        setTextColor(0xFF202A3A.toInt())
        setPadding(dp(12), dp(12), dp(12), dp(12))
        background = roundedBackground(0xFFFFFFFF.toInt(), 14)
    }
    content.addView(ScrollView(this).apply { addView(reportView) },
        LinearLayout.LayoutParams(-1, 0, 1f).apply { topMargin = dp(12) })
    content.addView(primaryButton("Salin laporan Live Camera") {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
        clipboard.setPrimaryClip(android.content.ClipData.newPlainText("Diagnostik Live Camera nmaX", report))
        toast("Laporan Live Camera disalin.")
    }, LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(10) })
    content.addView(secondaryButton("WhatsApp Diagnostik") {
        val uri = Uri.parse("https://wa.me/6282233886876?text=" + Uri.encode(report))
        try { startActivity(Intent(Intent.ACTION_VIEW, uri)) }
        catch (_: Exception) { toast("WhatsApp atau browser tidak tersedia.") }
    }, LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(8) })
    content.addView(secondaryButton("Hapus riwayat diagnostik") {
        android.app.AlertDialog.Builder(this)
            .setTitle("Hapus riwayat diagnostik?")
            .setMessage("Semua catatan Live Camera yang tersimpan di HP nmaX ini akan dihapus. Laporan yang sudah disalin atau dikirim tidak terpengaruh.")
            .setNegativeButton("Batal", null)
            .setPositiveButton("Hapus") { _, _ ->
                CameraDiagnostics.clear(this)
                toast("Riwayat diagnostik nmaX berhasil dibersihkan.")
                showCameraDiagnostics()
            }
            .show()
    }, LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(8) })
    content.addView(secondaryButton("Perbarui laporan") { showCameraDiagnostics() },
        LinearLayout.LayoutParams(-1, dp(44)).apply { topMargin = dp(8) })
    content.addView(secondaryButton("Kembali") { showHome() },
        LinearLayout.LayoutParams(-1, dp(44)).apply { topMargin = dp(8) })
    animateScreenEntrance()
}

internal fun MainActivity.diagnosticTime(value: Long): String =
    if (value <= 0L) "Belum ada data" else java.text.SimpleDateFormat(
        "dd/MM/yyyy HH:mm:ss", java.util.Locale.getDefault()
    ).format(java.util.Date(value))
