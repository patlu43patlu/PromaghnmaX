package com.promagh.parent.livekit

/**
 * Presents connection and track status consistently for Remote Camera and Screen.
 * Android views and navigation remain owned by the calling Activity.
 */
internal class RemoteSessionStatusPresenter(
    private val setStatus: (String) -> Unit,
    private val showStatus: () -> Unit,
    private val showCameraSearch: (String) -> Unit,
    private val recordDiagnostic: (String, String) -> Unit
) {
    fun showConnectedWaiting(feature: String, serverSlot: Int) {
        setStatus(
            if (feature == "screen") {
                "Terhubung ke Server $serverSlot. Menunggu layar Child dibagikan…"
            } else {
                "Terhubung ke Server $serverSlot. Menunggu kamera Child aktif..."
            }
        )
    }

    fun showConnectionFailure(feature: String, childName: String, error: Throwable) {
        val detail = error.localizedMessage ?: error.javaClass.simpleName
        if (feature == "camera") {
            recordDiagnostic("PARENT_CONNECT_FAILED", detail)
        }
        setStatus("Gagal terhubung: " + (error.localizedMessage ?: "periksa jaringan dan mode siaga Child."))
        if (feature == "camera") {
            val retryDetail = detail.takeIf {
                (it.contains("Server ") && it.contains("Coba Lagi")) ||
                    it.contains("Semua 15 server LiveKit")
            }
            showCameraSearch(retryDetail ?: "Tidak dapat menghubungkan perangkat $childName. Periksa koneksi, lalu coba lagi.")
        }
    }

    fun showTrackPublished(feature: String, activeFeature: String) {
        setStatus(
            if (activeFeature == "screen") {
                "Layar Child terdeteksi. Menyiapkan tampilan…"
            } else {
                "Kamera Child terdeteksi. Menyiapkan video..."
            }
        )
        if (feature == "screen") showStatus()
    }

    fun showSubscriptionFailure(feature: String, message: String?) {
        setStatus("Gagal menerima video: ${message ?: "coba sambungkan ulang"}")
        if (feature == "screen") showStatus()
        if (feature == "camera") {
            showCameraSearch("Video kamera gagal diterima. Periksa koneksi, lalu coba lagi.")
        }
    }
}
