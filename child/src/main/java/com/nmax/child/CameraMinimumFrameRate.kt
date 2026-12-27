package com.nmax.child

import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CaptureRequest
import android.util.Range
import androidx.camera.camera2.interop.Camera2CameraControl
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.CaptureRequestOptions
import androidx.camera.camera2.interop.ExperimentalCamera2Interop

/**
 * Keeps auto exposure from dropping the camera below about 15 FPS in dark rooms.
 * Does nothing when the lens offers no suitable range.
 */
@androidx.annotation.OptIn(ExperimentalCamera2Interop::class)
internal fun Context.applyMinimumFrameRate(camera: androidx.camera.core.Camera) {
    try {
        val ranges = Camera2CameraInfo.from(camera.cameraInfo)
            .getCameraCharacteristic(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES)
            .orEmpty()
        val available = ranges.joinToString { "${it.lower}-${it.upper}" }
        // Lowest floor from 15 FPS up, so exposure keeps as much light as possible.
        val selected: Range<Int>? = ranges
            .filter { it.lower in 15..24 && it.upper <= 30 }
            .sortedWith(compareBy<Range<Int>> { it.lower }.thenByDescending { it.upper })
            .firstOrNull()
        if (selected == null) {
            CameraDiagnostics.record(this, "CAMERA_MIN_FPS_UNSUPPORTED", "available=$available")
            return
        }
        Camera2CameraControl.from(camera.cameraControl).setCaptureRequestOptions(
            CaptureRequestOptions.Builder()
                .setCaptureRequestOption(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, selected)
                .build()
        )
        CameraDiagnostics.record(this, "CAMERA_MIN_FPS", "selected=${selected.lower}-${selected.upper} available=$available")
    } catch (error: Exception) {
        CameraDiagnostics.record(this, "CAMERA_MIN_FPS_FAILED", error.localizedMessage ?: error.javaClass.simpleName)
    }
}
