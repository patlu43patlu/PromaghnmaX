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
    private var frontCamera = false
    private var enabled = false
    private lateinit var bar: LinearLayout
    private lateinit var zoomValue: TextView
    private var audioIcon: ImageView? = null
    private var flashIcon: ImageView? = null
    private var audioLabel: TextView? = null
    private var flashLabel: TextView? = null
    private var switchCameraIcon: ImageView? = null
    private var zoomPopup: PopupWindow? = null
    private var morePopup: PopupWindow? = null

    fun create(): LinearLayout {
        bar = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(5), dp(5), dp(5), dp(5))
            setBackgroundColor(Color.BLACK)
        }
        addIcon(Kind.CLOSE, "Keluar dari sesi") { onClose() }
        val zoomGroup = FrameLayout(activity).apply {
            contentDescription = "Zoom"
            setOnClickListener { showZoom(this) }
        }
        val zoomIcon = ImageView(activity).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            setPadding(dp(9), dp(9), dp(9), dp(9))
            setImageResource(iconRes(Kind.ZOOM))
        }
        zoomGroup.addView(zoomIcon, FrameLayout.LayoutParams(dp(48), dp(48), Gravity.CENTER))
        zoomValue = TextView(activity).apply {
            textSize = 9f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            includeFontPadding = false
            text = ""
            translationX = -dp(3).toFloat()
            translationY = -dp(3).toFloat()
            isClickable = false
            isFocusable = false
        }
        zoomGroup.addView(
            zoomValue,
            FrameLayout.LayoutParams(dp(24), dp(18), Gravity.CENTER)
        )
        zoomIcon.background = circle(IDLE)
        bar.addView(cell(zoomGroup), lp(0, dp(56), 1f))
        addIcon(Kind.SWITCH, "Ganti kamera") {
            frontCamera = !frontCamera
            refreshMore()
            updateSwitchCameraIcon()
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
        if (::zoomValue.isInitialized) zoomValue.text = if (value == "1.0") "" else "${value}x"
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
            setImageResource(iconRes(if (audioOn) Kind.AUDIO_ON else Kind.AUDIO_OFF))
            background = circle(if (audioOn) ACTIVE else IDLE)
            contentDescription = if (audioOn) "Matikan audio" else "Nyalakan audio"
        }
        audioLabel?.text = if (audioOn) "Audio nyala" else "Audio mati"
        flashIcon?.apply {
            setImageResource(iconRes(if (flashOn && !frontCamera) Kind.FLASH_ON else Kind.FLASH_OFF))
            background = circle(if (flashOn && !frontCamera) ACTIVE else IDLE)
            contentDescription = if (flashOn) "Matikan flash" else "Nyalakan flash"
            alpha = if (frontCamera) 0.3f else 1f
            isEnabled = !frontCamera
        }
        flashLabel?.text = when {
            frontCamera -> "Tidak ada"
            flashOn -> "Flash nyala"
            else -> "Flash mati"
        }
    }

    private fun iconView(kind: Kind): ImageView = ImageView(activity).apply {
        scaleType = ImageView.ScaleType.FIT_CENTER
        setPadding(dp(9), dp(9), dp(9), dp(9))
        setImageResource(iconRes(kind))
    }

    private fun iconRes(kind: Kind): Int = when (kind) {
        Kind.CLOSE -> R.drawable.ic_cam_close
        Kind.ZOOM -> R.drawable.ic_cam_zoom
        Kind.SWITCH -> R.drawable.ic_cam_switch
        Kind.FULL -> R.drawable.ic_cam_fullscreen
        Kind.MORE -> R.drawable.ic_cam_more
        Kind.AUDIO_ON -> R.drawable.ic_cam_audio_on
        Kind.AUDIO_OFF -> R.drawable.ic_cam_audio_off
        Kind.FLASH_ON -> R.drawable.ic_cam_flash_on
        Kind.FLASH_OFF -> R.drawable.ic_cam_flash_off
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
        val panel = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), dp(8), dp(8), dp(8))
            background = rounded(Color.rgb(32, 34, 40), 18)
        }
        listOf("1.0", "1.5", "2.0", "3.0").forEach { value ->
            panel.addView(TextView(activity).apply {
                text = "Zoom $value×"
                textSize = 15f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(Color.WHITE)
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(16), 0, dp(16), 0)
                if (value == zoom) background = rounded(ACTIVE, 12)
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
        }
        zoomPopup?.let { showAbove(it, panel, anchor) }
    }

    private fun showMore(anchor: View) {
        if (!enabled) return
        morePopup?.dismiss()
        val panel = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(10), dp(8), dp(10))
            background = rounded(Color.rgb(32, 34, 40), 18)
        }
        val audio = iconView(Kind.AUDIO_OFF).apply {
            setOnClickListener { if (enabled) onAudioToggle(!audioOn) }
        }
        val flash = iconView(Kind.FLASH_OFF).apply {
            setOnClickListener { if (enabled && !frontCamera) onFlashToggle(!flashOn) }
        }
        audioIcon = audio
        flashIcon = flash
        audioLabel = label()
        flashLabel = label()
        panel.addView(option(audio, audioLabel!!), lp(dp(92), -2))
        panel.addView(option(flash, flashLabel!!), lp(dp(92), -2))
        refreshMore()
        morePopup = PopupWindow(panel, -2, -2, true).apply {
            isOutsideTouchable = true
            setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))
        }
        morePopup?.let { showAbove(it, panel, anchor) }
    }

    private fun updateSwitchCameraIcon() {
        switchCameraIcon?.setImageResource(
            if (frontCamera) R.drawable.ic_cam_switch_front
            else R.drawable.ic_cam_switch
        )
    }

    private fun setTreeEnabled(view: View, value: Boolean) {
        view.isEnabled = value
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) setTreeEnabled(view.getChildAt(i), value)
        }
    }

    private fun cell(view: View) = FrameLayout(activity).apply {
        val size = dp(48)
        addView(view, FrameLayout.LayoutParams(size, size, Gravity.CENTER))
    }

    private fun label() = TextView(activity).apply {
        textSize = 11f
        setTextColor(Color.WHITE)
        gravity = Gravity.CENTER
        setPadding(0, dp(4), 0, 0)
    }

    private fun option(icon: ImageView, text: TextView) = LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        addView(icon, lp(dp(52), dp(52)))
        addView(text, lp(-1, -2))
    }

    private fun circle(color: Int) = android.graphics.drawable.GradientDrawable().apply {
        shape = android.graphics.drawable.GradientDrawable.OVAL
        setColor(color)
    }

    private fun rounded(color: Int, radius: Int) = android.graphics.drawable.GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radius).toFloat()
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
        val IDLE = Color.rgb(42, 48, 58)
        val ACTIVE = Color.rgb(65, 105, 225)
    }

    private enum class Kind {
        CLOSE, ZOOM, SWITCH, FULL, MORE, AUDIO_ON, AUDIO_OFF, FLASH_ON, FLASH_OFF
    }
}
