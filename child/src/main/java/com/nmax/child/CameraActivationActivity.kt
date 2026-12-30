package com.nmax.child

import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.WindowManager

/**
 * A short-lived transparent foreground handoff. Android grants while-in-use
 * camera access when the camera foreground service is started from this visible
 * Activity, rather than from BOOT_COMPLETED or an alarm receiver.
 */
class CameraActivationActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // This handoff must remain visible/resumed for Android's camera FGS
        // rules, but its window should not animate over the child's current UI.
        // Disabling only this Activity's window animation avoids OEM black
        // transition frames without changing the camera-service startup path.
        window.setWindowAnimations(0)
        window.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        // Keep the transient handoff transparent through Android's system-bar
        // regions as well. On newer Android versions opaque status/navigation
        // bar scrims can otherwise appear as brief black bands.
        window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
        window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        window.setDimAmount(0f)
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT
        window.decorView.systemUiVisibility =
            View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isStatusBarContrastEnforced = false
            window.isNavigationBarContrastEnforced = false
        }

        val prefs = NmaxPreferences.get(this)
        val standbyEnabled = prefs.getBoolean("remote_standby_enabled", false)
        val disabledByUser = prefs.getBoolean("remote_standby_disabled_by_user", false)
        val cameraGranted = checkSelfPermission(android.Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
        if (!standbyEnabled || disabledByUser || !cameraGranted) {
            finish()
            return
        }

        val serviceIntent = Intent(this, RemoteMediaService::class.java)
            .setAction(RemoteMediaService.ACTION_RETRY_CAMERA_SESSION)
            .putExtra(
                RemoteMediaService.EXTRA_SERVER_SLOT,
                intent?.getIntExtra(EXTRA_SERVER_SLOT, 0) ?: 0
            )
            .putExtra(
                RemoteMediaService.EXTRA_SESSION_ID,
                intent?.getStringExtra(EXTRA_SESSION_ID).orEmpty()
            )
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(serviceIntent)
            } else {
                startService(serviceIntent)
            }
        } catch (_: Exception) {
            finish()
            return
        }

        // Keep this Activity resumed long enough for RemoteMediaService to
        // enter foreground before returning to the Child's previous screen.
        Handler(Looper.getMainLooper()).postDelayed({
            if (!isFinishing) finish()
        }, 1_200L)
    }

    companion object {
        const val EXTRA_SERVER_SLOT = "com.nmax.child.camera_activation_server_slot"
        const val EXTRA_SESSION_ID = "com.nmax.child.camera_activation_session_id"
    }
}
