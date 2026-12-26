package com.promagh.parent

import android.graphics.Color

/** Converts Child media status updates into Parent-facing status and animation changes. */
internal class RemoteMediaStatusPresenter(
    private val onDiagnostic: (String, String) -> Unit,
    private val stopTransfer: () -> Unit,
    private val setStatus: (Int?, String) -> Unit,
    private val setVisualizerActive: (Boolean) -> Unit
) {
    fun present(
        update: RemoteMediaStatusUpdate,
        pendingKind: String?,
        sendStartedAt: Long,
        childName: String?,
        setPendingKind: (String?) -> Unit
    ) {
        val statusAt = update.statusAt
        val status = update.status
        val message = update.message
        if (status in listOf("received", "error", "saved")) {
            onDiagnostic(
                "NMAX_STATUS_$status",
                message.ifBlank { "Tidak ada pesan detail dari nmaX." }
            )
        }
        if (status == "received" && pendingKind != null && statusAt >= sendStartedAt) {
            stopTransfer()
            val name = childName?.takeIf { it.isNotBlank() } ?: "nmaX"
            setStatus(Color.rgb(35, 150, 75), remoteMediaReceivedLabel(pendingKind, name))
            setPendingKind(null)
            setVisualizerActive(false)
            return
        }
        if (status == "error" && pendingKind != null && statusAt >= sendStartedAt) {
            stopTransfer()
            val detail = if (message.isNotBlank()) "\n$message" else ""
            setStatus(Color.rgb(190, 45, 45), "nmaX gagal memproses media$detail")
            setPendingKind(null)
            setVisualizerActive(false)
            return
        }
        val label = remoteMediaStatusLabel(
            status = status,
            message = message,
            childName = childName?.takeIf { it.isNotBlank() } ?: "perangkat anak"
        )
        setStatus(null, label)
        setVisualizerActive(isRemoteMediaPlaybackActive(status))
    }
}
