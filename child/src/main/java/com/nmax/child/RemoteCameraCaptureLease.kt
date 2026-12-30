package com.nmax.child

/**
 * Process-wide ownership guard for the physical camera shared by LiveKit and Agora.
 * The lease is intentionally keyed by provider and session so stale teardown cannot
 * release a newer provider's camera.
 */
internal object RemoteCameraCaptureLease {
    private var ownerKey: String? = null

    @Synchronized
    fun acquire(provider: String, sessionId: String): Boolean {
        val requested = "$provider:$sessionId"
        if (ownerKey == null || ownerKey == requested) {
            ownerKey = requested
            return true
        }
        return false
    }

    @Synchronized
    fun release(provider: String, sessionId: String) {
        val requested = "$provider:$sessionId"
        if (ownerKey == requested) ownerKey = null
    }
}
