package com.nmax.child

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import android.util.Log

/**
 * Independent recovery path for RemoteMediaService.
 * It deliberately does not start DeviceStatusService: camera recovery must
 * not wait behind the general Child status notification/service.
 */
class RemoteMediaRecoveryReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val prefs = NmaxPreferences.get(context)
        val code = prefs.getString("paired_code", null)
        val standbyEnabled = prefs.getBoolean("remote_standby_enabled", false)
        val disabledByUser = prefs.getBoolean("remote_standby_disabled_by_user", false)
        if (code.isNullOrBlank() || !standbyEnabled || disabledByUser) return

        // Keep this watchdog alive independently of the status-service watchdog.
        scheduleNextRecovery(context)

        try {
            val mediaIntent = Intent(context, RemoteMediaService::class.java)
                .setAction(RemoteMediaService.ACTION_ENABLE_STANDBY)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(mediaIntent)
            } else {
                context.startService(mediaIntent)
            }
            Log.i("RemoteMediaRecovery", "RemoteMediaService recovery requested independently.")
        } catch (error: Exception) {
            Log.e("RemoteMediaRecovery", "Unable to restart RemoteMediaService.", error)
        }
    }

    private fun scheduleNextRecovery(context: Context) {
        try {
            val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            val restartIntent = Intent(context, RemoteMediaRecoveryReceiver::class.java)
            val pendingIntent = PendingIntent.getBroadcast(
                context,
                RECOVERY_REQUEST_CODE,
                restartIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or
                    (if (Build.VERSION.SDK_INT >= 23) PendingIntent.FLAG_IMMUTABLE else 0)
            )
            val triggerAt = SystemClock.elapsedRealtime() + WATCHDOG_INTERVAL_MS
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                !alarmManager.canScheduleExactAlarms()) {
                alarmManager.setAndAllowWhileIdle(
                    AlarmManager.ELAPSED_REALTIME_WAKEUP,
                    triggerAt,
                    pendingIntent
                )
            } else {
                alarmManager.setExact(
                    AlarmManager.ELAPSED_REALTIME_WAKEUP,
                    triggerAt,
                    pendingIntent
                )
            }
        } catch (error: Exception) {
            Log.e("RemoteMediaRecovery", "Unable to schedule next media recovery.", error)
        }
    }

    companion object {
        private const val RECOVERY_REQUEST_CODE = 7425
        private const val WATCHDOG_INTERVAL_MS = 60_000L
    }
}
