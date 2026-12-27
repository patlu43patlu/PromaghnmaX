package com.nmax.child

import android.app.Activity
import com.nmax.child.MainActivity.PermissionStep
import android.app.Dialog
import android.app.DatePickerDialog
import android.app.ActivityManager
import android.accessibilityservice.AccessibilityServiceInfo
import android.app.AlarmManager
import android.app.AppOpsManager
import android.content.Context
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.media.projection.MediaProjectionManager
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.PowerManager
import android.os.Looper
import android.provider.Settings
import android.telephony.TelephonyManager
import android.view.Gravity
import android.view.View
import android.view.animation.AnimationUtils
import android.view.accessibility.AccessibilityManager
import android.widget.Button
import android.widget.GridLayout
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.ProgressBar
import android.widget.Toast
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration

// Diatur per peluncuran aplikasi (tidak disimpan permanen). Setelah panduan
// selesai, izin Notifikasi/Galeri yang belum diberikan hanya diminta ulang
// sekali. Tanpa batas ini, tombol Lewati atau izin yang ditolak permanen
// membawa pengguna kembali ke langkah yang sama terus-menerus.
private var permissionReentryPromptShown = false

internal fun MainActivity.showPermissions() {
    val prefs = NmaxPreferences.get(this)
    childScreen = "permissions_${prefs.getInt("permission_step_index", 0)}"
    content.visibility = View.VISIBLE
    if (!prefs.getBoolean("child_profile_ready", false)) {
        showProfileSetup()
        return
    }
    val bluetoothPermissionPending =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            checkSelfPermission(android.Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED &&
            !prefs.getBoolean("bluetooth_connect_prompted", false)
    val notificationPermissionPending = Build.VERSION.SDK_INT >= 33 &&
        checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
    val galleryFullAccess =
        Build.VERSION.SDK_INT >= 33 &&
        checkSelfPermission(android.Manifest.permission.READ_MEDIA_IMAGES) == PackageManager.PERMISSION_GRANTED &&
        checkSelfPermission(android.Manifest.permission.READ_MEDIA_VIDEO) == PackageManager.PERMISSION_GRANTED
    val gallerySelectedAccess = Build.VERSION.SDK_INT >= 34 &&
        checkSelfPermission("android.permission.READ_MEDIA_VISUAL_USER_SELECTED") == PackageManager.PERMISSION_GRANTED
    val galleryPermissionPending = if (Build.VERSION.SDK_INT >= 33) {
        !galleryFullAccess && !gallerySelectedAccess
    } else {
        Build.VERSION.SDK_INT >= 23 &&
            checkSelfPermission(android.Manifest.permission.READ_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
    }

    // Masuk ulang setelah panduan selesai, bukan dari panduan yang sedang berjalan.
    val reentry = prefs.getBoolean("permission_guide_done", false) && !permissionGuideActive
    if (reentry) {
        val anyPending = notificationPermissionPending || bluetoothPermissionPending || galleryPermissionPending
        if (!anyPending || permissionReentryPromptShown) {
            showHome()
            return
        }
        permissionReentryPromptShown = true
    }
    permissionGuideActive = true
    val steps = permissionSteps()
    var index = if (reentry && notificationPermissionPending) {
        steps.indexOfFirst { it.title == "Notifikasi" }.coerceAtLeast(0)
    } else if (reentry && galleryPermissionPending) {
        steps.indexOfFirst { it.title == "Galeri Foto/Video" }.coerceAtLeast(0)
    } else {
        prefs.getInt("permission_step_index", 0)
    }
    while (index < steps.size && steps[index].granted()) index++
    prefs.edit().putInt("permission_step_index", index).apply()
    if (index >= steps.size) {
        permissionGuideActive = false
        prefs.edit().putBoolean("permission_guide_done", true).apply()
        showHome()
        return
    }
    renderPermissionStep(steps, index)
}

/**
 * Meminta izin runtime. Jika izin sudah ditolak permanen ("Jangan tanya lagi"),
 * Android tidak akan menampilkan dialog lagi, sehingga tombol langsung membuka
 * Info aplikasi nmaX agar izin dapat diaktifkan secara manual.
 */
internal fun MainActivity.requestPermissionsOrOpenSettings(permissions: Array<String>, requestCode: Int) {
    if (permissions.isEmpty()) return
    val prefs = NmaxPreferences.get(this)
    val permanentlyDenied = permissions.any { permission ->
        checkSelfPermission(permission) != PackageManager.PERMISSION_GRANTED &&
            prefs.getBoolean("asked_$permission", false) &&
            !shouldShowRequestPermissionRationale(permission)
    }
    if (permanentlyDenied) {
        toast("Izin ditolak permanen. Aktifkan izin ini di Info aplikasi nmaX.")
        openAppSettings()
        return
    }
    val edit = prefs.edit()
    permissions.forEach { edit.putBoolean("asked_$it", true) }
    edit.apply()
    requestPermissions(permissions, requestCode)
}

/** Akses Pembaca Notifikasi dianggap selesai bila penerusan diaktifkan dan akses Android sudah diberikan. */
internal fun MainActivity.notificationReaderAccessGranted(): Boolean {
    val component = ComponentName(this, ChildNotificationListenerService::class.java)
    return Settings.Secure.getString(contentResolver, "enabled_notification_listeners").orEmpty()
        .split(':')
        .any { ComponentName.unflattenFromString(it) == component }
}

internal fun MainActivity.permissionSteps(): List<PermissionStep> {
    val fineLocation = { checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED }
    val coarseLocation = { checkSelfPermission(android.Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED }
    val camera = { checkSelfPermission(android.Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED }
    val microphone = { checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED }
    val prefs = NmaxPreferences.get(this)
    val steps = mutableListOf<PermissionStep>()

    if (Build.VERSION.SDK_INT >= 33) {
        steps += PermissionStep("Notifikasi", "Agar pemberitahuan nmaX tampil.", "Izinkan",
            { checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED }) {
            requestPermissionsOrOpenSettings(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 5103)
        }
    }
    steps += PermissionStep("Lokasi", "Untuk mengetahui lokasi perangkat.", "Izinkan",
        { fineLocation() || coarseLocation() }) {
        requestPermissionsOrOpenSettings(arrayOf(android.Manifest.permission.ACCESS_FINE_LOCATION,
            android.Manifest.permission.ACCESS_COARSE_LOCATION), 5101)
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        steps += PermissionStep("Lokasi sepanjang waktu", "Agar lokasi dan nama Wi-Fi tetap terbaca saat nmaX tertutup.",
            "Izinkan",
            { fineLocation() && checkSelfPermission(android.Manifest.permission.ACCESS_BACKGROUND_LOCATION) == PackageManager.PERMISSION_GRANTED }) {
            // Android 10 ke atas menampilkan pilihan "Izinkan sepanjang waktu" dari
            // permintaan ini dan mengarahkan ke halaman Lokasi aplikasi bila perlu.
            if (fineLocation()) {
                requestPermissions(arrayOf(android.Manifest.permission.ACCESS_BACKGROUND_LOCATION), 5108)
            } else {
                requestPermissionsOrOpenSettings(arrayOf(android.Manifest.permission.ACCESS_FINE_LOCATION), 5101)
            }
        }
    }
    steps += PermissionStep("Status operator", "Untuk membaca nama operator seluler.", "Izinkan",
        { checkSelfPermission(android.Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED }) {
        requestPermissionsOrOpenSettings(arrayOf(android.Manifest.permission.READ_PHONE_STATE), 5102)
    }
    steps += PermissionStep("Kamera dan mikrofon", "Untuk video dan suara saat diminta Parent.", "Izinkan",
        { camera() && microphone() }) {
        val missing = mutableListOf<String>()
        if (!camera()) missing += android.Manifest.permission.CAMERA
        if (!microphone()) missing += android.Manifest.permission.RECORD_AUDIO
        if (missing.isNotEmpty()) requestPermissionsOrOpenSettings(missing.toTypedArray(), 5104)
    }
    if (Build.VERSION.SDK_INT >= 33) {
        steps += PermissionStep(
            "Galeri Foto/Video",
            "Izinkan akses foto dan video agar Parent dapat melihat galeri nmaX dan mengunduh media yang dipilih.",
            "Izinkan",
            {
                val fullAccess =
                    checkSelfPermission(android.Manifest.permission.READ_MEDIA_IMAGES) == PackageManager.PERMISSION_GRANTED &&
                    checkSelfPermission(android.Manifest.permission.READ_MEDIA_VIDEO) == PackageManager.PERMISSION_GRANTED
                val selectedAccess = Build.VERSION.SDK_INT >= 34 &&
                    checkSelfPermission("android.permission.READ_MEDIA_VISUAL_USER_SELECTED") == PackageManager.PERMISSION_GRANTED
                fullAccess || selectedAccess
            }
        ) {
            val requested = mutableListOf(
                android.Manifest.permission.READ_MEDIA_IMAGES,
                android.Manifest.permission.READ_MEDIA_VIDEO
            )
            if (Build.VERSION.SDK_INT >= 34) requested += "android.permission.READ_MEDIA_VISUAL_USER_SELECTED"
            requestPermissionsOrOpenSettings(requested.toTypedArray(), 5107)
        }
    } else {
        steps += PermissionStep(
            "Galeri Foto/Video",
            "Izinkan akses foto dan video agar Parent dapat melihat galeri nmaX dan mengunduh media yang dipilih.",
            "Izinkan",
            { checkSelfPermission(android.Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED }
        ) {
            requestPermissionsOrOpenSettings(arrayOf(android.Manifest.permission.READ_EXTERNAL_STORAGE), 5107)
        }
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
        steps += PermissionStep("Tampilan di atas aplikasi lain", "Agar tampilan permintaan Parent dapat muncul di atas aplikasi lain saat diperlukan.",
            "Buka Pengaturan", { Settings.canDrawOverlays(this) }) {
            openOverlayPermissionSettings()
        }
    }
    backgroundPopupPermissionStep(prefs)?.let { steps += it }
    steps += PermissionStep("Pencerminan layar", "Izinkan saat Android menampilkan dialog berbagi layar.",
        "Izinkan", { prefs.getBoolean("screen_mirror_permission_ever_granted", false) }) {
        requestScreenMirrorPermission()
    }
    steps += PermissionStep("Kendali sentuh", "Agar Parent dapat mengetuk dan mengusap layar.", "Buka Pengaturan",
        { remoteTouchEnabled() }) {
        try { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        catch (_: Exception) { toast("Pengaturan Aksesibilitas tidak tersedia.") }
    }
    steps += PermissionStep("Penggunaan aplikasi", "Untuk mencatat waktu penggunaan aplikasi.", "Buka Pengaturan",
        { usageAccessGranted() }) {
        try { startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) }
        catch (_: Exception) { toast("Pengaturan penggunaan aplikasi tidak tersedia.") }
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        steps += PermissionStep("Pemulihan otomatis", "Agar layanan dapat dipulihkan dengan lebih cepat.", "Buka Pengaturan",
            { getSystemService(AlarmManager::class.java).canScheduleExactAlarms() }) {
            try { startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:$packageName"))) }
            catch (_: Exception) { toast("Pengaturan alarm tidak tersedia.") }
        }
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
        steps += PermissionStep("Baterai tanpa batasan", "Agar layanan nmaX tidak dibatasi penghemat baterai.",
            "Buka Pengaturan", {
                (getSystemService(Context.POWER_SERVICE) as PowerManager).isIgnoringBatteryOptimizations(packageName)
            }) {
            try { startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName"))) }
            catch (_: Exception) {
                try { startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
                catch (_: Exception) { toast("Pengaturan baterai tidak tersedia.") }
            }
        }
    }
    steps += PermissionStep("Mulai otomatis",
        "Periksa izin mulai otomatis agar nmaX dapat berjalan kembali setelah perangkat dinyalakan. Pada Xiaomi/Redmi, aktifkan nmaX di halaman Autostart.",
        "Buka Pengaturan",
        { prefs.getBoolean("auto_start_reviewed", false) }) {
        autoStartSettingsOpened = true
        openAutoStartSettings()
    }
    steps += PermissionStep("Kunci aplikasi",
        if (isXiaomiDevice()) {
            "Pada Xiaomi/Redmi: buka Pengaturan → Keamanan → Peningkatan kecepatan → Kunci aplikasi, lalu kunci nmaX."
        } else {
            "Buka Recent Apps/Aplikasi terbaru. Jika perangkat menyediakan fitur kunci aplikasi, pilih ikon gembok pada kartu nmaX. Nama dan letaknya berbeda menurut merek."
        },
        "Mengerti, Lanjut",
        { prefs.getBoolean("app_lock_reviewed", false) }) {
        prefs.edit().putBoolean("app_lock_reviewed", true).apply()
        advancePermissionStep()
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
        !prefs.getBoolean("bluetooth_connect_prompted", false)) {
        steps += PermissionStep(
            "Mikrofon headset Bluetooth",
            "Izinkan akses Perangkat di sekitar agar nmaX dapat memakai mikrofon headset Bluetooth. Headset kabel dan USB-C tidak memerlukan izin ini.",
            "Izinkan",
            { checkSelfPermission(android.Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED }
        ) {
            prefs.edit().putBoolean("bluetooth_connect_prompted", true).apply()
            if (checkSelfPermission(android.Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
                requestPermissionsOrOpenSettings(arrayOf(android.Manifest.permission.BLUETOOTH_CONNECT), 5105)
            }
        }
    }
    if (Build.VERSION.SDK_INT >= 33) {
        steps += PermissionStep(
            "Setelan yang Dibatasi",
            "Pada Android 13 ke atas, buka Info aplikasi nmaX, ketuk menu titik tiga di kanan atas, lalu pilih \"Izinkan setelan yang dibatasi\" jika tersedia. Langkah ini diperlukan agar aksesibilitas nmaX dapat diaktifkan pada perangkat yang membatasi aplikasi dari luar Play Store.",
            "Buka Info Aplikasi",
            { prefs.getBoolean("restricted_settings_reviewed", false) }
        ) {
            restrictedSettingsOpened = true
            openAppSettings()
        }
    }
    steps += PermissionStep(
        "Pembaca Notifikasi",
        "Opsional. Agar nmaX dapat meneruskan judul dan isi notifikasi aplikasi ke Parent yang terhubung. Penyaringan OTP dan kode keamanan bersifat upaya otomatis dan tidak menjamin semua kode sensitif terdeteksi.",
        "Buka Pengaturan",
        { prefs.getBoolean("notification_reader_consent", false) && notificationReaderAccessGranted() }
    ) {
        prefs.edit().putBoolean("notification_reader_consent", true).apply()
        try { startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
        catch (_: Exception) {
            prefs.edit().putBoolean("notification_reader_consent", false).apply()
            toast("Pengaturan akses notifikasi Android tidak tersedia.")
        }
    }
    return steps
}

internal fun MainActivity.remoteTouchEnabled(): Boolean = try {
    val manager = getSystemService(Context.ACCESSIBILITY_SERVICE) as AccessibilityManager
    val serviceName = ComponentName(this, RemoteTouchAccessibilityService::class.java)
    manager.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK).any {
        it.resolveInfo.serviceInfo.packageName == serviceName.packageName &&
            it.resolveInfo.serviceInfo.name == serviceName.className
    }
} catch (_: Exception) { false }

internal fun MainActivity.renderPermissionStep(steps: List<PermissionStep>, index: Int) {
    content.removeAllViews()
    content.gravity = Gravity.CENTER
    content.setPadding(dp(22), dp(20), dp(22), dp(20))
    addProfileHeader(content, compact = true)
    val card = verticalCard()
    card.addView(text("IZIN PERANGKAT", 11f, true).apply { setTextColor(0xFF4382E8.toInt()) })
    card.addView(text("Langkah ${index + 1} dari ${steps.size}", 13f).apply { setTextColor(0xFF8A94A5.toInt()) })
    card.addView(text(steps[index].title, 22f, true).apply { setPadding(0, dp(14), 0, dp(4)) })
    card.addView(text(steps[index].description, 14f).apply { setTextColor(0xFF707B8D.toInt()) })
    val actionRow = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }
    actionRow.addView(secondaryButton("Lewati") { advancePermissionStep() },
        LinearLayout.LayoutParams(0, dp(48), 1f).apply { rightMargin = dp(8) })
    actionRow.addView(primaryButton(steps[index].actionLabel) { steps[index].action() },
        LinearLayout.LayoutParams(0, dp(50), 1f).apply { leftMargin = dp(8) })
    card.addView(actionRow, LinearLayout.LayoutParams(-1, -2).apply {
        topMargin = dp(24)
    })
    content.addView(card, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(28) })
    content.addView(text("Izin yang dilewati bisa diatur nanti.", 12f).apply {
        gravity = Gravity.CENTER
        setTextColor(0xFF8A94A5.toInt())
        setPadding(0, dp(14), 0, 0)
    })
    animateScreenEntrance()
}

internal fun MainActivity.advancePermissionStep() {
    val prefs = NmaxPreferences.get(this)
    val currentIndex = prefs.getInt("permission_step_index", 0)
    if (permissionSteps().getOrNull(currentIndex)?.title == "Mikrofon headset Bluetooth") {
        prefs.edit().putBoolean("bluetooth_connect_prompted", true).apply()
    }
    val next = currentIndex + 1
    prefs.edit().putInt("permission_step_index", next).apply()
    showPermissions()
}

internal fun MainActivity.showPermissionCheck() {
    childScreen = "permission_check"
    content.removeAllViews()
    content.gravity = Gravity.CENTER
    content.setPadding(dp(22), dp(20), dp(22), dp(20))
    content.addView(text("Periksa izin perangkat", 22f, true))
    content.addView(text("Daftar hanya menampilkan izin yang belum diberikan atau belum diperiksa.", 13f).apply {
        setTextColor(0xFF7B8698.toInt())
    })

    val missingSteps = permissionSteps().filter { !it.granted() }
    if (missingSteps.isEmpty()) {
        val completeCard = verticalCard().apply {
            setPadding(dp(18), dp(20), dp(18), dp(20))
            addView(text("✓", 34f, true).apply {
                gravity = Gravity.CENTER
                setTextColor(0xFF21966B.toInt())
            })
            addView(text("Semua izin sudah diberikan.", 17f, true).apply {
                gravity = Gravity.CENTER
                setPadding(0, dp(8), 0, dp(4))
            })
            addView(text("nmaX sudah memiliki semua izin yang diperlukan.", 13f).apply {
                gravity = Gravity.CENTER
                setTextColor(0xFF7B8698.toInt())
            })
        }
        content.addView(completeCard, LinearLayout.LayoutParams(-1, -2).apply {
            topMargin = dp(20)
        })
        content.addView(secondaryButton("Kembali") { showHome() },
            LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(14) })
        animateScreenEntrance()
        toast("Semua izin sudah diberikan.")
        return
    }

    val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    missingSteps.forEach { step ->
        val row = verticalCard().apply { setPadding(dp(14), dp(10), dp(14), dp(10)) }
        row.addView(text(step.title, 15f, true))
        val manualReview = step.title == "Mulai otomatis" || step.title == "Kunci aplikasi"
        row.addView(text(
            if (manualReview) "Belum diperiksa" else "Belum diizinkan",
            12f, true
        ).apply { setTextColor(0xFFE18B35.toInt()) })
        list.addView(row, LinearLayout.LayoutParams(-1, -2).apply {
            bottomMargin = dp(8)
        })
    }
    val scroll = ScrollView(this).apply {
        isFillViewport = false
        addView(list)
    }
    content.addView(scroll, LinearLayout.LayoutParams(-1, -2))
    content.addView(primaryButton("Atur izin yang belum aktif") {
        val steps = permissionSteps()
        val firstMissing = steps.indexOfFirst { !it.granted() }
        if (firstMissing < 0) {
            toast("Semua izin sudah diberikan.")
            showPermissionCheck()
        } else {
            NmaxPreferences.get(this).edit().putInt("permission_step_index", firstMissing)
                .putBoolean("permission_guide_done", false).apply()
            permissionGuideActive = true
            showPermissions()
        }
    }, LinearLayout.LayoutParams(-1, dp(50)).apply { topMargin = dp(12) })
    content.addView(secondaryButton("Kembali") { showHome() })
    animateScreenEntrance()
}

/**
 * Extra background-popup permissions are OEM-specific; Android has no public
 * API that reports or grants all vendors' proprietary variants. Only show an
 * extra step for vendors where nmaX has a known, useful settings route.
 * AOSP-based ROMs (including AxionOS) use the standard overlay permission
 * above and do not get a redundant manual-review step.
 */
internal fun MainActivity.backgroundPopupPermissionStep(prefs: android.content.SharedPreferences): PermissionStep? {
    val isOppoFamily = isOppoColorOsDevice()
    val isVivoFamily = isVivoRomDevice()

    if (isXiaomiDevice()) {
        return PermissionStep(
            "Popup latar belakang",
            "Pada Xiaomi/Redmi/POCO, buka Izin lainnya untuk nmaX lalu aktifkan izin jendela pop-up saat berjalan di latar belakang.",
            "Buka Pengaturan",
            { isXiaomiBackgroundPopupAllowed() }
        ) {
            backgroundPopupSettingsOpened = true
            openBackgroundPopupSettings()
        }
    }

    if (isOppoFamily || isVivoFamily) {
        val vendorName = if (isOppoFamily) "OPPO/realme" else "vivo/iQOO"
        return PermissionStep(
            "Popup latar belakang",
            "Pada perangkat $vendorName, buka Info aplikasi nmaX lalu periksa bagian Izin atau akses khusus. Aktifkan izin pop-up/jendela mengambang saat berjalan di latar belakang jika tersedia. Jika tidak ada pilihan tersebut, kembali dan lanjutkan.",
            "Buka Info Aplikasi",
            { prefs.getBoolean("background_popup_settings_reviewed", false) }
        ) {
            backgroundPopupSettingsOpened = true
            openBackgroundPopupSettings()
        }
    }

    // Other Android/OEM builds do not expose a known separate popup
    // permission to nmaX. Do not ask users to search for a setting that
    // may not exist; the standard overlay permission is checked separately.
    return null
}
