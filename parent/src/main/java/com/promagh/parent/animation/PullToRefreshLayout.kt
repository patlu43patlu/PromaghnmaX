package com.promagh.parent.animation

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.SystemClock
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

/** Menurunkan isi dashboard saat ditarik, lalu menampilkan teks / titik loading di celahnya. */
class PullToRefreshLayout(context: Context) : FrameLayout(context) {
    var onRefresh: () -> Unit = {}

    private val density = resources.displayMetrics.density
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val triggerDistance = 70f * density
    private val maxDistance = 130f * density
    private val loadingDistance = 36f * density
    private val prefs = context.getSharedPreferences("pull_refresh", Context.MODE_PRIVATE)

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(57, 118, 193)
        textAlign = Paint.Align.CENTER
        textSize = 12f * resources.displayMetrics.scaledDensity
    }

    private var offset = 0f
    private var downX = 0f
    private var downY = 0f
    private var startY = 0f
    private var dragging = false
    private var loading = false
    private var animator: ValueAnimator? = null

    private val finishLoading = Runnable {
        loading = false
        prefs.edit().putLong("updated_at", System.currentTimeMillis()).apply()
        animateTo(0f)
    }

    private fun canChildScrollUp() = childCount > 0 && getChildAt(0).canScrollVertically(-1)

    override fun onInterceptTouchEvent(event: MotionEvent): Boolean {
        if (loading) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                dragging = false
            }
            MotionEvent.ACTION_MOVE -> {
                val dy = event.y - downY
                if (!canChildScrollUp() && dy > touchSlop && dy > abs(event.x - downX)) {
                    animator?.cancel()
                    startY = event.y
                    dragging = true
                    parent?.requestDisallowInterceptTouchEvent(true)
                }
            }
        }
        return dragging
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!dragging) return event.actionMasked == MotionEvent.ACTION_DOWN
        when (event.actionMasked) {
            // Dikali 0.5 supaya tarikan terasa berat seperti di video.
            MotionEvent.ACTION_MOVE ->
                moveTo(((event.y - startY) * 0.5f).coerceIn(0f, maxDistance))
            MotionEvent.ACTION_UP -> {
                dragging = false
                if (offset >= triggerDistance) startLoading() else animateTo(0f)
            }
            MotionEvent.ACTION_CANCEL -> {
                dragging = false
                animateTo(0f)
            }
        }
        return true
    }

    private fun startLoading() {
        loading = true
        animateTo(loadingDistance)
        onRefresh()
        postDelayed(finishLoading, 1200L)
    }

    private fun moveTo(value: Float) {
        offset = value
        if (childCount > 0) getChildAt(0).translationY = value
        invalidate()
    }

    private fun animateTo(target: Float) {
        animator?.cancel()
        animator = ValueAnimator.ofFloat(offset, target).apply {
            duration = 220L
            interpolator = DecelerateInterpolator()
            addUpdateListener { moveTo(it.animatedValue as Float) }
            start()
        }
    }

    override fun dispatchDraw(canvas: Canvas) {
        super.dispatchDraw(canvas)
        if (offset <= 1f) return
        val center = width / 2f
        canvas.save()
        canvas.clipRect(0f, 0f, width.toFloat(), offset)
        if (loading) {
            val active = ((SystemClock.uptimeMillis() / 250L) % 3L).toInt()
            for (i in 0..2) {
                val radius = (if (i == active) 4f else 2.5f) * density
                canvas.drawCircle(center + (i - 1) * 13f * density, offset / 2f, radius, paint)
            }
            postInvalidateDelayed(80L)
        } else {
            val title = if (offset >= triggerDistance) "BantengMati"
            else "BantengMati"
            // Teks menempel di atas isi yang turun, jadi ikut muncul dari balik header.
            val top = offset - 52f * density
            canvas.drawText(title, center, top + 22f * density, paint)
            val last = prefs.getLong("updated_at", 0L)
            if (last > 0L) {
                val time = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(last))
                canvas.drawText("Diperbarui: $time", center, top + 42f * density, paint)
            }
        }
        canvas.restore()
    }

    override fun onDetachedFromWindow() {
        animator?.cancel()
        removeCallbacks(finishLoading)
        super.onDetachedFromWindow()
    }
}
