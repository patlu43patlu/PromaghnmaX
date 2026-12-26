package com.promagh.parent.livekit

import com.promagh.parent.camera.CameraDiagnostics

import android.content.Context
import android.os.SystemClock
import io.livekit.android.room.track.VideoTrack
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger

internal class RemoteRtcStatsMonitor(
    private val context: Context,
    private val scope: CoroutineScope,
    private val isActive: (VideoTrack) -> Boolean,
    private val renderedFrames: AtomicInteger,
    private val frameWidth: AtomicInteger,
    private val frameHeight: AtomicInteger,
    private val formatMetric: (Double?, String) -> String,
    private val formatBitrate: (Long?) -> String
) {
    fun start(track: VideoTrack): Job {
        CameraDiagnostics.record(context, "PARENT_WEBRTC_STATS_STARTED", "membaca statistik inbound, decoder, render, dan ICE")
        return scope.launch {
            var previousBytes: Long? = null
            var previousPacketsReceived: Long? = null
            var previousPacketsLost: Long? = null
            var previousFramesDecoded: Long? = null
            var previousFramesDropped: Long? = null
            var previousDecodeTime: Double? = null
            var previousJitterDelay: Double? = null
            var previousJitterEmitted: Long? = null
            var previousNack: Long? = null
            var previousPli: Long? = null
            var previousFir: Long? = null
            var previousFreeze: Long? = null
            var previousFreezeDuration: Double? = null
            var previousAt = SystemClock.elapsedRealtime()
            var lastRuntimeSampleAt = 0L
            while (isActive(track)) {
                delay(2_000L)
                if (!isActive(track)) break
                try {
                    val stats = RtcVideoStatsSnapshot.from(track.getRTCStats(), "inbound")
                    val now = SystemClock.elapsedRealtime()
                    if (lastRuntimeSampleAt == 0L || now - lastRuntimeSampleAt >= 30_000L) {
                        CameraDiagnostics.recordRuntimeState(context, "PARENT_DEVICE_STATE")
                        lastRuntimeSampleAt = now
                    }
                    val elapsed = (now - previousAt).coerceAtLeast(1L)
                    val bitrate = stats?.bitrateBpsSince(previousBytes, elapsed)
                    if (stats?.bytes != null) previousBytes = stats.bytes
                    val renderedDelta = renderedFrames.getAndSet(0)
                    val renderFps = renderedDelta * 1_000.0 / elapsed
                    previousAt = now
                    if (stats == null) {
                        CameraDiagnostics.recordVideoStats(context, "${System.currentTimeMillis()} | RX | statistik WebRTC belum tersedia | sink FPS ${formatMetric(renderFps, "")}")
                    } else {
                        fun delta(current: Long?, previous: Long?): Long? =
                            if (current != null && previous != null && current >= previous) current - previous else null
                        fun deltaDouble(current: Double?, previous: Double?): Double? =
                            if (current != null && previous != null && current >= previous) current - previous else null
                        val receivedDelta = delta(stats.packetsReceived, previousPacketsReceived)
                        val lostDelta = delta(stats.packetsLost, previousPacketsLost)
                        val loss = if (receivedDelta != null && lostDelta != null && receivedDelta + lostDelta > 0L) {
                            "${"%.1f".format(Locale.US, lostDelta * 100.0 / (receivedDelta + lostDelta))}%"
                        } else "belum tersedia"
                        val decodedDelta = delta(stats.framesDecoded, previousFramesDecoded)
                        val droppedDelta = delta(stats.framesDropped, previousFramesDropped)
                        val decodeTimeDelta = deltaDouble(stats.totalDecodeTimeSeconds, previousDecodeTime)
                        val jitterDelayDelta = deltaDouble(stats.jitterBufferDelaySeconds, previousJitterDelay)
                        val jitterEmittedDelta = delta(stats.jitterBufferEmittedCount, previousJitterEmitted)
                        val decodeMsPerFrame = if (decodeTimeDelta != null && decodedDelta != null && decodedDelta > 0L)
                            decodeTimeDelta * 1_000.0 / decodedDelta else null
                        val jitterBufferMs = if (jitterDelayDelta != null && jitterEmittedDelta != null && jitterEmittedDelta > 0L)
                            jitterDelayDelta * 1_000.0 / jitterEmittedDelta else null
                        val nackDelta = delta(stats.nackCount, previousNack)
                        val pliDelta = delta(stats.pliCount, previousPli)
                        val firDelta = delta(stats.firCount, previousFir)
                        val freezeDelta = delta(stats.freezeCount, previousFreeze)
                        val freezeDurationDelta = deltaDouble(stats.totalFreezesDurationSeconds, previousFreezeDuration)
                        val icePath = "ICE ${stats.localProtocol ?: "?"}/${stats.remoteProtocol ?: "?"}" +
                            " | kandidat ${stats.localCandidateType ?: "?"}->${stats.remoteCandidateType ?: "?"}" +
                            " | TURN ${stats.relayProtocol ?: "-"} | pair ${stats.candidatePairState ?: "?"}"
                        val line = "${System.currentTimeMillis()} | RX | sink FPS ${formatMetric(renderFps, "")} | decoded FPS ${formatMetric(stats.fps, "")} | decoder frame ${stats.frameWidth ?: "?"}x${stats.frameHeight ?: "?"} | RX sink frame ${frameWidth.get()}x${frameHeight.get()} | bitrate ${formatBitrate(bitrate)} | jitter ${formatMetric(stats.jitterMs, " ms")} | loss ${loss} | RTT ${formatMetric(stats.rttMs, " ms")} | decoded Δ ${decodedDelta ?: "?"} | drop Δ ${droppedDelta ?: "?"} | decode ${formatMetric(decodeMsPerFrame, " ms/frame")} | codec ${stats.codecMimeType ?: "?"} | decoder ${stats.decoderImplementation ?: "?"} hw=${stats.powerEfficientCodec ?: "?"} | target ${formatBitrate(stats.targetBitrateBps)} | JB ${formatMetric(jitterBufferMs, " ms")} | freeze Δ ${freezeDelta ?: "?"}/${formatMetric(freezeDurationDelta, " s")} | NACK/PLI/FIR ${nackDelta ?: "?"}/${pliDelta ?: "?"}/${firDelta ?: "?"} | packets ${receivedDelta ?: "?"}/lost ${lostDelta ?: "?"} | avail in/out ${formatBitrate(stats.availableIncomingBitrateBps)}/${formatBitrate(stats.availableOutgoingBitrateBps)} | ${icePath}"
                        CameraDiagnostics.recordVideoStats(context, line)
                        if (stats.packetsReceived != null) previousPacketsReceived = stats.packetsReceived
                        if (stats.packetsLost != null) previousPacketsLost = stats.packetsLost
                        if (stats.framesDecoded != null) previousFramesDecoded = stats.framesDecoded
                        if (stats.framesDropped != null) previousFramesDropped = stats.framesDropped
                        if (stats.totalDecodeTimeSeconds != null) previousDecodeTime = stats.totalDecodeTimeSeconds
                        if (stats.jitterBufferDelaySeconds != null) previousJitterDelay = stats.jitterBufferDelaySeconds
                        if (stats.jitterBufferEmittedCount != null) previousJitterEmitted = stats.jitterBufferEmittedCount
                        if (stats.nackCount != null) previousNack = stats.nackCount
                        if (stats.pliCount != null) previousPli = stats.pliCount
                        if (stats.firCount != null) previousFir = stats.firCount
                        if (stats.freezeCount != null) previousFreeze = stats.freezeCount
                        if (stats.totalFreezesDurationSeconds != null) previousFreezeDuration = stats.totalFreezesDurationSeconds
                    }
                } catch (error: Exception) {
                    CameraDiagnostics.recordVideoStats(context, "${System.currentTimeMillis()} | RX | pembacaan gagal: ${error.localizedMessage ?: error.javaClass.simpleName}")
                }
            }
        }
    }
}
