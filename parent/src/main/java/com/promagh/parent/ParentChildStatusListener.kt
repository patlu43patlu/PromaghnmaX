package com.promagh.parent

import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.ListenerRegistration
import com.promagh.parent.model.RecentApp

/** Owns the Firestore listener and maps Child presence data for the Parent UI. */
internal class ParentChildStatusListener(
    private val db: FirebaseFirestore,
    private val currentUid: () -> String,
    private val ownerUid: () -> String?,
    private val currentChildName: () -> String,
    private val recoverLockedChild: (String, SwipeRefreshLayout?) -> Unit,
    private val toast: (String) -> Unit,
    private val onMissingDocument: () -> Unit,
    private val onChildStatus: (
        String, String, Boolean, String, String, String, List<RecentApp>, Boolean
    ) -> Unit
) {
    fun listen(code: String, refresh: SwipeRefreshLayout?): ListenerRegistration {
        return db.collection("pairingCodes").document(code)
            .addSnapshotListener { doc, error ->
                if (error != null) {
                    val uid = currentUid()
                    val isOwner = (ownerUid() ?: uid) == uid
                    if (!isOwner && error.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                        recoverLockedChild(code, refresh)
                    } else {
                        toast("Gagal memantau status Child: ${error.localizedMessage}")
                        refresh?.isRefreshing = false
                    }
                    return@addSnapshotListener
                }
                if (doc != null && doc.exists()) {
                    val uid = currentUid()
                    val isOwner = (ownerUid() ?: uid) == uid
                    if (!isOwner && doc.getBoolean("isLocked") == true) {
                        recoverLockedChild(code, refresh)
                        return@addSnapshotListener
                    }
                }
                if (doc == null || !doc.exists()) {
                    onMissingDocument()
                    refresh?.isRefreshing = false
                    return@addSnapshotListener
                }
                val name = doc.getString("childName") ?: currentChildName()
                val battery = doc.getLong("batteryPercent")?.let { "$it%" } ?: "--%"
                val charging = doc.getBoolean("isCharging") == true
                val network = doc.getString("networkType") ?: "Offline"
                val operator = doc.getString("networkName") ?: ""
                val wifi = doc.getString("wifiName") ?: ""
                val apps = (doc.get("recentApps") as? List<*>)?.mapNotNull { item ->
                    val app = item as? Map<*, *> ?: return@mapNotNull null
                    val appName = app["appName"] as? String ?: return@mapNotNull null
                    val packageName = app["packageName"] as? String ?: return@mapNotNull null
                    val icon = app["appIcon"] as? String ?: ""
                    val lastUsedAt = app["lastUsedAt"] as? Long ?: 0L
                    if (appName.isBlank() || packageName.isBlank()) null
                    else RecentApp(appName, packageName, icon, lastUsedAt)
                }?.distinctBy { it.packageName }?.take(10) ?: emptyList()
                val last = doc.getTimestamp("lastStatusAt")?.toDate()?.time ?: 0L
                val online = doc.getString("status") == "connected" &&
                    last > 0L && System.currentTimeMillis() - last < 120_000L &&
                    network != "Offline"
                onChildStatus(name, battery, charging, network, operator, wifi, apps, online)
                refresh?.isRefreshing = false
            }
    }
}
