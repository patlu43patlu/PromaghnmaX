package com.promagh.parent

import android.app.Activity
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.TextView

/** Vector-only controls. Agora session logic stays in the Activity. */
class LiveCameraControls(
    private val activity: Activity,
    private val onClose: () -> Unit,
    private val onZoomSelected: (String) -> Unit,
    private val onSwitchCamera: () -> Unit,
    private val onFullscreen: () -> Unit,
    private val onAudioToggle: (Boolean) -> Unit,
    private val onFlashToggle: (Boolean) -> Unit
) {
    private var zoom = "1.0"
    private var audioOn = false
    private var flashOn = false
    private var frontCamera = false
    private var enabled = false
    private lateinit var bar: LinearLayout
    private lateinit var zoomValue: TextView
    private var audioIcon: VectorIcon? = null
    private var flashIcon: VectorIcon? = null
    private var zoomPopup: PopupWindow? = null
    private var morePopup: PopupWindow? = null

    fun create(): LinearLayout {
        bar = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(5), dp(5), dp(5), dp(5))
            setBackgroundColor(Color.BLACK)
        }
        addIcon(Kind.CLOSE, "Tutup") { onClose() }
        val zoomGroup = LinearLayout(activity).apply { gravity = Gravity.CENTER }
        val zoomIcon = VectorIcon(activity, Kind.ZOOM).apply {
            contentDescription = "Zoom"
            setOnClickListener { showZoom(this) }
        }
        zoomGroup.addView(zoomIcon, lp(dp(38), dp(48)))
        zoomValue = TextView(activity).apply {
            text = "1.0×"
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setOnClickListener { showZoom(zoomIcon) }
        }
        zoomGroup.addView(zoomValue, lp(-2, dp(48)))
        bar.addView(zoomGroup, lp(0, dp(48), 1f))
        addIcon(Kind.SWITCH, "Ganti kamera") {
            frontCamera = !frontCamera
            updateFlash()
            onSwitchCamera()
        }
        addIcon(Kind.FULL, "Layar penuh") { onFullscreen() }
        addIcon(Kind.MORE, "Kontrol lainnya") { showMore(it) }
        setEnabled(false)
        return bar
    }

    fun setEnabled(value: Boolean) {
        enabled = value
        if (::bar.isInitialized) {
            setTreeEnabled(bar, value)
            if (bar.childCount > 0) bar.getChildAt(0).isEnabled = true
        }
    }

    fun setZoom(value: String) {
        zoom = value
        if (::zoomValue.isInitialized) zoomValue.text = "${value}×"
    }

    fun setAudioEnabled(value: Boolean) {
        audioOn = value
        audioIcon?.setKind(if (value) Kind.AUDIO_ON else Kind.AUDIO_OFF)
    }

    fun setFlashEnabled(value: Boolean) {
        flashOn = value
        flashIcon?.setKind(if (value) Kind.FLASH_ON else Kind.FLASH_OFF)
    }

    private fun addIcon(kind: Kind, description: String, action: (View) -> Unit) {
        val icon = VectorIcon(activity, kind).apply {
            contentDescription = description
            setOnClickListener { if (enabled || kind == Kind.CLOSE) action(this) }
        }
        bar.addView(icon, lp(0, dp(48), 1f))
    }

    private fun showZoom(anchor: View) {
        if (!enabled) return
        zoomPopup?.dismiss()
        val panel = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), dp(6), dp(8), dp(6))
            setBackgroundColor(Color.rgb(30, 30, 30))
        }
        listOf("1.0", "1.5", "2.0", "3.0").forEach { value ->
            panel.addView(TextView(activity).apply {
                text = (if (value == zoom) "✓  " else "    ") + value + "×"
                textSize = 15f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(Color.WHITE)
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(16), 0, dp(16), 0)
                setOnClickListener {
                    setZoom(value)
                    zoomPopup?.dismiss()
                    onZoomSelected(value)
                }
            }, lp(dp(124), dp(44)))
        }
        zoomPopup = PopupWindow(panel, -2, -2, true).apply {
            isOutsideTouchable = true
            setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))
            showAsDropDown(anchor, 0, -dp(4), Gravity.CENTER)
        }
    }

    private fun showMore(anchor: View) {
        if (!enabled) return
        morePopup?.dismiss()
        val panel = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(6), dp(8), dp(6))
            setBackgroundColor(Color.rgb(25, 25, 25))
        }
        audioIcon = VectorIcon(activity, if (audioOn) Kind.AUDIO_ON else Kind.AUDIO_OFF).apply {
            contentDescription = if (audioOn) "Audio aktif" else "Audio nonaktif"
            setOnClickListener { if (enabled) onAudioToggle(!audioOn) }
        }
        flashIcon = VectorIcon(activity, if (flashOn) Kind.FLASH_ON else Kind.FLASH_OFF).apply {
            contentDescription = if (flashOn) "Flash aktif" else "Flash nonaktif"
            alpha = if (frontCamera) 0.25f else 1f
            isEnabled = !frontCamera
            setOnClickListener { if (enabled && !frontCamera) onFlashToggle(!flashOn) }
        }
        panel.addView(audioIcon, lp(dp(58), dp(54)))
        panel.addView(flashIcon, lp(dp(58), dp(54)))
        morePopup = PopupWindow(panel, -2, -2, true).apply {
            isOutsideTouchable = true
            setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))
            showAsDropDown(anchor, -dp(64), -dp(4), Gravity.END)
        }
    }

    private fun updateFlash() {
        flashIcon?.apply {
            alpha = if (frontCamera) 0.25f else 1f
            isEnabled = !frontCamera
        }
    }

    private fun setTreeEnabled(view: View, value: Boolean) {
        view.isEnabled = value
        if (view is ViewGroup) for (i in 0 until view.childCount) setTreeEnabled(view.getChildAt(i), value)
    }

    private fun lp(w: Int, h: Int, weight: Float = 0f) = LinearLayout.LayoutParams(w, h, weight)
    private fun dp(v: Int) = (v * activity.resources.displayMetrics.density).toInt()

    private enum class Kind { CLOSE, ZOOM, SWITCH, FULL, MORE, AUDIO_ON, AUDIO_OFF, FLASH_ON, FLASH_OFF }

    private class VectorIcon(activity: Activity, private var kind: Kind) : View(activity) {
        private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE; style = Paint.Style.STROKE; strokeWidth = 3.4f
            strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
        }
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.FILL }
        fun setKind(value: Kind) { kind = value; invalidate() }

        override fun onDraw(c: Canvas) {
            super.onDraw(c)
            val side = minOf(width, height) * 0.46f
            c.save()
            c.translate(width / 2f - side / 2f, height / 2f - side / 2f)
            c.scale(side / 48f, side / 48f)
            when (kind) {
                Kind.CLOSE -> { c.drawLine(14f,14f,34f,34f,stroke); c.drawLine(34f,14f,14f,34f,stroke) }
                Kind.ZOOM -> {
                    c.drawCircle(20f,20f,12f,stroke); c.drawLine(29f,29f,41f,41f,stroke)
                    c.drawLine(14f,20f,26f,20f,stroke); c.drawLine(20f,14f,20f,26f,stroke)
                }
                Kind.SWITCH -> {
                    c.drawCircle(24f,24f,19f,stroke)
                    c.drawCircle(24f,24f,12f,stroke)
                    c.drawCircle(24f,24f,5f,stroke)
                    c.drawLine(24f,5f,24f,9f,stroke)
                    c.drawLine(43f,24f,39f,24f,stroke)
                    c.drawLine(24f,43f,24f,39f,stroke)
                    c.drawLine(5f,24f,9f,24f,stroke)
                }
                Kind.FULL -> {
                    c.drawLine(8f,18f,8f,8f,stroke); c.drawLine(8f,8f,18f,8f,stroke)
                    c.drawLine(30f,8f,40f,8f,stroke); c.drawLine(40f,8f,40f,18f,stroke)
                    c.drawLine(8f,30f,8f,40f,stroke); c.drawLine(8f,40f,18f,40f,stroke)
                    c.drawLine(30f,40f,40f,40f,stroke); c.drawLine(40f,40f,40f,30f,stroke)
                }
                Kind.MORE -> { c.drawCircle(24f,10f,3.5f,fill); c.drawCircle(24f,24f,3.5f,fill); c.drawCircle(24f,38f,3.5f,fill) }
                Kind.AUDIO_ON, Kind.AUDIO_OFF -> {
                    val p = Path().apply {
                        moveTo(6f,18f); lineTo(15f,18f); lineTo(27f,8f)
                        quadTo(30f,6f,30f,10f); lineTo(30f,38f)
                        quadTo(30f,42f,27f,40f); lineTo(15f,30f)
                        lineTo(6f,30f); quadTo(4f,30f,4f,28f); lineTo(4f,20f)
                        quadTo(4f,18f,6f,18f); close()
                    }
                    c.drawPath(p,fill)
                    if (kind == Kind.AUDIO_ON) {
                        c.drawArc(RectF(25f,11f,43f,37f),-58f,116f,false,stroke)
                        c.drawArc(RectF(23f,4f,49f,44f),-58f,116f,false,stroke)
                    } else {
                        c.drawLine(12f,7f,42f,41f,stroke)
                    }
                }
                Kind.FLASH_ON, Kind.FLASH_OFF -> {
                    // Modern flashlight: horizontal head band, tapered neck and rounded handle.
                    c.drawLine(14f,5f,11f,9f,stroke)
                    c.drawLine(24f,3f,24f,8f,stroke)
                    c.drawLine(34f,5f,37f,9f,stroke)
                    c.drawRoundRect(RectF(7f,12f,41f,20f),3f,3f,fill)
                    val beam = Path().apply {
                        moveTo(9f,20f); lineTo(39f,20f); lineTo(33f,29f)
                        lineTo(29f,33f); lineTo(29f,42f)
                        quadTo(29f,45f,26f,45f); lineTo(22f,45f)
                        quadTo(19f,45f,19f,42f); lineTo(19f,33f)
                        lineTo(15f,29f); close()
                    }
                    c.drawPath(beam,fill)
                    c.drawRoundRect(RectF(22f,34f,26f,40f),2f,2f,android.graphics.Paint(fill).apply { color = Color.BLACK })
                    if (kind == Kind.FLASH_OFF) c.drawLine(8f,8f,40f,40f,stroke)
                }
            }
            c.restore()
        }
    }
}
