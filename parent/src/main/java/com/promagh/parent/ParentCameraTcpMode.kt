package com.promagh.parent

import io.livekit.android.room.Room
import livekit.LivekitRtc

/**
 * Experimental: asks the LiveKit server to move this Parent's media to TCP or back to UDP.
 * Uses LiveKit's test scenarios, so re-check it after every SDK upgrade.
 * It never sends a camera command, so it cannot switch the nmaX camera on by itself.
 */
internal fun MainActivity.switchCameraTransport(useTcp: Boolean) {
    val room = remoteRoom
    if (room == null) {
        toast("Kamera belum tersambung.")
        return
    }
    val label = if (useTcp) "TCP" else "UDP"
    try {
        room.sendSimulateScenario(
            LivekitRtc.SimulateScenario.newBuilder()
                .setSwitchCandidateProtocol(
                    if (useTcp) LivekitRtc.CandidateProtocol.TCP else LivekitRtc.CandidateProtocol.UDP
                )
                .build()
        )
        // The new path only takes effect on a fresh media connection.
        room.sendSimulateScenario(Room.SimulateScenario.SERVER_LEAVE_FULL_RECONNECT)
    } catch (error: Exception) {
        toast("Mode $label gagal: ${error.localizedMessage ?: "coba lagi"}")
        return
    }
    remoteStatusView?.text = "Memindahkan jalur ke $label..."
    toast("Kalau gambar tidak muncul lagi, tutup lalu buka ulang Live Camera.")
}
