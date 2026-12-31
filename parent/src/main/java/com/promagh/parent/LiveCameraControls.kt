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
            text = "+"
            translationX = -dp(3).toFloat()
            translationY = -dp(3).toFloat()
            isClickable = false
            isFocusable = false
        }
        zoomGroup.addView(
            zoomValue,
            FrameLayout.LayoutParams(dp(24), dp(18), Gravity.CENTER)
        )
        bar.addView(zoomGroup, lp(0, dp(48), 1f))
        addIcon(Kind.SWITCH, "Ganti kamera") {
            frontCamera = !frontCamera
            updateFlash()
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
            if (bar.childCount > 0) bar.getChildAt(0).isEnabled = true
        }
    }

    fun setZoom(value: String) {
        zoom = value
        if (::zoomValue.isInitialized) zoomValue.text = if (value == "1.0") "+" else "${value}x"
    }

    fun setAudioEnabled(value: Boolean) {
        audioOn = value
        audioIcon?.setImageResource(iconRes(if (value) Kind.AUDIO_ON else Kind.AUDIO_OFF))
    }

    fun setFlashEnabled(value: Boolean) {
        flashOn = value
        flashIcon?.setImageResource(iconRes(if (value) Kind.FLASH_ON else Kind.FLASH_OFF))
    }

    private fun iconView(kind: Kind): ImageView = ImageView(activity).apply {
        scaleType = ImageView.ScaleType.FIT_CENTER
        setPadding(dp(9), dp(9), dp(9), dp(9))
        setImageResource(iconRes(kind))
    }

    private fun iconRes(kind: Kind): Int = when (kind) {
        Kind.CLOSE -> R.drawable.ic_live_camera_close
        Kind.ZOOM -> R.drawable.ic_live_camera_zoom
        Kind.SWITCH -> R.drawable.ic_live_camera_switch
        Kind.FULL -> R.drawable.ic_live_camera_fullscreen
        Kind.MORE -> R.drawable.ic_live_camera_more
        Kind.AUDIO_ON -> R.drawable.ic_live_camera_audio_on
        Kind.AUDIO_OFF -> R.drawable.ic_live_camera_audio_off
        Kind.FLASH_ON -> R.drawable.ic_live_camera_flash_on
        Kind.FLASH_OFF -> R.drawable.ic_live_camera_flash_off
    }

    private fun addIcon(kind: Kind, description: String, action: (View) -> Unit) {
        val icon = iconView(kind).apply {
            contentDescription = description
            setOnClickListener { if (enabled || kind == Kind.CLOSE) action(this) }
        }
        if (kind == Kind.SWITCH) switchCameraIcon = icon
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
        audioIcon = iconView(if (audioOn) Kind.AUDIO_ON else Kind.AUDIO_OFF).apply {
            contentDescription = if (audioOn) "Audio aktif" else "Audio nonaktif"
            setOnClickListener { if (enabled) onAudioToggle(!audioOn) }
        }
        flashIcon = iconView(if (flashOn) Kind.FLASH_ON else Kind.FLASH_OFF).apply {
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

    private fun updateSwitchCameraIcon() {
        switchCameraIcon?.setImageResource(
            if (frontCamera) R.drawable.ic_live_camera_switch_front
            else R.drawable.ic_live_camera_switch
        )
    }

    private fun updateFlash() {
        flashIcon?.apply {
            alpha = if (frontCamera) 0.25f else 1f
            isEnabled = !frontCamera
        }
    }

    private fun setTreeEnabled(view: View, value: Boolean) {
        view.isEnabled = value
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) setTreeEnabled(view.getChildAt(i), value)
        }
    }

    private fun lp(w: Int, h: Int, weight: Float = 0f) = LinearLayout.LayoutParams(w, h, weight)
    private fun dp(v: Int) = (v * activity.resources.displayMetrics.density).toInt()

    private enum class Kind {
        CLOSE, ZOOM, SWITCH, FULL, MORE, AUDIO_ON, AUDIO_OFF, FLASH_ON, FLASH_OFF
    }
}
