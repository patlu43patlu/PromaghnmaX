package com.promagh.parent.ui

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.promagh.parent.DashboardVectorIcon

/** Shared HyperOS-style Parent UI primitives, kept separate from activity navigation. */
internal class ParentUiFactory(
    private val context: Context,
    private val dp: (Int) -> Int,
    private val rounded: (Int, Int, Int, Int, Int, Int) -> GradientDrawable,
    private val applyPressFeedback: (View) -> Unit,
    private val blue: Int,
    private val pastelBlue: Int,
    private val ink: Int,
    private val muted: Int
) {
    fun card(parent: LinearLayout, content: LinearLayout.() -> Unit) {
        val box = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(15), dp(14), dp(15), dp(14))
            background = rounded(Color.WHITE, 20, 20, 20, 20, 20).also {
                it.setStroke(dp(1), Color.rgb(229, 238, 248))
            }
            elevation = dp(1).toFloat()
            content()
        }
        parent.addView(box, LinearLayout.LayoutParams(-1, -2).apply {
            setMargins(0, dp(5), 0, dp(9))
        })
    }

    fun menuRow(icon: String, title: String, action: () -> Unit): View {
        val kind = when {
            icon in setOf("clock", "apps", "car", "route", "location", "user", "device", "chat", "gallery", "bell", "info") -> icon
            icon == "›" && title.contains("Anggota") -> "user"
            icon == "›" && title.contains("Perangkat") -> "device"
            icon == "›" && title.contains("Email") -> "chat"
            icon == "›" && title.contains("Server") -> "device"
            icon == "›" && title.contains("Cache") -> "gallery"
            icon == "›" && title.contains("Bagikan") -> "chat"
            icon == "›" && title.contains("Nilai") -> "bell"
            icon == "›" && title.contains("Tentang") -> "info"
            else -> "settings"
        }
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(8), 0, dp(8))
            isClickable = true
            isFocusable = true
            setOnClickListener { action() }
        }.also(applyPressFeedback)
        val iconTile = FrameLayout(context).apply {
            background = rounded(pastelBlue, 12, 12, 12, 12, 12)
            addView(DashboardVectorIcon(context, kind, blue),
                FrameLayout.LayoutParams(dp(21), dp(21), Gravity.CENTER))
        }
        row.addView(iconTile, LinearLayout.LayoutParams(dp(38), dp(38)).apply {
            rightMargin = dp(12)
        })
        row.addView(label(title, 14f, ink, true), LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(DashboardVectorIcon(context, "chevron", muted), LinearLayout.LayoutParams(dp(20), dp(20)))
        return row
    }

    fun label(value: String, size: Float, color: Int, bold: Boolean = false): TextView =
        TextView(context).apply {
            text = value
            textSize = size
            setTextColor(color)
            if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
            setPadding(0, dp(4), 0, dp(4))
        }

    fun button(value: String, action: () -> Unit): Button =
        Button(context).apply {
            text = value
            isAllCaps = false
            textSize = 14f
            typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.BOLD)
            setTextColor(Color.WHITE)
            minHeight = dp(48)
            minimumHeight = dp(48)
            stateListAnimator = null
            elevation = dp(1).toFloat()
            background = rounded(blue, 14, 14, 14, 14, 14)
            setPadding(dp(18), dp(8), dp(18), dp(8))
            setOnClickListener { action() }
        }.also(applyPressFeedback)

    fun rounded(color: Int, radius: Int, tl: Int = radius, tr: Int = radius, br: Int = radius, bl: Int = radius) =
        GradientDrawable().apply {
            setColor(color)
            cornerRadii = floatArrayOf(
                dp(tl).toFloat(), dp(tl).toFloat(), dp(tr).toFloat(), dp(tr).toFloat(),
                dp(br).toFloat(), dp(br).toFloat(), dp(bl).toFloat(), dp(bl).toFloat()
            )
        }

    fun matchWrap() = LinearLayout.LayoutParams(-1, -2)
}
