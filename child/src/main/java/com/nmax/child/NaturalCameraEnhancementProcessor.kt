package com.nmax.child

import io.livekit.android.room.track.CameraPosition
import io.livekit.android.room.track.video.ChainVideoProcessor
import livekit.org.webrtc.JavaI420Buffer
import livekit.org.webrtc.VideoFrame

/**
 * Natural live-camera enhancement.
 *
 * Adds moderate luma edge definition and a restrained chroma lift without
 * changing exposure/brightness. Original frames are forwarded if processing fails.
 */
internal class NaturalCameraEnhancementProcessor(
    initialPosition: CameraPosition = CameraPosition.FRONT,
    private val enabled: Boolean = true
) : ChainVideoProcessor() {
    @Volatile private var cameraPosition: CameraPosition = initialPosition

    fun setCameraPosition(position: CameraPosition) {
        cameraPosition = position
    }
    override fun onFrameCaptured(frame: VideoFrame) {
        // Test-only bypass: forward the original frame without I420 conversion,
        // per-pixel processing, or output-buffer allocation.
        if (!enabled) {
            continueChain(frame)
            return
        }
        val source = try {
            frame.buffer.toI420()
        } catch (_: Throwable) {
            null
        } ?: run {
            continueChain(frame)
            return
        }

        var output: JavaI420Buffer? = null
        try {
            val width = source.width
            val height = source.height
            output = JavaI420Buffer.allocate(width, height)

            val srcY = source.dataY
            val dstY = output.dataY
            val srcStrideY = source.strideY
            val dstStrideY = output.strideY

            // Front camera: lightly suppress sensor grain before sharpening, use
            // gentler edge enhancement to avoid amplifying lamp halos and noise.
            // Rear camera retains the existing enhancement unchanged.
            val front = cameraPosition == CameraPosition.FRONT
            val sharpenPercent = if (front) 8 else 22
            for (y in 0 until height) {
                val srcRow = y * srcStrideY
                val dstRow = y * dstStrideY
                for (x in 0 until width) {
                    val center = srcY.get(srcRow + x).toInt() and 0xFF
                    val enhanced = if (x > 0 && x < width - 1 && y > 0 && y < height - 1) {
                        val left = srcY.get(srcRow + x - 1).toInt() and 0xFF
                        val right = srcY.get(srcRow + x + 1).toInt() and 0xFF
                        val up = srcY.get(srcRow - srcStrideY + x).toInt() and 0xFF
                        val down = srcY.get(srcRow + srcStrideY + x).toInt() and 0xFF
                        val neighbours = left + right + up + down
                        val base = if (front) {
                            (center * 88 + (neighbours / 4) * 12) / 100
                        } else center
                        val sharpened = base + ((base * 4 - neighbours) * sharpenPercent) / 400
                        val highlight = if (front && sharpened > 218) {
                            218 + ((sharpened - 218) * 82) / 100
                        } else sharpened
                        highlight.coerceIn(0, 255)
                    } else {
                        center
                    }
                    dstY.put(dstRow + x, enhanced.toByte())
                }
            }

            val chromaWidth = (width + 1) / 2
            val chromaHeight = (height + 1) / 2
            enhanceChroma(source.dataU, output.dataU, source.strideU, output.strideU, chromaWidth, chromaHeight, if (front) 104 else 110)
            enhanceChroma(source.dataV, output.dataV, source.strideV, output.strideV, chromaWidth, chromaHeight, if (front) 104 else 110)

            val processedFrame = VideoFrame(output, frame.rotation, frame.timestampNs)
            try {
                continueChain(processedFrame)
            } finally {
                processedFrame.release()
                output = null
            }
        } catch (_: Throwable) {
            // Enhancement must never interrupt the live camera stream.
            continueChain(frame)
        } finally {
            output?.release()
            source.release()
        }
    }

    private fun enhanceChroma(
        source: java.nio.ByteBuffer,
        destination: java.nio.ByteBuffer,
        sourceStride: Int,
        destinationStride: Int,
        width: Int,
        height: Int,
        saturationPercent: Int,
    ) {
        // A modest 10% saturation lift restores color presence while keeping skin tones restrained.
        for (y in 0 until height) {
            val sourceRow = y * sourceStride
            val destinationRow = y * destinationStride
            for (x in 0 until width) {
                val value = source.get(sourceRow + x).toInt() and 0xFF
                val enhanced = (128 + ((value - 128) * saturationPercent) / 100).coerceIn(0, 255)
                destination.put(destinationRow + x, enhanced.toByte())
            }
        }
    }
}
