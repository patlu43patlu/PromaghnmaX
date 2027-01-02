package com.promagh.parent.livekit

import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.widget.TextView
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import io.livekit.android.room.Room
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs

/** Handles touch gestures and volume commands sent to the mirrored Child screen. */
internal class RemoteScreenControl(
    private val db: FirebaseFirestore,
    private val sessionCode: () -> String?,
    private val activeRoom: () -> Room?,
    private val scope: CoroutineScope,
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
    private var lastFallbackTouchAt = 0L

    fun handleTouchEvent(event: MotionEvent) {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                downAt = SystemClock.elapsedRealtime()
            }
            MotionEvent.ACTION_UP -> {
                val start = normalizeTouch(downX, downY) ?: return
                val end = normalizeTouch(event.x, event.y) ?: return
                val distance = abs(start.first - end.first) + abs(start.second - end.second)
                val command = if (distance < 180) "tap" else "swipe"
                val duration = if (command == "tap") 100L
                    else (SystemClock.elapsedRealtime() - downAt).coerceIn(120L, 800L)
                val code = sessionCode() ?: return
                val room = activeRoom()
                if (room != null && room.state == Room.State.CONNECTED) {
                    val payload = JSONObject()
                        .put("type", command)
                        .put("startX", start.first)
                        .put("startY", start.second)
                        .put("endX", end.first)
                        .put("endY", end.second)
                        .put("durationMs", duration)
                        .toString()
                        .toByteArray(Charsets.UTF_8)
                    scope.launch {
                        val sent = runCatching {
                            room.localParticipant.publishData(payload, topic = SCREEN_CONTROL_TOPIC).getOrThrow()
                        }.isSuccess
                        if (!sent) sendTouchViaFirestoreFallback(code, command, start, end, duration)
                    }
                } else {
                    sendTouchViaFirestoreFallback(code, command, start, end, duration)
                }
            }
        }
    }

    private fun sendTouchViaFirestoreFallback(
        code: String,
        command: String,
        start: Pair<Int, Int>,
        end: Pair<Int, Int>,
        duration: Long
    ) {
        val now = SystemClock.elapsedRealtime()
        if (now - lastFallbackTouchAt < FALLBACK_TOUCH_THROTTLE_MS) return
        lastFallbackTouchAt = now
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

    fun sendNavigationCommand(command: String, title: String) {
        val code = sessionCode() ?: return
        val room = activeRoom()
        if (room != null && room.state == Room.State.CONNECTED) {
            val payload = JSONObject()
                .put("type", command)
                .toString()
                .toByteArray(Charsets.UTF_8)
            scope.launch {
                val sent = runCatching {
                    room.localParticipant.publishData(payload, topic = SCREEN_CONTROL_TOPIC).getOrThrow()
                }.isSuccess
                if (!sent) sendNavigationViaFirestoreFallback(code, command, title)
            }
        } else {
            sendNavigationViaFirestoreFallback(code, command, title)
        }
    }

    private fun sendNavigationViaFirestoreFallback(code: String, command: String, title: String) {
        db.collection("pairingCodes").document(code).update(mapOf(
            "remoteTouchCommand" to command,
            "remoteTouchCommandAt" to FieldValue.serverTimestamp()
        )).addOnFailureListener {
            statusView()?.text = "Perintah $title gagal dikirim: ${it.localizedMessage ?: "coba lagi"}"
        }
    }

    fun sendVolumeCommand(command: String) {
        val code = sessionCode() ?: return
        val room = activeRoom()
        if (room != null && room.state == Room.State.CONNECTED) {
            val payload = JSONObject()
                .put("type", command)
                .toString()
                .toByteArray(Charsets.UTF_8)
            scope.launch {
                val sent = runCatching {
                    room.localParticipant.publishData(payload, topic = SCREEN_CONTROL_TOPIC).getOrThrow()
                }.isSuccess
                if (!sent) sendVolumeViaFirestoreFallback(code, command)
            }
        } else {
            sendVolumeViaFirestoreFallback(code, command)
        }
    }

    private fun sendVolumeViaFirestoreFallback(code: String, command: String) {
        db.collection("pairingCodes").document(code).update(mapOf(
            "remoteScreenVolumeCommand" to command,
            "remoteScreenVolumeCommandAt" to FieldValue.serverTimestamp()
        )).addOnFailureListener {
            toast("Perintah volume gagal dikirim: " + (it.localizedMessage ?: "coba lagi"))
        }
    }

    companion object {
        const val SCREEN_CONTROL_TOPIC = "promagh-screen-control"
        private const val FALLBACK_TOUCH_THROTTLE_MS = 250L
    }
}
