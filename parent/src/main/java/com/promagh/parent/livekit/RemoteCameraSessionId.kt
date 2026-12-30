package com.promagh.parent.livekit

import java.util.UUID

/**
 * Provider discriminator carried in the existing 36-character Firestore session ID.
 * UUID v4 is reserved for LiveKit; UUID v8 is reserved for Agora.
 */
internal object RemoteCameraSessionId {
    fun newLiveKit(): String = UUID.randomUUID().toString()

    fun newAgora(serverSlot: Int): String {
        require(serverSlot in 1..15) { "Nomor slot Agora tidak valid." }
        val chars = UUID.randomUUID().toString().toCharArray()
        chars[14] = '8'
        val encodedSlot = serverSlot.toString(16).padStart(2, '0')
        chars[34] = encodedSlot[0]
        chars[35] = encodedSlot[1]
        return String(chars)
    }

    fun agoraSlot(value: String?): Int? {
        if (!isAgora(value)) return null
        return value!!.substring(34, 36).toIntOrNull(16)?.takeIf { it in 1..15 }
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
