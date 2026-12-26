package com.promagh.parent.ui

import com.promagh.parent.model.RecentApp

import android.content.Context
import android.graphics.BitmapFactory
import android.util.Base64
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import java.util.Calendar
import java.util.Date
import java.text.SimpleDateFormat
import java.util.Locale

/**
 * Renderer untuk daftar aplikasi terbaru Child pada dashboard Parent.
 * Seluruh ukuran, warna, dan gaya teks diterima dari pemanggil agar tetap
 * mengikuti tema dashboard yang sudah ada.
 */
internal fun renderRecentAppsRow(
    context: Context,
    row: LinearLayout,
    apps: List<RecentApp>,
    blue: Int,
    muted: Int,
    ink: Int,
    dp: (Int) -> Int,
    rounded: (Int, Int) -> android.graphics.drawable.Drawable,
    label: (String, Float, Int, Boolean) -> TextView
) {
    row.removeAllViews()
    if (apps.isEmpty()) {
        row.addView(label("Belum ada data. Pastikan izin Penggunaan aplikasi aktif di Child.", 11f, muted, false))
        return
    }

    apps.take(10).forEach { app ->
        val tile = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = android.view.Gravity.CENTER
            setPadding(dp(5), dp(4), dp(5), dp(4))
            background = rounded(android.graphics.Color.rgb(246, 247, 251), 11)
        }
        val appIcon = ImageView(context).apply {
            layoutParams = LinearLayout.LayoutParams(dp(34), dp(34))
            scaleType = ImageView.ScaleType.FIT_CENTER
        }
        val iconBitmap = try {
            if (app.icon.isNotBlank()) {
                val bytes = Base64.decode(app.icon, Base64.DEFAULT)
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            } else null
        } catch (_: Exception) {
            null
        }
        if (iconBitmap != null) {
            appIcon.setImageBitmap(iconBitmap)
            tile.addView(appIcon)
        } else {
            tile.addView(label(app.name.take(1).uppercase(), 18f, blue, true).apply {
                gravity = android.view.Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(-1, dp(34))
            })
        }
        tile.addView(label(app.name, 10f, ink, true).apply {
            gravity = android.view.Gravity.CENTER
            maxLines = 2
            minLines = 2
            includeFontPadding = false
            ellipsize = android.text.TextUtils.TruncateAt.END
            textAlignment = View.TEXT_ALIGNMENT_CENTER
            setPadding(0, dp(2), 0, dp(2))
            layoutParams = LinearLayout.LayoutParams(-1, dp(34))
        })
        val timeText = if (app.lastUsedAt > 0L) {
            val used = Calendar.getInstance().apply { timeInMillis = app.lastUsedAt }
            val today = Calendar.getInstance()
            val pattern = if (used.get(Calendar.YEAR) == today.get(Calendar.YEAR) &&
                used.get(Calendar.DAY_OF_YEAR) == today.get(Calendar.DAY_OF_YEAR)) "HH:mm" else "dd/MM HH:mm"
            SimpleDateFormat(pattern, Locale.getDefault()).format(Date(app.lastUsedAt))
        } else "--:--"
        tile.addView(label(timeText, 9f, muted, false).apply {
            gravity = android.view.Gravity.CENTER
            textAlignment = View.TEXT_ALIGNMENT_CENTER
            includeFontPadding = false
            setPadding(0, dp(1), 0, dp(1))
            layoutParams = LinearLayout.LayoutParams(-1, dp(20))
        })
        row.addView(tile, LinearLayout.LayoutParams(dp(86), dp(104)).apply {
            setMargins(0, dp(5), dp(7), dp(5))
        })
    }
}
