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
    onOpenAgoraScreen: () -> Unit,
    onOpenAgoraCamera: () -> Unit,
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
    addHomeShortcut(secondRow, "Cermin Agora", "Pantau layar via Agora", "screen",
        Color.rgb(234, 248, 239), Color.rgb(57, 132, 90), onOpenAgoraScreen)
    addHomeShortcut(secondRow, "Agora Live", "Pantau kamera via Agora", "camera",
        Color.rgb(234, 243, 255), Color.rgb(57, 118, 193), onOpenAgoraCamera)
    addHomeShortcut(secondRow, "Audio", "Dengarkan sekitar", "audio",
        Color.rgb(252, 235, 236), Color.rgb(195, 76, 85), onOpenAudio)
    body.addView(secondRow)

    val mediaRow = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        setPadding(0, dp(1), 0, dp(2))
    }
    addHomeShortcut(mediaRow, "Remote Media", "Kirim & galeri media", "gallery",
        Color.rgb(234, 243, 255), Color.rgb(57, 118, 193), onOpenRemoteMedia)
    body.addView(mediaRow)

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
        setPadding(dp(14), dp(12), dp(12), dp(12))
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

    // Ikon vector perisai-centang di atas bidang putih, selaras dengan ikon dashboard.
    val permissionIcon = object : View(context) {
        private val shieldPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(64, 150, 105)
            style = android.graphics.Paint.Style.STROKE
            strokeWidth = dp(2).toFloat()
            strokeCap = android.graphics.Paint.Cap.ROUND
            strokeJoin = android.graphics.Paint.Join.ROUND
        }
        private val shieldPath = android.graphics.Path()
        private val checkPath = android.graphics.Path()

        override fun onDraw(canvas: android.graphics.Canvas) {
            super.onDraw(canvas)
            val side = minOf(width, height).toFloat()
            val left = (width - side) / 2f
            val top = (height - side) / 2f
            val box = android.graphics.RectF(left, top, left + side, top + side)
            val boxPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                style = android.graphics.Paint.Style.FILL
            }
            canvas.drawRoundRect(box, dp(11).toFloat(), dp(11).toFloat(), boxPaint)
            val inset = side * 0.25f
            val cx = left + side / 2f
            val shieldTop = top + inset * 0.55f
            shieldPath.reset()
            shieldPath.moveTo(cx, shieldTop)
            shieldPath.cubicTo(cx + side * 0.13f, shieldTop + side * 0.07f,
                cx + side * 0.22f, shieldTop + side * 0.08f, cx + side * 0.25f, shieldTop + side * 0.10f)
            shieldPath.lineTo(cx + side * 0.22f, top + side * 0.59f)
            shieldPath.cubicTo(cx + side * 0.19f, top + side * 0.72f,
                cx + side * 0.08f, top + side * 0.79f, cx, top + side * 0.85f)
            shieldPath.cubicTo(cx - side * 0.08f, top + side * 0.79f,
                cx - side * 0.19f, top + side * 0.72f, cx - side * 0.22f, top + side * 0.59f)
            shieldPath.lineTo(cx - side * 0.25f, top + side * 0.10f)
            shieldPath.cubicTo(cx - side * 0.22f, shieldTop + side * 0.08f,
                cx - side * 0.13f, shieldTop + side * 0.07f, cx, shieldTop)
            canvas.drawPath(shieldPath, shieldPaint)
            checkPath.reset()
            checkPath.moveTo(cx - side * 0.11f, top + side * 0.48f)
            checkPath.lineTo(cx - side * 0.025f, top + side * 0.57f)
            checkPath.lineTo(cx + side * 0.13f, top + side * 0.39f)
            canvas.drawPath(checkPath, shieldPaint)
        }
    }
    permissionCard.addView(permissionIcon, LinearLayout.LayoutParams(dp(44), dp(44)).apply {
        rightMargin = dp(12)
    })

    permissionCard.addView(label("Periksa Izin yang Diperlukan", 15f, ink, true),
        LinearLayout.LayoutParams(0, -2, 1f))

    val indicator = TextView(context).apply {
        text = "›"
        textSize = 28f
        gravity = android.view.Gravity.CENTER
        setTextColor(muted)
    }
    val missingCountBadge = TextView(context).apply {
        textSize = 12f
        typeface = android.graphics.Typeface.DEFAULT_BOLD
        gravity = android.view.Gravity.CENTER
        setTextColor(Color.WHITE)
        setPadding(dp(7), dp(2), dp(7), dp(2))
        background = android.graphics.drawable.GradientDrawable().apply {
            setColor(Color.rgb(235, 67, 82))
            cornerRadius = dp(20).toFloat()
        }
        visibility = View.GONE
        contentDescription = "Jumlah izin yang belum diberikan"
    }
    permissionCard.addView(missingCountBadge, LinearLayout.LayoutParams(-2, dp(24)).apply {
        rightMargin = dp(4)
    })
    permissionCard.addView(indicator, LinearLayout.LayoutParams(dp(24), dp(38)))
    if (activity != null) {
        val parent = activity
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
                    val missingCount = if (!snapshot.exists()) fields.size
                        else fields.count { snapshot.getBoolean(it) != true }
                    missingCountBadge.text = missingCount.toString()
                    missingCountBadge.visibility = if (missingCount > 0) View.VISIBLE else View.GONE
                    permissionCard.contentDescription =
                        if (missingCount > 0) "Periksa Izin yang Diperlukan, $missingCount izin belum diberikan"
                        else "Periksa Izin yang Diperlukan, semua izin aktif"
                }
                .addOnFailureListener {
                    missingCountBadge.text = "!"
                    missingCountBadge.visibility = View.VISIBLE
                    missingCountBadge.contentDescription = "Status izin tidak dapat dimuat"
                }
        } else {
            missingCountBadge.text = "10"
            missingCountBadge.visibility = View.VISIBLE
        }
    } else {
        missingCountBadge.text = "10"
        missingCountBadge.visibility = View.VISIBLE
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
