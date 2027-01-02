package com.promagh.parent.livekit

import java.util.UUID

/**
 * UUID v4 identifies a LiveKit camera session in Firestore.
 */
internal object RemoteCameraSessionId {
    fun newLiveKit(): String = UUID.randomUUID().toString()

    fun isLiveKit(value: String?): Boolean = isCanonicalUuid(value) && runCatching {
        UUID.fromString(value).version() == 4
    }.getOrDefault(false)

    private fun isCanonicalUuid(value: String?): Boolean =
        value != null && value.length == 36 &&
            runCatching { UUID.fromString(value).toString() == value.lowercase() }
                .getOrDefault(false)
}
