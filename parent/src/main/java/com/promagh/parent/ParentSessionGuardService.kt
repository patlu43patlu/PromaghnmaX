package com.promagh.parent

import android.app.Service
import android.content.Intent
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore

/**
 * Stays attached to the Promagh task while a remote viewer is open.
 * Android calls onTaskRemoved when the user swipes that task away.
 */
class ParentSessionGuardService : Service() {
    private var childCode: String? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        childCode = intent?.getStringExtra(EXTRA_CODE) ?: childCode
        return START_NOT_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val code = childCode
        if (code.isNullOrBlank()) {
            stopSelf()
        } else {
            // Camera and its microphone are shared by all LiveKit viewers.
            // Do not send global camera/audio stop commands when one Parent task
            // is removed; LiveKit participant presence determines the last viewer.
            val stopCommands = mapOf(
                "remoteAudioSessionCommand" to "stop",
                "remoteAudioSessionCommandAt" to FieldValue.serverTimestamp(),
                "remoteScreenCommand" to "screen_off",
                "remoteScreenCommandAt" to FieldValue.serverTimestamp(),
                "remoteScreenAudioCommand" to "audio_off",
                "remoteScreenAudioCommandAt" to FieldValue.serverTimestamp()
            )
            FirebaseFirestore.getInstance()
                .collection("pairingCodes")
                .document(code)
                .update(stopCommands)
                .addOnCompleteListener { stopSelf() }

            // Do not keep a background service alive indefinitely if the network is down.
            Handler(Looper.getMainLooper()).postDelayed({ stopSelf() }, 20_000L)
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val EXTRA_CODE = "parent_session_guard_child_code"
    }
}
