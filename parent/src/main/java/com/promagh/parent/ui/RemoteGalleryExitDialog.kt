package com.promagh.parent.ui

import android.app.AlertDialog
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.view.Gravity
import android.view.animation.AnimationUtils
import android.graphics.drawable.GradientDrawable
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.view.View

/** Confirmation dialog shown before leaving the remote Child gallery. */
internal class RemoteGalleryExitDialog(
    private val context: Context,
    private val dp: (Int) -> Int,
    private val rounded: (Int, Int) -> GradientDrawable,
    private val icon: () -> View,
    private val blue: Int
) {
    fun show(onConfirm: () -> Unit) {
        val dialogContent = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(24), dp(24), dp(20))
            background = rounded(Color.WHITE, 26)
        }
        val iconHolder = FrameLayout(context).apply {
            background = rounded(Color.rgb(239, 244, 255), 18)
        }
        iconHolder.addView(icon(), FrameLayout.LayoutParams(dp(28), dp(28), Gravity.CENTER))
        dialogContent.addView(iconHolder, LinearLayout.LayoutParams(dp(56), dp(56)).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            bottomMargin = dp(18)
        })
        dialogContent.addView(TextView(context).apply {
            text = "Keluar dari Galeri Anak?"
            textSize = 19f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(Color.rgb(28, 32, 40))
            gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(-1, -2))
        dialogContent.addView(TextView(context).apply {
            text = "Apakah ingin keluar dari halaman Galeri Anak?"
            textSize = 14f
            setTextColor(Color.rgb(112, 119, 130))
            gravity = Gravity.CENTER
            setLineSpacing(dp(3).toFloat(), 1f)
        }, LinearLayout.LayoutParams(-1, -2).apply {
            topMargin = dp(9)
            bottomMargin = dp(24)
        })
        val dialog = AlertDialog.Builder(context).create()
        val actions = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        actions.addView(TextView(context).apply {
            text = "Batal"
            textSize = 14f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(Color.rgb(70, 78, 91))
            gravity = Gravity.CENTER
            background = rounded(Color.rgb(242, 244, 247), 16)
            setOnClickListener { dialog.dismiss() }
        }, LinearLayout.LayoutParams(0, dp(48), 1f).apply {
            rightMargin = dp(7)
        })
        actions.addView(TextView(context).apply {
            text = "Keluar"
            textSize = 14f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            background = rounded(blue, 16)
            setOnClickListener {
                dialog.dismiss()
                onConfirm()
            }
        }, LinearLayout.LayoutParams(0, dp(48), 1f).apply {
            leftMargin = dp(7)
        })
        dialogContent.addView(actions, LinearLayout.LayoutParams(-1, -2))
        dialog.setView(dialogContent, 0, 0, 0, 0)
        dialog.setOnShowListener {
            dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
            dialog.window?.setLayout((context.resources.displayMetrics.widthPixels * 0.88f).toInt(), -2)
        }
        dialog.show()
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
        dialog.window?.setLayout((context.resources.displayMetrics.widthPixels * 0.88f).toInt(), -2)
        dialog.window?.decorView?.startAnimation(AnimationUtils.loadAnimation(context, com.promagh.parent.R.anim.soft_enter))
    }
}
