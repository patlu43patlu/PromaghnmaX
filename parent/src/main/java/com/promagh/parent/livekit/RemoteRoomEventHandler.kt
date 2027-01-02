package com.promagh.parent.livekit

import android.view.View
import io.livekit.android.events.RoomEvent
import io.livekit.android.renderer.TextureViewRenderer
import io.livekit.android.room.Room
import io.livekit.android.room.track.RemoteAudioTrack
import io.livekit.android.room.track.RemoteTrackPublication
import io.livekit.android.room.track.VideoTrack
import livekit.org.webrtc.VideoSink
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Handles LiveKit room events and delegates app-specific state changes through callbacks.
 * Live Camera keeps the same room and last rendered frame during a 30-second reconnect grace;
 * screen mirroring retains its existing reconnect behavior.
 */
internal class RemoteRoomEventHandler(
    private val isSessionActive: (String) -> Boolean,
    private val isCameraStartPending: () -> Boolean,
    private val getVideoTrack: () -> VideoTrack?,
    private val getFrameSink: () -> VideoSink?,
    private val setFrameSink: (VideoSink?) -> Unit,
    private val setVideoTrack: (VideoTrack?) -> Unit,
    private val resetFrameState: () -> Unit,
    private val hideLiveIndicators: () -> Unit,
    private val hideRenderer: () -> Unit,
    private val setStatus: (String) -> Unit,
    private val showStatus: () -> Unit,
    private val sendScreenStop: (String) -> Unit,
    private val sendCameraStop: (String) -> Unit,
    private val releaseCameraRoom: (Room) -> Unit,
    private val showCameraSearch: (String) -> Unit,
    private val cameraDisconnected: () -> Unit,
    private val cameraReconnecting: () -> Unit,
    private val cameraReconnected: () -> Unit,
    private val recordTrackPublished: () -> Unit,
    private val showTrackPublished: (String) -> Unit,
    private val trackSubscribed: (VideoTrack, TextureViewRenderer) -> Unit,
    private val recordTrackSubscribed: () -> Unit,
    private val addAudioTrack: (RemoteAudioTrack) -> Unit,
    private val trackUnsubscribed: (VideoTrack) -> Unit,
    private val isResolutionSwitchInProgress: () -> Boolean,
    private val postResolutionRecovery: (Long, () -> Unit) -> Unit,
    private val recordTrackCleared: () -> Unit,
    private val subscriptionFailed: (String, String?) -> Unit,
    private val showSubscriptionFailure: (String, String?) -> Unit,
    private val scope: CoroutineScope,
    private val isCurrentCameraRoom: (Room) -> Boolean
) {
    private var cameraRecoveryJob: Job? = null
    private var recoveringCameraRoom: Room? = null
    private var expiredCameraRoom: Room? = null

    private fun beginCameraRecovery(candidateRoom: Room, code: String, reason: String) {
        if (recoveringCameraRoom === candidateRoom && cameraRecoveryJob?.isActive == true) return
        recoveringCameraRoom = candidateRoom
        cameraReconnecting()
        setStatus("$reason Gambar terakhir dipertahankan. Mencoba menyambungkan kembali selama 30 detik…")
        showStatus()
        cameraRecoveryJob?.cancel()
        cameraRecoveryJob = scope.launch {
            delay(CAMERA_RECONNECT_GRACE_MS)
            if (recoveringCameraRoom !== candidateRoom) return@launch
            if (!isCurrentCameraRoom(candidateRoom) || !isSessionActive("camera")) {
                recoveringCameraRoom = null
                cameraRecoveryJob = null
                return@launch
            }
            recoveringCameraRoom = null
            cameraRecoveryJob = null
            expiredCameraRoom = candidateRoom
            cameraDisconnected()
            getVideoTrack()?.let { track -> getFrameSink()?.let { sink -> track.removeRenderer(sink) } }
            setFrameSink(null)
            setVideoTrack(null)
            resetFrameState()
            hideLiveIndicators()
            hideRenderer()
            setStatus("Koneksi Live Camera tidak pulih dalam 30 detik. Sesi dihentikan.")
            // Ask nmaX to stop immediately when Firestore is reachable. Its own
            // reconnect watchdog remains the offline fallback.
            sendCameraStop(code)
            showCameraSearch("Koneksi Live Camera tidak pulih dalam 30 detik. Kamera nmaX kembali siaga. Tekan Coba Lagi untuk memulai sesi baru.")
            releaseCameraRoom(candidateRoom)
        }
    }

    private fun completeCameraRecovery(candidateRoom: Room) {
        if (recoveringCameraRoom !== candidateRoom || !isCurrentCameraRoom(candidateRoom)) return
        cameraRecoveryJob?.cancel()
        cameraRecoveryJob = null
        recoveringCameraRoom = null
        cameraReconnected()
        setStatus("Koneksi pulih. Melanjutkan Live Camera…")
        showStatus()
    }

    private companion object {
        const val CAMERA_RECONNECT_GRACE_MS = 30_000L
    }
    fun handle(
        event: RoomEvent,
        feature: String,
        code: String,
        candidateRoom: Room,
        renderer: TextureViewRenderer
    ) {
        when (event) {
            is RoomEvent.Disconnected -> {
                if (feature == "screen" && isSessionActive("screen")) {
                    getVideoTrack()?.let { track -> getFrameSink()?.let { sink -> track.removeRenderer(sink) } }
                    setFrameSink(null)
                    setVideoTrack(null)
                    resetFrameState()
                    hideRenderer()
                    setStatus("Koneksi LiveKit berakhir. Sesi pencerminan dihentikan. Tutup lalu buka kembali untuk menyambung.")
                    showStatus()
                    sendScreenStop(code)
                }
                if (feature == "camera" && isSessionActive("camera") && !isCameraStartPending() &&
                    expiredCameraRoom !== candidateRoom) {
                    beginCameraRecovery(candidateRoom, code, "Koneksi Live Camera terputus.")
                }
            }
            is RoomEvent.Reconnecting -> {
                if (feature == "screen" && isSessionActive("screen")) {
                    setStatus("Jaringan berubah. Sedang menyambungkan kembali pencerminan layar…")
                    showStatus()
                }
                if (feature == "camera" && isSessionActive("camera") && !isCameraStartPending()) {
                    beginCameraRecovery(candidateRoom, code, "Koneksi ke nmaX terganggu.")
                }
            }
            is RoomEvent.Reconnected -> {
                if (feature == "camera") completeCameraRecovery(candidateRoom)
                if (feature == "screen" && isSessionActive("screen")) {
                    setStatus("Koneksi pulih. Menunggu gambar layar nmaX…")
                    showStatus()
                }
            }
            is RoomEvent.TrackPublished -> {
                if (feature == "camera") recordTrackPublished()
                (event.publication as? RemoteTrackPublication)?.setSubscribed(true)
                showTrackPublished(feature)
            }
            is RoomEvent.TrackSubscribed -> {
                val track = event.track
                if (feature == "camera" && track is VideoTrack) {
                    completeCameraRecovery(candidateRoom)
                    recordTrackSubscribed()
                }
                if (track is VideoTrack) trackSubscribed(track, renderer)
                else if (track is RemoteAudioTrack) addAudioTrack(track)
            }
            is RoomEvent.TrackUnsubscribed -> {
                val track = event.track
                if (track is VideoTrack && getVideoTrack() === track) {
                    val resolutionSwitchInProgress = feature == "camera" && isResolutionSwitchInProgress()
                    if (feature == "camera" && !resolutionSwitchInProgress) {
                        // During a LiveKit full reconnect the old publication can be
                        // removed before RoomEvent.Reconnecting is emitted. Keep the
                        // last rendered frame and start the same 30-second grace now.
                        if (recoveringCameraRoom !== candidateRoom) {
                            trackUnsubscribed(track)
                            beginCameraRecovery(candidateRoom, code, "Video Live Camera terputus sementara.")
                        }
                    } else {
                        if (feature == "camera") trackUnsubscribed(track)
                        getFrameSink()?.let { sink -> track.removeRenderer(sink) }
                        track.removeRenderer(renderer)
                        setFrameSink(null)
                        setVideoTrack(null)
                        resetFrameState()
                        hideLiveIndicators()
                        if (feature == "screen") {
                            hideRenderer()
                            setStatus("Sesi layar nmaX terputus. Tutup lalu buka kembali Pencerminan Layar untuk menyambung lagi.")
                            showStatus()
                        }
                        if (feature == "camera" && resolutionSwitchInProgress) {
                            setStatus("Mengganti resolusi…")
                            postResolutionRecovery(15_000L) {
                                if (isSessionActive("camera") && getVideoTrack() == null && !isResolutionSwitchInProgress()) {
                                    showCameraSearch("Video tidak kembali setelah ganti resolusi.")
                                }
                            }
                        }
                    }
                }
            }
            is RoomEvent.TrackSubscriptionFailed -> {
                if (feature == "camera") subscriptionFailed(feature, event.exception.localizedMessage)
                showSubscriptionFailure(feature, event.exception.localizedMessage)
            }
            else -> Unit
        }
    }

}
