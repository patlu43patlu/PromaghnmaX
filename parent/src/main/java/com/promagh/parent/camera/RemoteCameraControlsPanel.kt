package com.promagh.parent.camera

import android.app.AlertDialog
import android.content.Context
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import com.promagh.parent.MainActivity
import com.promagh.parent.sendRemoteCameraZoom
import com.promagh.parent.switchCameraToTcp
import io.livekit.android.renderer.TextureViewRenderer

/** Builds the dedicated Live Camera control strip and owns its local fullscreen/zoom state. */
internal class RemoteCameraControlsPanel(
    private val context: Context,
    private val dp: (Int) -> Int,
    private val rounded: (Int, Int) -> android.graphics.drawable.GradientDrawable,
    private val icon: (String, Int) -> View,
    private val controls: LinearLayout,
    private val page: LinearLayout,
    private val videoContainer: FrameLayout,
    private val toolbar: View,
    private val status: View,
    private val resolutionButton: View,
    private val cameraActions: RemoteCameraControlActions,
    private val renderer: () -> TextureViewRenderer?,
    private val audioEnabled: () -> Boolean,
    private val flashEnabled: () -> Boolean,
    private val styleDialog: (AlertDialog) -> Unit,
    private val closeRoom: () -> Unit,
    private val showDashboard: () -> Unit
) {
    private val originalSystemUi = (context as? android.app.Activity)
        ?.window?.decorView?.systemUiVisibility ?: 0
    private var fullscreen = false
    private var fullscreenChevron: View? = null
    private var zoomIndex = 0
    private val zoomLevels = listOf(1f, 1.5f, 2f, 3f)

    fun restoreSystemUi() {
        (context as? android.app.Activity)?.window?.decorView?.systemUiVisibility = originalSystemUi
    }

    /** Places the control strip below the video in normal (non-fullscreen) mode. */
    private fun dockControls() {
        (controls.parent as? ViewGroup)?.removeView(controls)
        controls.setBackgroundColor(Color.BLACK)
        page.addView(controls, LinearLayout.LayoutParams(-1, -2))
        controls.visibility = View.VISIBLE
    }

    fun attach() {
        fun addControl(symbol: String, description: String, action: () -> Unit) {
            val kind = when (symbol) {
                "⋯" -> "more"
                "fullscreen" -> "fullscreen"
                "↻" -> "switch"
                "＋" -> "zoom"
                "×" -> "close"
                else -> "settings"
            }
            val item = FrameLayout(context).apply {
                background = rounded(Color.rgb(20, 30, 44), 14).also {
                    it.setStroke(dp(1), Color.rgb(49, 65, 84))
                }
                addView(icon(kind, Color.WHITE), FrameLayout.LayoutParams(dp(25), dp(25), Gravity.CENTER))
                contentDescription = description
                isClickable = true
                isFocusable = true
                setOnClickListener { action() }
            }
            controls.addView(item, LinearLayout.LayoutParams(0, dp(54), 1f).apply {
                setMargins(dp(4), dp(3), dp(4), dp(3))
            })
        }

        fun setFullscreen(enabled: Boolean) {
            if (fullscreen == enabled) return
            fullscreen = enabled
            val activity = context as? android.app.Activity ?: return
            activity.window.decorView.systemUiVisibility = if (enabled) {
                View.SYSTEM_UI_FLAG_FULLSCREEN or
                    View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                    View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
                    View.SYSTEM_UI_FLAG_LAYOUT_STABLE
            } else originalSystemUi
            activity.window.statusBarColor = Color.BLACK
            activity.window.navigationBarColor = Color.BLACK
            if (enabled) {
                toolbar.visibility = View.GONE
                status.visibility = View.GONE
                resolutionButton.visibility = View.GONE
                (controls.parent as? ViewGroup)?.removeView(controls)
                controls.setBackgroundColor(Color.TRANSPARENT)
                videoContainer.addView(controls, FrameLayout.LayoutParams(-1, dp(62), Gravity.BOTTOM))
                controls.visibility = View.VISIBLE
                fullscreenChevron?.visibility = View.VISIBLE
            } else {
                dockControls()
                toolbar.visibility = View.VISIBLE
                status.visibility = View.VISIBLE
                resolutionButton.visibility = View.VISIBLE
                fullscreenChevron?.visibility = View.GONE
            }
        }

        val chevron = FrameLayout(context).apply {
            background = rounded(Color.argb(210, 20, 30, 44), 24)
            addView(icon("chevron", Color.WHITE), FrameLayout.LayoutParams(dp(25), dp(25), Gravity.CENTER))
            contentDescription = "Kembali ke tampilan normal"
            visibility = View.GONE
            setOnClickListener { setFullscreen(false) }
        }
        fullscreenChevron = chevron
        videoContainer.addView(chevron, FrameLayout.LayoutParams(dp(46), dp(42), Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply {
            topMargin = dp(8)
        })

        addControl("⋯", "Menu audio, flash, dan jalur") {
            val options = arrayOf(
                if (audioEnabled()) "Audio: Aktif" else "Audio: Mati",
                if (flashEnabled()) "Flash: Aktif" else "Flash: Mati",
                "Pindah ke Mode TCP"
            )
            AlertDialog.Builder(context)
                .setTitle("Kontrol Live Camera")
                .setItems(options) { _, which ->
                    when (which) {
                        0 -> cameraActions.toggleAudio()
                        1 -> cameraActions.toggleFlash()
                        else -> (context as? MainActivity)?.switchCameraToTcp()
                    }
                }
                .show().also(styleDialog)
        }
        addControl("fullscreen", "Layar penuh") { setFullscreen(!fullscreen) }
        addControl("↻", "Ganti kamera depan atau belakang") {
            // nmaX returns to 1x whenever it switches cameras.
            zoomIndex = 0
            cameraActions.switchCamera()
        }
        addControl("＋", "Perbesar kamera nmaX") {
            zoomIndex = (zoomIndex + 1) % zoomLevels.size
            (context as? MainActivity)?.sendRemoteCameraZoom(zoomLevels[zoomIndex])
        }
        addControl("×", "Akhiri Live Camera") {
            AlertDialog.Builder(context)
                .setTitle("Akhiri Live Camera?")
                .setMessage("Apakah ingin mengakhiri sesi kamera nmaX?")
                .setNegativeButton("Batal", null)
                .setPositiveButton("Keluar") { _, _ ->
                    restoreSystemUi()
                    closeRoom()
                    showDashboard()
                }
                .show().also(styleDialog)
        }
        dockControls()
        videoContainer.setOnClickListener {
            if (fullscreen) {
                controls.visibility = if (controls.visibility == View.VISIBLE) View.GONE else View.VISIBLE
            }
        }
    }
}
