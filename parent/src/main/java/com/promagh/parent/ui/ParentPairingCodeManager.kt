package com.promagh.parent.ui

import android.widget.TextView
import com.google.firebase.Timestamp
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import java.security.SecureRandom
import java.util.Date

/** Creates and observes temporary Child pairing codes for the Parent account. */
internal class ParentPairingCodeManager(
    private val db: FirebaseFirestore,
    private val currentOwnerUid: () -> String?,
    private val onToast: (String) -> Unit,
    private val onShowLogin: () -> Unit
) {
    private var listener: ListenerRegistration? = null
    private var activeCode: String? = null

    fun create(codeText: TextView) {
        val uid = currentOwnerUid() ?: return onShowLogin()
        codeText.text = "Membuat kode..."
        val codes = db.collection("pairingCodes")
        fun attempt() {
            val code = (SecureRandom().nextInt(90_000_000) + 10_000_000).toString()
            val ref = codes.document(code)
            ref.get().addOnSuccessListener { snapshot ->
                if (snapshot.exists()) attempt() else {
                    val expires = Timestamp(Date(System.currentTimeMillis() + 10 * 60 * 1000))
                    val data = hashMapOf<String, Any>(
                        "parentUid" to uid,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "expiresAt" to expires,
                        "status" to "waiting"
                    )
                    ref.set(data).addOnSuccessListener {
                        activeCode = code
                        codeText.text = "KODE CHILD\n$code\nBerlaku 10 menit. Masukkan kode ini di perangkat Child."
                        listen(code, codeText)
                    }.addOnFailureListener { error ->
                        codeText.text = "Gagal membuat kode."
                        onToast(error.localizedMessage ?: "Gagal menyimpan kode.")
                    }
                }
            }.addOnFailureListener { error ->
                codeText.text = "Tidak dapat memeriksa kode."
                onToast(error.localizedMessage ?: "Periksa koneksi internet.")
            }
        }
        attempt()
    }

    private fun listen(code: String, codeText: TextView) {
        listener?.remove()
        listener = db.collection("pairingCodes").document(code).addSnapshotListener { snapshot, error ->
            if (error != null) {
                onToast("Gagal memantau status koneksi.")
                return@addSnapshotListener
            }
            if (snapshot == null || !snapshot.exists()) return@addSnapshotListener
            when (snapshot.getString("status")) {
                "connected" -> codeText.text = "Child berhasil terhubung.\nKode: $code\nPerangkat: ${snapshot.getString("childName") ?: "Child"}"
                "released" -> codeText.text = "Koneksi Child telah dilepas."
                else -> if (activeCode == code) {
                    codeText.text = "KODE CHILD\n$code\nMenunggu Child memasukkan kode. Berlaku 10 menit."
                }
            }
        }
    }

    fun release() {
        listener?.remove()
        listener = null
    }

    fun clearActiveCode() {
        activeCode = null
    }
}
