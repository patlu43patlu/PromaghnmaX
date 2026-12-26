package com.promagh.parent.model


/**
 * Model ringan untuk data aplikasi terbaru yang ditampilkan pada halaman utama.
 */
internal data class RecentApp(
    val name: String,
    val packageName: String,
    val icon: String,
    val lastUsedAt: Long
)

/**
 * Tujuan navigasi dashboard, termasuk subbagian keluarga yang sedang dibuka.
 */
internal data class DashboardDestination(
    val tab: Int,
    val familySection: String
)
