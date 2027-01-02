package com.promagh.parent

import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import com.google.firebase.firestore.DocumentSnapshot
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
    private var lastRecentAppsCode: String? = null
    private var lastRecentAppsUpdatedAt: Long = -1L
    private var cachedRecentApps: List<RecentApp> = emptyList()
    private var recentAppsFetchInFlight = false

    fun listen(code: String, refresh: SwipeRefreshLayout?): ListenerRegistration {
        if (lastRecentAppsCode != code) {
            lastRecentAppsCode = code
            lastRecentAppsUpdatedAt = -1L
            cachedRecentApps = emptyList()
            recentAppsFetchInFlight = false
        }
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
                val last = doc.getTimestamp("lastStatusAt")?.toDate()?.time ?: 0L
                val online = doc.getString("status") == "connected" &&
                    last > 0L && System.currentTimeMillis() - last < 120_000L &&
                    network != "Offline"

                val subcollectionUpdatedAt = doc.getTimestamp("recentAppsUpdatedAt")?.let {
                    it.seconds * 1_000_000_000L + it.nanoseconds
                }
                val legacyApps = parseRecentApps(doc.get("recentApps") as? List<*>)
                val currentApps = if (cachedRecentApps.isNotEmpty()) cachedRecentApps else legacyApps
                onChildStatus(name, battery, charging, network, operator, wifi, currentApps, online)
                refresh?.isRefreshing = false

                // Fetch `deviceData/recentApps` only when its lightweight timestamp changes
                // (or on initial attach), keeping heartbeat snapshots tiny.
                val versionToFetch = subcollectionUpdatedAt ?: 0L
                if (!recentAppsFetchInFlight &&
                    (lastRecentAppsUpdatedAt == -1L ||
                        (subcollectionUpdatedAt != null && versionToFetch != lastRecentAppsUpdatedAt))) {
                    recentAppsFetchInFlight = true
                    db.collection("pairingCodes").document(code)
                        .collection("deviceData").document("recentApps")
                        .get()
                        .addOnSuccessListener { recentDoc ->
                            recentAppsFetchInFlight = false
                            if (lastRecentAppsCode != code) return@addOnSuccessListener
                            if (recentDoc.exists()) {
                                val parsed = parseRecentApps(recentDoc.get("items") as? List<*>)
                                cachedRecentApps = parsed
                                lastRecentAppsUpdatedAt = versionToFetch
                                onChildStatus(name, battery, charging, network, operator, wifi, parsed, online)
                            } else {
                                lastRecentAppsUpdatedAt = versionToFetch
                            }
                        }
                        .addOnFailureListener {
                            recentAppsFetchInFlight = false
                        }
                }
            }
    }

    private fun parseRecentApps(raw: List<*>?): List<RecentApp> =
        raw?.mapNotNull { item ->
            val app = item as? Map<*, *> ?: return@mapNotNull null
            val appName = app["appName"] as? String ?: return@mapNotNull null
            val packageName = app["packageName"] as? String ?: return@mapNotNull null
            val icon = app["appIcon"] as? String ?: ""
            val lastUsedAt = app["lastUsedAt"] as? Long ?: 0L
            if (appName.isBlank() || packageName.isBlank()) null
            else RecentApp(appName, packageName, icon, lastUsedAt)
        }?.distinctBy { it.packageName }?.take(10) ?: emptyList()
}
