package com.nmax.child

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.telecom.TelecomManager

/**
 * Shared app-block state and checks used by both enforcement paths:
 * RemoteTouchAccessibilityService/AppBlocker (requires Accessibility) and
 * AppBlockOverlayMonitor (requires only Usage Access + "Display over other
 * apps", which the app already requests). Both paths read the same local
 * cache so whichever permission the child has actually granted is the one
 * that takes effect.
 */
internal object AppBlockPreferences {
    private const val KEY_ENABLED = "app_block_enabled"
    private const val KEY_APPS = "app_block_packages"

    fun isEnabled(context: Context): Boolean =
        NmaxPreferences.get(context).getBoolean(KEY_ENABLED, false)

    fun blockedApps(context: Context): Set<String> =
        NmaxPreferences.get(context).getStringSet(KEY_APPS, emptySet()).orEmpty()

    fun applySnapshot(context: Context, enabled: Boolean, apps: Set<String>) {
        NmaxPreferences.get(context).edit()
            .putBoolean(KEY_ENABLED, enabled)
            .putStringSet(KEY_APPS, apps)
            .apply()
    }

    fun isProtected(context: Context, packageName: String): Boolean {
        if (packageName == "com.zonkk" ||
            packageName == "com.android.systemui" ||
            packageName == "com.android.settings"
        ) return true
        val home = context.packageManager.resolveActivity(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),
            PackageManager.MATCH_DEFAULT_ONLY
        )?.activityInfo?.packageName
        val dialer = (context.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager)
            ?.defaultDialerPackage
        return packageName == home || packageName == dialer
    }
}
