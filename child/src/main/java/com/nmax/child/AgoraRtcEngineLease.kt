package com.nmax.child

/** Prevents two Agora RTC engines from being created in the same app process. */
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
    fun release(requestedOwner: String) {
        if (owner == requestedOwner) owner = null
    }
}
