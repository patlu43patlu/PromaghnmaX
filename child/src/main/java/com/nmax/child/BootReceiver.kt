package com.nmax.child

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log

/**
 * Restore only the non-camera status service after boot.
 *
 * Camera and microphone are while-in-use resources. Starting their foreground
 * service from BOOT_COMPLETED is not a reliable or permitted way to restore
 * camera capture on Android 13/14. DeviceStatusService remains the standby
 * listener and launches CameraActivationActivity for a fresh Parent request.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action
        if (action != Intent.ACTION_BOOT_COMPLETED &&
            action != Intent.ACTION_MY_PACKAGE_REPLACED
        ) return

        val prefs = NmaxPreferences.get(context)
        val now = System.currentTimeMillis()
        prefs.edit().putString("diag_last_boot_action", action ?: "unknown")
            .putLong("diag_last_boot_receiver_at", now)
            .putString("diag_last_event", "boot_receiver_fired")
            .putLong("diag_last_event_at", now).apply()
        val code = prefs.getString("paired_code", null)
        if (code.isNullOrBlank()) {
            prefs.edit().putString("diag_boot_result", "not_paired").apply()
            return
        }

        try {
            val statusIntent = Intent(context, DeviceStatusService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(statusIntent)
            } else {
                context.startService(statusIntent)
            }
            prefs.edit().putString("diag_boot_result", "start_requested")
                .putLong("diag_boot_start_requested_at", System.currentTimeMillis()).apply()
            Log.i("NmaxRecovery", "Boot receiver requested DeviceStatusService.")
        } catch (e: Exception) {
            val detail = e.javaClass.simpleName + ": " + (e.message ?: "")
            prefs.edit().putString("diag_boot_result", "start_failed")
                .putString("diag_boot_error", detail.take(240))
                .putLong("diag_boot_start_failed_at", System.currentTimeMillis()).apply()
            Log.e("NmaxRecovery", "Boot receiver failed to start DeviceStatusService.", e)
            // The status service will be retried when the Child app is opened.
        }
    }
}
