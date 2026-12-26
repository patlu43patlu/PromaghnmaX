package com.promagh.parent.livekit

import android.content.Context
import com.promagh.parent.camera.CameraDiagnostics

/**
 * Keeps the Parent-side Live Camera diagnostic event vocabulary in one place.
 * Storage, retention limits, and report formatting remain in CameraDiagnostics.
 */
internal class RemoteCameraSessionDiagnostics(context: Context) {
    private val appContext = context.applicationContext

    fun record(event: String, detail: String) =
        CameraDiagnostics.record(appContext, event, detail)

    fun connectionStarted() =
        record("PARENT_CONNECT_STARTED", "meminta koneksi LiveKit")

    fun liveKitDisconnected() =
        record("PARENT_LIVEKIT_DISCONNECTED", "LiveKit mengakhiri koneksi kamera")

    fun liveKitReconnecting() =
        record("PARENT_LIVEKIT_RECONNECTING", "koneksi LiveKit terputus; sesi dihentikan agar kamera tidak tersambung diam-diam")

    fun liveKitReconnected() =
        record("PARENT_LIVEKIT_RECONNECTED", "LiveKit berhasil tersambung kembali")

    fun trackPublished() =
        record("CHILD_TRACK_PUBLISHED_EVENT", "publikasi video terdeteksi di Parent")

    fun trackSubscribed() =
        record("PARENT_TRACK_SUBSCRIBED", "video track berhasil diterima")

    fun trackUnsubscribed() =
        record("PARENT_TRACK_UNSUBSCRIBED", "video track terlepas")

    fun trackCleared() =
        record("PARENT_CAMERA_TRACK_CLEARED", "track Child terlepas; tampilan video lama disembunyikan")

    fun subscriptionFailed(message: String?) =
        record("PARENT_SUBSCRIPTION_FAILED", message ?: "gagal subscribe track")
}
