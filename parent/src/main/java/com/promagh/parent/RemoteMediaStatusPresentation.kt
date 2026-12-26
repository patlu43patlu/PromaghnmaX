package com.promagh.parent

/**
 * Teks status Remote Media untuk tampilan Parent.
 * Fungsi murni: tidak mengakses Firebase, LiveKit, atau komponen UI.
 */
internal fun remoteMediaReceivedLabel(kind: String, childName: String): String {
    return if (kind == "File") {
        "File sudah diterima $childName"
    } else {
        "$kind sudah diterima $childName"
    }
}

internal fun remoteMediaStatusLabel(
    status: String,
    message: String,
    childName: String
): String {
    val label = when (status) {
        "connected" -> "Terhubung ke nmaX. Siap mengirim media."
        "received" -> "File sudah diterima $childName"
        "playing" -> "Sedang diputar di nmaX"
        "displayed" -> "Foto sedang ditampilkan di nmaX"
        "saved" -> "File sudah tersimpan di nmaX"
        "finished" -> "Pemutaran media selesai"
        "error" -> "nmaX gagal memproses media"
        "cancelled" -> "Pengiriman media dibatalkan"
        else -> message.ifBlank { "Menunggu status nmaX…" }
    }
    return if (message.isNotBlank() && status in listOf("error", "saved")) {
        "$label\n$message"
    } else {
        label
    }
}

internal fun isRemoteMediaPlaybackActive(status: String): Boolean {
    return status == "playing" || status == "displayed"
}
