package com.promagh.parent.ui

import android.app.Activity
import android.app.AlertDialog
import android.text.InputType
import android.util.Patterns
import android.widget.EditText
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FieldValue

internal class ParentFamilyInvitationManager(
    private val activity: Activity,
    private val auth: FirebaseAuth,
    private val db: FirebaseFirestore,
    private val onOwnerUidChanged: (String?) -> Unit,
    private val onToast: (String) -> Unit,
    private val onStyleDialog: (AlertDialog) -> Unit,
    private val onShowDashboard: () -> Unit
) {
    fun showInviteDialog() {
        val emailInput = EditText(activity).apply {
            hint = "nama@gmail.com"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
        }
        AlertDialog.Builder(activity).setTitle("Undang Anggota Keluarga")
            .setMessage("Masukkan alamat Gmail penerima. Pastikan penerima menggunakan alamat email yang sama saat masuk ke Promagh. Mereka dapat menerima undangan atau memilih membuat akun sendiri.")
            .setView(emailInput)
            .setNegativeButton("Batal", null)
            .setPositiveButton("Simpan Undangan") { _, _ ->
                val email = emailInput.text.toString().trim().lowercase()
                if (!Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
                    onToast("Masukkan alamat email yang valid.")
                    return@setPositiveButton
                }
                val owner = auth.currentUser?.uid ?: return@setPositiveButton
                if (email == auth.currentUser?.email?.lowercase()) {
                    onToast("Email akun utama tidak perlu diundang.")
                    return@setPositiveButton
                }
                db.collection("familyInvitations").document(email).set(mapOf(
                    "ownerUid" to owner, "email" to email, "status" to "pending",
                    "createdAt" to FieldValue.serverTimestamp()
                )).addOnSuccessListener {
                    onToast("Undangan berhasil disimpan. Penerima dapat memilih Setuju atau Buat Baru saat login.")
                    onShowDashboard()
                }.addOnFailureListener { onToast("Gagal menyimpan undangan: ${it.localizedMessage}") }
            }.show().also(onStyleDialog)
    }

    fun resolveFamilyMembership(done: () -> Unit) {
        val user = auth.currentUser ?: run { done(); return }
        db.collection("familyUsers").document(user.uid).get()
            .addOnSuccessListener { doc ->
                onOwnerUidChanged(doc.getString("ownerUid") ?: user.uid)
                done()
            }
            .addOnFailureListener {
                onOwnerUidChanged(user.uid)
                done()
            }
    }

    fun handleFamilyInviteAfterLogin(done: () -> Unit) {
        val user = auth.currentUser ?: run { done(); return }
        val email = user.email?.trim()?.lowercase() ?: run { resolveFamilyMembership(done); return }
        db.collection("familyUsers").document(user.uid).get()
            .addOnSuccessListener { membership ->
                if (membership.exists()) {
                    onOwnerUidChanged(membership.getString("ownerUid") ?: user.uid)
                    done()
                    return@addOnSuccessListener
                }
                val invitationRef = db.collection("familyInvitations").document(email)
                invitationRef.get().addOnSuccessListener { invite ->
                    val owner = invite.getString("ownerUid")
                    if (invite.exists() && invite.getString("status") == "pending" &&
                        !owner.isNullOrBlank() && owner != user.uid) {
                        showFamilyInviteChoice(email, owner, invitationRef, done)
                    } else {
                        onOwnerUidChanged(user.uid)
                        done()
                    }
                }.addOnFailureListener {
                    onToast("Tidak dapat memeriksa undangan keluarga: ${it.localizedMessage}")
                    onOwnerUidChanged(user.uid)
                    done()
                }
            }.addOnFailureListener {
                onToast("Tidak dapat memeriksa keanggotaan keluarga: ${it.localizedMessage}")
                onOwnerUidChanged(user.uid)
                done()
            }
    }

    private fun showFamilyInviteChoice(
        email: String,
        ownerUid: String,
        invitationRef: DocumentReference,
        done: () -> Unit
    ) {
        val currentUid = auth.currentUser?.uid ?: run { done(); return }
        val dialog = AlertDialog.Builder(activity)
            .setTitle("Undangan Keluarga")
            .setMessage(
                "Alamat $email telah diundang untuk bergabung ke sebuah keluarga di Promagh.\n\n" +
                    "Pilih Setuju untuk menerima undangan dan menggunakan akun ini sebagai anggota keluarga. " +
                    "Pilih Buat Baru untuk menolak undangan dan menggunakan akun ini sebagai akun keluarga sendiri."
            )
            .setNegativeButton("Buat Baru", null)
            .setPositiveButton("Setuju", null)
            .setCancelable(false)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setOnClickListener {
                dialog.getButton(AlertDialog.BUTTON_NEGATIVE).isEnabled = false
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled = false
                invitationRef.update(mapOf(
                    "status" to "rejected",
                    "rejectedUid" to currentUid
                )).addOnSuccessListener {
                    dialog.dismiss()
                    onOwnerUidChanged(auth.currentUser?.uid)
                    onToast("Anda menolak undangan dan melanjutkan dengan akun sendiri.")
                    done()
                }.addOnFailureListener { error ->
                    dialog.getButton(AlertDialog.BUTTON_NEGATIVE).isEnabled = true
                    dialog.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled = true
                    onToast("Belum dapat menyimpan penolakan undangan: ${error.localizedMessage}")
                }
            }
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                dialog.getButton(AlertDialog.BUTTON_NEGATIVE).isEnabled = false
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled = false
                val batch = db.batch()
                batch.set(db.collection("familyUsers").document(currentUid), mapOf(
                    "ownerUid" to ownerUid,
                    "email" to email,
                    "joinedAt" to FieldValue.serverTimestamp()
                ))
                batch.update(invitationRef, mapOf(
                    "status" to "accepted",
                    "acceptedUid" to currentUid
                ))
                batch.commit().addOnSuccessListener {
                    dialog.dismiss()
                    onOwnerUidChanged(ownerUid)
                    onToast("Undangan diterima. Anda sekarang menjadi anggota keluarga.")
                    done()
                }.addOnFailureListener { error ->
                    dialog.getButton(AlertDialog.BUTTON_NEGATIVE).isEnabled = true
                    dialog.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled = true
                    onToast("Undangan belum dapat diproses: ${error.localizedMessage}")
                }
            }
        }
        dialog.show()
        onStyleDialog(dialog)
    }
}
