package com.promagh.parent

import android.app.Activity
import android.graphics.Color
import android.os.Handler
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import com.promagh.parent.ui.RemoteCameraSearchPage
import io.livekit.android.renderer.TextureViewRenderer
import io.livekit.android.room.track.VideoTrack

/** Owns the Parent camera search/live page switch and first-frame timeout. */
internal class RemoteCameraPageController(
    private val activity: Activity,
    private val handler: Handler,
    private val searchPage: RemoteCameraSearchPage,
    private val isCameraSessionActive: () -> Boolean,
    private val isSearchVisible: () -> Boolean,
    private val isRetryAvailable: () -> Boolean,
    private val container: () -> FrameLayout?,
    private val livePage: () -> LinearLayout?,
    private val renderer: () -> TextureViewRenderer?,
    private val videoTrack: () -> VideoTrack?,
    private val setSearchVisible: (Boolean) -> Unit,
    private val clearLivePage: () -> Unit,
    private val updateStatusBar: (Int, Boolean) -> Unit,
    private val onFirstFrameTimeout: () -> Unit
) {
    private var timeout: Runnable? = null

    fun cancelSearchTimeout() {
        timeout?.let(handler::removeCallbacks)
        timeout = null
    }

    fun startSearchTimeout() {
        cancelSearchTimeout()
        val task = Runnable {
            if (isCameraSessionActive() && isSearchVisible() && !isRetryAvailable()) {
                showSearchPage(
                    "nmaX belum mengirim gambar kamera dalam 10 detik. Koneksi server ini dihentikan; tekan Coba Lagi untuk mencoba kelompok server berikutnya.",
                    failed = true
                )
                onFirstFrameTimeout()
            }
            timeout = null
        }
        timeout = task
        handler.postDelayed(task, 10_000L)
    }

    fun setScreenAwake(enabled: Boolean) {
        if (enabled) {
            activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            activity.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    fun showSearchPage(message: String, failed: Boolean) {
        setScreenAwake(false)
        if (!isCameraSessionActive()) return
        val target = container() ?: return
        searchPage.show(target, message, failed)
    }

    fun showLivePage() {
        if (!isCameraSessionActive()) return
        val target = container() ?: return
        val page = livePage() ?: return
        cancelSearchTimeout()
        searchPage.onLivePageShown()
        target.removeAllViews()
        target.addView(page, FrameLayout.LayoutParams(-1, -1))
        setSearchVisible(false)
        setScreenAwake(true)
        updateStatusBar(Color.BLACK, false)
        val activeRenderer = renderer()
        val activeTrack = videoTrack()
        if (activeRenderer != null && activeTrack != null) {
            activeRenderer.visibility = View.VISIBLE
            activeTrack.addRenderer(activeRenderer)
        }
    }

    fun clearSearchPage() {
        searchPage.clear(container())
        setSearchVisible(false)
        clearLivePage()
    }
}
