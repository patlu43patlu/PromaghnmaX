package com.nmax.child

import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.Toast

/** User-initiated handoff for the microphone's Android while-in-use restriction. */
class AgoraLiveCameraAudioActivationActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M &&
            checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(android.Manifest.permission.RECORD_AUDIO), REQUEST_AUDIO)
        } else {
            enableAudio()
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != REQUEST_AUDIO) return
        if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
            enableAudio()
        } else {
            Toast.makeText(this, "Izin mikrofon belum diberikan. Audio nmaX tetap mati.", Toast.LENGTH_LONG).show()
            finish()
        }
    }

    private fun enableAudio() {
        try {
            startService(
                Intent(this, AgoraLiveCameraService::class.java)
                    .setAction(AgoraLiveCameraService.ACTION_ENABLE_AUDIO)
            )
        } catch (_: Exception) {
            Toast.makeText(this, "Sesi Agora tidak tersedia. Mulai ulang Live Camera dari Promagh.", Toast.LENGTH_LONG).show()
            finish()
            return
        }
        // Keep this visible activity alive briefly so Android recognizes the microphone handoff as user-initiated.
        Handler(Looper.getMainLooper()).postDelayed({ finish() }, 900L)
    }

    companion object {
        private const val REQUEST_AUDIO = 7532
    }
}
