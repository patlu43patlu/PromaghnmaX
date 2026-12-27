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
 * Keeps auto exposure from dropping the camera below about 15 FPS in dark rooms,
 * while still allowing 30 FPS in bright ones. Leaves the camera's own behaviour
 * untouched when the lens offers no such range.
 */
@androidx.annotation.OptIn(ExperimentalCamera2Interop::class)
internal fun Context.applyMinimumFrameRate(camera: androidx.camera.core.Camera) {
    try {
        val ranges = Camera2CameraInfo.from(camera.cameraInfo)
            .getCameraCharacteristic(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES)
            .orEmpty()
        val available = ranges.joinToString { "${it.lower}-${it.upper}" }
        // The ceiling must stay at 30. Among those, take the lowest floor from 15 up.
        val selected: Range<Int>? = ranges
            .filter { it.upper == 30 && it.lower in 15..24 }
            .minByOrNull { it.lower }
        val control = Camera2CameraControl.from(camera.cameraControl)
        if (selected == null) {
            control.clearCaptureRequestOptions()
            CameraDiagnostics.record(this, "CAMERA_MIN_FPS_UNSUPPORTED", "available=$available")
            return
        }
        control.setCaptureRequestOptions(
            CaptureRequestOptions.Builder()
                .setCaptureRequestOption(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, selected)
                .build()
        )
        CameraDiagnostics.record(this, "CAMERA_MIN_FPS", "selected=${selected.lower}-${selected.upper} available=$available")
    } catch (error: Exception) {
        CameraDiagnostics.record(this, "CAMERA_MIN_FPS_FAILED", error.localizedMessage ?: error.javaClass.simpleName)
    }
}
