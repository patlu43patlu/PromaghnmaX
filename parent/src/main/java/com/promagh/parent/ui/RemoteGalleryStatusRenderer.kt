package com.promagh.parent.ui

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Button

/** Renders the remote gallery item count and recoverable error state. */
internal class RemoteGalleryStatusRenderer(
    private val context: Context,
    private val muted: Int,
    private val dp: (Int) -> Int,
    private val label: (String, Float, Int) -> TextView,
    private val button: (String, () -> Unit) -> Button
) {
    fun count(itemCount: Int, loading: Boolean, isEmpty: Boolean, kind: String): TextView {
        val noun = if (kind == "image") "foto" else "video"
        val value = when {
            loading && isEmpty -> "Menghubungi nmaX…"
            loading -> "Menampilkan $itemCount $noun…"
            else -> "Menampilkan $itemCount $noun"
        }
        return TextView(context).apply {
            text = value
            textSize = 12f
            setTextColor(muted)
            typeface = Typeface.create("sans-serif", Typeface.NORMAL)
            setPadding(dp(2), dp(9), 0, dp(10))
        }
    }

    fun error(message: String, onRetry: () -> Unit): LinearLayout =
        LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(label(message, 13f, Color.rgb(190, 55, 55)).apply {
                setPadding(dp(4), dp(6), dp(4), dp(6))
            })
            addView(button("Coba lagi", onRetry), LinearLayout.LayoutParams(-1, dp(42)).apply {
                bottomMargin = dp(8)
            })
        }
}
