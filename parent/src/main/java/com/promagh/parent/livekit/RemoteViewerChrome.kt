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
        val toolbar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(8))
            setBackgroundColor(Color.rgb(20, 24, 32))
        }
        if (feature != "screen") {
            toolbar.addView(LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                setPadding(dp(10), dp(8), dp(12), dp(8))
                background = rounded(blue, 14)
                isClickable = true
                isFocusable = true
                contentDescription = "Kembali"
                addView(backIcon(), LinearLayout.LayoutParams(dp(18), dp(18)).apply { rightMargin = dp(6) })
                addView(label("Kembali", 13f, Color.WHITE, true))
                setOnClickListener { onBack() }
            })
        }
        toolbar.addView(label(if (feature == "screen") "PENCERMINAN LAYAR" else "LIVE CAMERA", 15f, Color.WHITE, true).apply {
            gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(0, -2, 1f))
        toolbar.addView(label(childName, 12f, Color.LTGRAY, false))
        if (feature != "screen") page.addView(toolbar, LinearLayout.LayoutParams(-1, -2))

        val status = label("Menghubungkan ke perangkat Child...", 13f, Color.WHITE, false).apply {
            setPadding(dp(14), dp(10), dp(14), dp(10))
            setBackgroundColor(Color.rgb(35, 40, 50))
        }
        if (feature != "screen") page.addView(status, LinearLayout.LayoutParams(-1, -2))
        return Views(page, toolbar, status)
    }
}
