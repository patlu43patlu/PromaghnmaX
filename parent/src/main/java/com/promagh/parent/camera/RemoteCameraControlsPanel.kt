package com.promagh.parent.camera

import android.app.AlertDialog
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.ProgressBar
import android.widget.TextView
import com.promagh.parent.MainActivity
import com.promagh.parent.sendRemoteCameraStop
import com.promagh.parent.sendRemoteCameraZoom
import com.promagh.parent.switchCameraTransport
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
    private val originalCutoutMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        (context as? android.app.Activity)?.window?.attributes?.layoutInDisplayCutoutMode ?: 0
    } else 0
    private var fullscreen = false
    private var fullscreenChevron: View? = null
    private var transportButton: View? = null
    private var menuPopup: PopupWindow? = null
    private var zoomIndex = 0
    private val zoomLevels = listOf(1f, 1.5f, 2f, 3f)

    fun restoreSystemUi() {
        menuPopup?.dismiss()
        setUseCutoutArea(false)
        (context as? android.app.Activity)?.window?.decorView?.systemUiVisibility = originalSystemUi
    }

    /** Lets the picture reach behind the camera notch, so no black strip stays in fullscreen. */
    private fun setUseCutoutArea(enabled: Boolean) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return
        val window = (context as? android.app.Activity)?.window ?: return
        window.attributes = window.attributes.apply {
            layoutInDisplayCutoutMode = if (enabled) {
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            } else originalCutoutMode
        }
    }

    /** Fullscreen crops the sides like a phone camera app; normal view goes back to the usual scaling. */
    private fun setFillPicture(fill: Boolean) {
        val view = renderer() ?: return
        (context as? MainActivity)?.remoteVideoTrackController?.applyScreenScaling(view, fill)
    }

    /** Places the control strip below the video in normal (non-fullscreen) mode. */
    private fun dockControls() {
        (controls.parent as? ViewGroup)?.removeView(controls)
        controls.setBackgroundColor(Color.BLACK)
        page.addView(controls, LinearLayout.LayoutParams(-1, -2))
        controls.visibility = View.VISIBLE
    }

    /** Small line icons for the popup and the network path button. */
    private inner class LineIcon(private val kind: String, private val slashed: Boolean) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.STROKE
            strokeWidth = 1.7f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            canvas.scale(width / 24f, height / 24f)
            val path = Path()
            fun line(vararg p: Float) {
                path.moveTo(p[0], p[1])
                for (i in 2 until p.size step 2) path.lineTo(p[i], p[i + 1])
            }
            when (kind) {
                "audio" -> {
                    line(4f, 9f, 8f, 9f, 13f, 5f, 13f, 19f, 8f, 15f, 4f, 15f, 4f, 9f)
                    line(16f, 9f, 17.5f, 12f, 16f, 15f)
                    line(18.5f, 6.5f, 21f, 12f, 18.5f, 17.5f)
                }
                "flash" -> line(13f, 3f, 5f, 14f, 11f, 14f, 10f, 21f, 18f, 10f, 12f, 10f, 13f, 3f)
                else -> {
                    line(7f, 20f, 7f, 4f, 3f, 8f)
                    line(7f, 4f, 11f, 8f)
                    line(17f, 4f, 17f, 20f, 13f, 16f)
                    line(17f, 20f, 21f, 16f)
                }
            }
            if (slashed) line(4f, 4f, 20f, 20f)
            canvas.drawPath(path, paint)
        }
    }

    /** Volume-style popup right above the menu button: audio on top, flash below. */
    private fun showMenu(anchor: View) {
        menuPopup?.let {
            if (it.isShowing) {
                it.dismiss()
                return
            }
        }
        val column = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(0, dp(8), 0, dp(8))
            background = rounded(Color.argb(200, 0, 0, 0), 27).also {
                it.setStroke(dp(1), Color.argb(60, 255, 255, 255))
            }
        }
        val popup = PopupWindow(column, dp(54), ViewGroup.LayoutParams.WRAP_CONTENT, false).apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            isOutsideTouchable = true
        }

        fun addItem(kind: String, name: String, on: Boolean, available: Boolean, action: () -> Unit) {
            val item = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                contentDescription = name + if (on) " aktif" else " mati"
                alpha = if (!available) 0.3f else if (on) 1f else 0.6f
                isEnabled = available
                addView(LineIcon(kind, !on), LinearLayout.LayoutParams(dp(22), dp(22)))
                addView(TextView(context).apply {
                    text = if (on) "On" else "Off"
                    textSize = 10f
                    setTextColor(Color.WHITE)
                    gravity = Gravity.CENTER
                })
                if (available) {
                    setOnClickListener {
                        popup.dismiss()
                        action()
                    }
                }
            }
            column.addView(item, LinearLayout.LayoutParams(dp(54), dp(56)))
        }

        addItem("audio", "Audio", audioEnabled(), true) { cameraActions.toggleAudio() }
        addItem("flash", "Flash", flashEnabled(), !cameraActions.isFrontCamera) { cameraActions.toggleFlash() }

        column.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED)
        val location = IntArray(2)
        anchor.getLocationOnScreen(location)
        popup.showAtLocation(
            anchor,
            Gravity.NO_GRAVITY,
            location[0] + (anchor.width - dp(54)) / 2,
            location[1] - column.measuredHeight - dp(8)
        )
        menuPopup = popup
    }

    /** Floating button over the video for choosing the network path. */
    private fun attachTransportButton() {
        val button = FrameLayout(context).apply {
            background = rounded(Color.argb(184, 0, 0, 0), 22).also { it.setStroke(dp(1), Color.WHITE) }
            addView(LineIcon("path", false), FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER))
            contentDescription = "Pilih jalur TCP atau UDP"
            elevation = dp(8).toFloat()
            isClickable = true
            isFocusable = true
            setOnClickListener {
                AlertDialog.Builder(context)
                    .setTitle("Jalur video")
                    .setItems(arrayOf("Mode TCP (lebih stabil)", "Mode UDP (delay lebih kecil)")) { _, which ->
                        (context as? MainActivity)?.switchCameraTransport(which == 0)
                    }
                    .show().also(styleDialog)
            }
        }
        transportButton = button
        // Sits just above the diagnostics button.
        videoContainer.addView(button, FrameLayout.LayoutParams(dp(44), dp(44), Gravity.BOTTOM or Gravity.END).apply {
            setMargins(0, 0, dp(12), dp(66))
        })
    }

    private fun setOverlayButtonsVisible(visible: Boolean) {
        val state = if (visible) View.VISIBLE else View.GONE
        transportButton?.visibility = state
        for (i in 0 until videoContainer.childCount) {
            val child = videoContainer.getChildAt(i)
            if (child.contentDescription == "Diagnostik Live Camera") child.visibility = state
        }
    }

    /** A stalled picture stays frozen without a spinner on top of it. */
    private fun removeSpinners() {
        for (i in videoContainer.childCount - 1 downTo 0) {
            if (videoContainer.getChildAt(i) is ProgressBar) videoContainer.removeViewAt(i)
        }
    }

    fun attach() {
        controls.setPadding(dp(8), dp(10), dp(8), dp(14))

        fun addControl(kind: String, title: String, description: String, inverted: Boolean, action: (View) -> Unit) {
            val circle = FrameLayout(context).apply {
                background = rounded(if (inverted) Color.WHITE else Color.BLACK, 27).also {
                    it.setStroke(dp(1), if (inverted) Color.WHITE else Color.rgb(68, 68, 68))
                }
                addView(icon(kind, if (inverted) Color.BLACK else Color.WHITE),
                    FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER))
                contentDescription = description
                isClickable = true
                isFocusable = true
            }
            circle.setOnClickListener { action(circle) }
            val item = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                addView(circle, LinearLayout.LayoutParams(dp(54), dp(54)))
                addView(TextView(context).apply {
                    text = title
                    textSize = 11f
                    setTextColor(Color.LTGRAY)
                    gravity = Gravity.CENTER
                    setPadding(0, dp(5), 0, 0)
                })
            }
            controls.addView(item, LinearLayout.LayoutParams(0, -2, 1f))
        }

        fun setFullscreen(enabled: Boolean) {
            if (fullscreen == enabled) return
            fullscreen = enabled
            menuPopup?.dismiss()
            val activity = context as? android.app.Activity ?: return
            setUseCutoutArea(enabled)
            activity.window.decorView.systemUiVisibility = if (enabled) {
                View.SYSTEM_UI_FLAG_FULLSCREEN or
                    View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                    View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
                    View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                    View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                    View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
            } else originalSystemUi
            activity.window.statusBarColor = Color.BLACK
            activity.window.navigationBarColor = Color.BLACK
            setOverlayButtonsVisible(!enabled)
            setFillPicture(enabled)
            if (enabled) {
                toolbar.visibility = View.GONE
                status.visibility = View.GONE
                resolutionButton.visibility = View.GONE
                (controls.parent as? ViewGroup)?.removeView(controls)
                controls.setBackgroundColor(Color.TRANSPARENT)
                videoContainer.addView(controls, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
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
            background = rounded(Color.argb(184, 0, 0, 0), 24)
            addView(icon("chevron", Color.WHITE), FrameLayout.LayoutParams(dp(25), dp(25), Gravity.CENTER))
            contentDescription = "Kembali ke tampilan normal"
            visibility = View.GONE
            setOnClickListener { setFullscreen(false) }
        }
        fullscreenChevron = chevron
        videoContainer.addView(chevron, FrameLayout.LayoutParams(dp(46), dp(42), Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply {
            topMargin = dp(36)
        })

        addControl("more", "Menu", "Menu audio dan flash", false) { showMenu(it) }
        addControl("fullscreen", "Penuh", "Layar penuh", false) { setFullscreen(!fullscreen) }
        addControl("switch", "Ganti", "Ganti kamera depan atau belakang", false) {
            // nmaX returns to 1x whenever it switches cameras.
            zoomIndex = 0
            cameraActions.switchCamera()
        }
        addControl("zoom", "Zoom", "Perbesar kamera nmaX", false) {
            zoomIndex = (zoomIndex + 1) % zoomLevels.size
            (context as? MainActivity)?.sendRemoteCameraZoom(zoomLevels[zoomIndex])
        }
        addControl("close", "Akhiri", "Akhiri Live Camera", true) {
            AlertDialog.Builder(context)
                .setTitle("Akhiri Live Camera?")
                .setMessage("Apakah ingin mengakhiri sesi kamera nmaX?")
                .setNegativeButton("Batal", null)
                .setPositiveButton("Keluar") { _, _ ->
                    restoreSystemUi()
                    (context as? MainActivity)?.sendRemoteCameraStop()
                    closeRoom()
                    showDashboard()
                }
                .show().also(styleDialog)
        }
        dockControls()
        removeSpinners()
        attachTransportButton()
        // The popup is its own window, so close it when the live page goes away.
        controls.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) = Unit
            override fun onViewDetachedFromWindow(v: View) {
                menuPopup?.dismiss()
            }
        })
        videoContainer.setOnClickListener {
            if (fullscreen) {
                controls.visibility = if (controls.visibility == View.VISIBLE) View.GONE else View.VISIBLE
            }
        }
    }
}
