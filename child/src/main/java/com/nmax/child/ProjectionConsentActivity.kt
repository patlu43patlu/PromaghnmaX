package com.nmax.child

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper

/**
 * Transparent, task-light Activity used only to launch Android's own
 * MediaProjection consent screen after an explicit Parent mirror request.
 * It contains no app permission UI and never approves the system dialog.
 */
class ProjectionConsentActivity : Activity() {
    private val handler = Handler(Looper.getMainLooper())
    private val requestCode = 5106
    private var finished = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        beginConsentFlow()
    }

    private fun beginConsentFlow() {
        // First reuse the current projection. A temporary LiveKit disconnect or
        // mobile-network handover must not cause a fresh Android consent popup.
        if (ScreenMirrorService.tryReuseActiveSessionForParentRequest()) {
            finishQuietly()
            return
        }

        // A fresh consent dialog is required only when the existing projection
        // is no longer usable (service stopped, capture revoked, or Room disconnected).
        if (isScreenMirrorServiceRunning()) {
            val stopIntent = Intent(this, ScreenMirrorService::class.java).apply {
                action = ScreenMirrorService.ACTION_STOP
            }
            try {
                startService(stopIntent)
            } catch (_: Exception) {
                stopService(stopIntent)
            }
            waitForOldServiceToStop(0)
        } else {
            launchSystemConsent()
        }
    }

    @Suppress("DEPRECATION")
    private fun isScreenMirrorServiceRunning(): Boolean {
        val manager = getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager
        return manager.getRunningServices(Int.MAX_VALUE).any {
            it.service.className == ScreenMirrorService::class.java.name
        }
    }

    private fun waitForOldServiceToStop(attempt: Int) {
        if (isFinishing || finished) return
        if (!isScreenMirrorServiceRunning()) {
            launchSystemConsent()
            return
        }
        if (attempt >= 20) {
            finishQuietly()
            return
        }
        handler.postDelayed({ waitForOldServiceToStop(attempt + 1) }, 150L)
    }

    private fun launchSystemConsent() {
        if (isFinishing || finished) return
        try {
            val manager = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            startActivityForResult(manager.createScreenCaptureIntent(), requestCode)
        } catch (_: Exception) {
            finishQuietly()
        }
    }

    @Deprecated("Deprecated Android Activity result API retained for compatibility.")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != this.requestCode) return
        if (resultCode == RESULT_OK && data != null) {
            NmaxPreferences.get(this).edit()
                .putBoolean("screen_mirror_permission_ever_granted", true)
                .apply()
            val serviceIntent = Intent(this, ScreenMirrorService::class.java).apply {
                action = ScreenMirrorService.ACTION_START
                putExtra(ScreenMirrorService.EXTRA_RESULT_CODE, resultCode)
                putExtra(ScreenMirrorService.EXTRA_RESULT_DATA, data)
            }
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(serviceIntent)
                else startService(serviceIntent)
            } catch (_: Exception) {
                // Keep this transparent Activity UI-free; user can retry from Parent.
            }
        }
        finishQuietly()
    }

    private fun finishQuietly() {
        if (finished) return
        finished = true
        handler.removeCallbacksAndMessages(null)
        finish()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }
}
