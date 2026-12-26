package com.promagh.parent

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import android.view.animation.LinearInterpolator
import android.widget.ImageView

class CameraSearchView(context: android.content.Context, private val accentColor: Int) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bounds = RectF()
    private var scanAngle = 0f
    private var animator: ValueAnimator? = null

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        animator = ValueAnimator.ofFloat(0f, 360f).apply {
            duration = 2_200L
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener {
                scanAngle = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    override fun onDetachedFromWindow() {
        animator?.cancel()
        animator = null
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val cy = height / 2f
        val radius = minOf(width, height) * 0.43f
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = dp(2).toFloat()
        paint.color = Color.rgb(234, 243, 255)
        canvas.drawCircle(cx, cy, radius, paint)
        paint.color = Color.rgb(205, 224, 248)
        canvas.drawCircle(cx, cy, radius * 0.70f, paint)
        bounds.set(cx - radius, cy - radius, cx + radius, cy + radius)
        paint.color = accentColor
        paint.strokeWidth = dp(3).toFloat()
        canvas.drawArc(bounds, scanAngle, 82f, false, paint)
        paint.style = Paint.Style.FILL
        val bodyWidth = radius * 1.08f
        val bodyHeight = radius * 0.70f
        bounds.set(cx - bodyWidth / 2f, cy - bodyHeight / 2f, cx + bodyWidth / 2f, cy + bodyHeight / 2f)
        paint.color = accentColor
        canvas.drawRoundRect(bounds, dp(13).toFloat(), dp(13).toFloat(), paint)
        paint.color = Color.WHITE
        canvas.drawCircle(cx, cy, radius * 0.23f, paint)
        paint.color = Color.rgb(129, 171, 230)
        canvas.drawCircle(cx, cy, radius * 0.14f, paint)
        bounds.set(cx + bodyWidth * 0.18f, cy - bodyHeight * 0.72f, cx + bodyWidth * 0.48f, cy - bodyHeight * 0.45f)
        paint.color = accentColor
        canvas.drawRoundRect(bounds, dp(4).toFloat(), dp(4).toFloat(), paint)
        paint.color = Color.rgb(39, 190, 130)
        canvas.drawCircle(cx + radius * 0.68f, cy - radius * 0.62f, dp(6).toFloat(), paint)
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
}

class RemoteCameraSearchView(context: android.content.Context, private val accentColor: Int) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private var phase = 0f
        private val animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 2600L
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener {
                phase = it.animatedValue as Float
                invalidate()
            }
        }

        fun startSearch() {
            if (animator.isPaused) animator.resume()
            else if (!animator.isStarted) animator.start()
        }
        fun stopSearch() { if (animator.isRunning) animator.pause() }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val cx = width / 2f
            val cy = height / 2f
            val scale = (minOf(width, height) / 150f).coerceAtLeast(0.5f)
            canvas.save()
            canvas.translate(cx, cy)
            canvas.scale(scale, scale)

            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 2.2f
            paint.color = Color.rgb(220, 234, 252)
            canvas.drawCircle(0f, 0f, 49f, paint)
            paint.color = accentColor
            paint.strokeWidth = 2.8f
            val sweep = 72f
            val start = phase * 360f
            canvas.drawArc(RectF(-49f, -49f, 49f, 49f), start, sweep, false, paint)
            canvas.drawArc(RectF(-37f, -37f, 37f, 37f), -start * 0.7f, 42f, false, paint)

            val travel = kotlin.math.sin(phase * Math.PI * 2.0).toFloat() * 15f
            canvas.translate(travel, 0f)
            paint.style = Paint.Style.FILL
            paint.color = Color.rgb(234, 243, 255)
            canvas.drawRoundRect(RectF(-23f, -16f, 18f, 16f), 7f, 7f, paint)
            paint.color = accentColor
            canvas.drawCircle(1f, 0f, 10f, paint)
            paint.color = Color.WHITE
            canvas.drawCircle(1f, 0f, 5f, paint)
            paint.color = accentColor
            canvas.drawRoundRect(RectF(18f, -10f, 27f, 10f), 3f, 3f, paint)
            paint.color = accentColor
            canvas.drawCircle(-13f, -11f, 2.5f, paint)

            // A soft scanning beam moves ahead of the camera as it searches.
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 1.5f
            paint.color = Color.argb(115, 57, 118, 193)
            val beamX = 33f + kotlin.math.sin(phase * Math.PI * 2.0).toFloat() * 10f
            canvas.drawLine(beamX, -27f, beamX + 9f, 27f, paint)
            canvas.restore()
        }

        override fun onDetachedFromWindow() {
            animator.cancel()
            super.onDetachedFromWindow()
        }
    }

    class DashboardVectorIcon(
        context: android.content.Context,
        kind: String,
        tint: Int
    ) : android.widget.ImageView(context) {
        init {
            val iconRes = when (kind) {
                "camera" -> R.drawable.ic_camera
                "screen" -> R.drawable.ic_screen
                "audio" -> R.drawable.ic_audio
                "music" -> R.drawable.ic_remote_music
                "gallery" -> R.drawable.ic_remote_gallery
                "media" -> R.drawable.ic_remote_media
                "device" -> R.drawable.ic_device
                "folder" -> R.drawable.ic_remote_folder
                "location" -> R.drawable.ic_location
                "chat" -> R.drawable.ic_chat
                "user" -> R.drawable.ic_user
                "clock" -> R.drawable.ic_clock
                "apps" -> R.drawable.ic_apps
                "car" -> R.drawable.ic_car
                "route" -> R.drawable.ic_route
                "info" -> R.drawable.ic_info
                "check" -> R.drawable.ic_check
                "power" -> R.drawable.ic_power
                "diagnostics" -> R.drawable.ic_remote_diagnostics
                "back" -> R.drawable.ic_back
                "home" -> R.drawable.ic_home
                "recent" -> R.drawable.ic_recent
                "more" -> R.drawable.ic_more
                "fullscreen" -> R.drawable.ic_fullscreen
                "switch" -> R.drawable.ic_switch
                "zoom" -> R.drawable.ic_zoom
                "play" -> R.drawable.ic_play
                "close" -> R.drawable.ic_close
                "logout" -> R.drawable.ic_logout
                "delete" -> R.drawable.ic_delete
                "settings" -> R.drawable.ic_settings
                "chevron" -> R.drawable.ic_chevron
                "plus" -> R.drawable.ic_plus
                "bell" -> R.drawable.ic_bell
                else -> 0
            }
            if (iconRes != 0) setImageResource(iconRes)
            setColorFilter(tint, android.graphics.PorterDuff.Mode.SRC_IN)
            scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
            contentDescription = kind
        }
    }

    class RemoteMediaSearchView(context: android.content.Context) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private var phase = 0f
        private val animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 2200L
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener {
                phase = it.animatedValue as Float
                invalidate()
            }
        }

        fun startSearch() {
            if (animator.isPaused) animator.resume()
            else if (!animator.isStarted) animator.start()
        }

        fun stopSearch() {
            if (animator.isRunning) animator.pause()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val cx = width / 2f
            val cy = height / 2f
            val scale = (minOf(width, height) / 190f).coerceAtLeast(0.5f)
            val cycle = phase.coerceIn(0f, 1f)
            val sweepStart = cycle * 360f
            val scan = kotlin.math.sin(cycle * Math.PI * 2.0).toFloat()
            val pulse = ((scan + 1f) / 2f)
            canvas.save()
            canvas.translate(cx, cy)
            canvas.scale(scale, scale)

            paint.style = Paint.Style.STROKE
            paint.strokeCap = Paint.Cap.ROUND
            paint.strokeWidth = 2.5f
            paint.color = Color.rgb(234, 243, 255)
            canvas.drawCircle(0f, 0f, 58f, paint)

            // Both arcs complete an exact 360-degree cycle, so their
            // positions at the animator repeat boundary are identical.
            paint.color = Color.rgb(57, 118, 193)
            canvas.drawArc(RectF(-58f, -58f, 58f, 58f), sweepStart, 82f, false, paint)
            paint.color = Color.rgb(73, 177, 184)
            paint.strokeWidth = 2.2f
            canvas.drawArc(RectF(-43f, -43f, 43f, 43f), -sweepStart, 46f, false, paint)

            paint.color = Color.argb(75, 57, 118, 193)
            paint.strokeWidth = 1.5f
            canvas.drawLine(-34f, scan * 30f, 34f, -scan * 30f, paint)

            paint.style = Paint.Style.FILL
            paint.color = Color.rgb(234, 243, 255)
            canvas.drawRoundRect(RectF(-23f, -20f, 24f, 19f), 5f, 5f, paint)
            paint.color = Color.rgb(57, 118, 193)
            canvas.drawCircle(0f, 0f, 11f, paint)
            paint.color = Color.WHITE
            canvas.drawCircle(0f, 0f, 5f, paint)
            paint.color = Color.rgb(73, 177, 184)
            canvas.drawRoundRect(RectF(18f, 14f, 28f, 24f), 3f, 3f, paint)

            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 7f
            paint.color = Color.rgb(57, 118, 193)
            canvas.drawLine(36f, 36f, 61f, 61f, paint)

            // Small pastel accents add depth without changing the illustration layout.
            paint.style = Paint.Style.FILL
            paint.color = Color.argb((150 + pulse * 80f).toInt(), 76, 176, 132)
            canvas.drawCircle(-43f + scan * 8f, 34f, 4f, paint)
            paint.color = Color.argb((115 + pulse * 85f).toInt(), 153, 126, 210)
            canvas.drawCircle(43f, -34f - scan * 3f, 3f, paint)
            canvas.restore()
        }

        override fun onDetachedFromWindow() {
            animator.cancel()
            super.onDetachedFromWindow()
        }
    }

    class RemoteAudioSearchView(context: android.content.Context) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private var phase = 0f
        private val animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 2400L
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener {
                phase = it.animatedValue as Float
                invalidate()
            }
        }

        fun startSearch() {
            if (animator.isPaused) animator.resume()
            else if (!animator.isStarted) animator.start()
        }

        fun stopSearch() {
            if (animator.isRunning) animator.pause()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val cx = width / 2f
            val cy = height / 2f
            val scale = (minOf(width, height) / 184f).coerceAtLeast(0.5f)
            val pulse = (kotlin.math.sin(phase * Math.PI * 2.0).toFloat() + 1f) / 2f
            canvas.save()
            canvas.translate(cx, cy)
            canvas.scale(scale, scale)

            paint.style = Paint.Style.STROKE
            paint.strokeCap = Paint.Cap.ROUND
            paint.strokeWidth = 2.4f
            paint.color = Color.rgb(220, 241, 228)
            canvas.drawCircle(0f, 0f, 66f, paint)
            paint.color = Color.argb((90 + pulse * 90).toInt(), 91, 170, 119)
            canvas.drawArc(RectF(-66f, -66f, 66f, 66f), phase * 360f, 78f, false, paint)
            paint.strokeWidth = 1.8f
            paint.color = Color.argb(90, 91, 170, 119)
            val innerRadius = 48f + pulse * 5f
            canvas.drawCircle(0f, 0f, innerRadius, paint)

            // Headband and ear cups.
            paint.strokeWidth = 10f
            paint.color = Color.rgb(83, 151, 105)
            canvas.drawArc(RectF(-34f, -40f, 34f, 40f), 180f, 180f, false, paint)
            paint.style = Paint.Style.FILL
            paint.color = Color.rgb(83, 151, 105)
            canvas.drawRoundRect(RectF(-42f, -7f, -25f, 35f), 8f, 8f, paint)
            canvas.drawRoundRect(RectF(25f, -7f, 42f, 35f), 8f, 8f, paint)
            paint.color = Color.rgb(215, 239, 222)
            canvas.drawRoundRect(RectF(-37f, 0f, -30f, 28f), 4f, 4f, paint)
            canvas.drawRoundRect(RectF(30f, 0f, 37f, 28f), 4f, 4f, paint)

            // Soft sound waves breathe around the headset while connecting.
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 3f
            paint.color = Color.argb((90 + pulse * 110).toInt(), 72, 160, 101)
            canvas.drawArc(RectF(-57f, -25f, -37f, 25f), -65f, 130f, false, paint)
            canvas.drawArc(RectF(37f, -25f, 57f, 25f), -115f, 130f, false, paint)
            paint.style = Paint.Style.FILL
            paint.color = Color.rgb(76, 160, 103)
            canvas.drawCircle(-51f, -34f - pulse * 4f, 3f, paint)
            canvas.drawCircle(51f, 34f + pulse * 4f, 3f, paint)
            canvas.restore()
        }

        override fun onDetachedFromWindow() {
            animator.cancel()
            super.onDetachedFromWindow()
        }
    }

    class RemoteMediaVisualizerView(context: android.content.Context, accentColor: Int) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accentColor
            style = Paint.Style.FILL
        }
        private var phase = 0f
        private var animator: ValueAnimator? = null
        private var animationRequested = false

        override fun onAttachedToWindow() {
            super.onAttachedToWindow()
            if (animationRequested) startAnimatorIfNeeded()
        }

        override fun onDetachedFromWindow() {
            animator?.cancel()
            animator = null
            super.onDetachedFromWindow()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val density = resources.displayMetrics.density
            val count = 5
            val barWidth = 4f * density
            val gap = 5f * density
            val total = count * barWidth + (count - 1) * gap
            val start = (width - total) / 2f
            val centerY = height / 2f
            for (i in 0 until count) {
                val wave = kotlin.math.abs(kotlin.math.sin(phase + i * 0.8)).toFloat()
                val barHeight = (7f + wave * 18f) * density
                val left = start + i * (barWidth + gap)
                val top = centerY - barHeight / 2f
                canvas.drawRoundRect(left, top, left + barWidth, top + barHeight, barWidth / 2f, barWidth / 2f, paint)
            }
        }

        private fun startAnimatorIfNeeded() {
            if (!animationRequested || !isAttachedToWindow || animator != null) return
            animator = ValueAnimator.ofFloat(0f, (Math.PI * 2).toFloat()).apply {
                duration = 850L
                repeatCount = ValueAnimator.INFINITE
                addUpdateListener {
                    phase = it.animatedValue as Float
                    invalidate()
                }
                start()
            }
        }

        fun startAnimating() {
            animationRequested = true
            startAnimatorIfNeeded()
        }

        fun stopAnimating() {
            animationRequested = false
            animator?.cancel()
            animator = null
            phase = 0f
            invalidate()
        }
    }
