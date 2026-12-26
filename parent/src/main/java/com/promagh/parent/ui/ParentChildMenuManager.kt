package com.promagh.parent.ui

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.widget.EditText
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore

internal class ParentChildMenuManager(
    private val activity: Activity,
    private val db: FirebaseFirestore,
    private val photoPickerRequest: Int,
    private val onToast: (String) -> Unit,
    private val onStyleDialog: (AlertDialog) -> Unit,
    private val onShowDashboard: () -> Unit,
    private val onSaveSelectedChild: (String, String) -> Unit,
    private val onWatchSelectedChildAvatar: (String) -> Unit,
    private val onShowAvatarPicker: (String, String) -> Unit,
    private val onSetPendingPhotoCode: (String) -> Unit,
    private val onClearSelectedChild: (String) -> Unit,
    private val onLoadInitialChild: (() -> Unit) -> Unit
) {
    fun show(code: String, currentName: String, locked: Boolean) {
        val options = arrayOf(
            "Edit Nama Anak",
            "Pilih Avatar Bawaan",
            "Ganti Foto dari Galeri (hanya di HP ini)",
            if (locked) "Buka Kunci Anak" else "Kunci ke Akun Utama",
            "Lepas Ikatan Anak"
        )
        AlertDialog.Builder(activity).setTitle(currentName).setItems(options) { _, which ->
            val ref = db.collection("pairingCodes").document(code)
            when (which) {
                0 -> {
                    val input = EditText(activity).apply {
                        setText(currentName)
                        hint = "Nama anak"
                    }
                    AlertDialog.Builder(activity).setTitle("Edit Nama Anak").setView(input)
                        .setNegativeButton("Batal", null).setPositiveButton("Simpan") { _, _ ->
                            val name = input.text.toString().trim()
                            if (name.isNotEmpty() && name.length <= 50) {
                                ref.update("childName", name)
                                    .addOnSuccessListener {
                                        onToast("Nama anak diperbarui.")
                                        onShowDashboard()
                                    }
                                    .addOnFailureListener {
                                        onToast("Gagal mengubah nama: ${it.localizedMessage}")
                                    }
                            } else {
                                onToast("Nama harus 1–50 karakter.")
                            }
                        }.show().also(onStyleDialog)
                }
                1 -> {
                    onSaveSelectedChild(code, currentName)
                    onWatchSelectedChildAvatar(code)
                    onShowAvatarPicker(code, currentName)
                }
                2 -> {
                    onSaveSelectedChild(code, currentName)
                    onSetPendingPhotoCode(code)
                    val picker = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                        addCategory(Intent.CATEGORY_OPENABLE)
                        type = "image/*"
                        addFlags(
                            Intent.FLAG_GRANT_READ_URI_PERMISSION or
                                Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
                        )
                    }
                    activity.startActivityForResult(picker, photoPickerRequest)
                }
                3 -> AlertDialog.Builder(activity)
                    .setTitle(if (locked) "Buka kunci anak?" else "Kunci ke Akun Utama?")
                    .setMessage(
                        if (locked) "Anggota keluarga yang diundang akan dapat melihat anak ini kembali."
                        else "Hanya akun utama yang dapat melihat dan memantau anak ini."
                    )
                    .setNegativeButton("Batal", null)
                    .setPositiveButton("Lanjutkan") { _, _ ->
                        ref.update("isLocked", !locked)
                            .addOnSuccessListener {
                                onToast("Pengaturan akses anak diperbarui.")
                                onShowDashboard()
                            }
                            .addOnFailureListener {
                                onToast("Gagal mengubah akses: ${it.localizedMessage}")
                            }
                    }.show().also(onStyleDialog)
                4 -> AlertDialog.Builder(activity).setTitle("Lepas ikatan anak?")
                    .setMessage(
                        "Perangkat Child akan terputus dari akun utama. Anda perlu memasangkannya kembali untuk menghubungkan lagi."
                    )
                    .setNegativeButton("Batal", null)
                    .setPositiveButton("Lepas") { _, _ ->
                        ref.update(
                            mapOf(
                                "status" to "released",
                                "releasedAt" to FieldValue.serverTimestamp()
                            )
                        ).addOnSuccessListener {
                            onClearSelectedChild(code)
                            onToast("Ikatan perangkat dilepas.")
                            onLoadInitialChild { onShowDashboard() }
                        }.addOnFailureListener {
                            onToast("Gagal melepas ikatan: ${it.localizedMessage}")
                        }
                    }.show().also(onStyleDialog)
            }
        }.show().also(onStyleDialog)
    }
}
