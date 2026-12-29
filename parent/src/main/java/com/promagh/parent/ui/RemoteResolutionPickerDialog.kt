package com.promagh.parent.ui

import android.app.AlertDialog
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.os.SystemClock
import android.view.View
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.TextView
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.promagh.parent.MainActivity

/** Presents resolution choices and sends the matching camera or screen command. */
internal class RemoteResolutionPickerDialog(
    private val context: Context,
    private val db: FirebaseFirestore,
    private val activeFeature: () -> String,
    private val sessionCode: () -> String?,
    private val setSwitchUntil: (Long) -> Unit,
    private val onApplied: (String) -> Unit,
    private val toast: (String) -> Unit,
    private val styleDialog: (AlertDialog) -> Unit
) {
    fun show() {
        val screenMode = activeFeature() == "screen"
        val anchor = (context as? MainActivity)?.remoteResolutionButton
        if (!screenMode && anchor != null) {
            showDropDown(anchor)
            return
        }
        val choices = if (screenMode) arrayOf(
            "240p  •  Paling ringan",
            "360p  •  Ringan",
            "480p  •  Lebih seimbang",
            "720p  •  Lebih jelas"
        ) else arrayOf(
            "360p  •  Jaringan lemah",
            "540p  •  Seimbang",
            "720p  •  Lebih jelas"
        )
        val values = if (screenMode) arrayOf("240p", "360p", "480p", "720p")
            else arrayOf("360p", "540p", "720p")
        AlertDialog.Builder(context)
            .setTitle(if (screenMode) "Kualitas pencerminan layar" else "Resolusi kamera Child")
            .setItems(choices) { _, which -> apply(values[which], screenMode) }
            .setNegativeButton("Batal", null)
            .show().also(styleDialog)
    }

    /** Small black list that opens under the LIVE box. */
    private fun showDropDown(button: View) {
        val density = context.resources.displayMetrics.density
        fun px(value: Int) = (value * density).toInt()
        val list = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, px(4), 0, px(4))
            background = GradientDrawable().apply {
                setColor(Color.argb(225, 0, 0, 0))
                cornerRadius = px(14).toFloat()
                setStroke(px(1), Color.argb(60, 255, 255, 255))
            }
        }
        val popup = PopupWindow(list, px(96), LinearLayout.LayoutParams.WRAP_CONTENT, true).apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        }
        listOf("360p", "540p", "720p").forEach { resolution ->
            list.addView(TextView(context).apply {
                text = resolution
                textSize = 13f
                setTextColor(Color.WHITE)
                setPadding(px(16), px(9), px(16), px(9))
                setOnClickListener {
                    popup.dismiss()
                    apply(resolution, false)
                }
            })
        }
        val box = button.parent as? View ?: button
        popup.showAsDropDown(box, 0, px(6))
    }

    private fun apply(resolution: String, screenMode: Boolean) {
        val code = sessionCode() ?: return
        val command = if (screenMode) {
            mapOf(
                "remoteScreenResolutionCommand" to resolution,
                "remoteScreenResolutionCommandAt" to FieldValue.serverTimestamp()
            )
        } else {
            mapOf(
                "remoteCameraResolutionCommand" to resolution,
                "remoteCameraResolutionCommandAt" to FieldValue.serverTimestamp()
            )
        }
        if (!screenMode) setSwitchUntil(SystemClock.elapsedRealtime() + 15_000L)
        db.collection("pairingCodes").document(code).update(command)
            .addOnSuccessListener {
                onApplied(resolution)
                toast("Perintah kualitas $resolution dikirim ke HP Child.")
            }.addOnFailureListener {
                toast("Gagal mengubah kualitas: ${it.localizedMessage}")
            }
    }
}
