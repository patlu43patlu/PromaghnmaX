package com.promagh.parent.animation

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.MotionEvent
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout

/**
 * Draws the fixed village label in sync with SwipeRefreshLayout's real content
 * displacement. SwipeRefreshLayout remains responsible for gesture handling,
 * moving the dashboard and deciding when a refresh is triggered.
 */
class BantengMatiSwipeRefreshLayout(context: Context) : SwipeRefreshLayout(context) {
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(57, 118, 193)
        textAlign = Paint.Align.CENTER
        textSize = 14f * resources.displayMetrics.density
        typeface = android.graphics.Typeface.create(
            "sans-serif-medium",
            android.graphics.Typeface.BOLD
        )
    }

    private var restingChildTop = Int.MIN_VALUE
    private var gestureActive = false

    private fun dp(value: Float): Float = value * resources.displayMetrics.density

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        val target = if (childCount > 0) getChildAt(0) else null
        if (target != null && (restingChildTop == Int.MIN_VALUE ||
                (changed && !gestureActive && !isRefreshing))) {
            // Re-capture the resting position after rotation or a real relayout,
            // but never while the user is pulling or a refresh is being held.
            restingChildTop = target.top
        }
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                gestureActive = !canChildScrollUp()
                if (gestureActive && childCount > 0) {
                    val targetTop = getChildAt(0).top
                    if (restingChildTop == Int.MIN_VALUE || targetTop == restingChildTop) {
                        restingChildTop = targetTop
                    }
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> gestureActive = false
        }
        return super.dispatchTouchEvent(event)
    }

    override fun dispatchDraw(canvas: Canvas) {
        super.dispatchDraw(canvas)

        val target = if (childCount > 0) getChildAt(0) else null
        val baselineTop = restingChildTop
        if (target == null || baselineTop == Int.MIN_VALUE) return

        // Read the actual offset applied by SwipeRefreshLayout instead of raw
        // finger travel, so the text follows the dashboard's damped movement
        // and naturally returns with it after release.
        val displacement = (target.top - baselineTop).coerceAtLeast(0).toFloat()
        if (displacement <= dp(1f)) return

        val alpha = ((displacement / dp(14f)) * 255f).toInt().coerceIn(0, 255)
        textPaint.alpha = alpha
        val baseline = dp(23f) + (displacement * 0.22f).coerceAtMost(dp(18f))

        canvas.save()
        canvas.clipRect(0f, 0f, width.toFloat(), dp(76f))
        canvas.drawText("BantengMati", width / 2f, baseline, textPaint)
        canvas.restore()
        textPaint.alpha = 255
    }
}
