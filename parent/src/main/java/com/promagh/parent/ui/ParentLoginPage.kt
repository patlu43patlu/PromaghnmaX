package com.promagh.parent.ui

import com.promagh.parent.R
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

internal data class ParentLoginViews(
    val signInButton: LinearLayout,
    val signInLabel: TextView,
    val errorLabel: TextView
)

internal fun renderParentLoginPage(
    context: Context,
    root: LinearLayout,
    page: Int,
    ink: Int,
    muted: Int,
    dp: (Int) -> Int,
    rounded: (Int, Int) -> GradientDrawable,
    label: (String, Float, Int, Boolean) -> TextView,
    matchWrap: () -> LinearLayout.LayoutParams,
    updateStatusBar: (Int, Boolean) -> Unit,
    onSignIn: () -> Unit
): ParentLoginViews {
    updateStatusBar(page, true)
    root.removeAllViews()
    root.setBackgroundColor(page)
    val panel = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER
        setPadding(dp(26), dp(30), dp(26), dp(30))
        setBackgroundColor(page)
    }
    val brand = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER
        setPadding(dp(22), dp(30), dp(22), dp(28))
        background = rounded(Color.WHITE, 24).also {
            it.setStroke(dp(1), Color.rgb(235, 238, 245))
        }
        elevation = dp(3).toFloat()
    }
    brand.addView(label("Promagh", 30f, ink, true).apply {
        gravity = Gravity.CENTER
    }, matchWrap())
    brand.addView(label("Keluarga lebih dekat, kapan saja", 14f, muted, false).apply {
        gravity = Gravity.CENTER
        setPadding(0, dp(5), 0, dp(24))
    }, matchWrap())

    val signInButton = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER
        setPadding(dp(16), 0, dp(16), 0)
        background = rounded(Color.WHITE, 14).apply {
            setStroke(dp(1), Color.rgb(220, 225, 235))
        }
        elevation = dp(1).toFloat()
        isClickable = true
        isFocusable = true
        setOnClickListener { onSignIn() }
    }
    signInButton.addView(android.widget.ImageView(context).apply {
        setImageResource(R.drawable.ic_google_g)
        contentDescription = "Google"
        scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
    }, LinearLayout.LayoutParams(dp(24), dp(24)).apply {
        rightMargin = dp(12)
    })
    val signInLabel = label("Lanjutkan dengan Google", 15f, ink, true)
    signInButton.addView(signInLabel)
    brand.addView(signInButton, LinearLayout.LayoutParams(-1, dp(54)))

    val errorLabel = label("", 12f, Color.rgb(190, 72, 82), false).apply {
        gravity = Gravity.CENTER
        textAlignment = View.TEXT_ALIGNMENT_CENTER
        visibility = View.GONE
        setPadding(dp(4), dp(12), dp(4), 0)
    }
    brand.addView(errorLabel, matchWrap())
    brand.addView(label(
        "Gunakan akun Google untuk mengelola perangkat dan anggota keluarga.",
        12f, muted, false
    ).apply {
        gravity = Gravity.CENTER
        textAlignment = View.TEXT_ALIGNMENT_CENTER
        setPadding(dp(4), dp(18), dp(4), 0)
    }, matchWrap())
    brand.setPadding(dp(20), dp(26), dp(20), dp(24))
    panel.addView(brand, LinearLayout.LayoutParams(-1, -2))
    val scroll = ScrollView(context).apply {
        isFillViewport = true
        clipToPadding = false
        addView(panel, FrameLayout.LayoutParams(-1, -2))
    }
    root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
    return ParentLoginViews(signInButton, signInLabel, errorLabel)
}
