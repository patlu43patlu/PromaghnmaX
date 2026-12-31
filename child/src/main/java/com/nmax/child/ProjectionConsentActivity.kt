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
    private val audioPermissionRequestCode = 5107
    private var finished = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        beginConsentFlow()
    }

    private val provider: String
        get() = intent.getStringExtra(EXTRA_PROVIDER) ?: PROVIDER_LIVEKIT

    private fun beginConsentFlow() {
        // Internal playback capture requires Android 10+ and the RECORD_AUDIO
        // runtime permission. If declined, continue with screen video only.
        if (provider == PROVIDER_AGORA && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(android.Manifest.permission.RECORD_AUDIO), audioPermissionRequestCode)
            return
        }
        continueConsentFlow()
    }

    private fun continueConsentFlow() {
        // Preserve LiveKit's existing projection reuse. Agora is a separate
        // transport and always obtains a fresh MediaProjection consent.
        if (provider == PROVIDER_LIVEKIT &&
            ScreenMirrorService.tryReuseActiveSessionForParentRequest()) {
            finishQuietly()
            return
        }

        if (isAnyScreenMirrorServiceRunning()) {
            stopOldScreenMirrorServices()
            waitForOldServiceToStop(0)
        } else {
            launchSystemConsent()
        }
    }

    private fun stopOldScreenMirrorServices() {
        // stopService does not instantiate a service that is not running.
        stopService(Intent(this, ScreenMirrorService::class.java))
        stopService(Intent(this, AgoraScreenMirrorService::class.java))
    }

    @Suppress("DEPRECATION")
    private fun isAnyScreenMirrorServiceRunning(): Boolean {
        val manager = getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager
        val running = manager.getRunningServices(Int.MAX_VALUE).map { it.service.className }.toSet()
        return ScreenMirrorService::class.java.name in running ||
            AgoraScreenMirrorService::class.java.name in running
    }

    private fun waitForOldServiceToStop(attempt: Int) {
        if (isFinishing || finished) return
        if (!isAnyScreenMirrorServiceRunning()) {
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

    @Deprecated("Deprecated Android permission result API retained for compatibility.")
    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == audioPermissionRequestCode) {
            // Video sharing remains available even when the user declines audio.
            continueConsentFlow()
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
            val commandAtMs = intent.getLongExtra(EXTRA_SESSION_COMMAND_AT_MS, System.currentTimeMillis())
            val serviceIntent = if (provider == PROVIDER_AGORA) {
                Intent(this, AgoraScreenMirrorService::class.java).apply {
                    action = AgoraScreenMirrorService.ACTION_START
                    putExtra(AgoraScreenMirrorService.EXTRA_RESULT_CODE, resultCode)
                    putExtra(AgoraScreenMirrorService.EXTRA_RESULT_DATA, data)
                    putExtra(AgoraScreenMirrorService.EXTRA_SESSION_COMMAND_AT_MS, commandAtMs)
                }
            } else {
                Intent(this, ScreenMirrorService::class.java).apply {
                    action = ScreenMirrorService.ACTION_START
                    putExtra(ScreenMirrorService.EXTRA_RESULT_CODE, resultCode)
                    putExtra(ScreenMirrorService.EXTRA_RESULT_DATA, data)
                }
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

    companion object {
        const val EXTRA_SESSION_COMMAND_AT_MS = "agora_screen_session_command_at_ms"
        const val EXTRA_PROVIDER = "screen_mirror_provider"
        const val PROVIDER_LIVEKIT = "livekit"
        const val PROVIDER_AGORA = "agora"
    }
}
