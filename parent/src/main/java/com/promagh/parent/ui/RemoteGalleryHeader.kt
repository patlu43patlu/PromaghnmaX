package com.promagh.parent.ui

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView

/** Builds the title and sort tabs for the remote Child gallery. */
internal class RemoteGalleryHeader(
    private val context: Context,
    private val dp: (Int) -> Int,
    private val rounded: (Int, Int) -> GradientDrawable,
    private val label: (String, Float, Int, Boolean) -> TextView,
    private val childAvatar: (String?, Int) -> View,
    private val ink: Int,
    private val blue: Int,
    private val muted: Int
) {
    data class Views(val header: LinearLayout, val tabs: LinearLayout)

    fun create(
        childCode: String?,
        childName: String,
        selectedKind: String,
        selectedSort: String,
        onTabSelected: (String, String) -> Unit
    ): Views {
        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(4), 0, dp(12))
            setBackgroundColor(Color.TRANSPARENT)
        }
        header.addView(childAvatar(childCode, 40), LinearLayout.LayoutParams(dp(40), dp(40)).apply {
            rightMargin = dp(12)
        })
        header.addView(TextView(context).apply {
            text = if (childName.isBlank()) "Galeri Anak" else "Galeri $childName"
            textSize = 19f
            setTextColor(ink)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        }, LinearLayout.LayoutParams(0, -2, 1f))

        val tabs = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(4), dp(4), dp(4), dp(4))
            background = rounded(Color.rgb(239, 244, 250), 16)
        }
        fun addTab(title: String, kind: String, sort: String) {
            val selected = selectedKind == kind && selectedSort == sort
            val tab = TextView(context).apply {
                text = title
                textSize = 14f
                gravity = Gravity.CENTER
                setTextColor(if (selected) blue else muted)
                typeface = Typeface.create(if (selected) "sans-serif-medium" else "sans-serif", Typeface.NORMAL)
                background = if (selected) rounded(Color.WHITE, 12) else rounded(Color.TRANSPARENT, 12)
                elevation = if (selected) dp(1).toFloat() else 0f
                setOnClickListener { onTabSelected(kind, sort) }
            }
            tabs.addView(tab, LinearLayout.LayoutParams(0, dp(38), 1f).apply {
                if (kind != "image" || sort != "newest") leftMargin = dp(3)
            })
        }
        addTab("Foto Terbaru", "image", "newest")
        addTab("Foto Lama", "image", "oldest")
        addTab("Video", "video", "newest")
        return Views(header, tabs)
    }
}
