package com.promagh.parent

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** Asks nmaX to zoom its physical camera over the connected LiveKit room. */
internal fun MainActivity.sendRemoteCameraZoom(ratio: Float) {
    val room = remoteRoom
    if (room == null) {
        toast("Kamera belum tersambung.")
        return
    }
    remoteScope.launch {
        try {
            room.localParticipant.publishData(
                ratio.toString().toByteArray(Charsets.UTF_8),
                topic = "promagh-camera-zoom"
            ).getOrThrow()
            remoteStatusView?.text = "Zoom kamera nmaX: ${ratio}x"
        } catch (error: Throwable) {
            if (error is CancellationException) throw error
            toast("Perintah zoom gagal dikirim: ${error.localizedMessage ?: "coba lagi"}")
        }
    }
}
