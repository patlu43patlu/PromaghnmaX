package com.promagh.parent.ui

import android.app.Activity
import android.content.SharedPreferences
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException

/** Restores the selected Child and watches its locally cached avatar selection. */
internal class ParentInitialChildManager(
    private val activity: Activity,
    private val db: FirebaseFirestore,
    private val selectionPrefs: SharedPreferences,
    private val ownerUid: () -> String,
    private val currentUserUid: () -> String,
    private val selectedChildCode: () -> String?,
    private val onRestoreSelection: (String, String) -> Unit,
    private val onSaveSelectedChild: (String, String) -> Unit,
    private val onClearSelectedChild: (String?) -> Unit,
    private val onShowDashboard: () -> Unit,
    private val onSelectionReady: (Boolean) -> Unit
) {
    private var avatarListener: com.google.firebase.firestore.ListenerRegistration? = null
    private var observedAvatarCode: String? = null

    fun load(done: () -> Unit) {
        onSelectionReady(false)
        fun finishInitialLoad() {
            onSelectionReady(true)
            done()
        }
        val owner = ownerUid()
        val isOwner = owner == currentUserUid()
        val savedOwner = selectionPrefs.getString("owner_uid", null)
        val savedCode = selectionPrefs.getString("child_code", null)
        if (!savedCode.isNullOrBlank() && savedOwner == owner) {
            onRestoreSelection(savedCode, selectionPrefs.getString("child_name", null) ?: "Nama anak")
        }

        fun useFirstConnectedChild() {
            var query = db.collection("pairingCodes")
                .whereEqualTo("parentUid", owner)
                .whereEqualTo("status", "connected")
            if (!isOwner) query = query.whereEqualTo("isLocked", false)
            query.limit(1).get().addOnSuccessListener { result ->
                val doc = result.documents.firstOrNull()
                if (doc != null) {
                    onSaveSelectedChild(doc.id, doc.getString("childName") ?: "Nama anak")
                    watchAvatar(doc.id)
                } else {
                    onClearSelectedChild(null)
                }
                finishInitialLoad()
            }.addOnFailureListener { finishInitialLoad() }
        }

        if (savedCode.isNullOrBlank() || savedOwner != owner) {
            useFirstConnectedChild()
            return
        }

        db.collection("pairingCodes").document(savedCode)
            .get(com.google.firebase.firestore.Source.SERVER)
            .addOnSuccessListener { doc ->
                val valid = doc.exists() &&
                    doc.getString("parentUid") == owner &&
                    doc.getString("status") == "connected" &&
                    (isOwner || doc.getBoolean("isLocked") != true)
                if (valid) {
                    onSaveSelectedChild(doc.id, doc.getString("childName") ?: "Nama anak")
                    watchAvatar(doc.id)
                    finishInitialLoad()
                } else {
                    onClearSelectedChild(savedCode)
                    useFirstConnectedChild()
                }
            }.addOnFailureListener { error ->
                if (!isOwner && error is FirebaseFirestoreException &&
                    error.code == FirebaseFirestoreException.Code.PERMISSION_DENIED
                ) {
                    // A locked saved Child is no longer available to a family member.
                    onClearSelectedChild(savedCode)
                    useFirstConnectedChild()
                } else {
                    // Transient errors must not erase a valid local selection.
                    watchAvatar(savedCode)
                    finishInitialLoad()
                }
            }
    }

    fun watchAvatar(code: String) {
        if (observedAvatarCode == code) return
        avatarListener?.remove()
        observedAvatarCode = code
        avatarListener = db.collection("pairingCodes").document(code)
            .addSnapshotListener { snapshot, error ->
                if (error != null || snapshot == null || !snapshot.exists()) return@addSnapshotListener
                val avatarId = snapshot.getString("avatarId")
                val prefs = activity.getSharedPreferences("child_avatars", Activity.MODE_PRIVATE)
                val previous = prefs.getString(code, null)
                if (avatarId.isNullOrBlank()) prefs.edit().remove(code).apply()
                else prefs.edit().putString(code, avatarId).apply()
                if (previous != avatarId && selectedChildCode() == code) onShowDashboard()
            }
    }

    fun release() {
        avatarListener?.remove()
        avatarListener = null
        observedAvatarCode = null
    }
}
