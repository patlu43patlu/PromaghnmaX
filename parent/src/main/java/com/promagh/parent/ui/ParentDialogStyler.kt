package com.promagh.parent.ui

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.animation.AnimationUtils
import android.widget.TextView
import com.promagh.parent.R

/** Applies the shared Promagh dialog surface, entrance animation, and button colors. */
internal class ParentDialogStyler(
    private val activity: Activity,
    private val dp: (Int) -> Int,
    private val rounded: (Int, Int) -> GradientDrawable,
    private val ink: Int
) {
    fun apply(dialog: AlertDialog) {
        dialog.window?.setBackgroundDrawable(
            rounded(Color.WHITE, 22).also { it.setStroke(dp(1), Color.rgb(226, 236, 248)) }
        )
        dialog.window?.decorView?.startAnimation(
            AnimationUtils.loadAnimation(activity, R.anim.soft_enter)
        )
        dialog.findViewById<TextView>(android.R.id.message)?.setTextColor(ink)
        dialog.findViewById<TextView>(android.R.id.title)?.setTextColor(ink)
        dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.apply {
            setTextColor(Color.rgb(48, 112, 184))
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        }
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE)?.apply {
            setTextColor(Color.rgb(103, 122, 145))
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        }
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL)?.apply {
            setTextColor(Color.rgb(47, 133, 91))
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        }
    }
}
