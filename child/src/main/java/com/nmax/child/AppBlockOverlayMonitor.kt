package com.nmax.child
import android.graphics.Typeface
import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Fallback app-blocking path for a Child device where the Accessibility
 * service (RemoteTouchAccessibilityService) has not been turned on.
 *
 * Detects the current foreground app by polling UsageEvents (needs only the
 * Usage Access permission the app already requests) and, if it is blocked,
 * briefly covers the screen with an overlay (needs only "Display over other
 * apps", also already requested) while sending the device Home.
 *
 * Runs alongside the Accessibility path, not instead of it: whichever
 * permission the child has actually granted is the one that takes effect.
 */
internal class AppBlockOverlayMonitor(private val context: Context) {
    private val handler = Handler(Looper.getMainLooper())
    private var lastEventTimestamp = System.currentTimeMillis()
    private var lastForegroundPackage: String? = null
    private var overlayView: View? = null
    private var running = false

    private val poll = object : Runnable {
        override fun run() {
            checkForegroundApp()
            if (running) handler.postDelayed(this, POLL_INTERVAL_MS)
        }
    }

    fun start() {
        if (running) return
        running = true
        lastEventTimestamp = System.currentTimeMillis()
        handler.removeCallbacks(poll)
        handler.post(poll)
    }

    fun stop() {
        running = false
        handler.removeCallbacks(poll)
        removeOverlay()
    }

    private fun checkForegroundApp() {
        if (!AppBlockPreferences.isEnabled(context)) {
            removeOverlay()
            return
        }
        val foreground = readForegroundPackage() ?: return
        if (foreground == lastForegroundPackage && overlayView != null) return
        lastForegroundPackage = foreground
        val blocked = AppBlockPreferences.blockedApps(context)
        if (foreground in blocked && !AppBlockPreferences.isProtected(context, foreground)) {
            showOverlay()
            sendToHome()
        } else {
            removeOverlay()
        }
    }

    private fun readForegroundPackage(): String? {
        if (!hasUsageAccess()) return null
        val manager = context.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val now = System.currentTimeMillis()
        // A small overlap avoids missing an event that lands right at the boundary.
        val events = manager.queryEvents((lastEventTimestamp - 2_000L).coerceAtLeast(0L), now)
        var latestForeground: String? = null
        val event = UsageEvents.Event()
        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            if (event.eventType == UsageEvents.Event.MOVE_TO_FOREGROUND ||
                event.eventType == UsageEvents.Event.ACTIVITY_RESUMED) {
                latestForeground = event.packageName
            }
        }
        lastEventTimestamp = now
        return latestForeground ?: lastForegroundPackage
    }

    private fun hasUsageAccess(): Boolean {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        return appOps.checkOpNoThrow(
            AppOpsManager.OPSTR_GET_USAGE_STATS,
            android.os.Process.myUid(),
            context.packageName
        ) == AppOpsManager.MODE_ALLOWED
    }

    private fun sendToHome() {
        try {
            context.startActivity(Intent(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_HOME)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            })
        } catch (_: Exception) {
        }
    }

    private fun showOverlay() {
        if (overlayView != null) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(context)) return
        val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        @Suppress("DEPRECATION")
        val overlayType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        else
            WindowManager.LayoutParams.TYPE_SYSTEM_ALERT
        val view = LinearLayout(context).apply {
    orientation = LinearLayout.VERTICAL
    gravity = Gravity.CENTER

    setBackgroundColor(Color.TRANSPARENT)

    addView(TextView(context).apply {
        text = "MANTAP"
        setTextColor(Color.WHITE)
        textSize = 0f
        setTypeface(null, Typeface.BOLD)
        gravity = Gravity.CENTER
            })
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            overlayType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        )
        try {
            windowManager.addView(view, params)
            overlayView = view
            // The overlay only needs to bridge the instant until Home takes
            // over; keeping it longer would itself block the Home screen.
            handler.postDelayed({ removeOverlay() }, OVERLAY_VISIBLE_MS)
        } catch (_: Exception) {
        }
    }

    private fun removeOverlay() {
        val view = overlayView ?: return
        overlayView = null
        try {
            (context.getSystemService(Context.WINDOW_SERVICE) as WindowManager).removeView(view)
        } catch (_: Exception) {
        }
    }

    private companion object {
        const val POLL_INTERVAL_MS = 700L
        const val OVERLAY_VISIBLE_MS = 1_200L
    }
}
