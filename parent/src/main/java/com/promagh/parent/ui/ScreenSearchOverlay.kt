package com.promagh.parent.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.animation.LinearInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Waiting page drawn over the Screen Mirroring canvas until the first Child frame arrives.
 * It follows the shared status text, so connection errors and Child screen state stay visible.
 */
internal class ScreenSearchOverlay(
    private val context: Context,
    private val blue: Int,
    private val dp: (Int) -> Int,
    private val rounded: (Int, Int) -> GradientDrawable,
    private val childName: String,
    private val onRetry: () -> Unit
) {
    fun attach(container: FrameLayout, status: TextView) {
        val illustration = ScreenSearchView(context, blue)
        val title = text(21f, Color.WHITE).apply {
            typeface = Typeface.DEFAULT_BOLD
            text = "Mencari layar perangkat"
        }
        val detail = text(14f, Color.rgb(190, 202, 218)).apply {
            setPadding(0, dp(10), 0, dp(18))
            text = "Sedang menghubungkan layar perangkat $childName…"
        }
        val retry = text(15f, Color.WHITE).apply {
            typeface = Typeface.DEFAULT_BOLD
            text = "Coba Lagi"
            background = rounded(blue, 14)
            isClickable = true
            isFocusable = true
            visibility = View.GONE
            setOnClickListener { onRetry() }
        }
        val overlay = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(28), dp(24), dp(28), dp(24))
            setBackgroundColor(Color.BLACK)
            // Touches must not reach the remote-control layer while there is no picture.
            isClickable = true
            addView(illustration, LinearLayout.LayoutParams(dp(252), dp(252)).apply {
                bottomMargin = dp(26)
            })
            addView(title, LinearLayout.LayoutParams(-1, -2))
            addView(detail, LinearLayout.LayoutParams(-1, -2))
            addView(retry, LinearLayout.LayoutParams(-1, dp(50)))
        }
        container.addView(overlay, FrameLayout.LayoutParams(-1, -1))

        status.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(value: Editable?) {
                val message = value?.toString().orEmpty()
                if (message == FIRST_FRAME_STATUS) {
                    (overlay.parent as? ViewGroup)?.removeView(overlay)
                    status.removeTextChangedListener(this)
                    return
                }
                val failed = message.startsWith("Gagal") || message.startsWith("Koneksi LiveKit berakhir")
                detail.text = message
                title.text = if (failed) "Layar belum terhubung" else "Mencari layar perangkat"
                retry.visibility = if (failed) View.VISIBLE else View.GONE
                illustration.setSearching(!failed)
            }
        })
    }

    private fun text(size: Float, color: Int) = TextView(context).apply {
        textSize = size
        gravity = Gravity.CENTER
        setTextColor(color)
    }

    companion object {
        /** Must match the status set by the renderer's first-frame callback. */
        const val FIRST_FRAME_STATUS = "Tampilan layar Child berhasil diterima."
    }
}

/** Phone outline with a moving scan line and radar rings. */
private class ScreenSearchView(context: Context, private val accent: Int) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val phone = RectF(-25f, -45f, 25f, 45f)
    private var phase = 0f
    private var searching = true
    private val animator = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 2400L
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener {
            phase = it.animatedValue as Float
            invalidate()
        }
    }

    fun setSearching(value: Boolean) {
        searching = value
        if (!value) animator.cancel()
        else if (isAttachedToWindow && !animator.isStarted) animator.start()
        invalidate()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (searching) animator.start()
    }

    override fun onDetachedFromWindow() {
        animator.cancel()
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val scale = minOf(width, height) / 150f
        canvas.save()
        canvas.translate(width / 2f, height / 2f)
        canvas.scale(scale, scale)

        paint.style = Paint.Style.STROKE
        if (searching) {
            paint.strokeWidth = 1.6f
            for (ring in 0..2) {
                val progress = (phase + ring / 3f) % 1f
                paint.color = accent
                paint.alpha = ((1f - progress) * 170).toInt()
                canvas.drawCircle(0f, 0f, 38f + progress * 36f, paint)
            }
        }

        paint.style = Paint.Style.FILL
        paint.color = Color.rgb(16, 24, 38)
        canvas.drawRoundRect(phone, 10f, 10f, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2.8f
        paint.color = Color.rgb(220, 234, 252)
        canvas.drawRoundRect(phone, 10f, 10f, paint)
        canvas.drawLine(-7f, -39f, 7f, -39f, paint)

        if (searching) {
            val y = kotlin.math.sin(phase * Math.PI * 2.0).toFloat() * 30f
            paint.style = Paint.Style.FILL
            paint.color = accent
            paint.alpha = 55
            canvas.drawRect(-21f, y - 7f, 21f, y + 7f, paint)
            paint.alpha = 255
            canvas.drawRoundRect(RectF(-22f, y - 1.5f, 22f, y + 1.5f), 1.5f, 1.5f, paint)
        }
        canvas.restore()
    }
}
