package com.promagh.parent.livekit

import android.content.Context
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import android.graphics.drawable.GradientDrawable

/** Creates the shared toolbar and connection-status header for remote video pages. */
internal class RemoteViewerChrome(
    private val context: Context,
    private val blue: Int,
    private val dp: (Int) -> Int,
    private val rounded: (Int, Int) -> GradientDrawable,
    private val backIcon: () -> View,
    private val label: (String, Float, Int, Boolean) -> TextView,
    private val onBack: () -> Unit
) {
    data class Views(val page: LinearLayout, val toolbar: LinearLayout, val status: TextView)

    fun create(feature: String, childName: String): Views {
        val page = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.BLACK)
        }
        // Live Camera has no on-screen back button: the end button and the phone's back key close it.
        val toolbar = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(12), dp(14), dp(12), dp(2))
            setBackgroundColor(Color.BLACK)
        }
        toolbar.addView(label(if (feature == "screen") "PENCERMINAN LAYAR" else "LIVE CAMERA", 15f, Color.WHITE, true).apply {
            gravity = Gravity.CENTER
            letterSpacing = 0.18f
        }, LinearLayout.LayoutParams(-1, -2))
        toolbar.addView(label(childName, 11f, Color.GRAY, false).apply {
            gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(-1, -2))
        if (feature != "screen") page.addView(toolbar, LinearLayout.LayoutParams(-1, -2))

        val status = label("Menghubungkan ke perangkat Child...", 11f, Color.LTGRAY, false).apply {
            gravity = Gravity.CENTER
            setPadding(dp(14), dp(2), dp(14), dp(10))
            setBackgroundColor(Color.BLACK)
        }
        if (feature != "screen") page.addView(status, LinearLayout.LayoutParams(-1, -2))
        return Views(page, toolbar, status)
    }
}
