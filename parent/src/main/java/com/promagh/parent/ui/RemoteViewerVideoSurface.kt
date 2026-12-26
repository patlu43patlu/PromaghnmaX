package com.promagh.parent.ui

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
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
                background = rounded(Color.argb(225, 25, 32, 43), 28)
                addView(icon("diagnostics", Color.WHITE),
                    FrameLayout.LayoutParams(dp(23), dp(23), Gravity.CENTER))
                contentDescription = "Diagnostik Live Camera"
                isClickable = true
                isFocusable = true
                setOnClickListener { onDiagnostics() }
            }
            container.addView(diagnosticButton, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.START).apply {
                setMargins(dp(12), 0, 0, dp(16))
            })
        }

        val touchOverlay = if (feature == "screen") {
            View(context).apply {
                setBackgroundColor(Color.TRANSPARENT)
                isClickable = true
                setOnTouchListener { _, event -> onTouch(event); true }
            }.also { container.addView(it, FrameLayout.LayoutParams(-1, -1)) }
        } else null

        val branding = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.START
            setPadding(dp(10), dp(9), dp(10), dp(8))
        }
        val liveBadge = if (feature != "screen") {
            TextView(context).apply {
                text = "● LIVE"
                textSize = 11f
                setTextColor(Color.WHITE)
                typeface = android.graphics.Typeface.DEFAULT_BOLD
                setPadding(dp(9), dp(5), dp(9), dp(5))
                background = rounded(Color.rgb(25, 160, 92), 8)
                visibility = View.GONE
            }.also { branding.addView(it) }
        } else null

        branding.addView(TextView(context).apply {
            text = if (feature == "screen") "Promagh Screen" else "Camera by: Promagh"
            textSize = 10f
            setTextColor(Color.WHITE)
            setPadding(0, dp(5), 0, 0)
            setShadowLayer(3f, 1f, 1f, Color.BLACK)
        })
        if (feature != "screen") {
            container.addView(branding, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.START))
        }

        val resolutionButton = TextView(context).apply {
            text = "${appliedResolution()} ▾"
            textSize = 12f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setPadding(dp(12), dp(8), dp(12), dp(8))
            background = rounded(Color.argb(205, 25, 32, 43), 10)
            setOnClickListener { onResolutionClick() }
        }
        container.addView(resolutionButton, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.END).apply {
            setMargins(0, dp(10), dp(10), 0)
        })

        val spinner = ProgressBar(context).apply {
            isIndeterminate = true
            visibility = View.GONE
        }
        container.addView(spinner, FrameLayout.LayoutParams(dp(48), dp(48), Gravity.CENTER))
        return Views(container, touchOverlay, liveBadge, resolutionButton, spinner)
    }
}
