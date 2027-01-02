package com.promagh.parent

import android.app.Activity
import android.graphics.Color
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import com.promagh.parent.ui.RemoteCameraSearchPage
import io.livekit.android.renderer.TextureViewRenderer
import io.livekit.android.room.track.VideoTrack

/** Owns the Parent camera search/live page switch; slot failover stays in startup control. */
internal class RemoteCameraPageController(
    private val activity: Activity,
    private val searchPage: RemoteCameraSearchPage,
    private val isCameraSessionActive: () -> Boolean,
    private val container: () -> FrameLayout?,
    private val livePage: () -> LinearLayout?,
    private val renderer: () -> TextureViewRenderer?,
    private val videoTrack: () -> VideoTrack?,
    private val setSearchVisible: (Boolean) -> Unit,
    private val clearLivePage: () -> Unit,
    private val updateStatusBar: (Int, Boolean) -> Unit
) {

    var startPending: Boolean = false
        private set

    fun setStartPending(pending: Boolean) {
        startPending = pending
    }

    // Kept for the shared session-cleanup wiring; no separate frame timer
    // may advance server slots. Slot failover belongs to RemoteSessionStartupController.
    fun cancelSearchTimeout() = Unit

    fun setScreenAwake(enabled: Boolean) {
        if (enabled) {
            activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            activity.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    fun showSearchPage(message: String, failed: Boolean) {
        if (failed && startPending) return
        setScreenAwake(false)
        if (!isCameraSessionActive()) return
        val target = container() ?: return
        searchPage.show(target, message, failed)
    }

    fun showLivePage() {
        if (!isCameraSessionActive()) return
        val target = container() ?: return
        val page = livePage() ?: return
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
        startPending = false
        searchPage.clear(container())
        setSearchVisible(false)
        clearLivePage()
    }
}
