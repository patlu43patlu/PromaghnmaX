package com.promagh.parent.ui

import android.app.Activity
import android.os.Build
import android.view.View
import android.widget.ImageView
import com.promagh.parent.R

/** Owns system-bar presentation and the compact status icons used by Parent pages. */
internal class ParentWindowUiController(private val activity: Activity) {
    fun updateStatusBar(color: Int, darkIcons: Boolean, navigationColor: Int = color) {
        activity.window.statusBarColor = color
        // Android versions before O cannot draw dark navigation-bar icons.
        // Keep a colored bar there so the system's white navigation icons remain visible.
        val effectiveNavigationColor = if (
            Build.VERSION.SDK_INT < Build.VERSION_CODES.O && navigationColor == android.graphics.Color.WHITE
        ) color else navigationColor
        activity.window.navigationBarColor = effectiveNavigationColor
        var flags = if (darkIcons) View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR else 0
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && darkIcons) {
            flags = flags or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        }
        activity.window.decorView.systemUiVisibility = flags
    }

    fun statusVectorIcon(kind: String): ImageView {
        val resource = when (kind) {
            "battery" -> R.drawable.ic_battery
            "wifi" -> R.drawable.ic_wifi
            "signal" -> R.drawable.ic_signal
            "bolt" -> R.drawable.ic_charging
            else -> R.drawable.ic_signal
        }
        return ImageView(activity).apply {
            setImageResource(resource)
            scaleType = ImageView.ScaleType.FIT_CENTER
            contentDescription = when (kind) {
                "battery" -> "Baterai"
                "wifi" -> "Wi-Fi"
                "signal" -> "Sinyal jaringan"
                "bolt" -> "Sedang mengisi daya"
                else -> "Status jaringan"
            }
        }
    }
}
