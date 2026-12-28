package com.promagh.parent

import android.os.Handler
import android.os.Looper
import com.google.firebase.firestore.FieldValue
import io.livekit.android.room.Room
import livekit.LivekitRtc

/**
 * Experimental: asks the LiveKit server to move this Parent's media from UDP to TCP.
 * Uses LiveKit's test scenarios, so re-check it after every SDK upgrade.
 */
internal fun MainActivity.switchCameraToTcp() {
    val room = remoteRoom
    val code = remoteSessionCode
    if (room == null || code == null) {
        toast("Kamera belum tersambung.")
        return
    }
    try {
        room.sendSimulateScenario(
            LivekitRtc.SimulateScenario.newBuilder()
                .setSwitchCandidateProtocol(LivekitRtc.CandidateProtocol.TCP)
                .build()
        )
        // The new path only takes effect on a fresh media connection.
        room.sendSimulateScenario(Room.SimulateScenario.SERVER_LEAVE_FULL_RECONNECT)
    } catch (error: Exception) {
        toast("Mode TCP gagal: ${error.localizedMessage ?: "coba lagi"}")
        return
    }
    remoteStatusView?.text = "Memindahkan jalur ke TCP..."
    // nmaX may stop its camera while Parent reconnects, so ask it to start again.
    Handler(Looper.getMainLooper()).postDelayed({
        if (remoteSessionCode != code) return@postDelayed
        db.collection("pairingCodes").document(code).update(
            mapOf(
                "remoteCameraCommand" to "start",
                "remoteCameraCommandAt" to FieldValue.serverTimestamp()
            )
        )
    }, 4_000L)
}
