package com.promagh.parent.livekit

import android.view.View
import io.livekit.android.events.RoomEvent
import io.livekit.android.renderer.TextureViewRenderer
import io.livekit.android.room.Room
import io.livekit.android.room.track.RemoteAudioTrack
import io.livekit.android.room.track.RemoteTrackPublication
import io.livekit.android.room.track.VideoTrack
import livekit.org.webrtc.VideoSink

/**
 * Handles LiveKit room events and delegates app-specific state changes through callbacks.
 * Session recovery policy remains explicit: camera reconnects stop the session rather than
 * silently restarting the Child camera; screen mirroring keeps its existing reconnect behavior.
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
    private val showSubscriptionFailure: (String, String?) -> Unit
) {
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
                if (feature == "camera" && isSessionActive("camera") && !isCameraStartPending()) {
                    cameraDisconnected()
                    getVideoTrack()?.let { track -> getFrameSink()?.let { sink -> track.removeRenderer(sink) } }
                    setFrameSink(null)
                    setVideoTrack(null)
                    resetFrameState()
                    hideLiveIndicators()
                    hideRenderer()
                    setStatus("Sesi kamera terputus. Kamera nmaX tetap mati sampai Anda mencoba lagi.")
                    showCameraSearch("Koneksi Live Camera terputus. Kamera nmaX tetap standby sampai Anda mencoba lagi.")
                }
            }
            is RoomEvent.Reconnecting -> {
                if (feature == "screen" && isSessionActive("screen")) {
                    setStatus("Jaringan berubah. Sedang menyambungkan kembali pencerminan layar…")
                    showStatus()
                }
                if (feature == "camera" && isSessionActive("camera") && !isCameraStartPending()) {
                    cameraReconnecting()
                    showCameraSearch("Koneksi ke nmaX terputus. Sesi dihentikan dan kamera tetap standby sampai Anda mencoba lagi.")
                    candidateRoom.disconnect()
                }
            }
            is RoomEvent.Reconnected -> {
                if (feature == "camera") cameraReconnected()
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
                if (feature == "camera" && track is VideoTrack) recordTrackSubscribed()
                if (track is VideoTrack) trackSubscribed(track, renderer)
                else if (track is RemoteAudioTrack) addAudioTrack(track)
            }
            is RoomEvent.TrackUnsubscribed -> {
                val track = event.track
                if (feature == "camera" && track is VideoTrack) trackUnsubscribed(track)
                if (track is VideoTrack && getVideoTrack() === track) {
                    val resolutionSwitchInProgress = feature == "camera" && isResolutionSwitchInProgress()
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
                    } else if (feature == "camera") {
                        hideRenderer()
                        setStatus("Sesi kamera berakhir karena koneksi terputus. Kamera nmaX tetap mati sampai Promagh meminta sesi baru.")
                        showCameraSearch("Sesi Live Camera terputus. Kamera nmaX tetap standby sampai Anda mencoba lagi.")
                        recordTrackCleared()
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
