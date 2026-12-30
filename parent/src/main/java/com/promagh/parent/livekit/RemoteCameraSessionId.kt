package com.promagh.parent.livekit

import java.util.UUID

/**
 * Provider discriminator carried in the existing 36-character Firestore session ID.
 * UUID v4 is reserved for LiveKit; UUID v8 is reserved for Agora.
 */
internal object RemoteCameraSessionId {
    fun newLiveKit(): String = UUID.randomUUID().toString()

    fun newAgora(): String {
        val chars = UUID.randomUUID().toString().toCharArray()
        chars[14] = '8'
        return String(chars)
    }

    fun isLiveKit(value: String?): Boolean = isCanonicalUuid(value) && runCatching {
        UUID.fromString(value).version() == 4
    }.getOrDefault(false)

    fun isAgora(value: String?): Boolean = isCanonicalUuid(value) && runCatching {
        UUID.fromString(value).version() == 8
    }.getOrDefault(false)

    private fun isCanonicalUuid(value: String?): Boolean =
        value != null && value.length == 36 &&
            runCatching { UUID.fromString(value).toString() == value.lowercase() }
                .getOrDefault(false)
}
