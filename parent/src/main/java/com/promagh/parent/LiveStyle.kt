package com.promagh.parent

import android.app.Activity
import android.app.Dialog
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.Window
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.TextView

/** Gaya bersama untuk tombol, popup, dan dialog halaman live. */
internal object LiveStyle {
    val SURFACE = Color.argb(235, 24, 27, 34)
    val IDLE = Color.rgb(44, 50, 62)
    val ACTIVE = Color.rgb(65, 105, 225)
    private val DANGER = Color.rgb(214, 57, 63)

    private fun dp(activity: Activity, v: Int) = (v * activity.resources.displayMetrics.density).toInt()

    fun rounded(activity: Activity, color: Int, radius: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(activity, radius).toFloat()
    }

    fun surface(activity: Activity, radius: Int) = rounded(activity, SURFACE, radius).apply {
        setStroke(dp(activity, 1), Color.argb(35, 255, 255, 255))
    }

    /** Kapsul tegak, dipakai menu, zoom, dan resolusi. */
    fun column(activity: Activity) = LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        val pad = dp(activity, 6)
        setPadding(pad, pad, pad, pad)
        background = surface(activity, 30)
    }

    fun choice(activity: Activity, label: String, selected: Boolean, onClick: () -> Unit) =
        TextView(activity).apply {
            text = label
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            background = rounded(activity, if (selected) ACTIVE else IDLE, 24)
            setOnClickListener { onClick() }
        }

    fun choiceParams(activity: Activity) =
        LinearLayout.LayoutParams(dp(activity, 48), dp(activity, 48)).apply {
            topMargin = dp(activity, 3)
            bottomMargin = dp(activity, 3)
        }

    fun popup(panel: View) = PopupWindow(panel, -2, -2, true).apply {
        isOutsideTouchable = true
        setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
    }

    fun exitDialog(activity: Activity, onExit: () -> Unit): Dialog {
        val dialog = Dialog(activity)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val panel = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            val pad = dp(activity, 22)
            setPadding(pad, pad, pad, pad)
            background = surface(activity, 28)
        }
        fun text(value: String, size: Float, color: Int) = TextView(activity).apply {
            text = value
            textSize = size
            gravity = Gravity.CENTER
            setTextColor(color)
        }
        panel.addView(text("Keluar dari sesi?", 18f, Color.WHITE).apply { typeface = Typeface.DEFAULT_BOLD })
        panel.addView(text("Live Camera akan dihentikan.", 14f, Color.rgb(180, 187, 200)).apply {
            setPadding(0, dp(activity, 8), 0, dp(activity, 20))
        })
        val row = LinearLayout(activity)
        fun button(label: String, color: Int, action: () -> Unit) {
            row.addView(choice(activity, label, false) { dialog.dismiss(); action() }.apply {
                background = rounded(activity, color, 24)
            }, LinearLayout.LayoutParams(0, dp(activity, 46), 1f).apply {
                marginStart = dp(activity, 5)
                marginEnd = dp(activity, 5)
            })
        }
        button("Batal", IDLE) {}
        button("Keluar", DANGER, onExit)
        panel.addView(row)
        dialog.setContentView(panel)
        dialog.show()
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setLayout(dp(activity, 300), -2)
        }
        return dialog
    }
}
