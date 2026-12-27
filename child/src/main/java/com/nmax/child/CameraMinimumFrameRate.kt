package com.nmax.child

import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CaptureRequest
import android.os.SystemClock
import android.util.Range
import androidx.camera.camera2.interop.Camera2CameraControl
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.CaptureRequestOptions
import androidx.camera.camera2.interop.ExperimentalCamera2Interop

// Tuning values for lenses that cannot offer a single 15-30 range.
private const val DARK_BELOW_FPS = 14
private const val BRIGHT_FROM_LUMA = 110.0
private const val BRIGHT_SAMPLES_NEEDED = 3
private const val MIN_DARK_MODE_MS = 20_000L
private const val MIN_NORMAL_MODE_MS = 7_000L

private var autoCamera: androidx.camera.core.Camera? = null
private var darkMode = false
private var modeChangedAt = 0L
private var brightSamples = 0

/**
 * Called when a camera starts. Uses one 15-30 range if the lens has it.
 * Otherwise starts with the camera's own behaviour and lets
 * [adjustFrameRateForLight] switch to 15-15 in the dark.
 */
@androidx.annotation.OptIn(ExperimentalCamera2Interop::class)
internal fun Context.applyMinimumFrameRate(camera: androidx.camera.core.Camera) {
    autoCamera = null
    darkMode = false
    brightSamples = 0
    modeChangedAt = SystemClock.elapsedRealtime()
    try {
        val ranges = Camera2CameraInfo.from(camera.cameraInfo)
            .getCameraCharacteristic(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES)
            .orEmpty()
        val available = ranges.joinToString { "${it.lower}-${it.upper}" }
        val single = ranges
            .filter { it.upper == 30 && it.lower in 15..24 }
            .minByOrNull { it.lower }
        if (single != null) {
            setFrameRateRange(camera, single)
            CameraDiagnostics.record(this, "CAMERA_MIN_FPS", "selected=${single.lower}-${single.upper} available=$available")
            return
        }
        setFrameRateRange(camera, null)
        if (ranges.any { it.lower == 15 && it.upper == 15 }) {
            autoCamera = camera
            CameraDiagnostics.record(this, "CAMERA_AUTO_FPS", "aktif available=$available")
        } else {
            CameraDiagnostics.record(this, "CAMERA_MIN_FPS_UNSUPPORTED", "available=$available")
        }
    } catch (error: Exception) {
        CameraDiagnostics.record(this, "CAMERA_MIN_FPS_FAILED", error.localizedMessage ?: error.javaClass.simpleName)
    }
}

/** Called on every exposure check with the measured FPS and picture brightness. */
internal fun Context.adjustFrameRateForLight(
    camera: androidx.camera.core.Camera,
    fps: Int?,
    luma: Double
) {
    if (camera !== autoCamera) return
    val elapsed = SystemClock.elapsedRealtime() - modeChangedAt
    val nextDark = if (darkMode) {
        brightSamples = if (luma >= BRIGHT_FROM_LUMA) brightSamples + 1 else 0
        !(brightSamples >= BRIGHT_SAMPLES_NEEDED && elapsed >= MIN_DARK_MODE_MS)
    } else {
        fps != null && fps < DARK_BELOW_FPS && elapsed >= MIN_NORMAL_MODE_MS
    }
    if (nextDark == darkMode) return
    try {
        setFrameRateRange(camera, if (nextDark) Range(15, 15) else null)
        darkMode = nextDark
        brightSamples = 0
        modeChangedAt = SystemClock.elapsedRealtime()
        CameraDiagnostics.record(this, "CAMERA_AUTO_FPS", "mode=${if (nextDark) "gelap 15-15" else "normal"} fps=${fps ?: "?"} luma=${luma.toInt()}")
    } catch (error: Exception) {
        CameraDiagnostics.record(this, "CAMERA_MIN_FPS_FAILED", error.localizedMessage ?: error.javaClass.simpleName)
    }
}

/** A null range returns the camera to its own frame-rate behaviour. */
@androidx.annotation.OptIn(ExperimentalCamera2Interop::class)
private fun setFrameRateRange(camera: androidx.camera.core.Camera, range: Range<Int>?) {
    val control = Camera2CameraControl.from(camera.cameraControl)
    if (range == null) {
        control.clearCaptureRequestOptions()
        return
    }
    control.setCaptureRequestOptions(
        CaptureRequestOptions.Builder()
            .setCaptureRequestOption(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, range)
            .build()
    )
}
