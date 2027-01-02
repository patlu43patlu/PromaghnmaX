package com.nmax.child

/**
 * In-process bridge that forwards real-time remote touch/navigation commands
 * received over LiveKit DataChannel in ScreenMirrorService straight to
 * RemoteTouchAccessibilityService without touching Firestore.
 */
internal object RemoteScreenControlBus {
    data class Command(
        val type: String,
        val startX: Int = 0,
        val startY: Int = 0,
        val endX: Int = 0,
        val endY: Int = 0,
        val durationMs: Long = 100L
    )

    @Volatile
    private var handler: ((Command) -> Unit)? = null

    fun setHandler(listener: ((Command) -> Unit)?) {
        handler = listener
    }

    fun dispatch(command: Command): Boolean {
        val current = handler ?: return false
        current(command)
        return true
    }
}

