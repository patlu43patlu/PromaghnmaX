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
    card(body) {
        val activity = context as? MainActivity
        val status = label("Memeriksa status izin nmaX…", 13f, muted, false)
        addView(label("Periksa Izin yang Diperlukan", 15f, ink, true))
        addView(status)

        fun permissionSummary(snapshot: com.google.firebase.firestore.DocumentSnapshot): String {
            if (!snapshot.exists()) return "Status izin perangkat belum tersedia."
            val permissions = listOf(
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
            val missing = permissions.filter { (field, _) -> snapshot.getBoolean(field) != true }
                .map { it.second }
            return if (missing.isEmpty()) {
                "nmaX terlindungi sepenuhnya\nSemua Izin Aktif"
            } else {
                "Izin yang belum aktif:\n" + missing.joinToString("\n") { "• $it" }
            }
        }

        val childCode = activity?.selectedChildCode
        if (childCode.isNullOrBlank()) {
            status.text = "Pilih perangkat nmaX untuk memeriksa izinnya."
        } else {
            activity?.let { parentActivity ->
                parentActivity.db.collection("pairingCodes").document(childCode).get()
                    .addOnSuccessListener { snapshot -> status.text = permissionSummary(snapshot) }
                    .addOnFailureListener { status.text = "Status izin belum dapat diperiksa." }
            }
        }

        isClickable = true
        isFocusable = true
        contentDescription = "Periksa Izin yang Diperlukan"
        setOnClickListener {
            val currentActivity = context as? MainActivity ?: return@setOnClickListener
            val code = currentActivity.selectedChildCode
            if (code.isNullOrBlank()) {
                currentActivity.toast("Pilih perangkat nmaX terlebih dahulu.")
                return@setOnClickListener
            }
            currentActivity.db.collection("pairingCodes").document(code).get()
                .addOnSuccessListener { snapshot ->
                    val message = permissionSummary(snapshot)
                    val dialog = android.app.AlertDialog.Builder(context)
                        .setTitle("Status Izin nmaX")
                        .setMessage(message)
                        .setPositiveButton("Mengerti", null)
                        .create()
                    dialog.show()
                    currentActivity.stylePromaghDialog(dialog)
                }
                .addOnFailureListener {
                    currentActivity.toast("Gagal memeriksa status izin. Periksa koneksi perangkat.")
                }
        }
        activity?.applyPressFeedback(this)
    }
    card(body) {
        addView(label("Keamanan Konten", 15f, ink, true))
        addView(label(
            "Pengaturan perlindungan dan aktivitas anak akan tersedia di pembaruan berikutnya.",
            13f, muted, false
        ))
    }
}
