package com.promagh.parent

/** Prevents two Parent Agora viewer activities from creating RTC engines concurrently. */
internal object AgoraRtcEngineLease {
    private var owner: String? = null

    @Synchronized
    fun acquire(requestedOwner: String): Boolean {
        if (owner == null || owner == requestedOwner) {
            owner = requestedOwner
            return true
        }
        return false
    }

    @Synchronized
    fun isAvailable(): Boolean = owner == null

    @Synchronized
    fun release(requestedOwner: String) {
        if (owner == requestedOwner) owner = null
    }
}
