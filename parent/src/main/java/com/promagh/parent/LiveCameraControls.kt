package com.promagh.parent

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.view.Gravity
import android.widget.FrameLayout
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.TextView

/** Native Android VectorDrawable controls. Agora session logic stays in the Activity. */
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
    private var frontCamera = true
    private var enabled = false
    private lateinit var bar: LinearLayout
    private lateinit var zoomValue: TextView
    private var audioIcon: ImageView? = null
    private var flashIcon: ImageView? = null
    private var switchCameraIcon: ImageView? = null
    private var zoomPopup: PopupWindow? = null
    private var morePopup: PopupWindow? = null

    fun create(): LinearLayout {
        bar = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(6), dp(6), dp(6), dp(6))
            background = LiveStyle.surface(activity, 36)
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply {
                setMargins(dp(14), dp(8), dp(14), dp(12))
            }
        }
        addIcon(Kind.CLOSE, "Keluar dari sesi") { onClose() }
        zoomValue = TextView(activity).apply {
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            includeFontPadding = false
            contentDescription = "Zoom"
            background = circle(IDLE)
            setOnClickListener { showZoom(this) }
        }
        setZoom(zoom)
        bar.addView(cell(zoomValue), lp(0, dp(56), 1f))
        addIcon(Kind.SWITCH, "Ganti kamera") {
            frontCamera = !frontCamera
            refreshMore()
            updateSwitchCameraIcon()
            onSwitchCamera()
        }
        addIcon(Kind.FULL, "Layar penuh") { onFullscreen() }
        addIcon(Kind.MORE, "Kontrol lainnya") { showMore(it) }
        updateSwitchCameraIcon()
        setEnabled(false)
        return bar
    }

    fun setEnabled(value: Boolean) {
        enabled = value
        if (::bar.isInitialized) {
            setTreeEnabled(bar, value)
            for (i in 0 until bar.childCount) {
                bar.getChildAt(i).alpha = if (value || i == 0) 1f else 0.35f
            }
            if (bar.childCount > 0) setTreeEnabled(bar.getChildAt(0), true)
        }
        if (!value) {
            zoomPopup?.dismiss()
            morePopup?.dismiss()
        }
    }

    fun setZoom(value: String) {
        zoom = value
        if (::zoomValue.isInitialized) zoomValue.text = value.removeSuffix(".0") + "×"
    }

    fun setAudioEnabled(value: Boolean) {
        audioOn = value
        refreshMore()
    }

    fun setFlashEnabled(value: Boolean) {
        flashOn = value
        refreshMore()
    }

    private fun refreshMore() {
        audioIcon?.apply {
            setImageDrawable(LiveIcon(if (audioOn) "audio_on" else "audio_off"))
            background = circle(if (audioOn) ACTIVE else IDLE)
            contentDescription = if (audioOn) "Matikan audio" else "Nyalakan audio"
        }
        flashIcon?.apply {
            setImageDrawable(LiveIcon(if (flashOn && !frontCamera) "flash_on" else "flash_off"))
            background = circle(if (flashOn && !frontCamera) ACTIVE else IDLE)
            contentDescription = if (flashOn) "Matikan flash" else "Nyalakan flash"
            alpha = if (frontCamera) 0.3f else 1f
            isEnabled = !frontCamera
        }
    }

    private fun iconView(kind: Kind): ImageView = ImageView(activity).apply {
        scaleType = ImageView.ScaleType.FIT_CENTER
        setPadding(dp(8), dp(8), dp(8), dp(8))
        setImageDrawable(LiveIcon(kind.name.lowercase()))
    }

    private fun addIcon(kind: Kind, description: String, action: (View) -> Unit) {
        val icon = iconView(kind).apply {
            contentDescription = description
            setOnClickListener { if (enabled || kind == Kind.CLOSE) action(this) }
        }
        if (kind == Kind.SWITCH) switchCameraIcon = icon
        icon.background = circle(if (kind == Kind.CLOSE) Color.rgb(198, 40, 40) else IDLE)
        bar.addView(cell(icon), lp(0, dp(56), 1f))
    }

    private fun showZoom(anchor: View) {
        if (!enabled) return
        zoomPopup?.dismiss()
        val panel = LiveStyle.column(activity)
        // Seperti slider volume: nilai terbesar di atas.
        listOf("3.0" to "3×", "2.0" to "2×", "1.5" to "1.5×", "1.0" to "1×").forEach { (value, text) ->
            panel.addView(LiveStyle.choice(activity, text, value == zoom) {
                setZoom(value)
                zoomPopup?.dismiss()
                onZoomSelected(value)
            }, LiveStyle.choiceParams(activity))
        }
        zoomPopup = LiveStyle.popup(panel).also { showAbove(it, panel, anchor) }
    }

    private fun showMore(anchor: View) {
        if (!enabled) return
        morePopup?.dismiss()
        val panel = LiveStyle.column(activity)
        val audio = iconView(Kind.AUDIO_OFF).apply {
            setOnClickListener { if (enabled) onAudioToggle(!audioOn) }
        }
        val flash = iconView(Kind.FLASH_OFF).apply {
            setOnClickListener { if (enabled && !frontCamera) onFlashToggle(!flashOn) }
        }
        audioIcon = audio
        flashIcon = flash
        // Audio di atas, flash di bawahnya.
        panel.addView(audio, lp(dp(40), dp(40)))
        panel.addView(flash, lp(dp(40), dp(40)).apply { topMargin = dp(6) })
        refreshMore()
        morePopup = LiveStyle.popup(panel).also { showAbove(it, panel, anchor) }
    }

    private fun updateSwitchCameraIcon() {
        // Latar biru menandakan kamera depan sedang dipakai.
        switchCameraIcon?.background = circle(if (frontCamera) ACTIVE else IDLE)
    }

    private fun setTreeEnabled(view: View, value: Boolean) {
        view.isEnabled = value
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) setTreeEnabled(view.getChildAt(i), value)
        }
    }

    private fun cell(view: View) = FrameLayout(activity).apply {
        val size = dp(40)
        addView(view, FrameLayout.LayoutParams(size, size, Gravity.CENTER))
    }

    private fun circle(color: Int) = android.graphics.drawable.GradientDrawable().apply {
        shape = android.graphics.drawable.GradientDrawable.OVAL
        setColor(color)
    }

    /** Popup muncul tepat di atas tombol, dan tidak keluar dari layar. */
    private fun showAbove(popup: PopupWindow, panel: View, anchor: View) {
        panel.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED)
        val location = IntArray(2)
        anchor.getLocationInWindow(location)
        val maxX = activity.window.decorView.width - panel.measuredWidth - dp(8)
        val x = (location[0] + anchor.width / 2 - panel.measuredWidth / 2)
            .coerceIn(dp(8), maxOf(dp(8), maxX))
        val y = location[1] - panel.measuredHeight - dp(8)
        popup.showAtLocation(anchor, Gravity.NO_GRAVITY, x, y)
    }

    private fun lp(w: Int, h: Int, weight: Float = 0f) = LinearLayout.LayoutParams(w, h, weight)
    private fun dp(v: Int) = (v * activity.resources.displayMetrics.density).toInt()

    private companion object {
        val IDLE = LiveStyle.IDLE
        val ACTIVE = LiveStyle.ACTIVE
    }

    private enum class Kind {
        CLOSE, SWITCH, FULL, MORE, AUDIO_ON, AUDIO_OFF, FLASH_ON, FLASH_OFF
    }
}
