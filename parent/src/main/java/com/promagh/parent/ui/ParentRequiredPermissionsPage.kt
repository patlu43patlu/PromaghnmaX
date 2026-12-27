package com.promagh.parent.ui

import android.app.Activity
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.google.firebase.firestore.FirebaseFirestore

/** Read-only permission status reported by nmaX. */
internal class ParentRequiredPermissionsPage(
    private val activity: Activity,
    private val db: FirebaseFirestore,
    private val root: LinearLayout,
    private val selectedCode: () -> String?,
    private val selectedName: () -> String,
    private val dp: (Int) -> Int,
    private val ink: Int,
    private val muted: Int,
    private val onClose: () -> Unit
) {
    private val permissions = listOf(
        "accessibilityEnabled" to "Aksesibilitas / Kendali Sentuh",
        "usageAccessEnabled" to "Akses penggunaan aplikasi",
        "cameraPermissionEnabled" to "Kamera",
        "microphonePermissionEnabled" to "Mikrofon",
        "locationPermissionEnabled" to "Lokasi",
        "backgroundLocationEnabled" to "Lokasi latar belakang",
        "mediaAccessEnabled" to "Foto dan video",
        "overlayPermissionEnabled" to "Tampil di atas aplikasi lain",
        "exactAlarmEnabled" to "Alarm terjadwal",
        "batteryOptimizationExempt" to "Pengecualian optimasi baterai"
    )

    private var cardContent: LinearLayout? = null
    private var pageScroll: ScrollView? = null
    private var refreshButton: TextView? = null

    fun show() {
        root.removeAllViews()
        root.setBackgroundColor(Color.rgb(245, 247, 249))
        val page = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.rgb(245, 247, 249))
        }

        val header = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(8), dp(16), dp(8))
            setBackgroundColor(Color.rgb(220, 247, 220))
        }
        val back = TextView(activity).apply {
            text = "‹"
            textSize = 38f
            gravity = Gravity.CENTER
            setTextColor(Color.rgb(35, 47, 42))
            contentDescription = "Kembali"
            setOnClickListener { close() }
        }
        header.addView(back, LinearLayout.LayoutParams(dp(42), dp(54)))
        header.addView(TextView(activity).apply {
            text = "Periksa Izin yang Diperlukan"
            textSize = 19f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.rgb(35, 47, 42))
            maxLines = 1
        }, LinearLayout.LayoutParams(0, -2, 1f))
        refreshButton = TextView(activity).apply {
            text = "⟳"
            textSize = 32f
            gravity = Gravity.CENTER
            setTextColor(Color.rgb(35, 47, 42))
            contentDescription = "Perbarui status izin"
            setOnClickListener { loadStatus() }
        }
        header.addView(refreshButton, LinearLayout.LayoutParams(dp(42), dp(54)))
        page.addView(header)

        val stage = FrameLayout(activity).apply {
            setBackgroundColor(Color.rgb(220, 247, 220))
        }
        stage.addView(PermissionIllustration(activity), FrameLayout.LayoutParams(-1, dp(350)))
        val statusCard = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(22), dp(90), dp(22), dp(24))
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(Color.WHITE)
                cornerRadius = dp(24).toFloat()
            }
        }
        cardContent = statusCard
        stage.addView(statusCard, FrameLayout.LayoutParams(-1, -2).apply {
            leftMargin = dp(20)
            rightMargin = dp(20)
            topMargin = dp(290)
        })
        val scroll = ScrollView(activity).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = false
            clipToPadding = false
            addView(stage, FrameLayout.LayoutParams(-1, -2))
        }
        pageScroll = scroll
        page.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(page, LinearLayout.LayoutParams(-1, -1))
        loadStatus()
    }

    private fun loadStatus() {
        val target = cardContent ?: return
        val code = selectedCode()
        if (code.isNullOrBlank()) {
            renderMessage("Perangkat nmaX belum dipilih.", "Pilih perangkat nmaX dari dashboard untuk melihat status izinnya.")
            return
        }
        refreshButton?.isEnabled = false
        refreshButton?.alpha = 0.5f
        renderMessage("Memeriksa status izin…", "Mengambil laporan perizinan terbaru dari nmaX.")
        db.collection("pairingCodes").document(code).get()
            .addOnSuccessListener { snapshot ->
                refreshButton?.isEnabled = true
                refreshButton?.alpha = 1f
                if (!snapshot.exists()) {
                    renderMessage("Status izin belum tersedia", "Belum ada laporan perizinan dari perangkat nmaX.")
                    return@addOnSuccessListener
                }
                val missing = permissions.filter { (field, _) -> snapshot.getBoolean(field) != true }
                if (missing.isEmpty()) renderSuccess() else renderMissing(missing.map { it.second })
            }
            .addOnFailureListener {
                refreshButton?.isEnabled = true
                refreshButton?.alpha = 1f
                renderMessage("Status izin belum dapat diperiksa", "Periksa koneksi Promagh dan coba tekan tombol perbarui.")
            }
    }

    private fun renderSuccess() {
        val target = cardContent ?: return
        target.removeAllViews()
        target.gravity = Gravity.CENTER
        target.addView(TextView(activity).apply {
            text = "✓"
            textSize = 42f
            gravity = Gravity.CENTER
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            background = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.OVAL
                setColor(Color.rgb(91, 195, 124))
            }
        }, LinearLayout.LayoutParams(dp(62), dp(62)))
        target.addView(TextView(activity).apply {
            text = "Perangkat ${selectedName().ifBlank { "nmaX" }} terlindungi sepenuhnya"
            textSize = 20f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(Color.rgb(37, 39, 42))
            setPadding(0, dp(18), 0, dp(10))
        })
        target.addView(TextView(activity).apply {
            text = "Semua Izin Aktif"
            textSize = 15f
            gravity = Gravity.CENTER
            setTextColor(Color.rgb(135, 139, 145))
        })
    }

    private fun renderMissing(missing: List<String>) {
        val target = cardContent ?: return
        target.removeAllViews()
        target.gravity = Gravity.TOP
        target.addView(TextView(activity).apply {
            text = "Izin ${selectedName().ifBlank { "nmaX" }} Belum Lengkap"
            textSize = 18f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(ink)
            gravity = Gravity.CENTER
        })
        target.addView(TextView(activity).apply {
            text = "Perizinan berikut belum diberikan di nmaX:"
            textSize = 13f
            setTextColor(muted)
            setPadding(0, dp(8), 0, dp(12))
        })
        missing.forEach { name ->
            val row = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(9), 0, dp(9))
            }
            row.addView(TextView(activity).apply {
                text = "•"
                textSize = 22f
                setTextColor(Color.rgb(224, 76, 86))
                gravity = Gravity.CENTER
            }, LinearLayout.LayoutParams(dp(24), -2))
            row.addView(TextView(activity).apply {
                text = name
                textSize = 14f
                setTextColor(ink)
            }, LinearLayout.LayoutParams(0, -2, 1f))
            row.addView(TextView(activity).apply {
                text = "Belum aktif"
                textSize = 11f
                setTextColor(Color.rgb(190, 76, 84))
            })
            target.addView(row)
            target.addView(View(activity).apply { setBackgroundColor(Color.rgb(238, 241, 244)) },
                LinearLayout.LayoutParams(-1, dp(1)))
        }
        target.addView(TextView(activity).apply {
            text = "Pemberitahuan ini hanya menampilkan status izin. Pengaturan perizinan dilakukan langsung di perangkat nmaX."
            textSize = 12f
            setTextColor(muted)
            setPadding(0, dp(14), 0, 0)
            setLineSpacing(dp(2).toFloat(), 1f)
        })
    }

    private fun renderMessage(title: String, message: String) {
        val target = cardContent ?: return
        target.removeAllViews()
        target.gravity = Gravity.CENTER
        target.addView(TextView(activity).apply {
            text = title
            textSize = 18f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(ink)
        })
        target.addView(TextView(activity).apply {
            text = message
            textSize = 13f
            gravity = Gravity.CENTER
            setTextColor(muted)
            setPadding(0, dp(10), 0, 0)
        })
    }

    private fun close() {
        cardContent = null
        pageScroll = null
        onClose()
    }

    fun release() {
        cardContent = null
        pageScroll = null
        refreshButton = null
    }

    private class PermissionIllustration(context: android.content.Context) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val w = width.toFloat()
            val cx = w * 0.5f
            paint.style = Paint.Style.FILL
            paint.color = Color.rgb(204, 238, 211)
            canvas.drawCircle(cx, dp(185).toFloat(), dp(112).toFloat(), paint)
            paint.color = Color.rgb(213, 226, 249)
            canvas.drawOval(RectF(cx - dp(95), dp(145).toFloat(), cx + dp(95), dp(275).toFloat()), paint)
            paint.color = Color.rgb(87, 112, 184)
            canvas.save()
            canvas.rotate(7f, cx, dp(205).toFloat())
            val phone = RectF(cx - dp(55), dp(125).toFloat(), cx + dp(55), dp(320).toFloat())
            canvas.drawRoundRect(phone, dp(28).toFloat(), dp(28).toFloat(), paint)
            paint.color = Color.WHITE
            canvas.drawRoundRect(RectF(phone.left + dp(7), phone.top + dp(7), phone.right - dp(7), phone.bottom - dp(7)), dp(23).toFloat(), dp(23).toFloat(), paint)
            paint.color = Color.rgb(81, 119, 226)
            canvas.drawRoundRect(RectF(cx - dp(21), dp(151).toFloat(), cx + dp(21), dp(181).toFloat()), dp(9).toFloat(), dp(9).toFloat(), paint)
            paint.color = Color.WHITE
            paint.textSize = dp(12).toFloat()
            paint.typeface = Typeface.DEFAULT_BOLD
            canvas.drawText("kids", cx - dp(14), dp(171).toFloat(), paint)
            paint.color = Color.rgb(244, 246, 250)
            canvas.drawRoundRect(RectF(cx - dp(39), dp(195).toFloat(), cx + dp(39), dp(236).toFloat()), dp(7).toFloat(), dp(7).toFloat(), paint)
            canvas.drawRoundRect(RectF(cx - dp(39), dp(245).toFloat(), cx + dp(39), dp(286).toFloat()), dp(7).toFloat(), dp(7).toFloat(), paint)
            paint.color = Color.rgb(212, 220, 231)
            canvas.drawRect(cx - dp(29), dp(205).toFloat(), cx - dp(17), dp(226).toFloat(), paint)
            canvas.drawRect(cx - dp(29), dp(255).toFloat(), cx - dp(17), dp(276).toFloat(), paint)
            paint.color = Color.rgb(177, 185, 198)
            canvas.drawRect(cx - dp(8), dp(207).toFloat(), cx + dp(25), dp(211).toFloat(), paint)
            canvas.drawRect(cx - dp(8), dp(216).toFloat(), cx + dp(17), dp(220).toFloat(), paint)
            canvas.restore()
            paint.color = Color.rgb(87, 194, 122)
            canvas.drawCircle(cx + dp(68), dp(190).toFloat(), dp(24).toFloat(), paint)
            paint.color = Color.WHITE
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = dp(4).toFloat()
            val check = Path().apply {
                moveTo(cx + dp(57), dp(190).toFloat())
                lineTo(cx + dp(66), dp(199).toFloat())
                lineTo(cx + dp(81), dp(180).toFloat())
            }
            canvas.drawPath(check, paint)
            paint.style = Paint.Style.FILL
            val stars = arrayOf(
                cx - dp(130).toFloat() to dp(205).toFloat(),
                cx + dp(120).toFloat() to dp(265).toFloat(),
                cx + dp(24).toFloat() to dp(82).toFloat()
            )
            stars.forEachIndexed { index, p ->
                paint.color = if (index == 0) Color.rgb(237, 194, 82) else Color.rgb(130, 204, 155)
                canvas.drawCircle(p.first, p.second, dp(5).toFloat(), paint)
            }
        }
        private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
    }
}
