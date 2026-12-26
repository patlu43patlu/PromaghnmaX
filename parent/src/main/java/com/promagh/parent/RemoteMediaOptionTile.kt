package com.promagh.parent

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

internal fun createRemoteMediaOptionTile(
    context: Context,
    dp: (Int) -> Int,
    rounded: (Int, Int) -> Drawable,
    label: (String, Float, Int, Boolean) -> TextView,
    applyPressFeedback: (View) -> Unit,
    icon: String,
    title: String,
    subtitle: String,
    tileColor: Int,
    iconColor: Int,
    ink: Int,
    muted: Int,
    action: () -> Unit
): LinearLayout {
    val tile = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
        background = rounded(Color.WHITE, 20).also {
            (it as? GradientDrawable)?.setStroke(dp(1), Color.rgb(226, 236, 248))
        }
        setPadding(dp(12), dp(12), dp(12), dp(10))
        isClickable = true
        isFocusable = true
        setOnClickListener { action() }
    }.also { applyPressFeedback(it) }
    val iconResource = when (icon) {
        "music" -> R.drawable.ic_remote_music
        "media" -> R.drawable.ic_remote_media
        "folder" -> R.drawable.ic_remote_folder
        "gallery" -> R.drawable.ic_remote_gallery
        else -> 0
    }
    val iconTile = FrameLayout(context).apply {
        background = rounded(tileColor, 16)
        addView(android.widget.ImageView(context).apply {
            setImageResource(iconResource)
            imageTintList = android.content.res.ColorStateList.valueOf(iconColor)
            contentDescription = title
        }, FrameLayout.LayoutParams(dp(30), dp(30), Gravity.CENTER))
    }
    tile.addView(iconTile, LinearLayout.LayoutParams(dp(56), dp(56)).apply {
        gravity = Gravity.CENTER_HORIZONTAL
        bottomMargin = dp(8)
    })
    tile.addView(label(title, 14f, ink, true).apply {
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        gravity = Gravity.CENTER
        textAlignment = View.TEXT_ALIGNMENT_CENTER
        includeFontPadding = false
        setPadding(0, 0, 0, 0)
        maxLines = 2
        ellipsize = android.text.TextUtils.TruncateAt.END
        setLineSpacing(dp(1).toFloat(), 1f)
    }, LinearLayout.LayoutParams(-1, dp(38)))
    tile.addView(label(subtitle, 12f, muted, false).apply {
        typeface = Typeface.create("sans-serif", Typeface.NORMAL)
        gravity = Gravity.CENTER
        textAlignment = View.TEXT_ALIGNMENT_CENTER
        includeFontPadding = false
        maxLines = 3
        ellipsize = android.text.TextUtils.TruncateAt.END
        setLineSpacing(dp(2).toFloat(), 1f)
        setPadding(0, dp(1), 0, 0)
    }, LinearLayout.LayoutParams(-1, dp(48)))
    return tile
}
