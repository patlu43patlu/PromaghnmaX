package com.promagh.parent.ui

import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.google.firebase.firestore.FirebaseFirestore

internal class ParentChildDevicesManager(
    private val activity: Activity,
    private val db: FirebaseFirestore,
    private val dp: (Int) -> Int,
    private val rounded: (Int, Int) -> GradientDrawable,
    private val label: (String, Float, Int, Boolean) -> TextView,
    private val childAvatar: (String, Int) -> View,
    private val statusIcon: () -> View,
    private val overflowIcon: () -> View,
    private val muted: Int,
    private val ink: Int,
    private val onToast: (String) -> Unit,
    private val onShowChildMenu: (String, String, Boolean) -> Unit
) {
    private val isLockedBackfillAttempted = mutableSetOf<String>()

    fun load(target: LinearLayout, ownerUid: String, isOwner: Boolean) {
        var query = db.collection("pairingCodes")
            .whereEqualTo("parentUid", ownerUid)
            .whereEqualTo("status", "connected")
        if (!isOwner) query = query.whereEqualTo("isLocked", false)

        fun render(result: com.google.firebase.firestore.QuerySnapshot, fromServer: Boolean) {
            target.removeAllViews()
            if (result.isEmpty) {
                target.addView(label("Belum ada perangkat anak yang terhubung.", 13f, muted, false))
                return
            }
            val avatarPrefs = activity.getSharedPreferences("child_avatars", Context.MODE_PRIVATE)
            result.documents.forEach { doc ->
                val avatarId = doc.getString("avatarId")
                if (avatarId.isNullOrBlank()) avatarPrefs.edit().remove(doc.id).apply()
                else avatarPrefs.edit().putString(doc.id, avatarId).apply()
                if (fromServer && isOwner && doc.get("isLocked") == null &&
                    isLockedBackfillAttempted.add(doc.id)) {
                    doc.reference.update("isLocked", false).addOnFailureListener {
                        isLockedBackfillAttempted.remove(doc.id)
                    }
                }
                val name = doc.getString("childName") ?: "Perangkat Anak"
                val row = LinearLayout(activity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(10), dp(9), dp(6), dp(9))
                    background = rounded(Color.rgb(248, 251, 255), 16).also {
                        it.setStroke(dp(1), Color.rgb(229, 238, 248))
                    }
                }
                row.addView(childAvatar(doc.id, 42), LinearLayout.LayoutParams(dp(42), dp(42)).apply {
                    rightMargin = dp(11)
                })
                val deviceInfo = LinearLayout(activity).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                deviceInfo.addView(label(name, 14f, ink, true))
                val connectedStatus = LinearLayout(activity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                connectedStatus.addView(statusIcon(),
                    LinearLayout.LayoutParams(dp(13), dp(13)).apply { rightMargin = dp(4) })
                connectedStatus.addView(label("Terhubung", 11f, Color.rgb(47, 133, 91), false))
                deviceInfo.addView(connectedStatus)
                row.addView(deviceInfo, LinearLayout.LayoutParams(0, -2, 1f))
                if (isOwner) row.addView(FrameLayout(activity).apply {
                    contentDescription = "Menu perangkat anak"
                    isClickable = true
                    isFocusable = true
                    addView(
                        // The icon is supplied by the host so the existing vector asset is reused.
                        overflowIcon(),
                        FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER)
                    )
                    setPadding(dp(8), dp(6), dp(4), dp(6))
                    setOnClickListener { onShowChildMenu(doc.id, name, doc.getBoolean("isLocked") == true) }
                }, LinearLayout.LayoutParams(dp(40), dp(40)))
                target.addView(row, LinearLayout.LayoutParams(-1, -2).apply {
                    topMargin = dp(5)
                    bottomMargin = dp(5)
                })
            }
        }

        query.get(com.google.firebase.firestore.Source.CACHE)
            .addOnSuccessListener { cached ->
                if (!cached.isEmpty) render(cached, fromServer = false)
                query.get(com.google.firebase.firestore.Source.SERVER)
                    .addOnSuccessListener { latest -> render(latest, fromServer = true) }
                    .addOnFailureListener { error ->
                        if (cached.isEmpty) onToast("Gagal memuat perangkat anak: ${error.localizedMessage}")
                    }
            }
            .addOnFailureListener {
                query.get(com.google.firebase.firestore.Source.SERVER)
                    .addOnSuccessListener { latest -> render(latest, fromServer = true) }
                    .addOnFailureListener { error ->
                        onToast("Gagal memuat perangkat anak: ${error.localizedMessage}")
                    }
            }
    }
}
