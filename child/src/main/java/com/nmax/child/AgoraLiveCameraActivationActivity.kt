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

/** Visible handoff required before starting the camera foreground service. */
class AgoraLiveCameraActivationActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.setWindowAnimations(0)
        window.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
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

        val sessionId = intent?.getStringExtra(EXTRA_SESSION_ID).orEmpty()
        val prefs = NmaxPreferences.get(this)
        val standbyEnabled = prefs.getBoolean("remote_standby_enabled", false)
        val disabledByUser = prefs.getBoolean("remote_standby_disabled_by_user", false)
        val cameraGranted = checkSelfPermission(android.Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
        if (!standbyEnabled || disabledByUser || !cameraGranted ||
            !RemoteCameraSessionId.isAgora(sessionId)) {
            finish()
            return
        }

        val serviceIntent = Intent(this, AgoraLiveCameraService::class.java)
            .setAction(AgoraLiveCameraService.ACTION_START)
            .putExtra(AgoraLiveCameraService.EXTRA_SESSION_ID, sessionId)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(serviceIntent)
            else startService(serviceIntent)
        } catch (_: Exception) {
            finish()
            return
        }
        Handler(Looper.getMainLooper()).postDelayed({
            if (!isFinishing) finish()
        }, 1_200L)
    }

    companion object {
        const val EXTRA_SESSION_ID = "com.nmax.child.agora_live_camera_session_id"
    }
}
