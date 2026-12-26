package com.promagh.parent.ui

import android.app.Activity
import android.graphics.Color
import android.view.View
import android.view.animation.AnimationUtils
import android.widget.LinearLayout
import android.widget.ScrollView
import com.promagh.parent.animation.BantengMatiSwipeRefreshLayout

/** Renders the Parent dashboard shell; business state remains owned by MainActivity. */
internal class ParentDashboardRenderer(
    private val activity: Activity,
    private val root: LinearLayout,
    private val selectedTab: () -> Int,
    private val page: Int,
    private val dp: (Int) -> Int,
    private val header: () -> View,
    private val homePage: (LinearLayout) -> Unit,
    private val locationPage: (LinearLayout) -> Unit,
    private val familyPage: (LinearLayout) -> Unit,
    private val profilePage: (LinearLayout) -> Unit,
    private val bottomNavigation: () -> View,
    private val refreshSelectedChildStatus: () -> Unit,
    private val updateStatusBar: (Int, Boolean, Int) -> Unit,
    private val isEntrancePending: () -> Boolean,
    private val setEntrancePending: (Boolean) -> Unit,
    private val isServerManagerOpen: () -> Boolean,
    private val showServerManager: () -> Unit,
    private val closeRemoteMediaIfNeeded: () -> Unit
) {
    fun show() {
        closeRemoteMediaIfNeeded()
        if (isServerManagerOpen()) {
            showServerManager()
            return
        }
        val tab = selectedTab()
        val dashboardBlue = Color.rgb(234, 243, 255)
        // Keep Android's system navigation area the same white as the app's bottom navigation.
        updateStatusBar(if (tab == 0) dashboardBlue else page, true, Color.WHITE)
        root.setBackgroundColor(if (tab == 0) Color.rgb(245, 248, 253) else page)
        root.removeAllViews()
        if (tab == 0) root.addView(header(), LinearLayout.LayoutParams(-1, -2))
        val scroll = ScrollView(activity)
        val body = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(16))
        }
        when (tab) {
            0 -> homePage(body)
            1 -> locationPage(body)
            4 -> familyPage(body)
            else -> profilePage(body)
        }
        scroll.addView(body)
        if (tab == 0) {
            val refresh = BantengMatiSwipeRefreshLayout(activity).apply {
                setProgressViewOffset(false, dp(2), dp(46))
                setDistanceToTriggerSync(dp(72))
                setProgressBackgroundColorSchemeColor(Color.TRANSPARENT)
                setColorSchemeColors(Color.TRANSPARENT)
                setOnRefreshListener {
                    refreshSelectedChildStatus()
                    isRefreshing = false
                }
            }
            refresh.addView(scroll)
            root.addView(refresh, LinearLayout.LayoutParams(-1, 0, 1f))
        } else {
            root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        }
        val navigation = bottomNavigation()
        root.addView(navigation, LinearLayout.LayoutParams(-1, -2))
        if (isEntrancePending()) {
            setEntrancePending(false)
            scroll.startAnimation(AnimationUtils.loadAnimation(activity, com.promagh.parent.R.anim.soft_enter))
            navigation.startAnimation(AnimationUtils.loadAnimation(activity, com.promagh.parent.R.anim.soft_enter))
        }
        if (tab == 0) refreshSelectedChildStatus()
    }
}
