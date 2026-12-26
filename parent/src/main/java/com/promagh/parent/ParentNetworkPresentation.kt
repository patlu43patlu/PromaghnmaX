package com.promagh.parent

import android.net.NetworkCapabilities

/**
 * Mengubah kemampuan koneksi Android menjadi keterangan jaringan yang mudah dibaca.
 */
internal fun describeParentNetwork(capabilities: NetworkCapabilities?): String {
    if (capabilities == null) return "jenis jaringan belum diketahui"
    val transport = when {
        capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
        capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Data seluler"
        capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
        else -> "Jaringan lain"
    }
    val validated = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    val internet = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    return "$transport; internet=$internet; tervalidasi=$validated"
}

/**
 * Memilih ikon dan label status jaringan untuk kelompok status pada header.
 */
internal fun parentNetworkStatus(
    online: Boolean,
    network: String,
    wifi: String,
    operator: String
): Pair<String, String> {
    if (!online) return "signal" to "Offline"
    return when (network) {
        "Wi-Fi" -> "wifi" to wifi.ifBlank { "Nama Wi-Fi tidak terbaca" }
        "Data Seluler" -> "signal" to operator.ifBlank { "Provider tidak diketahui" }
        else -> "signal" to operator.ifBlank { "Internet aktif" }
    }
}
