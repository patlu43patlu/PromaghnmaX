package com.promagh.parent.ui

import com.promagh.parent.DashboardVectorIcon
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import android.widget.LinearLayout

internal data class ParentHeaderViews(
    val bar: View,
    val statusRow: LinearLayout,
    val notificationBadge: TextView
)

internal fun buildParentHeader(
    context: Context,
    selectedChildCode: String?,
    selectedChildName: String,
    dp: (Int) -> Int,
    rounded: (Int, Int, Int, Int, Int, Int) -> Drawable,
    label: (String, Float, Int, Boolean) -> android.widget.TextView,
    childAvatar: (String?, Int) -> View,
    onPickDevice: () -> Unit,
    onNotifications: () -> Unit,
    onAddDevice: () -> Unit,
    notificationCount: Int = 0
): ParentHeaderViews {
    val bar = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(8), dp(16), dp(8))
        background = rounded(Color.rgb(234, 243, 255), 0, 0, 0, 18, 18)
    }
    val brandRow = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }
    brandRow.addView(label("Promagh", 19f, Color.rgb(35, 67, 105), true))
    brandRow.addView(label("FAMILY HUB", 8f, Color.rgb(103, 130, 164), true).apply {
        letterSpacing = 0.14f
        setPadding(dp(7), dp(2), 0, 0)
    })
    bar.addView(brandRow)
    val firstRow = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(0, dp(3), 0, 0)
    }
    firstRow.addView(childAvatar(selectedChildCode, 38).apply {
        contentDescription = "Pilih perangkat anak"
        setOnClickListener { onPickDevice() }
    })
    val childInfo = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(9), 0, 0, 0)
    }
    val nameRow = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        isClickable = true
        isFocusable = true
        contentDescription = "Pilih perangkat anak"
        setOnClickListener { onPickDevice() }
    }
    nameRow.addView(label(selectedChildName, 14f, Color.rgb(35, 67, 105), true))
    nameRow.addView(DashboardVectorIcon(context, "chevron", Color.rgb(57, 118, 193)).apply {
        setPadding(dp(5), dp(5), dp(5), dp(5))
        contentDescription = "Pilih perangkat"
        setOnClickListener { onPickDevice() }
    }, LinearLayout.LayoutParams(dp(26), dp(26)))
    childInfo.addView(nameRow)
    val statusRow = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }
    childInfo.addView(statusRow)
    firstRow.addView(childInfo, LinearLayout.LayoutParams(0, -2, 1f))
    val notificationButton = FrameLayout(context).apply {
        contentDescription = "Pembaca Notifikasi"
        isClickable = true
        isFocusable = true
        setOnClickListener { onNotifications() }
        addView(DashboardVectorIcon(context, "bell", Color.rgb(57, 118, 193)).apply {
            setPadding(dp(2), dp(2), dp(2), dp(2))
            isClickable = false
            isFocusable = false
        }, FrameLayout.LayoutParams(dp(38), dp(38), Gravity.CENTER))
        val badge = TextView(context).apply {
            textSize = 9f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(dp(4), 0, dp(4), 0)
            minWidth = dp(17)
            minHeight = dp(17)
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(10).toFloat()
                setColor(Color.rgb(229, 72, 77))
                setStroke(dp(1), Color.rgb(234, 243, 255))
            }
            updateNotificationBadge(notificationCount, this)
        }
        addView(badge, FrameLayout.LayoutParams(-2, dp(17), Gravity.TOP or Gravity.END))
    }
    firstRow.addView(notificationButton, LinearLayout.LayoutParams(dp(38), dp(38)))
    firstRow.addView(DashboardVectorIcon(context, "plus", Color.rgb(57, 118, 193)).apply {
        contentDescription = "Tambah perangkat"
        setPadding(dp(2), dp(2), dp(2), dp(2))
        setOnClickListener { onAddDevice() }
    }, LinearLayout.LayoutParams(dp(38), dp(38)))
    bar.addView(firstRow)
    return ParentHeaderViews(bar, statusRow, notificationButton.getChildAt(1) as TextView)
}

internal fun updateNotificationBadge(countValue: Int, badge: TextView) {
    val count = countValue.coerceAtLeast(0)
    badge.text = if (count > 99) "99+" else count.toString()
    badge.contentDescription = "$count notifikasi belum dibaca"
    badge.visibility = if (count > 0) View.VISIBLE else View.GONE
}
