package com.promagh.parent

import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.widget.TextView

/**
 * Mengelola animasi titik pada status pengiriman Remote Media.
 * Tidak mengubah proses transfer atau status koneksi LiveKit.
 */
internal class RemoteMediaTransferAnimator(
    private val statusView: () -> TextView?
) {
    private val handler = Handler(Looper.getMainLooper())
    private var animation: Runnable? = null
    private var dots = 0

    fun start(baseText: String) {
        stop()
        dots = 0
        statusView()?.setTextColor(Color.rgb(105, 105, 105))
        val tick = object : Runnable {
            override fun run() {
                if (animation !== this) return
                val target = statusView() ?: return
                target.text = baseText + ".".repeat(dots)
                dots = (dots + 1) % 4
                handler.postDelayed(this, 450L)
            }
        }
        animation = tick
        handler.post(tick)
    }

    fun stop() {
        animation?.let(handler::removeCallbacks)
        animation = null
    }

    fun clear() {
        handler.removeCallbacksAndMessages(null)
        animation = null
    }
}
