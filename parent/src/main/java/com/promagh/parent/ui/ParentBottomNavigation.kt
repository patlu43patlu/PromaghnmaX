package com.promagh.parent.ui

import com.promagh.parent.DashboardVectorIcon
import android.content.Context
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

internal fun buildParentBottomNavigation(
    context: Context,
    selectedTab: Int,
    blue: Int,
    muted: Int,
    pastelBlue: Int,
    dp: (Int) -> Int,
    rounded: (Int, Int) -> android.graphics.drawable.Drawable,
    label: (String, Float, Int, Boolean) -> TextView,
    onWhatsApp: () -> Unit,
    onNavigate: (Int) -> Unit
): View {
    val nav = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        setBackgroundColor(Color.WHITE)
        elevation = dp(5).toFloat()
        setPadding(dp(7), dp(4), dp(7), dp(4))
    }
    val names = listOf("Perangkat", "Lokasi", "WhatsApp", "Saya")
    val icons = listOf("device", "location", "chat", "user")
    names.forEachIndexed { index, name ->
        val active = selectedTab == index
        val color = if (active) blue else muted
        val item = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(2), dp(2), dp(2), dp(2))
            isClickable = true
            isFocusable = true
            setOnClickListener {
                if (index == 2) onWhatsApp()
                else onNavigate(if (index == 3) 3 else index)
            }
        }
        val iconSurface = FrameLayout(context).apply {
            background = rounded(if (active) pastelBlue else Color.TRANSPARENT, 11)
            addView(DashboardVectorIcon(context, icons[index], color),
                FrameLayout.LayoutParams(dp(21), dp(21), Gravity.CENTER))
        }
        item.addView(iconSurface, LinearLayout.LayoutParams(dp(42), dp(29)).apply {
            bottomMargin = dp(1)
        })
        item.addView(label(name, 10f, color, active).apply {
            gravity = Gravity.CENTER
            includeFontPadding = false
            setSingleLine(true)
            setPadding(0, dp(2), 0, dp(3))
        })
        nav.addView(item, LinearLayout.LayoutParams(0, dp(58), 1f))
    }
    return nav
}
