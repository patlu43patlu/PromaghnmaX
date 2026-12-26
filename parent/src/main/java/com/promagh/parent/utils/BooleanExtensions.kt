package com.promagh.parent.utils

/**
 * Normalisasi nilai Boolean nullable dari data status jarak jauh.
 */
internal fun Boolean?.orFalse(): Boolean = this ?: false
