package com.promagh.parent.ui

import android.app.Activity
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.view.animation.AnimationUtils
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.promagh.parent.CameraSearchView
import com.promagh.parent.R

/** Renders the startup connectivity gate while its controller owns retry timing. */
internal class ParentConnectionGateScreen(
    private val activity: Activity,
    private val root: LinearLayout,
    private val page: Int,
    private val blue: Int,
    private val muted: Int,
    private val ink: Int,
    private val dp: (Int) -> Int,
    private val rounded: (Int, Int) -> android.graphics.drawable.Drawable,
    private val label: (String, Float, Int, Boolean) -> TextView,
    private val matchWrap: () -> LinearLayout.LayoutParams,
    private val button: (String, () -> Unit) -> Button,
    private val updateStatusBar: (Int, Boolean, Int) -> Unit,
    private val onRetry: () -> Unit
) {
    fun show(checking: Boolean) {
        updateStatusBar(page, true, page)
        root.removeAllViews()
        root.setBackgroundColor(page)
        val panel = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(20), dp(18), dp(20), dp(18))
            setBackgroundColor(page)
        }
        panel.addView(label("Promagh", 29f, blue, true).apply { gravity = Gravity.CENTER }, matchWrap())
        panel.addView(label("Memeriksa koneksi internet", 15f, muted, false).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(4), 0, dp(18))
        }, matchWrap())
        val compactHeight = activity.resources.configuration.screenHeightDp <= 650
        val searchSize = dp(if (compactHeight) 148 else 174)
        panel.addView(CameraSearchView(activity, blue), LinearLayout.LayoutParams(searchSize, searchSize).apply {
            gravity = Gravity.CENTER
            bottomMargin = dp(if (compactHeight) 10 else 14)
        })
        panel.addView(label(
            if (checking) "Sedang memeriksa koneksi internet..." else "Koneksi internet tidak tersedia",
            18f, ink, true
        ).apply {
            gravity = Gravity.CENTER
            textAlignment = View.TEXT_ALIGNMENT_CENTER
        }, matchWrap())
        val detail = if (checking) {
            "Mohon tunggu, Promagh sedang memastikan koneksi internet tersedia."
        } else {
            "Periksa Wi-Fi atau data seluler, lalu coba lagi untuk masuk ke Promagh."
        }
        panel.addView(label(detail, 14f, muted, false).apply {
            gravity = Gravity.CENTER
            textAlignment = View.TEXT_ALIGNMENT_CENTER
            setPadding(0, dp(8), 0, dp(18))
        }, matchWrap())
        if (!checking) {
            val retry = button("Coba Lagi", onRetry).apply {
                setTextColor(Color.WHITE)
                background = rounded(blue, 12)
            }
            panel.addView(retry, LinearLayout.LayoutParams(-1, dp(50)))
        }
        panel.startAnimation(AnimationUtils.loadAnimation(activity, R.anim.soft_enter))
        val scroll = ScrollView(activity).apply {
            isFillViewport = true
            clipToPadding = false
            addView(panel, FrameLayout.LayoutParams(-1, -2))
        }
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
    }
}
