package com.promagh.parent

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

internal data class RemoteMediaSearchPageViews(
    val animation: RemoteMediaSearchView,
    val status: TextView
)

internal fun buildRemoteMediaSearchPage(
    context: Context,
    root: LinearLayout,
    searching: Boolean,
    message: String,
    selectedChildName: String,
    dp: (Int) -> Int,
    rounded: (Int, Int) -> Drawable,
    label: (String, Float, Int, Boolean) -> TextView,
    pageColor: Int,
    blue: Int,
    ink: Int,
    muted: Int,
    updateStatusBar: () -> Unit,
    stopPreviousSearch: () -> Unit,
    onRetry: () -> Unit
): RemoteMediaSearchPageViews {
    updateStatusBar()
    root.setBackgroundColor(pageColor)
    root.removeAllViews()
    val panel = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER
        setPadding(dp(28), dp(24), dp(28), dp(24))
        setBackgroundColor(pageColor)
    }
    val illustration = RemoteMediaSearchView(context)
    stopPreviousSearch()
    panel.addView(illustration, LinearLayout.LayoutParams(dp(238), dp(238)).apply {
        gravity = Gravity.CENTER
        bottomMargin = dp(22)
    })
    val deviceName = selectedChildName.trim().ifBlank { "nmaX" }
    panel.addView(label(
        if (searching) "Mencari Media $deviceName" else "Media $deviceName Belum Terhubung",
        21f, ink, true
    ).apply {
        gravity = Gravity.CENTER
        maxLines = 1
        ellipsize = android.text.TextUtils.TruncateAt.END
        includeFontPadding = false
    })
    val status = label(message, 14f, muted, false).apply {
        gravity = Gravity.CENTER
        textAlignment = View.TEXT_ALIGNMENT_CENTER
        maxLines = 2
        minLines = 2
        ellipsize = android.text.TextUtils.TruncateAt.END
        includeFontPadding = false
        setLineSpacing(dp(3).toFloat(), 1f)
        setPadding(dp(4), dp(10), dp(4), dp(18))
        alpha = 1f
    }
    panel.addView(status, LinearLayout.LayoutParams(-1, dp(66)))
    if (searching) {
        illustration.startSearch()
    } else {
        illustration.stopSearch()
        val retryButton = Button(context).apply {
            text = "Coba Lagi"
            isAllCaps = false
            textSize = 15f
            setTextColor(Color.WHITE)
            typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.BOLD)
            gravity = Gravity.CENTER
            minHeight = dp(52)
            minimumHeight = dp(52)
            stateListAnimator = null
            elevation = dp(2).toFloat()
            background = rounded(blue, 16)
            setPadding(dp(24), 0, dp(24), 0)
            setOnClickListener { onRetry() }
        }
        panel.addView(retryButton, LinearLayout.LayoutParams(-1, dp(52)).apply {
            topMargin = dp(8)
        })
    }
    root.addView(panel, LinearLayout.LayoutParams(-1, -1))
    return RemoteMediaSearchPageViews(illustration, status)
}
