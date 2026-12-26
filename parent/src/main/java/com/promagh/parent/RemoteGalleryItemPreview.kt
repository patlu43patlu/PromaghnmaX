package com.promagh.parent

import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.util.Base64
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal fun showRemoteGalleryItemPreview(
    context: Context,
    item: RemoteGalleryItem,
    dp: (Int) -> Int,
    rounded: (Int, Int) -> android.graphics.drawable.Drawable,
    ink: Int,
    muted: Int,
    onDownload: () -> Unit,
    styleDialog: (android.app.AlertDialog) -> Unit
) {
    val bytes = try { Base64.decode(item.thumb, Base64.DEFAULT) } catch (_: Exception) { null }
    val preview = ImageView(context).apply {
        scaleType = ImageView.ScaleType.FIT_CENTER
        setBackgroundColor(Color.rgb(246, 248, 251))
        if (bytes != null) setImageBitmap(BitmapFactory.decodeByteArray(bytes, 0, bytes.size))
    }
    val content = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(12), dp(16), dp(10))
        background = rounded(Color.WHITE, 20)
        addView(preview, LinearLayout.LayoutParams(-1, dp(250)))
        addView(TextView(context).apply {
            text = item.name
            textSize = 15f
            setTextColor(ink)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            maxLines = 2
            setPadding(0, dp(12), 0, dp(3))
        })
        val dateText = if (item.date > 0L) {
            SimpleDateFormat("d MMM yyyy • HH:mm", Locale("id", "ID")).format(Date(item.date))
        } else "Tanggal tidak tersedia"
        addView(TextView(context).apply {
            text = "$dateText  ·  ${android.text.format.Formatter.formatShortFileSize(context, item.size)}"
            textSize = 12f
            setTextColor(muted)
            typeface = Typeface.create("sans-serif", Typeface.NORMAL)
        })
    }
    val dialog = android.app.AlertDialog.Builder(context)
        .setTitle(if (item.kind == "video") "Pratinjau Video" else "Pratinjau Foto")
        .setView(content)
        .setPositiveButton("Unduh") { _, _ -> onDownload() }
        .setNegativeButton("Tutup", null)
        .show()
    styleDialog(dialog)
}
