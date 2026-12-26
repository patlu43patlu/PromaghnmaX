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

class MainActivity : Activity() {
    internal val auth by lazy { FirebaseAuth.getInstance() }

    internal val db by lazy { FirebaseFirestore.getInstance() }

    internal lateinit var content: LinearLayout

    internal var pairedCode: String? = null

    internal var pairingListener: ListenerRegistration? = null

    internal var handlingUnpair = false

    internal var pendingRemoteMirrorRequest = false

    internal var remoteMirrorConsentFlow = false

    internal var notificationSettingsOpened = false

    internal var childScreen = "loading"

    internal var lastAnimatedScreen: String? = null

    @Deprecated("Deprecated for compatibility with the existing Activity flow.")
    override fun onBackPressed() {
        if (profileDialog?.isShowing == true) {
            profileDialog?.dismiss()
            profileDialog = null
            return
        }
        if (childScreen in setOf("remote_media_diagnostics", "recovery_diagnostics", "camera_diagnostics", "permission_check")) {
            showHome()
            return
        }
        super.onBackPressed()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Match the system status bar to the app's pale background so the UI
        // does not appear visually cut off at the top edge.
        window.statusBarColor = 0xFFF4F6FA.toInt()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility =
                window.decorView.systemUiVisibility or View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
        }
        pendingRemoteMirrorRequest = intent?.action == ACTION_REQUEST_REMOTE_SCREEN_MIRROR
        remoteMirrorConsentFlow = pendingRemoteMirrorRequest
        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xFFF4F6FA.toInt())
        }
        setContentView(content)
        if (remoteMirrorConsentFlow) content.visibility = View.GONE
        NmaxPreferences.get(this).edit()
            .putBoolean("remote_standby_disabled_by_user", false).apply()
        if (!remoteMirrorConsentFlow) showLoading()
        val current = auth.currentUser
        if (current != null && current.isAnonymous) {
            restorePairing()
        } else {
            auth.signInAnonymously()
                .addOnSuccessListener { restorePairing() }
                .addOnFailureListener { e ->
                    showMessage("Tidak dapat memulai sesi Child. Periksa internet dan coba lagi.")
                    toast(e.localizedMessage ?: "Login anonim gagal.")
                }
        }
    }

    @Deprecated("Deprecated in Android API; retained for compatibility with the existing Activity flow.")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != SCREEN_MIRROR_REQUEST) return
        if (resultCode != RESULT_OK || data == null) {
            toast("Izin pencerminan layar tidak diberikan.")
            if (remoteMirrorConsentFlow) {
                remoteMirrorConsentFlow = false
                if (pairedCode != null) showPermissions()
            }
            return
        }
        NmaxPreferences.get(this).edit()
            .putBoolean("screen_mirror_permission_ever_granted", true)
            .apply()
        val serviceIntent = Intent(this, ScreenMirrorService::class.java).apply {
            action = ScreenMirrorService.ACTION_START
            putExtra(ScreenMirrorService.EXTRA_RESULT_CODE, resultCode)
            putExtra(ScreenMirrorService.EXTRA_RESULT_DATA, data)
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(serviceIntent)
            else startService(serviceIntent)
            toast("Izin diterima. Menyiapkan layanan pencerminan layar…")
        } catch (error: Exception) {
            toast("Layanan pencerminan tidak dapat dimulai: ${error.localizedMessage ?: "periksa izin Android"}")
        }
        if (remoteMirrorConsentFlow) remoteMirrorConsentFlow = false
        if (pairedCode != null) showPermissions()
    }

    internal fun restorePairing() {
        val saved = NmaxPreferences.get(this)
            .getString("paired_code", null)
        if (saved.isNullOrBlank()) {
            showPairing()
            return
        }
        db.collection("pairingCodes").document(saved).get()
            .addOnSuccessListener { doc ->
                if (doc.getString("status") == "connected" &&
                    doc.getString("childUid") == auth.currentUser?.uid) {
                    pairedCode = saved
                    observePairingRelease(saved)
                    if (!remoteMirrorConsentFlow) showPermissions()
                    startStatusService()
                    consumeRemoteMirrorRequestIfPending()
                } else {
                    resetChildStateAfterUnpair(showToast = false)
                }
            }
            .addOnFailureListener {
                showMessage("Tidak dapat memeriksa koneksi. Periksa internet lalu buka kembali aplikasi.")
            }
    }

    internal fun observePairingRelease(code: String) {
        pairingListener?.remove()
        pairingListener = db.collection("pairingCodes").document(code)
            .addSnapshotListener { snapshot, error ->
                if (error != null || handlingUnpair) return@addSnapshotListener
                val stillPaired = snapshot != null && snapshot.exists() &&
                    snapshot.getString("status") == "connected" &&
                    snapshot.getString("childUid") == auth.currentUser?.uid
                if (!stillPaired) resetChildStateAfterUnpair()
            }
    }

    internal fun resetChildStateAfterUnpair(showToast: Boolean = true) {
        if (handlingUnpair) return
        handlingUnpair = true
        pairingListener?.remove()
        pairingListener = null
        pairedCode = null
        permissionGuideActive = false
        autoStartSettingsOpened = false
        profileDialog?.dismiss()
        profileDialog = null

        // Stop child-side background services before clearing the local pairing state.
        stopService(Intent(this, RemoteMediaService::class.java))
        stopService(Intent(this, ScreenMirrorService::class.java))
        stopService(Intent(this, DeviceStatusService::class.java))

        // Remove pairing, child profile, onboarding progress and other nmaX local state.
        NmaxPreferences.get(this).edit().clear().commit()
        auth.signOut()
        auth.signInAnonymously()
            .addOnSuccessListener {
                handlingUnpair = false
                showPairing()
                if (showToast) toast("Ikatan dilepas. Data lokal nmaX sudah dibersihkan.")
            }
            .addOnFailureListener {
                handlingUnpair = false
                showMessage("Ikatan sudah dilepas dan data lokal dibersihkan. Periksa internet, lalu buka kembali nmaX untuk memasukkan kode baru.")
            }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.action == ACTION_REQUEST_REMOTE_SCREEN_MIRROR) {
            pendingRemoteMirrorRequest = true
            remoteMirrorConsentFlow = true
            content.visibility = View.GONE
            consumeRemoteMirrorRequestIfPending()
        }
    }

    internal fun consumeRemoteMirrorRequestIfPending() {
        if (!pendingRemoteMirrorRequest || pairedCode == null) return
        pendingRemoteMirrorRequest = false
        remoteMirrorConsentFlow = true
        content.visibility = View.GONE
        // Let the Activity finish restoring its paired state before showing Android's
        // system-owned MediaProjection consent UI.
        Handler(Looper.getMainLooper()).postDelayed({
            if (!isFinishing) requestScreenMirrorPermission()
        }, 350L)
    }

    internal fun showLoading() {
        content.removeAllViews()
        content.gravity = Gravity.CENTER
        content.setPadding(dp(24), dp(24), dp(24), dp(24))
        val splash = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(24), dp(28), dp(24), dp(28))
            background = roundedBackground(0xFFFFFFFF.toInt(), 24)
            elevation = dp(3).toFloat()
        }
        val title = text("nmaX", 29f, true).apply {
            gravity = Gravity.CENTER
            setTextColor(0xFF3478F6.toInt())
        }
        val status = text("Menyiapkan koneksi...", 14f).apply {
            gravity = Gravity.CENTER
            setTextColor(0xFF778194.toInt())
        }
        splash.addView(title, LinearLayout.LayoutParams(-1, -2))
        splash.addView(status, LinearLayout.LayoutParams(-1, -2).apply {
            topMargin = dp(4)
        })
        splash.addView(ProgressBar(this).apply {
            isIndeterminate = true
        }, LinearLayout.LayoutParams(dp(28), dp(28)).apply {
            topMargin = dp(18)
        })
        content.addView(splash, LinearLayout.LayoutParams(-1, -2))
        // Animate the complete startup card as one unit so the title, status,
        // and progress indicator enter together without competing animations.
        splash.startAnimation(AnimationUtils.loadAnimation(this, R.anim.soft_enter))
    }

    internal fun showPairing() {
        childScreen = "pairing"
        content.removeAllViews()
        content.gravity = Gravity.CENTER
        content.setPadding(dp(26), dp(30), dp(26), dp(30))
        content.addView(text("nmaX", 30f, true).apply {
            gravity = Gravity.CENTER
            setTextColor(0xFF202A3A.toInt())
        })
        content.addView(text("Hubungkan perangkat", 21f, true).apply {
            gravity = Gravity.CENTER
        })
        content.addView(text("Masukkan kode dari aplikasi Parent.", 14f).apply {
            gravity = Gravity.CENTER
            setTextColor(0xFF778194.toInt())
        })
        val codeInput = EditText(this).apply {
            hint = "8 angka"
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
            filters = arrayOf(android.text.InputFilter.LengthFilter(8))
            textSize = 22f
            gravity = Gravity.CENTER
            setSingleLine(true)
            background = roundedBackground(0xFFFFFFFF.toInt(), 16)
            setPadding(dp(16), dp(8), dp(16), dp(8))
        }
        content.addView(codeInput, LinearLayout.LayoutParams(-1, dp(58)).apply {
            topMargin = dp(22)
            bottomMargin = dp(12)
        })
        val status = text("Belum terhubung.", 13f).apply {
            gravity = Gravity.CENTER
            setTextColor(0xFF7A8495.toInt())
        }
        content.addView(status)
        content.addView(primaryButton("Hubungkan ke Parent") {
            val code = codeInput.text.toString().trim()
            if (!code.matches(Regex("^[0-9]{8}$"))) {
                status.text = "Masukkan 8 angka."
            } else claimCode(code, status)
        }, LinearLayout.LayoutParams(-1, dp(52)).apply { topMargin = dp(16) })
        animateScreenEntrance()
    }

    internal fun claimCode(code: String, status: TextView) {
        val childUid = auth.currentUser?.uid
        if (childUid == null) {
            status.text = "Sesi Child belum siap. Tutup lalu buka kembali aplikasi."
            return
        }
        status.text = "Menghubungkan..."
        val ref = db.collection("pairingCodes").document(code)
        ref.get().addOnSuccessListener { snapshot ->
            if (!snapshot.exists()) {
                status.text = "Kode tidak ditemukan. Periksa kembali kode dari Parent."
                return@addOnSuccessListener
            }
            val expiresAt = snapshot.getTimestamp("expiresAt")
            if (snapshot.getString("status") != "waiting" ||
                expiresAt == null || expiresAt.toDate().time <= System.currentTimeMillis()) {
                status.text = "Kode sudah digunakan atau kedaluwarsa. Minta kode baru dari Parent."
                return@addOnSuccessListener
            }
            val childName = (Build.MODEL ?: "Perangkat Child").take(50)
            val update = mapOf(
                "status" to "connected",
                "childUid" to childUid,
                "childName" to childName,
                "connectedAt" to FieldValue.serverTimestamp(),
                "isLocked" to false
            )
            ref.update(update).addOnSuccessListener {
                NmaxPreferences.get(this).edit()
                    .putString("paired_code", code).apply()
                pairedCode = code
                observePairingRelease(code)
                showPermissions()
                startStatusService()
                ensureRemoteStandby()
            }.addOnFailureListener { e ->
                status.text = "Kode tidak dapat digunakan. Mungkin sudah diklaim atau kedaluwarsa."
                toast(e.localizedMessage ?: "Gagal menghubungkan perangkat.")
            }
        }.addOnFailureListener { e ->
            status.text = "Tidak dapat memeriksa kode. Periksa koneksi internet."
            toast(e.localizedMessage ?: "Gagal membaca kode.")
        }
    }

    internal data class PermissionStep(
        val title: String,
        val description: String,
        val actionLabel: String,
        val granted: () -> Boolean,
        val action: () -> Unit
    )

    internal var permissionGuideActive = false

    internal var autoStartSettingsOpened = false

    internal var backgroundPopupSettingsOpened = false

    internal var restrictedSettingsOpened = false

    internal var profileDialog: Dialog? = null

    internal val avatars = listOf("🐻", "🐼", "🦊", "🐱", "🐸", "🐯", "🐰", "🐵", "🐨")

    // Run the shared soft entrance only when a new screen has been composed.
    // This helper is intentionally not called from permission/status callbacks.
    internal fun animateScreenEntrance(view: View = content, force: Boolean = false) {
        // Refreshing the same diagnostic/status page must not replay its entrance.
        if (!force && lastAnimatedScreen == childScreen) return
        if (!force) lastAnimatedScreen = childScreen
        view.startAnimation(AnimationUtils.loadAnimation(this, R.anim.soft_enter))
    }

    internal fun showHome() {
        childScreen = "home"
        permissionGuideActive = false
        content.removeAllViews()
        content.gravity = Gravity.CENTER
        content.setPadding(dp(22), dp(20), dp(22), dp(20))
        val prefs = NmaxPreferences.get(this)
        val card = verticalCard().apply { setPadding(dp(20), dp(20), dp(20), dp(20)) }
        addProfileHeader(card, compact = false)
        card.addView(text("Selamat datang di nmaX", 19f, true).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(16), 0, dp(4))
        })
        card.addView(text("Perangkat siap terhubung dengan Parent.", 13f).apply {
            gravity = Gravity.CENTER
            setTextColor(0xFF7B8698.toInt())
        })
        content.addView(card)
        content.addView(primaryButton("Periksa Izin Perangkat") { showPermissionCheck() },
            LinearLayout.LayoutParams(-1, dp(52)).apply { topMargin = dp(18) })
        content.addView(secondaryButton("Diagnostik koneksi nmaX") { showRecoveryDiagnostics() },
            LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(10) })
        content.addView(secondaryButton("Diagnostik Live Camera") { showCameraDiagnostics() },
            LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(8) })
        content.addView(secondaryButton("Diagnostik Remote Media") { showRemoteMediaDiagnostics() },
            LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(8) })
        val notificationCard = verticalCard().apply {
            setPadding(dp(16), dp(14), dp(16), dp(14))
        }
        notificationCard.addView(text("Pembaca Notifikasi", 16f, true))
        notificationCard.addView(text(
            "Opsional. Jika diaktifkan, nmaX dapat meneruskan judul dan isi notifikasi aplikasi ke Parent yang terhubung. Izin khusus Android harus Anda aktifkan sendiri. Penyaringan OTP dan kode keamanan bersifat upaya otomatis dan tidak menjamin semua kode sensitif terdeteksi.",
            12f
        ))
        val notificationListenerComponent = ComponentName(
            this, ChildNotificationListenerService::class.java
        )
        val enabledNotificationListeners = Settings.Secure.getString(
            contentResolver, "enabled_notification_listeners"
        ).orEmpty().split(':')
        val notificationAccessGranted = enabledNotificationListeners.any { entry ->
            ComponentName.unflattenFromString(entry) == notificationListenerComponent
        }
        notificationCard.addView(text(
            if (notificationAccessGranted) "Akses Android: aktif"
            else "Akses Android: belum diaktifkan",
            12f, notificationAccessGranted
        ))
        val forwardingEnabled = prefs.getBoolean("notification_reader_consent", false)
        val notificationButtonText = when {
            !forwardingEnabled -> "Atur akses Pembaca Notifikasi"
            !notificationAccessGranted -> "Buka pengaturan akses notifikasi"
            else -> "Nonaktifkan penerusan notifikasi"
        }
        notificationCard.addView(secondaryButton(notificationButtonText) {
            val currentPrefs = NmaxPreferences.get(this)
            if (currentPrefs.getBoolean("notification_reader_consent", false) &&
                notificationAccessGranted
            ) {
                currentPrefs.edit().putBoolean("notification_reader_consent", false).apply()
                toast("Penerusan notifikasi dinonaktifkan.")
                showHome()
            } else {
                currentPrefs.edit().putBoolean("notification_reader_consent", true).apply()
                notificationSettingsOpened = true
                try {
                    startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                } catch (_: Exception) {
                    notificationSettingsOpened = false
                    currentPrefs.edit().putBoolean("notification_reader_consent", false).apply()
                    toast("Pengaturan akses notifikasi Android tidak tersedia.")
                }
            }
        }, LinearLayout.LayoutParams(-1, dp(46)).apply { topMargin = dp(10) })
        content.addView(notificationCard, LinearLayout.LayoutParams(-1, -2).apply {
            topMargin = dp(16)
        })
        animateScreenEntrance()
    }

    internal fun verticalCard(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(14), dp(16), dp(14))
        background = roundedBackground(0xFFFFFFFF.toInt(), 22)
        elevation = dp(2).toFloat()
    }

    internal fun roundedBackground(color: Int, radius: Int): android.graphics.drawable.GradientDrawable =
        android.graphics.drawable.GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius).toFloat()
        }

    internal fun primaryButton(label: String, action: () -> Unit): Button = Button(this).apply {
        text = label
        isAllCaps = false
        textSize = 15f
        setTextColor(0xFFFFFFFF.toInt())
        background = roundedBackground(0xFF3478F6.toInt(), 16)
        setPadding(dp(14), 0, dp(14), 0)
        setOnClickListener { action() }
    }

    internal fun secondaryButton(label: String, action: () -> Unit): Button = Button(this).apply {
        text = label
        isAllCaps = false
        textSize = 14f
        setTextColor(0xFF4C5B72.toInt())
        background = roundedBackground(0xFFEEF2F8.toInt(), 16)
        setOnClickListener { action() }
    }

    @Suppress("DEPRECATION")
    internal fun isScreenMirrorServiceRunning(): Boolean {
        val manager = getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        return manager.getRunningServices(Int.MAX_VALUE).any {
            it.service.className == ScreenMirrorService::class.java.name
        }
    }

    internal fun requestScreenMirrorPermission() {
        val serviceIntent = Intent(this, ScreenMirrorService::class.java)
        if (isScreenMirrorServiceRunning()) {
            // Stop the existing MediaProjection first. Android 14+ requires a fresh
            // consent result for a new capture session; do not reuse the old token.
            serviceIntent.action = ScreenMirrorService.ACTION_STOP
            try {
                startService(serviceIntent)
            } catch (_: Exception) {
                stopService(serviceIntent)
            }
            waitForScreenMirrorServiceToStop(0)
        } else {
            launchScreenMirrorConsent()
        }
    }

    internal fun waitForScreenMirrorServiceToStop(attempt: Int) {
        if (!isScreenMirrorServiceRunning()) {
            launchScreenMirrorConsent()
            return
        }
        if (attempt >= 20) {
            toast("Layanan pencerminan belum berhenti. Coba lagi dari Parent.")
            if (remoteMirrorConsentFlow) {
                remoteMirrorConsentFlow = false
                if (pairedCode != null) showPermissions()
            }
            return
        }
        Handler(Looper.getMainLooper()).postDelayed({
            waitForScreenMirrorServiceToStop(attempt + 1)
        }, 150L)
    }

    internal fun launchScreenMirrorConsent() {
        try {
            val manager = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            startActivityForResult(manager.createScreenCaptureIntent(), SCREEN_MIRROR_REQUEST)
        } catch (error: Exception) {
            toast("Dialog izin pencerminan tidak tersedia: ${error.localizedMessage ?: "coba lagi"}")
            if (remoteMirrorConsentFlow) {
                remoteMirrorConsentFlow = false
                if (pairedCode != null) showPermissions()
            }
        }
    }

    internal fun permissionRow(
        parent: LinearLayout,
        title: String,
        description: String,
        granted: Boolean,
        grantedButtonLabel: String = "Buka pengaturan",
        statusLabel: String? = null,
        buttonLabel: String? = null,
        action: () -> Unit
    ) {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(android.graphics.Color.WHITE)
                cornerRadius = dp(14).toFloat()
            }
        }
        card.addView(text(title, 16f, true))
        card.addView(text(description, 12f))
        card.addView(text(statusLabel ?: if (granted) "Status: Diizinkan" else "Status: Belum diizinkan", 12f, true))
        val resolvedButtonLabel = buttonLabel ?: if (granted) grantedButtonLabel else "Izinkan"
        if (resolvedButtonLabel.isNotEmpty()) {
            val button = Button(this).apply {
                text = resolvedButtonLabel
                isAllCaps = false
                setOnClickListener { action() }
            }
            card.addView(button)
        }
        parent.addView(card, LinearLayout.LayoutParams(-1, -2).apply {
            bottomMargin = dp(10)
        })
    }

    override fun onResume() {
        super.onResume()
        if (notificationSettingsOpened) {
            notificationSettingsOpened = false
            if (childScreen == "home" && pairedCode != null) showHome()
        }
        pairedCode?.let {
            startStatusService()
            ensureRemoteStandby()
            if (backgroundPopupSettingsOpened) {
                backgroundPopupSettingsOpened = false
                if (!isXiaomiDevice()) {
                    NmaxPreferences.get(this).edit()
                        .putBoolean("background_popup_settings_reviewed", true).apply()
                }
                if (permissionGuideActive) {
                    val steps = permissionSteps()
                    val index = NmaxPreferences.get(this).getInt("permission_step_index", 0)
                    if (index < steps.size && steps[index].granted()) {
                        advancePermissionStep()
                    } else {
                        showPermissions()
                    }
                    return
                }
            }
            if (restrictedSettingsOpened) {
                restrictedSettingsOpened = false
                NmaxPreferences.get(this).edit()
                    .putBoolean("restricted_settings_reviewed", true).apply()
                if (permissionGuideActive) {
                    advancePermissionStep()
                    return
                }
            }
            if (autoStartSettingsOpened) {
                autoStartSettingsOpened = false
                NmaxPreferences.get(this).edit()
                    .putBoolean("auto_start_reviewed", true).apply()
                if (permissionGuideActive) {
                    advancePermissionStep()
                    return
                }
            }
            if (!remoteMirrorConsentFlow && permissionGuideActive) {
                val steps = permissionSteps()
                val index = NmaxPreferences.get(this).getInt("permission_step_index", 0)
                if (index < steps.size && steps[index].granted()) {
                    advancePermissionStep()
                } else {
                    showPermissions()
                }
            }
        }
    }

    /**
     * Keep the camera command listener alive after the child grants both required
     * runtime permissions. This is deliberately separate from the onboarding UI:
     * skipping the permission step never triggers a permission prompt.
     */
    internal fun ensureRemoteStandby() {
        if (pairedCode.isNullOrBlank()) return
        val cameraGranted =
            checkSelfPermission(android.Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        val microphoneGranted =
            checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (!cameraGranted || !microphoneGranted) return

        val prefs = NmaxPreferences.get(this)
        if (prefs.getBoolean("remote_standby_enabled", false)) return
        enableRemoteStandby(showSuccessToast = false)
    }

    internal fun enableRemoteStandby(showSuccessToast: Boolean = true) {
        val missing = arrayOf(
            android.Manifest.permission.CAMERA,
            android.Manifest.permission.RECORD_AUDIO
        ).filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }.toTypedArray()
        if (missing.isNotEmpty()) {
            requestPermissions(missing, 5105)
            return
        }
        val serviceIntent = Intent(this, RemoteMediaService::class.java)
            .setAction(RemoteMediaService.ACTION_ENABLE_STANDBY)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(serviceIntent)
            else startService(serviceIntent)
            if (showSuccessToast) toast("Mode siaga kontrol jarak jauh diaktifkan.")
        } catch (error: Exception) {
            toast("Mode siaga tidak dapat diaktifkan: " + (error.localizedMessage ?: "periksa izin Android."))
        }
    }

    internal fun startStatusService() {
        val serviceIntent = Intent(this, DeviceStatusService::class.java)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(serviceIntent)
            else startService(serviceIntent)
        } catch (e: Exception) {
            toast("Layanan status belum dapat dijalankan: " + e.localizedMessage)
        }
    }

    internal fun usageAccessGranted(): Boolean {
        return try {
            val appOps = getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
            appOps.checkOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                android.os.Process.myUid(),
                packageName
            ) == AppOpsManager.MODE_ALLOWED
        } catch (_: Exception) {
            false
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        ensureRemoteStandby()
        if (pairedCode != null && permissionGuideActive) {
            advancePermissionStep()
        } else if (pairedCode != null) {
            showHome()
        }
    }

    internal fun showMessage(message: String) {
        childScreen = "message"
        content.removeAllViews()
        content.gravity = Gravity.CENTER
        content.setPadding(dp(24), dp(24), dp(24), dp(24))
        content.addView(text("nmaX", 24f, true))
        content.addView(text(message, 15f))
    }

    internal fun text(value: String, size: Float, bold: Boolean = false) = TextView(this).apply {
        text = value
        textSize = size
        setTextColor(0xFF263246.toInt())
        gravity = Gravity.CENTER_VERTICAL
        if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
        setPadding(0, dp(7), 0, dp(7))
    }

    companion object {
        const val ACTION_REQUEST_REMOTE_SCREEN_MIRROR =
            "com.nmax.child.REQUEST_REMOTE_SCREEN_MIRROR"
    }

    internal val SCREEN_MIRROR_REQUEST = 5106

    internal fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    internal fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_LONG).show()
}
