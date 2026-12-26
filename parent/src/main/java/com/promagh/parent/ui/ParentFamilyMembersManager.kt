package com.promagh.parent.ui

import android.app.Activity
import android.app.AlertDialog
import android.widget.LinearLayout
import com.google.firebase.firestore.FirebaseFirestore

/** Loads and manages the family-member list shown on the Parent family page. */
internal class ParentFamilyMembersManager(
    private val activity: Activity,
    private val db: FirebaseFirestore,
    private val muted: Int,
    private val label: (String, Float, Int) -> android.view.View,
    private val menuRow: (String, String, () -> Unit) -> android.view.View,
    private val onToast: (String) -> Unit,
    private val onStyleDialog: (AlertDialog) -> Unit,
    private val onShowDashboard: () -> Unit,
    private val onSetFamilySection: (String) -> Unit
) {
    fun load(body: LinearLayout, ownerUid: String) {
        db.collection("familyUsers").whereEqualTo("ownerUid", ownerUid).get()
            .addOnSuccessListener { result ->
                if (result.isEmpty) body.addView(label("Belum ada anggota keluarga.", 13f, muted))
                result.documents.forEach { member ->
                    val email = member.getString("email") ?: "Anggota keluarga"
                    body.addView(menuRow("user", email) {
                        AlertDialog.Builder(activity).setTitle("Keluarkan anggota?")
                            .setMessage("Akun $email tidak lagi dapat memantau perangkat keluarga.")
                            .setNegativeButton("Batal", null)
                            .setPositiveButton("Keluarkan") { _, _ ->
                                member.reference.delete().addOnSuccessListener {
                                    onToast("Anggota keluarga dikeluarkan.")
                                    onSetFamilySection("members")
                                    onShowDashboard()
                                }.addOnFailureListener {
                                    onToast("Gagal mengeluarkan anggota: ${it.localizedMessage}")
                                }
                            }.show().also(onStyleDialog)
                    })
                }
            }.addOnFailureListener {
                onToast("Gagal memuat anggota keluarga: ${it.localizedMessage}")
            }
    }
}
