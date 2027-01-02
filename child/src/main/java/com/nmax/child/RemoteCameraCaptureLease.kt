package com.nmax.child

/**
 * Process-wide ownership guard for the LiveKit camera session. The lease is keyed
 * by session so stale teardown cannot release a newer session's camera.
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
