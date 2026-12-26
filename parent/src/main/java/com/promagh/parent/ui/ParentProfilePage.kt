package com.promagh.parent.ui

import com.promagh.parent.DashboardVectorIcon
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.view.Gravity
import android.view.View
import android.app.AlertDialog
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

internal fun renderParentProfilePage(
    context: Context,
    body: LinearLayout,
    displayName: String,
    email: String,
    pastelBlue: Int,
    blue: Int,
    ink: Int,
    muted: Int,
    dp: (Int) -> Int,
    rounded: (Int, Int) -> Drawable,
    label: (String, Float, Int, Boolean) -> TextView,
    pageTitle: (LinearLayout, String) -> Unit,
    card: (LinearLayout, LinearLayout.() -> Unit) -> Unit,
    menuRow: (String, String, () -> Unit) -> View,
    matchWrap: () -> LinearLayout.LayoutParams,
    onNavigate: (Int, String) -> Unit,
    onOpenServerManager: () -> Unit,
    onClearCache: () -> Unit,
    onPlaceholder: (String) -> Unit,
    onLogout: () -> Unit
) {
    pageTitle(body, "Profil & Pengaturan")
    card(body) {
        val accountRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val accountIcon = FrameLayout(context).apply {
            background = rounded(pastelBlue, 14)
            addView(DashboardVectorIcon(context, "user", blue),
                FrameLayout.LayoutParams(dp(25), dp(25), Gravity.CENTER))
        }
        accountRow.addView(accountIcon, LinearLayout.LayoutParams(dp(46), dp(46)).apply {
            rightMargin = dp(12)
        })
        val accountInfo = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
        }
        accountInfo.addView(label("AKUN UTAMA", 10f, Color.rgb(103, 130, 164), true))
        accountInfo.addView(label(displayName, 17f, ink, true))
        accountRow.addView(accountInfo, LinearLayout.LayoutParams(0, -2, 1f))
        addView(accountRow, matchWrap())
        addView(label(email, 13f, muted, false).apply {
            setPadding(dp(58), dp(3), 0, dp(2))
        })
    }
    card(body) {
        listOf("Langganan Saya", "Anggota Keluarga", "Perangkat Anak", "Langganan Email", "Kode Admin")
            .forEach { item ->
                addView(menuRow("›", item) {
                    if (item == "Anggota Keluarga" || item == "Perangkat Anak") {
                        onNavigate(4, if (item == "Anggota Keluarga") "members" else "devices")
                    } else {
                        onPlaceholder("$item akan ditambahkan nanti.")
                    }
                })
            }
    }
    card(body) {
        listOf("Pengelola Server", "Hapus Cache", "Bagikan ke Teman", "Nilai Kami", "Tentang Kami")
            .forEach { item ->
                addView(menuRow("›", item) {
                    when (item) {
                        "Pengelola Server" -> onOpenServerManager()
                        "Hapus Cache" -> showClearCacheDialog(
                            context = context,
                            dp = dp,
                            rounded = rounded,
                            label = label,
                            matchWrap = matchWrap,
                            blue = blue,
                            onClearCache = onClearCache
                        )
                        else -> onPlaceholder("$item akan ditambahkan nanti.")
                    }
                })
            }
    }
    body.addView(LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER
        setPadding(dp(16), dp(12), dp(16), dp(12))
        background = rounded(Color.rgb(252, 235, 237), 16)
        isClickable = true
        isFocusable = true
        contentDescription = "Keluar dari akun"
        addView(DashboardVectorIcon(context, "logout", Color.rgb(190, 72, 82)),
            LinearLayout.LayoutParams(dp(20), dp(20)).apply { rightMargin = dp(9) })
        addView(label("Keluar", 14f, Color.rgb(176, 61, 72), true))
        setOnClickListener { onLogout() }
    }, LinearLayout.LayoutParams(-1, dp(50)).apply {
        topMargin = dp(4)
        bottomMargin = dp(14)
    })
}

private fun showClearCacheDialog(
    context: Context,
    dp: (Int) -> Int,
    rounded: (Int, Int) -> Drawable,
    label: (String, Float, Int, Boolean) -> TextView,
    matchWrap: () -> LinearLayout.LayoutParams,
    blue: Int,
    onClearCache: () -> Unit
) {
    val dialogContent = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(24), dp(24), dp(24), dp(20))
        background = rounded(Color.WHITE, 26)
    }
    val iconHolder = FrameLayout(context).apply {
        background = rounded(Color.rgb(239, 244, 255), 18)
        addView(DashboardVectorIcon(context, "delete", blue),
            FrameLayout.LayoutParams(dp(28), dp(28), Gravity.CENTER))
    }
    dialogContent.addView(iconHolder, LinearLayout.LayoutParams(dp(56), dp(56)).apply {
        gravity = Gravity.CENTER_HORIZONTAL
        bottomMargin = dp(18)
    })
    dialogContent.addView(TextView(context).apply {
        text = "Hapus Cache Galeri?"
        textSize = 19f
        setTypeface(typeface, Typeface.BOLD)
        setTextColor(Color.rgb(28, 32, 40))
        gravity = Gravity.CENTER
    }, matchWrap())
    dialogContent.addView(TextView(context).apply {
        text = "Cache thumbnail Galeri Anak akan dihapus dari penyimpanan aplikasi. Foto dan video asli di perangkat nmaX tidak akan terhapus."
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
        text = "Hapus"
        textSize = 14f
        setTypeface(typeface, Typeface.BOLD)
        setTextColor(Color.WHITE)
        gravity = Gravity.CENTER
        background = rounded(blue, 16)
        setOnClickListener {
            dialog.dismiss()
            onClearCache()
        }
    }, LinearLayout.LayoutParams(0, dp(48), 1f).apply {
        leftMargin = dp(7)
    })
    dialogContent.addView(actions, matchWrap())
    dialog.setView(dialogContent, 0, 0, 0, 0)
    dialog.setOnShowListener {
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
        dialog.window?.setLayout((context.resources.displayMetrics.widthPixels * 0.88f).toInt(), -2)
    }
    dialog.show()
}
