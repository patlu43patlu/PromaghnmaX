package com.promagh.parent.ui

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.graphics.Typeface
import kotlin.math.abs

/** Builds the movable Back/Home/Recent control group used by Screen Mirroring. */
internal class RemoteScreenNavigationBar(
    private val context: Context,
    private val dp: (Int) -> Int,
    private val rounded: (Int, Int) -> Drawable,
    private val icon: (String, Int) -> View,
    private val label: (String, Float, Int, Boolean) -> TextView,
    private val sendNavigationCommand: (command: String, title: String) -> Unit,
    private val showAudioControls: (View) -> Unit,
    private val closeSession: () -> Unit
) {
    fun attachTo(videoContainer: FrameLayout) {
        val navigationBar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(5), dp(5), dp(5), dp(5))
            background = rounded(Color.argb(220, 25, 32, 43), 12)
        }
        listOf(
            Triple("back", "Back", "back"),
            Triple("home", "Home", "home"),
            Triple("recent", "Recent", "recent")
        ).forEach { (kind, title, command) ->
            val shortcut = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(12), dp(7), dp(12), dp(7))
                isClickable = true
                isFocusable = true
                addView(icon(kind, Color.WHITE),
                    LinearLayout.LayoutParams(dp(20), dp(20)).apply { bottomMargin = dp(3) })
                addView(label(title, 10f, Color.WHITE, true).apply { gravity = Gravity.CENTER })
                setOnClickListener { sendNavigationCommand(command, title) }
            }
            navigationBar.addView(shortcut, LinearLayout.LayoutParams(0, -2, 1f))
        }

        val moreButton = FrameLayout(context).apply {
            addView(icon("more", Color.WHITE),
                FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER))
            contentDescription = "Kontrol volume dan audio"
            isClickable = true
            isFocusable = true
            setOnClickListener { showAudioControls(this) }
        }
        navigationBar.addView(moreButton)

        // A dedicated grip moves the whole group without intercepting its buttons.
        var dragDownRawX = 0f
        var dragDownRawY = 0f
        var dragStartLeft = 0f
        var dragStartTop = 0f
        val dragHandle = TextView(context).apply {
            text = "⠿"
            textSize = 21f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(Color.LTGRAY)
            contentDescription = "Geser posisi tombol navigasi"
            tag = "screen_mirror_drag_handle"
            setPadding(dp(9), dp(5), dp(9), dp(5))
            setOnTouchListener { _, event ->
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        dragDownRawX = event.rawX
                        dragDownRawY = event.rawY
                        dragStartLeft = navigationBar.x
                        dragStartTop = navigationBar.y
                        true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        if (videoContainer.width > 0 && videoContainer.height > 0) {
                            val maxLeft = (videoContainer.width - navigationBar.width).coerceAtLeast(0).toFloat()
                            val maxTop = (videoContainer.height - navigationBar.height).coerceAtLeast(0).toFloat()
                            val targetLeft = (dragStartLeft + event.rawX - dragDownRawX).coerceIn(0f, maxLeft)
                            val targetTop = (dragStartTop + event.rawY - dragDownRawY).coerceIn(0f, maxTop)
                            navigationBar.translationX = targetLeft - navigationBar.left
                            navigationBar.translationY = targetTop - navigationBar.top
                        }
                        true
                    }
                    MotionEvent.ACTION_UP -> {
                        if (abs(event.rawX - dragDownRawX) < dp(5) &&
                            abs(event.rawY - dragDownRawY) < dp(5)) {
                            val handle = navigationBar.findViewWithTag<TextView>("screen_mirror_drag_handle")
                            if (handle != null) {
                                val show = navigationBar.getChildAt(0).visibility != View.VISIBLE
                                val handleScreenX = navigationBar.x + handle.x
                                if (show) {
                                    val openToRight = handleScreenX + handle.width / 2f < videoContainer.width / 2f
                                    for (index in 0 until navigationBar.childCount) {
                                        val child = navigationBar.getChildAt(index)
                                        if (child !== handle) child.visibility = View.VISIBLE
                                    }
                                    navigationBar.removeView(handle)
                                    navigationBar.addView(handle, if (openToRight) 0 else navigationBar.childCount)
                                    handle.text = "⠿"
                                    navigationBar.post {
                                        val targetLeft = if (openToRight) {
                                            handleScreenX
                                        } else {
                                            handleScreenX - navigationBar.width + handle.width
                                        }.coerceIn(0f, (videoContainer.width - navigationBar.width).coerceAtLeast(0).toFloat())
                                        navigationBar.translationX = targetLeft - navigationBar.left
                                    }
                                } else {
                                    for (index in 0 until navigationBar.childCount) {
                                        val child = navigationBar.getChildAt(index)
                                        if (child !== handle) child.visibility = View.GONE
                                    }
                                    navigationBar.removeView(handle)
                                    navigationBar.addView(handle)
                                    handle.text = "⠿"
                                    navigationBar.post {
                                        val targetLeft = handleScreenX.coerceIn(
                                            0f, (videoContainer.width - navigationBar.width).coerceAtLeast(0).toFloat()
                                        )
                                        navigationBar.translationX = targetLeft - navigationBar.left
                                    }
                                }
                            }
                        }
                        true
                    }
                    MotionEvent.ACTION_CANCEL -> true
                    else -> true
                }
            }
        }
        navigationBar.addView(dragHandle)

        val closeAction = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            background = rounded(Color.rgb(133, 49, 63), 12)
            setPadding(dp(11), dp(9), dp(11), dp(9))
            addView(icon("power", Color.WHITE),
                LinearLayout.LayoutParams(dp(17), dp(17)).apply { rightMargin = dp(6) })
            addView(label("Akhiri Sesi", 12f, Color.WHITE, true))
            isClickable = true
            isFocusable = true
            setOnClickListener { closeSession() }
        }
        navigationBar.addView(closeAction, 0)
        for (index in 0 until navigationBar.childCount) {
            val child = navigationBar.getChildAt(index)
            if (child !== dragHandle) child.visibility = View.GONE
        }
        videoContainer.addView(navigationBar, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
        ).apply {
            setMargins(dp(8), 0, dp(8), dp(10))
        })
        navigationBar.bringToFront()
    }
}
