package com.promagh.parent

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable

/** Ikon garis seragam untuk halaman live, digambar pada kanvas 24 x 24. */
internal class LiveIcon(private val name: String) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.STROKE
        strokeWidth = 2f
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    override fun draw(canvas: Canvas) {
        val size = minOf(bounds.width(), bounds.height()).toFloat()
        canvas.save()
        canvas.translate(bounds.exactCenterX() - size / 2f, bounds.exactCenterY() - size / 2f)
        canvas.scale(size / 24f, size / 24f)
        fun line(vararg p: Float) {
            val path = Path()
            path.moveTo(p[0], p[1])
            for (i in 2 until p.size step 2) path.lineTo(p[i], p[i + 1])
            canvas.drawPath(path, paint)
        }
        when (name) {
            "close" -> {
                line(6f, 6f, 18f, 18f)
                line(18f, 6f, 6f, 18f)
            }
            "switch" -> {
                canvas.drawArc(4f, 4f, 20f, 20f, 200f, 130f, false, paint)
                canvas.drawArc(4f, 4f, 20f, 20f, 20f, 130f, false, paint)
                line(19.5f, 3.5f, 19f, 8f, 14.5f, 7.5f)
                line(4.5f, 20.5f, 5f, 16f, 9.5f, 16.5f)
            }
            "full" -> {
                line(4f, 9f, 4f, 4f, 9f, 4f)
                line(15f, 4f, 20f, 4f, 20f, 9f)
                line(20f, 15f, 20f, 20f, 15f, 20f)
                line(9f, 20f, 4f, 20f, 4f, 15f)
            }
            "more" -> {
                // Ikon pengaturan bergaya slider.
                line(4f, 7f, 12f, 7f)
                line(18f, 7f, 20f, 7f)
                canvas.drawCircle(15f, 7f, 2.5f, paint)
                line(4f, 17f, 6f, 17f)
                line(12f, 17f, 20f, 17f)
                canvas.drawCircle(9f, 17f, 2.5f, paint)
            }
            "audio_on", "audio_off" -> {
                line(3f, 9f, 7f, 9f, 12f, 5f, 12f, 19f, 7f, 15f, 3f, 15f, 3f, 9f)
                if (name == "audio_on") {
                    canvas.drawArc(10f, 8f, 18f, 16f, -55f, 110f, false, paint)
                    canvas.drawArc(7f, 5f, 21f, 19f, -55f, 110f, false, paint)
                } else {
                    line(16f, 9.5f, 21f, 14.5f)
                    line(21f, 9.5f, 16f, 14.5f)
                }
            }
            "flash_on", "flash_off" -> {
                line(13f, 3f, 6f, 13f, 11f, 13f, 10f, 21f, 18f, 10f, 13f, 10f, 13f, 3f)
                if (name == "flash_off") line(4f, 4f, 20f, 20f)
            }
        }
        canvas.restore()
    }

    override fun setAlpha(alpha: Int) {
        paint.alpha = alpha
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        paint.colorFilter = colorFilter
        invalidateSelf()
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
