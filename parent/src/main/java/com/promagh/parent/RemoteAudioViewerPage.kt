package com.promagh.parent

import android.app.Activity
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

/** Builds the standalone one-way audio page without owning its LiveKit session. */
internal class RemoteAudioViewerPage(
    private val activity: Activity,
    private val root: LinearLayout,
    private val pageColor: Int,
    private val pastelGreen: Int,
    private val ink: Int,
    private val muted: Int,
    private val dp: (Int) -> Int,
    private val label: (String, Float, Int, Boolean) -> TextView,
    private val button: (String, () -> Unit) -> Button,
    private val rounded: (Int, Int) -> GradientDrawable
) {
    data class Views(
        val status: TextView,
        val recordButton: Button,
        val searchView: RemoteAudioSearchView
    )

    fun show(childName: String, onRecordClick: () -> Unit): Views {
        root.setBackgroundColor(pageColor)
        root.removeAllViews()

        val content = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(22), dp(24), dp(22), dp(24))
            setBackgroundColor(pageColor)
        }
        val searchView = RemoteAudioSearchView(activity).also { it.startSearch() }
        content.addView(searchView, LinearLayout.LayoutParams(dp(184), dp(184)).apply {
            gravity = Gravity.CENTER
            bottomMargin = dp(8)
        })
        content.addView(label("AUDIO SATU ARAH", 18f, ink, true).apply {
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, dp(8))
        })
        content.addView(label(childName, 14f, muted, false).apply {
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, dp(30))
        })
        val status = label("Meminta nmaX mengaktifkan mikrofon...", 14f, ink, true).apply {
            gravity = Gravity.CENTER
            setPadding(dp(16), dp(14), dp(16), dp(14))
            background = rounded(Color.WHITE, 16).also {
                it.setStroke(dp(1), Color.rgb(229, 238, 248))
            }
        }
        content.addView(status, LinearLayout.LayoutParams(-1, -2))

        val recordButton = button("Rekam", onRecordClick).apply {
            isEnabled = false
            setTextColor(Color.rgb(48, 120, 82))
            background = rounded(pastelGreen, 16).also {
                it.setStroke(dp(1), Color.rgb(211, 237, 220))
            }
            elevation = dp(1).toFloat()
        }
        content.addView(recordButton, LinearLayout.LayoutParams(-1, dp(56)).apply {
            leftMargin = dp(18)
            rightMargin = dp(18)
        })
        root.addView(content, LinearLayout.LayoutParams(-1, -1))
        return Views(status, recordButton, searchView)
    }
}
