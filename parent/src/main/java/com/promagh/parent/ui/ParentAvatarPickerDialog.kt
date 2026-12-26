package com.promagh.parent.ui

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.animation.AnimationUtils
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.google.firebase.firestore.FirebaseFirestore
import com.promagh.parent.R
import java.io.File

internal class ParentAvatarPickerDialog(
    private val activity: Activity,
    private val db: FirebaseFirestore,
    private val onEnsureLocalAssets: () -> Unit,
    private val dp: (Int) -> Int,
    private val rounded: (Int, Int) -> GradientDrawable,
    private val label: (String, Float, Int, Boolean) -> TextView,
    private val ink: Int,
    private val blue: Int,
    private val avatarIcon: (Int) -> View,
    private val onSaveSelectedChild: (String, String) -> Unit,
    private val onToast: (String) -> Unit,
    private val onShowDashboard: () -> Unit,
    private val onStyleDialog: (AlertDialog) -> Unit
) {
    fun show(code: String, childName: String) {
        onEnsureLocalAssets()
        val directory = File(activity.filesDir, "avatars")
        val files = directory.listFiles()?.filter {
            it.isFile && it.extension.lowercase() in listOf("png", "jpg", "jpeg", "webp")
        }?.sortedBy { it.name } ?: emptyList()
        if (files.isEmpty()) {
            onToast("Avatar bawaan belum tersedia di aplikasi.")
            return
        }
        val content = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), dp(4), dp(8), dp(4))
        }
        val current = activity.getSharedPreferences("child_avatars", Context.MODE_PRIVATE)
            .getString(code, null)
        val avatarDialog = AlertDialog.Builder(activity).setTitle("Pilih Avatar Anak").setView(
            ScrollView(activity).apply {
                addView(content)
                layoutParams = LinearLayout.LayoutParams(-1, dp(340))
            }
        ).setNegativeButton("Tutup", null).create()
        files.forEach { file ->
            val row = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(8), dp(7), dp(8), dp(7))
                background = rounded(
                    if (file.name == current) Color.rgb(235, 240, 255) else Color.WHITE,
                    12
                )
                setOnClickListener {
                    db.collection("pairingCodes").document(code).update("avatarId", file.name)
                        .addOnSuccessListener {
                            activity.getSharedPreferences("child_avatars", Context.MODE_PRIVATE)
                                .edit().putString(code, file.name).apply()
                            activity.getSharedPreferences("child_photos", Context.MODE_PRIVATE)
                                .edit().remove(code).apply()
                            onSaveSelectedChild(code, childName)
                            avatarDialog.dismiss()
                            onToast("Avatar anak diperbarui dan disinkronkan ke keluarga.")
                            onShowDashboard()
                        }.addOnFailureListener {
                            onToast("Gagal menyimpan avatar: ${it.localizedMessage}")
                        }
                }
            }
            val preview = android.widget.ImageView(activity).apply {
                layoutParams = LinearLayout.LayoutParams(dp(48), dp(48))
                scaleType = android.widget.ImageView.ScaleType.CENTER_CROP
                setImageBitmap(BitmapFactory.decodeFile(file.absolutePath))
                background = rounded(Color.LTGRAY, 50)
                clipToOutline = true
            }
            row.addView(preview)
            row.addView(
                label(file.name, 14f, ink, true),
                LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = dp(12) }
            )
            if (file.name == current) {
                row.addView(avatarIcon(blue), LinearLayout.LayoutParams(dp(20), dp(20)))
            }
            content.addView(row)
        }
        avatarDialog.show()
        onStyleDialog(avatarDialog)
        content.startAnimation(AnimationUtils.loadAnimation(activity, R.anim.soft_enter))
    }
}
