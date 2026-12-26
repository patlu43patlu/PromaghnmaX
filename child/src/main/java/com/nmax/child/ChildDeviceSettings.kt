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

internal fun MainActivity.isPackageInstalled(packageName: String): Boolean = try {
    packageManager.getPackageInfo(packageName, 0)
    true
} catch (_: Exception) {
    false
}

internal fun MainActivity.romBuildText(): String =
    "${Build.DISPLAY} ${Build.FINGERPRINT} ${Build.VERSION.INCREMENTAL}".lowercase()

internal fun MainActivity.isXiaomiDevice(): Boolean {
    val manufacturer = (Build.MANUFACTURER ?: "").lowercase()
    val brand = (Build.BRAND ?: "").lowercase()
    val isXiaomiHardware = manufacturer.contains("xiaomi") || manufacturer.contains("redmi") ||
        brand.contains("xiaomi") || brand.contains("redmi") || brand.contains("poco")
    if (!isXiaomiHardware) return false

    // A Xiaomi handset running an AOSP custom ROM (for example AxionOS)
    // must not be treated as MIUI/HyperOS just because its hardware brand is Xiaomi.
    val build = romBuildText()
    return isPackageInstalled("com.miui.securitycenter") ||
        build.contains("miui") || build.contains("hyperos")
}

internal fun MainActivity.isOppoColorOsDevice(): Boolean {
    val manufacturer = (Build.MANUFACTURER ?: "").lowercase()
    val brand = (Build.BRAND ?: "").lowercase()
    val isOppoHardware = manufacturer.contains("oppo") || brand.contains("oppo") ||
        manufacturer.contains("realme") || brand.contains("realme")
    if (!isOppoHardware) return false
    val build = romBuildText()
    return isPackageInstalled("com.coloros.safecenter") ||
        isPackageInstalled("com.oplus.safecenter") || build.contains("coloros") || build.contains("realme ui")
}

internal fun MainActivity.isVivoRomDevice(): Boolean {
    val manufacturer = (Build.MANUFACTURER ?: "").lowercase()
    val brand = (Build.BRAND ?: "").lowercase()
    val isVivoHardware = manufacturer.contains("vivo") || brand.contains("vivo") ||
        manufacturer.contains("iqoo") || brand.contains("iqoo")
    if (!isVivoHardware) return false
    val build = romBuildText()
    return isPackageInstalled("com.iqoo.secure") ||
        isPackageInstalled("com.vivo.permissionmanager") ||
        build.contains("funtouch") || build.contains("originos")
}

internal fun MainActivity.openAutoStartSettings() {
    if (isXiaomiDevice()) {
        val candidates = listOf(
            Intent("miui.intent.action.OP_AUTO_START").setPackage("com.miui.securitycenter"),
            Intent().setClassName(
                "com.miui.securitycenter",
                "com.miui.permcenter.autostart.AutoStartManagementActivity"
            )
        )
        for (intent in candidates) {
            try {
                startActivity(intent)
                return
            } catch (_: Exception) { /* try the next Xiaomi entry point */ }
        }
    }
    try {
        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        toast("Cari izin Mulai otomatis di pengaturan aplikasi jika tersedia pada perangkat ini.")
    } catch (_: Exception) {
        toast("Pengaturan Mulai otomatis tidak tersedia. Periksa melalui aplikasi Keamanan perangkat.")
    }
}

internal fun MainActivity.openLocationPermissionSettings() {
    // First request Android's permission-specific settings page for this app.
    // This avoids MIUI's generic "Other permissions" page (for example popup).
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        try {
            startActivity(Intent("android.intent.action.MANAGE_APP_PERMISSION").apply {
                data = Uri.parse("package:$packageName")
                putExtra(
                    "android.intent.extra.PERMISSION_NAME",
                    android.Manifest.permission.ACCESS_BACKGROUND_LOCATION
                )
            })
            return
        } catch (_: Exception) {
            // Fall back to the standard app settings page below.
        }
    }

    // OEMs that do not expose the permission-specific page can still manage
    // Location from this app's own settings page; do not route to MIUI's
    // unrelated "Other permissions" editor.
    openAppSettings()
}

internal fun MainActivity.isXiaomiBackgroundPopupAllowed(): Boolean {
    // HyperOS/MIUI custom AppOp: OP_BACKGROUND_START_ACTIVITY (10021).
    // This operation is not part of Android's public SDK. Try the platform
    // raw AppOps query reflectively; never treat an unavailable query as granted.
    return try {
        val appOps = getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        val method = appOps.javaClass.methods.firstOrNull {
            it.name == "unsafeCheckOpRawNoThrow" &&
                it.parameterTypes.size == 3 &&
                it.parameterTypes[0] == Int::class.javaPrimitiveType &&
                it.parameterTypes[1] == Int::class.javaPrimitiveType &&
                it.parameterTypes[2] == String::class.java
        } ?: appOps.javaClass.declaredMethods.firstOrNull {
            it.name == "checkOpNoThrow" &&
                it.parameterTypes.size == 3 &&
                it.parameterTypes[0] == Int::class.javaPrimitiveType &&
                it.parameterTypes[1] == Int::class.javaPrimitiveType &&
                it.parameterTypes[2] == String::class.java
        } ?: return false

        method.isAccessible = true
        val mode = method.invoke(appOps, 10021, android.os.Process.myUid(), packageName) as Int
        mode == AppOpsManager.MODE_ALLOWED
    } catch (_: Exception) {
        false
    }
}

internal fun MainActivity.openOverlayPermissionSettings() {
    try {
        startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
    } catch (_: Exception) {
        openAppSettings()
    }
}

internal fun MainActivity.openBackgroundPopupSettings() {
    if (isXiaomiDevice()) {
        // MIUI/HyperOS exposes its background pop-up switch in the
        // per-app "Other permissions" editor.
        val miuiPermissionEditor = Intent("miui.intent.action.APP_PERM_EDITOR")
            .setPackage("com.miui.securitycenter")
            .putExtra("extra_pkgname", packageName)
        try {
            if (miuiPermissionEditor.resolveActivity(packageManager) != null) {
                startActivity(miuiPermissionEditor)
                return
            }
        } catch (_: Exception) {
            // Fall through to the standard app details page.
        }
    }
    // OPPO/realme and vivo/iQOO settings layouts differ by OS version.
    // Open this app's own details page rather than guessing a private
    // vendor Activity that may not exist on the installed ROM.
    openAppSettings()
}

internal fun MainActivity.openAppSettings() {
    try {
        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
    } catch (_: Exception) { toast("Pengaturan aplikasi tidak tersedia.") }
}
