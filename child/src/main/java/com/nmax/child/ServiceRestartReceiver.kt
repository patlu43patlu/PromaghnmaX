package com.nmax.child

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.app.AlarmManager
import android.app.PendingIntent
import android.os.SystemClock
import android.app.Notification
import android.app.NotificationManager
import android.util.Log
import android.os.Build

class NmaxRecoveryReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val prefs = NmaxPreferences.get(context)
        recordDiag(context, "watchdog_fired")
        prefs.edit().putLong("diag_last_watchdog_fired_at", System.currentTimeMillis()).apply()
        val code = prefs.getString("paired_code", null)
        if (code.isNullOrBlank()) return

        // Re-arm recovery from the receiver itself, not only from the service.
        // If Android kills DeviceStatusService again before it can schedule its
        // next alarm, this independent one-shot watchdog still gets another try.
        scheduleNextStatusRecovery(context)

        try {
            val serviceIntent = Intent(context, DeviceStatusService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(serviceIntent)
            } else {
                context.startService(serviceIntent)
            }
            recordDiag(context, "restart_requested")
            prefs.edit().putLong("diag_last_restart_requested_at", System.currentTimeMillis()).apply()
            Log.i("NmaxRecovery", "Receiver berhasil meminta layanan Child aktif kembali.")
        } catch (e: Exception) {
            recordDiag(context, "restart_failed", e.javaClass.simpleName + ": " + (e.message ?: ""))
            prefs.edit().putLong("diag_last_restart_failed_at", System.currentTimeMillis())
                .putString("diag_last_restart_error", e.javaClass.simpleName + ": " + (e.message ?: "").take(220)).apply()
            Log.e("NmaxRecovery", "Gagal memulai ulang layanan status Child.", e)
            // Keep a visible diagnostic so a blocked restart is not silently hidden.
            try {
                val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                val builder = if (Build.VERSION.SDK_INT >= 26) {
                    Notification.Builder(context, "nmax_device_status")
                } else {
                    Notification.Builder(context)
                }
                val notification = builder
                    .setSmallIcon(android.R.drawable.stat_notify_error)
                    .setContentTitle("nmaX: pemulihan tertahan")
                    .setContentText(e.javaClass.simpleName + ": " + (e.localizedMessage ?: "Layanan belum dapat dimulai"))
                    .setOngoing(false)
                    .setAutoCancel(true)
                    .build()
                manager.notify(7421, notification)
            } catch (notifyError: Exception) {
                Log.e("NmaxRecovery", "Notifikasi diagnostik juga gagal ditampilkan.", notifyError)
            }
        }
    }

    private fun scheduleNextStatusRecovery(context: Context) {
        try {
            val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            val restartIntent = Intent(context, NmaxRecoveryReceiver::class.java)
            val pendingIntent = PendingIntent.getBroadcast(
                context, 7422, restartIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or
                    (if (Build.VERSION.SDK_INT >= 23) PendingIntent.FLAG_IMMUTABLE else 0)
            )
            val delayMs = 10 * 60_000L
            val triggerAt = SystemClock.elapsedRealtime() + delayMs
            val exactAllowed = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
                alarmManager.canScheduleExactAlarms()
            val alarmMode = if (exactAllowed) {
                alarmManager.setExactAndAllowWhileIdle(
                    AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerAt, pendingIntent
                )
                "exact_allow_idle"
            } else {
                alarmManager.setAndAllowWhileIdle(
                    AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerAt, pendingIntent
                )
                "inexact_allow_idle"
            }
            NmaxPreferences.get(context).edit()
                .putLong("diag_watchdog_next_at", System.currentTimeMillis() + delayMs)
                .putString("diag_watchdog_mode", alarmMode)
                .apply()
            recordDiag(context, "watchdog_rescheduled", "mode=$alarmMode;delayMs=$delayMs;exactAllowed=$exactAllowed")
        } catch (e: Exception) {
            recordDiag(context, "watchdog_schedule_failed", e.javaClass.simpleName + ": " + (e.message ?: ""))
            Log.e("NmaxRecovery", "Gagal menjadwalkan watchdog layanan status berikutnya.", e)
        }
    }

    private fun recordDiag(context: Context, event: String, detail: String = "") {
        try {
            val prefs = NmaxPreferences.get(context)
            val now = System.currentTimeMillis()
            val edit = prefs.edit().putString("diag_last_event", event).putLong("diag_last_event_at", now)
            if (event == "watchdog_fired") edit.putLong("diag_last_recovery_at", now)
            if (event == "watchdog_rescheduled") edit.putLong("diag_last_watchdog_scheduled_at", now)
            if (event == "restart_requested") edit.putLong("diag_last_restart_requested_at", now)
            if (event == "restart_failed") edit.putLong("diag_last_restart_failed_at", now)
            if (event == "watchdog_schedule_failed") edit.putLong("diag_last_watchdog_schedule_failed_at", now)
            if (detail.isNotBlank()) edit.putString("diag_last_detail", detail.take(240))
            edit.apply()
            Log.i("NmaxServiceDiag", event + if (detail.isBlank()) "" else " " + detail)
        } catch (e: Exception) {
            Log.w("NmaxServiceDiag", "Gagal menyimpan diagnostik recovery", e)
        }
    }

}
