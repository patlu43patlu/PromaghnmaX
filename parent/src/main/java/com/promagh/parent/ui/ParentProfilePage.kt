package com.promagh.parent.ui

import com.promagh.parent.DashboardVectorIcon
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.app.AlertDialog
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

// iOS system palette, scoped to this page only — matches the Pengelola Server screen.
private val iosGroupedBg = Color.rgb(242, 242, 247)      // systemGroupedBackground
private val iosCard = Color.WHITE                        // secondarySystemGroupedBackground
private val iosBlue = Color.rgb(0, 122, 255)              // systemBlue
private val iosRed = Color.rgb(255, 59, 48)               // systemRed
private val iosTextLabel = Color.rgb(28, 28, 30)          // label
private val iosSecondaryLabel = Color.rgb(99, 99, 102)    // secondaryLabel
private val iosSeparator = Color.rgb(198, 198, 200)       // separator
private val iosIconTileBg = Color.rgb(228, 240, 255)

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
    fun iosText(value: String, size: Float, color: Int, bold: Boolean = false): TextView =
        TextView(context).apply {
            text = value
            textSize = size
            setTextColor(color)
            typeface = if (bold) Typeface.create("sans-serif-medium", Typeface.BOLD) else Typeface.SANS_SERIF
            setPadding(0, dp(2), 0, dp(2))
        }

    fun groupedCard(parent: LinearLayout, content: LinearLayout.() -> Unit) {
        val box = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(iosCard, 10)
            content()
        }
        parent.addView(box, LinearLayout.LayoutParams(-1, -2).apply {
            setMargins(0, dp(6), 0, dp(6))
        })
    }

    fun insetSeparator(parent: LinearLayout) {
        parent.addView(View(context).apply { setBackgroundColor(iosSeparator) },
            LinearLayout.LayoutParams(-1, 1).apply { marginStart = dp(14 + 34 + 12) })
    }

    fun iosRow(icon: String, title: String, action: () -> Unit): View =
        LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
            isClickable = true
            isFocusable = true
            setOnClickListener { action() }
            val badge = FrameLayout(context).apply {
                background = rounded(iosIconTileBg, 9)
                addView(DashboardVectorIcon(context, icon, iosBlue),
                    FrameLayout.LayoutParams(dp(18), dp(18), Gravity.CENTER))
            }
            addView(badge, LinearLayout.LayoutParams(dp(34), dp(34)).apply { marginEnd = dp(12) })
            addView(iosText(title, 15f, iosTextLabel, true), LinearLayout.LayoutParams(0, -2, 1f))
            addView(DashboardVectorIcon(context, "chevron", Color.rgb(199, 199, 204)),
                LinearLayout.LayoutParams(dp(16), dp(16)).apply { marginStart = dp(8) })
        }

    body.setBackgroundColor(iosGroupedBg)
    body.addView(iosText("Profil & Pengaturan", 28f, iosTextLabel, true).apply {
        setPadding(dp(2), dp(4), dp(2), dp(14))
    })

    // Account summary — not tappable, just identity.
    groupedCard(body) {
        setPadding(dp(14), dp(13), dp(14), dp(13))
        val accountRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        accountRow.addView(FrameLayout(context).apply {
            background = rounded(iosIconTileBg, 23)
            addView(DashboardVectorIcon(context, "user", iosBlue),
                FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER))
        }, LinearLayout.LayoutParams(dp(46), dp(46)).apply { marginEnd = dp(12) })
        val accountInfo = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        accountInfo.addView(iosText(displayName, 17f, iosTextLabel, true))
        accountInfo.addView(iosText(email, 13f, iosSecondaryLabel).apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(0, dp(1), 0, 0)
        })
        accountRow.addView(accountInfo, LinearLayout.LayoutParams(0, -2, 1f))
        addView(accountRow, matchWrap())
    }

    body.addView(iosText("AKUN", 12f, iosSecondaryLabel, true).apply {
        letterSpacing = 0.04f
        setPadding(dp(16), dp(8), dp(2), dp(6))
    })
    groupedCard(body) {
        val items = listOf(
            "user" to "Langganan Saya",
            "device" to "Anggota Keluarga",
            "device" to "Perangkat Anak",
            "chat" to "Langganan Email",
            "info" to "Kode Admin"
        )
        items.forEachIndexed { index, (icon, item) ->
            addView(iosRow(icon, item) {
                when (item) {
                    "Anggota Keluarga" -> onNavigate(4, "members")
                    "Perangkat Anak" -> onNavigate(4, "devices")
                    else -> onPlaceholder("$item akan ditambahkan nanti.")
                }
            }, matchWrap())
            if (index < items.lastIndex) insetSeparator(this)
        }
    }

    body.addView(iosText("LAINNYA", 12f, iosSecondaryLabel, true).apply {
        letterSpacing = 0.04f
        setPadding(dp(16), dp(10), dp(2), dp(6))
    })
    groupedCard(body) {
        val items = listOf(
            "device" to "Pengelola Server",
            "info" to "Konfigurasi Agora Screen Mirror",
            "gallery" to "Hapus Cache",
            "chat" to "Bagikan ke Teman",
            "bell" to "Nilai Kami",
            "info" to "Tentang Kami"
        )
        items.forEachIndexed { index, (icon, item) ->
            addView(iosRow(icon, item) {
                when (item) {
                    "Pengelola Server" -> onOpenServerManager()
                    "Konfigurasi Agora Screen Mirror" -> context.startActivity(Intent(context, com.promagh.parent.AgoraScreenMirrorConfigActivity::class.java))
                    "Hapus Cache" -> showClearCacheDialog(
                        context = context,
                        dp = dp,
                        rounded = rounded,
                        onClearCache = onClearCache
                    )
                    else -> onPlaceholder("$item akan ditambahkan nanti.")
                }
            }, matchWrap())
            if (index < items.lastIndex) insetSeparator(this)
        }
    }

    groupedCard(body) {
        addView(LinearLayout(context).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(13), 0, dp(13))
            isClickable = true
            isFocusable = true
            contentDescription = "Keluar dari akun"
            addView(iosText("Keluar", 16f, iosRed, true))
            setOnClickListener { onLogout() }
        }, matchWrap())
    }
    body.addView(View(context), LinearLayout.LayoutParams(-1, dp(8)))
}

private fun showClearCacheDialog(
    context: Context,
    dp: (Int) -> Int,
    rounded: (Int, Int) -> Drawable,
    onClearCache: () -> Unit
) {
    fun iosText(value: String, size: Float, color: Int, bold: Boolean = false): TextView =
        TextView(context).apply {
            text = value
            textSize = size
            setTextColor(color)
            typeface = if (bold) Typeface.create("sans-serif-medium", Typeface.BOLD) else Typeface.SANS_SERIF
        }

    lateinit var dialog: AlertDialog
    val form = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(22), dp(18), dp(22), dp(20))
    }
    val titleRow = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }
    titleRow.addView(iosText("Hapus Cache Galeri", 18f, iosTextLabel, true),
        LinearLayout.LayoutParams(0, -2, 1f))
    titleRow.addView(FrameLayout(context).apply {
        isClickable = true
        isFocusable = true
        contentDescription = "Tutup"
        background = rounded(Color.rgb(242, 242, 247), 14)
        setOnClickListener { dialog.dismiss() }
        addView(DashboardVectorIcon(context, "close", iosSecondaryLabel),
            FrameLayout.LayoutParams(dp(14), dp(14), Gravity.CENTER))
    }, LinearLayout.LayoutParams(dp(28), dp(28)))
    form.addView(titleRow.apply { setPadding(0, 0, 0, dp(6)) })

    form.addView(iosText(
        "Thumbnail Galeri Anak akan dihapus dari aplikasi. Foto & video asli di perangkat nmaX tetap aman.",
        13f, iosSecondaryLabel
    ).apply {
        setLineSpacing(dp(2).toFloat(), 1f)
        setPadding(0, 0, 0, dp(16))
    })

    form.addView(LinearLayout(context).apply {
        gravity = Gravity.CENTER
        background = rounded(iosRed, 13)
        isClickable = true
        isFocusable = true
        addView(iosText("Hapus Cache", 16f, Color.WHITE, true))
        setOnClickListener {
            dialog.dismiss()
            onClearCache()
        }
    }, LinearLayout.LayoutParams(-1, dp(50)))

    dialog = AlertDialog.Builder(context).setView(form).create()
    dialog.show()
    dialog.window?.setBackgroundDrawable(rounded(iosCard, 14))
}
