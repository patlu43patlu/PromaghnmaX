package com.promagh.parent.livekit

import android.content.Context
import android.os.Handler
import android.os.SystemClock
import android.view.View
import android.widget.TextView
import io.livekit.android.renderer.TextureViewRenderer
import io.livekit.android.room.track.VideoTrack
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import livekit.org.webrtc.VideoSink
import livekit.org.webrtc.RendererCommon
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * Coordinates attachment of incoming LiveKit video tracks and frame observation.
 * Session ownership and view lifecycle remain in MainActivity.
 */
internal class RemoteVideoTrackController(
    private val context: Context,
    private val scope: CoroutineScope,
    private val isPageOpen: () -> Boolean,
    private val activeFeature: () -> String,
    private val getVideoTrack: () -> VideoTrack?,
    private val setVideoTrack: (VideoTrack?) -> Unit,
    private val getFrameSink: () -> VideoSink?,
    private val setFrameSink: (VideoSink?) -> Unit,
    private val frameCount: AtomicInteger,
    private val cameraRenderFrameCount: AtomicInteger,
    private val frameWidth: AtomicInteger,
    private val frameHeight: AtomicInteger,
    private val lastFrameAt: AtomicLong,
    private val setFrameSampleAt: (Long) -> Unit,
    private val frameHandler: Handler,
    private val frameWatchdog: Runnable,
    private val getSearchVisible: () -> Boolean,
    private val hasLivePage: () -> Boolean,
    private val showCameraLivePage: () -> Unit,
    private val isRendererActive: (TextureViewRenderer) -> Boolean,
    private val formatMetric: (Double?, String) -> String,
    private val formatBitrate: (Long?) -> String,
    private val setStatsJob: (Job?) -> Unit,
    private val statusView: () -> TextView?,
    private val onDiagnostic: (String, String) -> Unit
) {
    fun applyScreenScaling(renderer: TextureViewRenderer, fill: Boolean) {
        val scaling = if (fill) RendererCommon.ScalingType.SCALE_ASPECT_FILL
            else RendererCommon.ScalingType.SCALE_ASPECT_FIT
        renderer.setScalingType(scaling)
        renderer.post {
            renderer.setScalingType(scaling)
            renderer.requestLayout()
            renderer.invalidate()
        }
    }

    fun startStats(track: VideoTrack) {
        setStatsJob(
            RemoteRtcStatsMonitor(
                context = context,
                scope = scope,
                isActive = { activeTrack ->
                    isPageOpen() && activeFeature() == "camera" && getVideoTrack() === activeTrack
                },
                renderedFrames = cameraRenderFrameCount,
                frameWidth = frameWidth,
                frameHeight = frameHeight,
                formatMetric = formatMetric,
                formatBitrate = formatBitrate
            ).start(track)
        )
    }

    fun attach(track: VideoTrack, renderer: TextureViewRenderer) {
        if (activeFeature() == "camera") {
            onDiagnostic("PARENT_VIDEO_TRACK_ATTACHED", "renderer menerima video track")
        }
        getVideoTrack()?.let { previous ->
            if (previous !== track) {
                getFrameSink()?.let { previous.removeRenderer(it) }
                previous.removeRenderer(renderer)
            }
        }
        getFrameSink()?.let { oldSink -> track.removeRenderer(oldSink) }
        setVideoTrack(track)
        if (activeFeature() == "camera") startStats(track) else setStatsJob(null)
        if (activeFeature() != "camera") track.addRenderer(renderer)
        else {
            renderer.visibility = View.VISIBLE
            if (!getSearchVisible() && hasLivePage()) track.addRenderer(renderer)
        }

        frameCount.set(0)
        cameraRenderFrameCount.set(0)
        setFrameSampleAt(SystemClock.elapsedRealtime())
        var previousFrameWidth = 0
        var previousFrameHeight = 0
        val sink = VideoSink { frame ->
            val width = frame.buffer.width
            val height = frame.buffer.height
            frameWidth.set(width)
            frameHeight.set(height)
            if (activeFeature() == "screen" &&
                (width != previousFrameWidth || height != previousFrameHeight)) {
                previousFrameWidth = width
                previousFrameHeight = height
                renderer.post {
                    if (isRendererActive(renderer)) {
                        applyScreenScaling(renderer, false)
                    }
                }
            }
            frameCount.incrementAndGet()
            if (activeFeature() == "camera") cameraRenderFrameCount.incrementAndGet()
            lastFrameAt.set(SystemClock.elapsedRealtime())
            if (activeFeature() == "camera" && getSearchVisible()) {
                (context as? android.app.Activity)?.runOnUiThread {
                    if (isPageOpen() && activeFeature() == "camera" &&
                        getVideoTrack() === track && getSearchVisible()) {
                        showCameraLivePage()
                    }
                }
            }
        }
        setFrameSink(sink)
        track.addRenderer(sink)
        lastFrameAt.set(SystemClock.elapsedRealtime())
        frameHandler.removeCallbacks(frameWatchdog)
        frameHandler.post(frameWatchdog)
        if (activeFeature() == "camera") {
            onDiagnostic("PARENT_WAITING_FIRST_FRAME", "track sudah diterima; menunggu frame")
        }
        statusView()?.text = "Track kamera diterima. Menunggu gambar pertama..."
    }
}
