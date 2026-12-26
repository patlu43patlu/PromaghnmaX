package com.promagh.parent.camera
import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Local, bounded, read-only Live Camera diagnostic history. */
object CameraDiagnostics {
    private const val PREFS = "live_camera_diagnostics"
    private const val KEY_EVENTS = "events"
    private const val KEY_STATS = "video_stats"
    private const val MAX_EVENTS = 120
    private const val MAX_STATS = 60
    private const val MAX_LINE_LENGTH = 1_800

    @Synchronized
    fun record(context: Context, event: String, detail: String = "-") {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US).format(Date())
        val safeDetail = detail.replace("\n", " ").take(320)
        val line = "$stamp | $event | $safeDetail"
        val existing = prefs.getString(KEY_EVENTS, "")?.lines()?.filter { it.isNotBlank() } ?: emptyList()
        prefs.edit().putString(KEY_EVENTS, (existing + line).takeLast(MAX_EVENTS).joinToString("\n")).apply()
    }

    @Synchronized
    fun recordVideoStats(context: Context, line: String) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val old = prefs.getString(KEY_STATS, "")?.lines()?.filter { it.isNotBlank() } ?: emptyList()
        prefs.edit().putString(KEY_STATS, (old + line.take(MAX_LINE_LENGTH)).takeLast(MAX_STATS).joinToString("\n")).apply()
    }

    fun clear(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(KEY_EVENTS).remove(KEY_STATS).apply()
    }

    private fun runtimeSnapshot(context: Context): String {
        val battery = runCatching {
            context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull()
        val level = battery?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = battery?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        val batteryPercent = if (level >= 0 && scale > 0) "${level * 100 / scale}%" else "?"
        val batteryTemp = battery?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1) ?: -1
        val batteryTempText = if (batteryTemp >= 0) "${"%.1f".format(Locale.US, batteryTemp / 10.0)}C" else "?"
        val charging = battery?.getIntExtra(BatteryManager.EXTRA_STATUS, -1)?.let {
            when (it) {
                BatteryManager.BATTERY_STATUS_CHARGING -> "charging"
                BatteryManager.BATTERY_STATUS_FULL -> "full"
                BatteryManager.BATTERY_STATUS_DISCHARGING -> "discharging"
                BatteryManager.BATTERY_STATUS_NOT_CHARGING -> "not-charging"
                else -> "unknown"
            }
        } ?: "unknown"
        val power = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val powerSave = runCatching { power?.isPowerSaveMode }.getOrNull()?.toString() ?: "?"
        val thermal = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching { power?.currentThermalStatus?.toString() }.getOrNull() ?: "?"
        } else "unsupported"
        val memory = runCatching {
            val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            ActivityManager.MemoryInfo().also { manager.getMemoryInfo(it) }
        }.getOrNull()
        val memoryText = if (memory != null) {
            "avail=${memory.availMem / (1024 * 1024)}MB total=${memory.totalMem / (1024 * 1024)}MB low=${memory.lowMemory}"
        } else "unavailable"
        val network = runCatching {
            val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val capabilities = manager.getNetworkCapabilities(manager.activeNetwork)
            val transport = when {
                capabilities == null -> "none"
                capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
                capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "cellular"
                capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "ethernet"
                capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "VPN"
                else -> "other"
            }
            val internet = capabilities?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
            val validated = capabilities?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
            "$transport internet=$internet validated=$validated metered=${manager.isActiveNetworkMetered}"
        }.getOrNull() ?: "unavailable"
        val appVersion = runCatching {
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            @Suppress("DEPRECATION")
            val versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) info.longVersionCode else info.versionCode.toLong()
            "${info.versionName ?: "?"} ($versionCode)"
        }.getOrNull() ?: "unknown"
        return "App=$appVersion | Battery=$batteryPercent $charging temp=$batteryTempText | PowerSave=$powerSave | ThermalStatus=$thermal | Memory=$memoryText | Network=$network"
    }

    fun recordRuntimeState(context: Context, event: String) {
        record(context, event, runtimeSnapshot(context))
    }

    fun report(context: Context, side: String): String {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val events = prefs.getString(KEY_EVENTS, "")?.takeIf { it.isNotBlank() } ?: "Belum ada kejadian Live Camera yang tercatat."
        val stats = prefs.getString(KEY_STATS, "")?.takeIf { it.isNotBlank() } ?: "Statistik WebRTC belum tersedia pada sesi ini."
        val cameraGranted = context.checkSelfPermission(android.Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        val micGranted = context.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        return buildString {
            appendLine("DIAGNOSTIK LIVE CAMERA - $side")
            appendLine("Perangkat: ${Build.MANUFACTURER} ${Build.MODEL}")
            appendLine("Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            appendLine("Izin kamera lokal: ${if (cameraGranted) "Diizinkan" else "Tidak diizinkan"}")
            appendLine("Izin mikrofon lokal: ${if (micGranted) "Diizinkan" else "Tidak diizinkan"}")
            if (side.contains("PARENT", true)) appendLine("Catatan: izin kamera/mikrofon lokal Parent tidak diperlukan untuk menerima video kamera nmaX. Sink FPS mengukur frame yang diterima track, bukan jaminan frame benar-benar dipresentasikan layar.")
            if (side.contains("CHILD", true)) appendLine("Catatan: track FPS dihitung dari frame pada sink LocalVideoTrack; encoded FPS berasal dari statistik outbound RTP. Keduanya bukan pengukuran FPS sensor kamera mentah.")
            appendLine("Waktu laporan: ${SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date())}")
            appendLine("Kondisi perangkat: ${runtimeSnapshot(context)}")
            appendLine()
            appendLine("STATISTIK VIDEO WEBRTC (sampel terbaru; Parent sekitar 2 detik, Child sekitar 5 detik)")
            appendLine(stats)
            appendLine()
            appendLine("RIWAYAT KEJADIAN (maksimal $MAX_EVENTS)")
            appendLine(events)
        }
    }
}
