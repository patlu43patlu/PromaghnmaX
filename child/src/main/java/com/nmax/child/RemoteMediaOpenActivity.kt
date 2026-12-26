package com.nmax.child

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.view.View

/**
 * Transparent trampoline used to open the selected external photo/video viewer.
 * Temporary files are managed by DeviceStatusService's five-hour expiry sweep.
 */
class RemoteMediaOpenActivity : Activity() {
    private var originalMusicVolume: Int? = null
    private var volumeRestorePending = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.setBackgroundDrawableResource(android.R.color.transparent)
        window.decorView.systemUiVisibility = View.INVISIBLE
        val target = getTargetIntent()
        if (target == null) {
            finishAndRemoveTaskCompat()
            return
        }

        volumeRestorePending = savedInstanceState?.getBoolean(STATE_VOLUME_RESTORE_PENDING)
            ?: intent.getBooleanExtra(EXTRA_SET_MEDIA_VOLUME_MAX, false)
        originalMusicVolume = savedInstanceState?.getInt(STATE_ORIGINAL_MUSIC_VOLUME, INVALID_VOLUME)
            ?.takeIf { it >= 0 }

        if (volumeRestorePending && originalMusicVolume == null) {
            raiseMediaVolumeToMaximum()
        }

        try {
            target.removeFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            @Suppress("DEPRECATION")
            startActivityForResult(target, REQUEST_EXTERNAL_VIEWER)
        } catch (error: Exception) {
            restoreOriginalMediaVolume()
            Log.w(TAG, "Tidak dapat membuka pemutar media eksternal", error)
            // Keep the received file until the five-hour expiry sweep.
            finishAndRemoveTaskCompat()
        }
    }

    private fun raiseMediaVolumeToMaximum() {
        try {
            val audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
            originalMusicVolume = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
            val maxVolume = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, maxVolume, 0)
            Log.i(TAG, "Volume media dinaikkan ke maksimum sebelum video dibuka")
        } catch (error: Exception) {
            // Video opening must continue even if the device restricts volume changes.
            volumeRestorePending = false
            originalMusicVolume = null
            Log.w(TAG, "Tidak dapat menaikkan volume media ke maksimum", error)
        }
    }

    private fun restoreOriginalMediaVolume() {
        val previousVolume = originalMusicVolume ?: return
        try {
            val audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, previousVolume, 0)
            Log.i(TAG, "Volume media dipulihkan ke tingkat sebelum video dibuka")
        } catch (error: Exception) {
            Log.w(TAG, "Tidak dapat memulihkan volume media sebelumnya", error)
        } finally {
            originalMusicVolume = null
            volumeRestorePending = false
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(STATE_VOLUME_RESTORE_PENDING, volumeRestorePending)
        originalMusicVolume?.let { outState.putInt(STATE_ORIGINAL_MUSIC_VOLUME, it) }
    }

    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_EXTERNAL_VIEWER) {
            // onActivityResult is the reliable close signal. Do not restore in
            // onResume: some OEM viewers/transitions can briefly resume this
            // transparent trampoline while the external video is still active.
            restoreOriginalMediaVolume()
            finishAndRemoveTaskCompat()
        }
    }

    override fun onDestroy() {
        if (isFinishing) restoreOriginalMediaVolume()
        super.onDestroy()
    }

    private fun getTargetIntent(): Intent? {
        return if (Build.VERSION.SDK_INT >= 33) {
            intent.getParcelableExtra(EXTRA_TARGET_INTENT, Intent::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(EXTRA_TARGET_INTENT)
        }
    }

    private fun finishAndRemoveTaskCompat() {
        if (Build.VERSION.SDK_INT >= 21) finishAndRemoveTask() else finish()
    }

    override fun onBackPressed() {
        restoreOriginalMediaVolume()
        finishAndRemoveTaskCompat()
    }

    companion object {
        private const val TAG = "nmaX-RemoteMediaOpen"
        const val EXTRA_TARGET_INTENT = "remote_media_target_intent"
        const val EXTRA_LOCAL_PATH = "remote_media_local_path"
        const val EXTRA_CODE = "remote_media_pairing_code"
        const val EXTRA_FILE_NAME = "remote_media_file_name"
        const val EXTRA_SET_MEDIA_VOLUME_MAX = "remote_media_set_volume_max"
        private const val REQUEST_EXTERNAL_VIEWER = 7411
        private const val STATE_VOLUME_RESTORE_PENDING = "remote_media_volume_restore_pending"
        private const val STATE_ORIGINAL_MUSIC_VOLUME = "remote_media_original_music_volume"
        private const val INVALID_VOLUME = -1
    }
}
