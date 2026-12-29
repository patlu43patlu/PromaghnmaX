package com.promagh.parent.ui

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import com.promagh.parent.DashboardVectorIcon
import io.livekit.android.renderer.TextureViewRenderer

/** Builds the black video canvas and its lightweight overlays for camera/screen sessions. */
internal class RemoteViewerVideoSurface(
    private val context: Context,
    private val feature: String,
    private val renderer: TextureViewRenderer,
    private val status: TextView,
    private val dp: (Int) -> Int,
    private val rounded: (Int, Int) -> GradientDrawable,
    private val icon: (String, Int) -> View,
    private val appliedResolution: () -> String,
    private val onDiagnostics: () -> Unit,
    private val onTouch: (MotionEvent) -> Unit,
    private val onResolutionClick: () -> Unit
) {
    data class Views(
        val container: FrameLayout,
        val touchOverlay: View?,
        val liveBadge: TextView?,
        val resolutionButton: TextView,
        val bufferingSpinner: ProgressBar
    )

    fun create(): Views {
        val container = FrameLayout(context).apply { setBackgroundColor(Color.BLACK) }
        container.addView(renderer, FrameLayout.LayoutParams(-1, -1))

        if (feature == "screen") {
            status.visibility = View.VISIBLE
            status.setBackgroundColor(Color.argb(215, 35, 40, 50))
            container.addView(status, FrameLayout.LayoutParams(-1, -2, Gravity.TOP))
        }

        if (feature == "camera") {
            val diagnosticButton = FrameLayout(context).apply {
                background = rounded(Color.argb(184, 0, 0, 0), 22).also { it.setStroke(dp(1), Color.WHITE) }
                addView(icon("diagnostics", Color.WHITE),
                    FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER))
                contentDescription = "Diagnostik Live Camera"
                isClickable = true
                isFocusable = true
                setOnClickListener { onDiagnostics() }
            }
            container.addView(diagnosticButton, FrameLayout.LayoutParams(dp(44), dp(44), Gravity.BOTTOM or Gravity.END).apply {
                setMargins(0, 0, dp(12), dp(12))
            })
        }

        val touchOverlay = if (feature == "screen") {
            View(context).apply {
                setBackgroundColor(Color.TRANSPARENT)
                isClickable = true
                setOnTouchListener { _, event -> onTouch(event); true }
            }.also { container.addView(it, FrameLayout.LayoutParams(-1, -1)) }
        } else null

        val resolutionButton = TextView(context).apply {
            text = "${appliedResolution()} ▾"
            textSize = 11f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setPadding(dp(10), dp(8), dp(12), dp(8))
            setOnClickListener { onResolutionClick() }
        }

        val liveBadge = if (feature != "screen") {
            TextView(context).apply {
                text = "● LIVE"
                textSize = 11f
                setTextColor(LIVE_GREEN)
                typeface = android.graphics.Typeface.DEFAULT_BOLD
                setPadding(dp(12), dp(8), dp(2), dp(8))
                visibility = View.GONE
            }
        } else null

        if (liveBadge != null) {
            // LIVE and the resolution picker share one box.
            val box = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = rounded(Color.argb(184, 0, 0, 0), 16)
                addView(liveBadge)
                addView(resolutionButton)
            }
            val branding = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(10), dp(9), dp(10), dp(8))
                addView(box, LinearLayout.LayoutParams(-2, -2))
                addView(TextView(context).apply {
                    text = "Camera by: Promagh"
                    textSize = 10f
                    setTextColor(Color.WHITE)
                    setPadding(0, dp(5), 0, 0)
                    setShadowLayer(3f, 1f, 1f, Color.BLACK)
                })
            }
            container.addView(branding, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.START))

            // Green while frames arrive, red while the picture is stalled.
            status.addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
                override fun afterTextChanged(s: Editable?) {
                    val text = s?.toString().orEmpty()
                    if (text.startsWith("Video tersendat")) {
                        liveBadge.setTextColor(STALL_RED)
                    } else if (text.startsWith("Video diterima") || text.startsWith("Gambar kamera")) {
                        liveBadge.setTextColor(LIVE_GREEN)
                    }
                }
            })
        } else {
            resolutionButton.background = rounded(Color.argb(184, 0, 0, 0), 16)
            container.addView(resolutionButton, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.END).apply {
                setMargins(0, dp(10), dp(10), 0)
            })
        }

        val spinner = ProgressBar(context).apply {
            isIndeterminate = true
            visibility = View.GONE
        }
        container.addView(spinner, FrameLayout.LayoutParams(dp(48), dp(48), Gravity.CENTER))
        return Views(container, touchOverlay, liveBadge, resolutionButton, spinner)
    }

    private companion object {
        val LIVE_GREEN = Color.rgb(46, 204, 113)
        val STALL_RED = Color.rgb(255, 69, 58)
    }
}
