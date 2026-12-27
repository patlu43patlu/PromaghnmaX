package com.promagh.parent.ui
import android.content.Context
import android.graphics.Color
import android.view.View
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView
import com.promagh.parent.MainActivity
import com.promagh.parent.bindInstantBlockSwitch
import com.promagh.parent.openAppManagement

internal fun renderParentHomePage(
    context: Context,
    body: LinearLayout,
    ink: Int,
    muted: Int,
    dp: (Int) -> Int,
    label: (String, Float, Int, Boolean) -> TextView,
    card: (LinearLayout, LinearLayout.() -> Unit) -> Unit,
    menuRow: (String, String, () -> Unit) -> View,
    placeholderToast: (String) -> Unit,
    addHomeShortcut: (LinearLayout, String, String, String, Int, Int, () -> Unit) -> Unit,
    renderRecentApps: () -> Unit,
    onRecentAppsRow: (LinearLayout) -> Unit,
    onOpenCamera: () -> Unit,
    onOpenScreen: () -> Unit,
    onOpenAudio: () -> Unit,
    onOpenRemoteMedia: () -> Unit
) {
    card(body) {
        addView(label("10 Aplikasi Terakhir Digunakan", 14f, ink, true))
        val horizontal = object : HorizontalScrollView(context) {
            override fun fling(velocityX: Int) {
                val boostedVelocity = (velocityX * 1.8f).toInt().coerceIn(-9000, 9000)
                super.fling(boostedVelocity)
            }
        }.apply {
            isHorizontalScrollBarEnabled = false
            isSmoothScrollingEnabled = true
            overScrollMode = View.OVER_SCROLL_NEVER
            clipToPadding = false
            clipChildren = false
        }
        val appsRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
        }
        onRecentAppsRow(appsRow)
        horizontal.addView(appsRow)
        addView(horizontal)
        renderRecentApps()
    }

    val shortcuts = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        setPadding(0, dp(2), 0, dp(2))
    }
    addHomeShortcut(shortcuts, "Live Camera", "Pantau kamera", "camera",
        Color.rgb(234, 243, 255), Color.rgb(57, 118, 193), onOpenCamera)
    addHomeShortcut(shortcuts, "Screen Mirror", "Pantau layar", "screen",
        Color.rgb(234, 248, 239), Color.rgb(57, 132, 90), onOpenScreen)
    body.addView(shortcuts)

    val secondRow = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        setPadding(0, dp(1), 0, dp(2))
    }
    addHomeShortcut(secondRow, "Audio", "Dengarkan sekitar", "audio",
        Color.rgb(252, 235, 236), Color.rgb(195, 76, 85), onOpenAudio)
    addHomeShortcut(secondRow, "Remote Media", "Kirim & galeri media", "gallery",
        Color.rgb(234, 243, 255), Color.rgb(57, 118, 193), onOpenRemoteMedia)
    body.addView(secondRow)

    card(body) {
        addView(label("Waktu Layar & Aplikasi        Paket  ›", 15f, ink, true))
        val block = Switch(context).apply {
            text = "Blokir Instan"
            textSize = 14f
            isEnabled = false
        }
        addView(block)
        (context as? MainActivity)?.bindInstantBlockSwitch(block)
        addView(menuRow("clock", "Waktu Henti") {
            placeholderToast("Pengaturan Waktu Henti akan tersedia nanti.")
        })
        addView(menuRow("apps", "Manajemen Aplikasi") {
            (context as? MainActivity)?.openAppManagement()
        })
    }
    val activity = context as? MainActivity
    val permissionCard = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = android.view.Gravity.CENTER_VERTICAL
        setPadding(dp(16), dp(16), dp(14), dp(16))
        background = android.graphics.drawable.GradientDrawable().apply {
            setColor(Color.WHITE)
            cornerRadius = dp(18).toFloat()
        }
        isClickable = true
        isFocusable = true
        contentDescription = "Periksa Izin yang Diperlukan"
        setOnClickListener {
            val parent = context as? MainActivity ?: return@setOnClickListener
            parent.openRequiredPermissionsPage()
        }
    }
    permissionCard.addView(label("Periksa Izin yang Diperlukan", 15f, ink, true),
        LinearLayout.LayoutParams(0, -2, 1f))
    val indicator = TextView(context).apply {
        text = "›"
        textSize = 28f
        gravity = android.view.Gravity.CENTER
        setTextColor(muted)
    }
    val warningDot = TextView(context).apply {
        text = "•"
        textSize = 23f
        gravity = android.view.Gravity.CENTER
        setTextColor(Color.rgb(235, 67, 82))
        visibility = View.GONE
        contentDescription = "Ada izin yang belum diberikan"
    }
    permissionCard.addView(warningDot, LinearLayout.LayoutParams(dp(17), dp(34)))
    permissionCard.addView(indicator, LinearLayout.LayoutParams(dp(24), dp(38)))
    activity?.let { parent ->
        val code = parent.selectedChildCode
        if (!code.isNullOrBlank()) {
            parent.db.collection("pairingCodes").document(code).get()
                .addOnSuccessListener { snapshot ->
                    val fields = listOf(
                        "accessibilityEnabled", "usageAccessEnabled", "cameraPermissionEnabled",
                        "microphonePermissionEnabled", "locationPermissionEnabled",
                        "backgroundLocationEnabled", "mediaAccessEnabled",
                        "overlayPermissionEnabled", "exactAlarmEnabled", "batteryOptimizationExempt"
                    )
                    val hasMissing = !snapshot.exists() || fields.any { snapshot.getBoolean(it) != true }
                    warningDot.visibility = if (hasMissing) View.VISIBLE else View.GONE
                }
                .addOnFailureListener { warningDot.visibility = View.VISIBLE }
        } else {
            warningDot.visibility = View.VISIBLE
        }
    }
    activity?.applyPressFeedback(permissionCard)
    body.addView(permissionCard, LinearLayout.LayoutParams(-1, -2).apply {
        topMargin = dp(5)
        bottomMargin = dp(8)
    })
    card(body) {
        addView(label("Keamanan Konten", 15f, ink, true))
        addView(label(
            "Pengaturan perlindungan dan aktivitas anak akan tersedia di pembaruan berikutnya.",
            13f, muted, false
        ))
    }
}
