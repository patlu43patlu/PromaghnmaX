package com.promagh.parent.ui

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.TextView
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore

/** Small floating controls for screen-mirroring audio and volume. */
internal class RemoteScreenAudioPopup(
    private val activity: Activity,
    private val db: FirebaseFirestore,
    private val dp: (Int) -> Int,
    private val rounded: (Int, Int) -> android.graphics.drawable.Drawable,
    private val sendVolume: (String) -> Unit,
    private val onAudioChanged: (Boolean) -> Unit,
    private val toast: (String) -> Unit
) {
    fun show(anchor: android.view.View, sessionCode: String?, audioEnabled: Boolean) {
        val code = sessionCode
        val panel = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(6), dp(5), dp(6), dp(5))
            background = rounded(Color.argb(235, 25, 32, 43), 12)
        }
        fun addPanelAction(title: String, action: () -> Unit) {
            panel.addView(TextView(activity).apply {
                text = title
                textSize = 13f
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
                setPadding(dp(12), dp(10), dp(12), dp(10))
                background = rounded(Color.argb(90, 255, 255, 255), 8)
                setOnClickListener { action() }
            }, LinearLayout.LayoutParams(-2, -2).apply {
                setMargins(dp(3), 0, dp(3), 0)
            })
        }
        addPanelAction("Volume +") { sendVolume("volume_up") }
        addPanelAction(if (audioEnabled) "Audio Off" else "Audio On") {
            if (code.isNullOrBlank()) return@addPanelAction
            val nextEnabled = !audioEnabled
            db.collection("pairingCodes").document(code).update(mapOf(
                "remoteScreenAudioCommand" to if (nextEnabled) "audio_on" else "audio_off",
                "remoteScreenAudioCommandAt" to FieldValue.serverTimestamp()
            )).addOnSuccessListener {
                onAudioChanged(nextEnabled)
            }.addOnFailureListener {
                toast("Perintah audio gagal dikirim: " + (it.localizedMessage ?: "coba lagi"))
            }
        }
        addPanelAction("Volume −") { sendVolume("volume_down") }
        PopupWindow(panel, -2, -2, true).apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            isOutsideTouchable = true
            elevation = dp(8).toFloat()
        }.showAsDropDown(anchor, 0, dp(4))
    }
}
