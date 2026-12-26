package com.promagh.parent.livekit

import android.view.MotionEvent
import android.view.View
import android.widget.TextView
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs

/** Handles touch gestures and volume commands sent to the mirrored Child screen. */
internal class RemoteScreenControl(
    private val db: FirebaseFirestore,
    private val sessionCode: () -> String?,
    private val touchOverlay: () -> View?,
    private val frameWidth: AtomicInteger,
    private val frameHeight: AtomicInteger,
    private val screenFill: () -> Boolean,
    private val statusView: () -> TextView?,
    private val toast: (String) -> Unit
) {
    private var downX = 0f
    private var downY = 0f
    private var downAt = 0L

    fun handleTouchEvent(event: MotionEvent) {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                downAt = android.os.SystemClock.elapsedRealtime()
            }
            MotionEvent.ACTION_UP -> {
                val start = normalizeTouch(downX, downY) ?: return
                val end = normalizeTouch(event.x, event.y) ?: return
                val distance = abs(start.first - end.first) + abs(start.second - end.second)
                val command = if (distance < 180) "tap" else "swipe"
                val duration = if (command == "tap") 100L
                    else (android.os.SystemClock.elapsedRealtime() - downAt).coerceIn(120L, 800L)
                val code = sessionCode() ?: return
                db.collection("pairingCodes").document(code).update(mapOf(
                    "remoteTouchCommand" to command,
                    "remoteTouchStartX" to start.first,
                    "remoteTouchStartY" to start.second,
                    "remoteTouchEndX" to end.first,
                    "remoteTouchEndY" to end.second,
                    "remoteTouchDurationMs" to duration,
                    "remoteTouchCommandAt" to FieldValue.serverTimestamp()
                )).addOnFailureListener {
                    statusView()?.text = "Kendali sentuh gagal dikirim: ${it.localizedMessage}"
                }
            }
        }
    }

    private fun normalizeTouch(x: Float, y: Float): Pair<Int, Int>? {
        val view = touchOverlay() ?: return null
        if (view.width <= 0 || view.height <= 0) return null
        val sourceWidth = frameWidth.get().takeIf { it > 0 }?.toFloat() ?: view.width.toFloat()
        val sourceHeight = frameHeight.get().takeIf { it > 0 }?.toFloat() ?: view.height.toFloat()
        val scale = if (screenFill()) maxOf(view.width / sourceWidth, view.height / sourceHeight)
            else minOf(view.width / sourceWidth, view.height / sourceHeight)
        val contentWidth = sourceWidth * scale
        val contentHeight = sourceHeight * scale
        val offsetX = (view.width - contentWidth) / 2f
        val offsetY = (view.height - contentHeight) / 2f
        val normalizedX = ((x - offsetX) / contentWidth).coerceIn(0f, 1f)
        val normalizedY = ((y - offsetY) / contentHeight).coerceIn(0f, 1f)
        return (normalizedX * 10_000).toInt() to (normalizedY * 10_000).toInt()
    }

    fun sendVolumeCommand(command: String) {
        val code = sessionCode() ?: return
        db.collection("pairingCodes").document(code).update(mapOf(
            "remoteScreenVolumeCommand" to command,
            "remoteScreenVolumeCommandAt" to FieldValue.serverTimestamp()
        )).addOnFailureListener {
            toast("Perintah volume gagal dikirim: " + (it.localizedMessage ?: "coba lagi"))
        }
    }
}
