package com.promagh.parent.ui

import com.promagh.parent.DashboardVectorIcon
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout

internal fun renderParentLocationPage(
    context: Context,
    body: LinearLayout,
    pastelBlue: Int,
    pastelGreen: Int,
    blue: Int,
    ink: Int,
    muted: Int,
    dp: (Int) -> Int,
    rounded: (Int, Int) -> Drawable,
    label: (String, Float, Int, Boolean) -> android.widget.TextView,
    pageTitle: (LinearLayout, String) -> Unit,
    card: (LinearLayout, LinearLayout.() -> Unit) -> Unit,
    menuRow: (String, String, () -> Unit) -> View,
    placeholderToast: (String) -> Unit
) {
    pageTitle(body, "Lokasi")
    card(body) {
        val mapTile = FrameLayout(context).apply {
            background = rounded(pastelBlue, 18)
            addView(DashboardVectorIcon(context, "location", blue),
                FrameLayout.LayoutParams(dp(42), dp(42), Gravity.CENTER))
        }
        addView(mapTile, LinearLayout.LayoutParams(dp(66), dp(66)).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            bottomMargin = dp(12)
        })
        addView(label("Peta lokasi anak", 18f, ink, true).apply {
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, dp(5))
        })
        addView(label(
            "Pantau lokasi perangkat Child dari halaman ini setelah perangkat terhubung dan izin lokasi diberikan.",
            13f, muted, false
        ).apply {
            gravity = Gravity.CENTER
            textAlignment = View.TEXT_ALIGNMENT_CENTER
            setPadding(dp(4), 0, dp(4), dp(10))
        })
        val info = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(11), dp(9), dp(11), dp(9))
            background = rounded(pastelGreen, 12)
            addView(DashboardVectorIcon(context, "info", Color.rgb(47, 133, 91)),
                LinearLayout.LayoutParams(dp(18), dp(18)).apply { rightMargin = dp(8) })
            addView(label("Pastikan izin lokasi di perangkat Child sudah aktif.", 12f,
                Color.rgb(47, 112, 79), false))
        }
        addView(info, LinearLayout.LayoutParams(-1, -2).apply {
            topMargin = dp(2)
        })
    }
    card(body) {
        addView(label("FITUR LOKASI", 10f, muted, true).apply {
            letterSpacing = 0.08f
            setPadding(0, 0, 0, dp(5))
        })
        addView(menuRow("car", "Deteksi Berkendara") {
            placeholderToast("Deteksi Berkendara akan ditambahkan nanti.")
        })
        addView(menuRow("route", "Riwayat Rute") {
            placeholderToast("Riwayat Rute akan ditambahkan nanti.")
        })
        addView(menuRow("location", "Geofence") {
            placeholderToast("Geofence akan ditambahkan nanti.")
        })
    }
}
