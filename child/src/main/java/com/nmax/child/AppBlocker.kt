package com.nmax.child

import android.accessibilityservice.AccessibilityService
import android.os.SystemClock
import android.widget.Toast
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration

/**
 * Menutup aplikasi yang diblokir Parent dengan kembali ke layar utama.
 * Daftar terakhir disimpan lokal (lihat AppBlockPreferences) agar tetap
 * berlaku saat offline, dan dipakai bersama oleh AppBlockOverlayMonitor
 * (jalur tanpa Aksesibilitas).
 */
internal class AppBlocker(private val service: AccessibilityService) {
    private var listener: ListenerRegistration? = null
    private var listeningCode: String? = null
    private var lastToastAt = 0L

    fun ensureListening() {
        val prefs = NmaxPreferences.get(service)
        val code = prefs.getString("paired_code", null)?.takeIf { it.isNotBlank() }
        if (code == listeningCode) return
        listener?.remove()
        listener = null
        listeningCode = code
        if (code == null) {
            AppBlockPreferences.applySnapshot(service, enabled = false, apps = emptySet())
            return
        }
        listener = FirebaseFirestore.getInstance().collection("pairingCodes").document(code)
            .addSnapshotListener { snapshot, error ->
                if (error != null || snapshot == null || !snapshot.exists()) return@addSnapshotListener
                val apps = (snapshot.get("blockedApps") as? List<*>)
                    ?.filterIsInstance<String>().orEmpty().toSet()
                AppBlockPreferences.applySnapshot(
                    service,
                    enabled = snapshot.getBoolean("appBlockEnabled") == true,
                    apps = apps
                )
                // Langsung berlaku bila aplikasi yang diblokir sedang terbuka.
                service.rootInActiveWindow?.packageName?.toString()?.let { check(it) }
            }
    }

    fun check(packageName: String) {
        if (!AppBlockPreferences.isEnabled(service)) return
        if (packageName !in AppBlockPreferences.blockedApps(service)) return
        if (AppBlockPreferences.isProtected(service, packageName)) return
        service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
        val now = SystemClock.elapsedRealtime()
        if (now - lastToastAt > 2_000L) {
            lastToastAt = now
            Toast.makeText(service, "Aplikasi ini diblokir oleh orang tua.", Toast.LENGTH_SHORT).show()
        }
    }

    fun stop() {
        listener?.remove()
        listener = null
        listeningCode = null
    }
}
