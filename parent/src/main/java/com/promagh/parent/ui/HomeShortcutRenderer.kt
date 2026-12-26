package com.promagh.parent.ui

import com.promagh.parent.DashboardVectorIcon
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Membuat satu pintasan fitur di halaman utama Parent.
 * Interaksi dan gaya tekan tetap disediakan oleh MainActivity.
 */
internal fun addHomeShortcutView(
    context: Context,
    parent: LinearLayout,
    title: String,
    subtitle: String,
    icon: String,
    tileColor: Int,
    iconColor: Int,
    ink: Int,
    muted: Int,
    dp: (Int) -> Int,
    rounded: (Int, Int) -> GradientDrawable,
    label: (String, Float, Int, Boolean) -> TextView,
    applyPressFeedback: (View) -> Unit,
    action: () -> Unit
) {
    val item = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(13), dp(12), dp(10), dp(11))
        background = rounded(Color.WHITE, 18).also { it.setStroke(dp(1), Color.rgb(229, 238, 248)) }
        elevation = dp(1).toFloat()
        isClickable = true
        isFocusable = true
        contentDescription = title
        setOnClickListener { action() }
    }.also { applyPressFeedback(it) }
    val iconTile = FrameLayout(context).apply {
        background = rounded(tileColor, 13)
        addView(DashboardVectorIcon(context, icon, iconColor),
            FrameLayout.LayoutParams(dp(27), dp(27), Gravity.CENTER))
    }
    item.addView(iconTile, LinearLayout.LayoutParams(dp(46), dp(46)))
    item.addView(label(title, 13f, ink, true).apply {
        setPadding(0, dp(8), 0, 0)
        maxLines = 1
        ellipsize = android.text.TextUtils.TruncateAt.END
    })
    item.addView(label(subtitle, 10.5f, muted, false).apply {
        setPadding(0, dp(1), 0, 0)
        maxLines = 1
        ellipsize = android.text.TextUtils.TruncateAt.END
    })
    parent.addView(item, LinearLayout.LayoutParams(0, dp(116), 1f).apply {
        setMargins(dp(3), dp(3), dp(3), dp(3))
    })
}
