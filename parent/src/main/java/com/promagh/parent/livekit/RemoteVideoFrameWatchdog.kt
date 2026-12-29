package com.promagh.parent.livekit

import android.os.Handler
import android.os.SystemClock
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * Monitors incoming video frames and updates the Parent live-session indicators.
 * The owning Activity supplies state access and view updates through callbacks.
 */
internal class RemoteVideoFrameWatchdog(
    private val handler: Handler,
    private val isPageOpen: () -> Boolean,
    private val hasVideoTrack: () -> Boolean,
    private val activeFeature: () -> String,
    private val screenDeviceState: () -> String,
    private val lastFrameAt: AtomicLong,
    private val frameCount: AtomicInteger,
    private val getFrameSampleAt: () -> Long,
    private val setFrameSampleAt: (Long) -> Unit,
    private val setStatus: (String) -> Unit,
    private val setBufferVisible: (Boolean) -> Unit,
    private val setLiveBadgeVisible: (Boolean) -> Unit
) : Runnable {
    override fun run() {
        if (!isPageOpen()) return

        val trackActive = hasVideoTrack()
        val deviceState = screenDeviceState()
        val screenUnavailable = activeFeature() == "screen" &&
            deviceState in listOf("locked", "screen_off")
        val now = SystemClock.elapsedRealtime()
        val lastFrame = lastFrameAt.get()
        val hasRecentFrame = trackActive && lastFrame > 0L && now - lastFrame < 1_800L

        val sampleAt = getFrameSampleAt()
        if (trackActive && sampleAt > 0L && now - sampleAt >= 1_800L) {
            val elapsed = (now - sampleAt).coerceAtLeast(1L)
            val frames = frameCount.getAndSet(0)
            val fps = (frames * 1_000L / elapsed).toInt()
            setStatus(
                if (hasRecentFrame) "Video diterima • ${fps} FPS"
                else "Video tersendat • 0 FPS"
            )
            setFrameSampleAt(now)
        }

        if (screenUnavailable) {
            setStatus(
                if (deviceState == "locked") {
                    "Layar HP anak terkunci. Gambar disembunyikan oleh layar kunci."
                } else {
                    "Layar HP anak sedang mati. Menunggu layar dinyalakan."
                }
            )
        }

        setBufferVisible(trackActive && !hasRecentFrame && !screenUnavailable)
        // The camera badge stays up during a stall, where it turns red.
        setLiveBadgeVisible(
            if (activeFeature() == "camera") trackActive && lastFrame > 0L
            else hasRecentFrame && !screenUnavailable
        )
        handler.postDelayed(this, 500L)
    }
}
