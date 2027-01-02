package com.nmax.child

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.graphics.Path
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.google.firebase.firestore.ListenerRegistration
import android.content.SharedPreferences

/**
 * Executes explicit Parent touch gestures only while the user has enabled this
 * Accessibility service in Android Settings.
 *
 * The MediaProjection experiment is observe-only: it can recognize a visible
 * Android screen-capture consent prompt, but it never clicks or approves it.
 */
class RemoteTouchAccessibilityService : AccessibilityService() {
    private var listener: ListenerRegistration? = null
    private var pairingPreferences: SharedPreferences? = null
    private var pairingPreferenceListener: SharedPreferences.OnSharedPreferenceChangeListener? = null
    private var lastCommandAt = 0L
    private var hasInitialTouchSnapshot = false
    private var lastYouTubeSkipClickAt = 0L
    private var lastVidioSkipClickAt = 0L
    private val appBlocker by lazy { AppBlocker(this) }

    override fun onServiceConnected() {
        super.onServiceConnected()
        appBlocker.ensureListening()
        val preferences = NmaxPreferences.get(this)
        pairingPreferences = preferences
        pairingPreferenceListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == "paired_code") attachPairingListener()
        }
        preferences.registerOnSharedPreferenceChangeListener(pairingPreferenceListener)
        RemoteScreenControlBus.setHandler { command ->
            when (command.type) {
                "back" -> performGlobalAction(GLOBAL_ACTION_BACK)
                "home" -> performGlobalAction(GLOBAL_ACTION_HOME)
                "recent" -> performGlobalAction(GLOBAL_ACTION_RECENTS)
                "tap", "swipe" -> performRemoteGesture(
                    command.startX,
                    command.startY,
                    command.endX,
                    command.endY,
                    command.durationMs.coerceIn(80L, 900L)
                )
            }
        }
        attachPairingListener()
    }

    /**
     * Pairing can happen after Accessibility was enabled. Rebind the Firestore
     * listener whenever the stored pairing code changes, without replaying an
     * old command from the newly selected device.
     */
    private fun attachPairingListener() {
        listener?.remove()
        listener = null
        hasInitialTouchSnapshot = false
        lastCommandAt = 0L
        val code = pairingPreferences?.getString("paired_code", null)
            ?.takeIf { it.isNotBlank() } ?: return

        listener = PairingDocObserver.subscribe(code) { snapshot, error ->
                if (error != null || snapshot == null || !snapshot.exists()) return@subscribe
                val command = snapshot.getString("remoteTouchCommand") ?: return@subscribe
                val timestamp = snapshot.getTimestamp("remoteTouchCommandAt") ?: return@subscribe
                val commandAt = timestamp.seconds * 1_000_000_000L + timestamp.nanoseconds
                if (!hasInitialTouchSnapshot) {
                    hasInitialTouchSnapshot = true
                    lastCommandAt = commandAt
                    return@subscribe
                }
                if (commandAt <= lastCommandAt) return@subscribe
                lastCommandAt = commandAt
                if (snapshot.getString("remoteScreenCommand") != "screen_on") return@subscribe
                when (command) {
                    "back" -> { performGlobalAction(GLOBAL_ACTION_BACK); return@subscribe }
                    "home" -> { performGlobalAction(GLOBAL_ACTION_HOME); return@subscribe }
                    "recent" -> { performGlobalAction(GLOBAL_ACTION_RECENTS); return@subscribe }
                }
                if (command != "tap" && command != "swipe") return@subscribe

                val startX = (snapshot.getLong("remoteTouchStartX") ?: return@subscribe).toInt()
                val startY = (snapshot.getLong("remoteTouchStartY") ?: return@subscribe).toInt()
                val endX = (snapshot.getLong("remoteTouchEndX") ?: return@subscribe).toInt()
                val endY = (snapshot.getLong("remoteTouchEndY") ?: return@subscribe).toInt()
                val duration = (snapshot.getLong("remoteTouchDurationMs") ?: 180L).coerceIn(80L, 900L)
                performRemoteGesture(startX, startY, endX, endY, duration)
            }
    }

    private fun performRemoteGesture(startX: Int, startY: Int, endX: Int, endY: Int, duration: Long) {
        val width = resources.displayMetrics.widthPixels.coerceAtLeast(1)
        val height = resources.displayMetrics.heightPixels.coerceAtLeast(1)
        fun px(value: Int, dimension: Int) =
            (value.coerceIn(0, 10_000) / 10_000f * (dimension - 1)).coerceIn(0f, (dimension - 1).toFloat())

        val startPxX = px(startX, width)
        val startPxY = px(startY, height)
        var endPxX = px(endX, width)
        var endPxY = px(endY, height)
        if (startPxX == endPxX && startPxY == endPxY) {
            endPxX = (endPxX + 1f).coerceAtMost((width - 1).toFloat())
            endPxY = (endPxY + 1f).coerceAtMost((height - 1).toFloat())
        }
        val path = Path().apply {
            moveTo(startPxX, startPxY)
            lineTo(endPxX, endPxY)
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0L, duration))
            .build()
        dispatchGesture(gesture, null, null)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        event ?: return

        // Keep existing app-block enforcement limited to app/window switches.
        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            appBlocker.ensureListening()
            event.packageName?.toString()?.let { appBlocker.check(it) }
        }

        // Vidio auto-skip is isolated from the existing YouTube implementation.
        if (event.packageName?.toString() == VIDIO_PACKAGE) {
            if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED ||
                event.eventType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED ||
                event.eventType == AccessibilityEvent.TYPE_WINDOWS_CHANGED
            ) clickVisibleVidioSkipButton()
            return
        }

        // Auto-skip remains restricted to the official YouTube app.
        if (event.packageName?.toString() != YOUTUBE_PACKAGE) return
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
            event.eventType != AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED &&
            event.eventType != AccessibilityEvent.TYPE_WINDOWS_CHANGED
        ) return

        clickVisibleYouTubeSkipButton()
    }

    private fun clickVisibleYouTubeSkipButton() {
        val now = System.currentTimeMillis()
        if (now - lastYouTubeSkipClickAt < YOUTUBE_SKIP_CLICK_COOLDOWN_MS) return

        val root = rootInActiveWindow ?: return
        if (root.packageName?.toString() != YOUTUBE_PACKAGE) return

        // Generic labels such as "Lewati" are accepted only when the same
        // accessibility tree independently identifies an advertisement.
        val hasAdIndicator = containsYouTubeAdIndicator(root, depth = 0, visited = intArrayOf(0))
        val labeledMatch = findYouTubeSkipButton(
            root,
            depth = 0,
            visited = intArrayOf(0),
            allowGenericSkip = hasAdIndicator
        )
        val match = labeledMatch ?: run {
            // Unlabeled fallback is also gated by ad context and a skip-like view ID.
            if (!hasAdIndicator) return
            findYouTubeUnlabeledSkipButton(root, depth = 0, visited = intArrayOf(0))
        } ?: return

        val target = findClickableAncestor(match) ?: return
        if (!target.isVisibleToUser || !target.isEnabled || !target.isClickable) return
        if (target.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
            lastYouTubeSkipClickAt = now
        }
    }

    private fun findClickableAncestor(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        var candidate: AccessibilityNodeInfo? = node
        var parentDepth = 0
        while (candidate != null && parentDepth < 6 && !candidate.isClickable) {
            candidate = candidate.parent
            parentDepth++
        }
        return candidate?.takeIf {
            it.isVisibleToUser && it.isEnabled && it.isClickable
        }
    }

    private fun findYouTubeSkipButton(
        node: AccessibilityNodeInfo,
        depth: Int,
        visited: IntArray,
        allowGenericSkip: Boolean
    ): AccessibilityNodeInfo? {
        if (depth > MAX_ACCESSIBILITY_DEPTH || visited[0] >= MAX_ACCESSIBILITY_NODES) return null
        visited[0]++

        if (node.isVisibleToUser && node.isEnabled &&
            isYouTubeSkipLabel(node, allowGenericSkip) &&
            findClickableAncestor(node) != null
        ) return node

        for (index in 0 until node.childCount) {
            val child = node.getChild(index) ?: continue
            val match = findYouTubeSkipButton(child, depth + 1, visited, allowGenericSkip)
            if (match != null) return match
        }
        return null
    }

    private fun findYouTubeUnlabeledSkipButton(
        node: AccessibilityNodeInfo,
        depth: Int,
        visited: IntArray
    ): AccessibilityNodeInfo? {
        if (depth > MAX_ACCESSIBILITY_DEPTH || visited[0] >= MAX_ACCESSIBILITY_NODES) return null
        visited[0]++

        val text = node.text?.toString().orEmpty()
        val description = node.contentDescription?.toString().orEmpty()
        val resourceId = node.viewIdResourceName.orEmpty().lowercase()
        val hasNoAccessibleLabel = text.isBlank() && description.isBlank()
        val resourceIdentifiesSkip = resourceId.contains("skip") &&
            (resourceId.contains("ad") || resourceId.contains("skip_button") ||
                resourceId.contains("skipbutton"))

        if (node.isVisibleToUser && node.isEnabled && hasNoAccessibleLabel &&
            resourceIdentifiesSkip && findClickableAncestor(node) != null
        ) return node

        for (index in 0 until node.childCount) {
            val child = node.getChild(index) ?: continue
            val match = findYouTubeUnlabeledSkipButton(child, depth + 1, visited)
            if (match != null) return match
        }
        return null
    }

    private fun containsYouTubeAdIndicator(
        node: AccessibilityNodeInfo,
        depth: Int,
        visited: IntArray
    ): Boolean {
        if (depth > MAX_ACCESSIBILITY_DEPTH || visited[0] >= MAX_ACCESSIBILITY_NODES) return false
        visited[0]++

        if (node.isVisibleToUser && (isYouTubeAdIndicator(node.text?.toString().orEmpty()) ||
                isYouTubeAdIndicator(node.contentDescription?.toString().orEmpty()))
        ) return true

        for (index in 0 until node.childCount) {
            val child = node.getChild(index) ?: continue
            if (containsYouTubeAdIndicator(child, depth + 1, visited)) return true
        }
        return false
    }

    private fun isYouTubeAdIndicator(value: String): Boolean {
        val normalized = value.trim().lowercase().replace(Regex("\\s+"), " ")
        return normalized == "iklan" || normalized.startsWith("iklan ") ||
            normalized == "ad" || normalized.startsWith("ad ·") ||
            normalized.startsWith("ad ") || normalized.contains("sponsored") ||
            normalized.contains("advertisement")
    }

    private fun isYouTubeSkipLabel(
        node: AccessibilityNodeInfo,
        allowGenericSkip: Boolean
    ): Boolean {
        val text = node.text?.toString().orEmpty()
        val description = node.contentDescription?.toString().orEmpty()
        fun isSkipLabel(value: String): Boolean {
            val normalized = value.trim().lowercase()
                .replace(Regex("\\s+"), " ")
            return normalized == "lewati iklan" ||
                normalized == "skip ads" ||
                normalized == "skip ad" ||
                (allowGenericSkip && (normalized == "lewati" || normalized == "skip"))
        }
        return isSkipLabel(text) || isSkipLabel(description)
    }

    private fun clickVisibleVidioSkipButton() {
        val now = System.currentTimeMillis()
        if (now - lastVidioSkipClickAt < VIDIO_SKIP_CLICK_COOLDOWN_MS) return

        val root = rootInActiveWindow ?: return
        if (root.packageName?.toString() != VIDIO_PACKAGE) return

        // Generic labels such as "Lewati" are accepted only when the same
        // accessibility tree independently identifies an advertisement.
        val hasAdIndicator = containsVidioAdIndicator(root, depth = 0, visited = intArrayOf(0))
        val labeledMatch = findVidioSkipButton(
            root,
            depth = 0,
            visited = intArrayOf(0),
            allowGenericSkip = hasAdIndicator
        )
        val match = labeledMatch ?: run {
            // Unlabeled fallback is also gated by ad context and a skip-like view ID.
            if (!hasAdIndicator) return
            findVidioUnlabeledSkipButton(root, depth = 0, visited = intArrayOf(0))
        } ?: return

        val target = findClickableAncestor(match) ?: return
        if (!target.isVisibleToUser || !target.isEnabled || !target.isClickable) return
        if (target.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
            lastVidioSkipClickAt = now
        }
    }

    private fun findVidioSkipButton(
        node: AccessibilityNodeInfo,
        depth: Int,
        visited: IntArray,
        allowGenericSkip: Boolean
    ): AccessibilityNodeInfo? {
        if (depth > MAX_ACCESSIBILITY_DEPTH || visited[0] >= MAX_ACCESSIBILITY_NODES) return null
        visited[0]++

        if (node.isVisibleToUser && node.isEnabled &&
            isVidioSkipLabel(node, allowGenericSkip) &&
            findClickableAncestor(node) != null
        ) return node

        for (index in 0 until node.childCount) {
            val child = node.getChild(index) ?: continue
            val match = findVidioSkipButton(child, depth + 1, visited, allowGenericSkip)
            if (match != null) return match
        }
        return null
    }

    private fun findVidioUnlabeledSkipButton(
        node: AccessibilityNodeInfo,
        depth: Int,
        visited: IntArray
    ): AccessibilityNodeInfo? {
        if (depth > MAX_ACCESSIBILITY_DEPTH || visited[0] >= MAX_ACCESSIBILITY_NODES) return null
        visited[0]++

        val text = node.text?.toString().orEmpty()
        val description = node.contentDescription?.toString().orEmpty()
        val resourceId = node.viewIdResourceName.orEmpty().lowercase()
        val hasNoAccessibleLabel = text.isBlank() && description.isBlank()
        val resourceIdentifiesSkip = resourceId.contains("skip") &&
            (resourceId.contains("ad") || resourceId.contains("skip_button") ||
                resourceId.contains("skipbutton"))

        if (node.isVisibleToUser && node.isEnabled && hasNoAccessibleLabel &&
            resourceIdentifiesSkip && findClickableAncestor(node) != null
        ) return node

        for (index in 0 until node.childCount) {
            val child = node.getChild(index) ?: continue
            val match = findVidioUnlabeledSkipButton(child, depth + 1, visited)
            if (match != null) return match
        }
        return null
    }

    private fun containsVidioAdIndicator(
        node: AccessibilityNodeInfo,
        depth: Int,
        visited: IntArray
    ): Boolean {
        if (depth > MAX_ACCESSIBILITY_DEPTH || visited[0] >= MAX_ACCESSIBILITY_NODES) return false
        visited[0]++

        if (node.isVisibleToUser && (isVidioAdIndicator(node.text?.toString().orEmpty()) ||
                isVidioAdIndicator(node.contentDescription?.toString().orEmpty()))
        ) return true

        for (index in 0 until node.childCount) {
            val child = node.getChild(index) ?: continue
            if (containsVidioAdIndicator(child, depth + 1, visited)) return true
        }
        return false
    }

    private fun isVidioAdIndicator(value: String): Boolean {
        val normalized = value.trim().lowercase().replace(Regex("\\s+"), " ")
        return normalized == "iklan" || normalized.startsWith("iklan ") ||
            normalized == "ad" || normalized.startsWith("ad ·") ||
            normalized.startsWith("ad ") || normalized.contains("sponsored") ||
            normalized.contains("advertisement")
    }

    private fun isVidioSkipLabel(
        node: AccessibilityNodeInfo,
        allowGenericSkip: Boolean
    ): Boolean {
        val text = node.text?.toString().orEmpty()
        val description = node.contentDescription?.toString().orEmpty()
        fun isSkipLabel(value: String): Boolean {
            val normalized = value.trim().lowercase()
                .replace(Regex("\\s+"), " ")
            return normalized == "bagikan satu aplikasi" ||
                normalized == "bagikan seluruh layar" ||
                normalized == "bagikan layar" ||
                normalized == "mulai sekarang" ||
                (allowGenericSkip && (normalized == "lewati" || normalized == "skip"))
        }
        return isSkipLabel(text) || isSkipLabel(description)
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        RemoteScreenControlBus.setHandler(null)
        appBlocker.stop()
        listener?.remove()
        listener = null
        pairingPreferenceListener?.let { pairingPreferences?.unregisterOnSharedPreferenceChangeListener(it) }
        pairingPreferenceListener = null
        pairingPreferences = null
        super.onDestroy()
    }

    companion object {
        private const val YOUTUBE_PACKAGE = "com.google.android.youtube"
        private const val VIDIO_PACKAGE = "com.android.systemui"
        private const val YOUTUBE_SKIP_CLICK_COOLDOWN_MS = 2_500L
        private const val VIDIO_SKIP_CLICK_COOLDOWN_MS = 1_500L
        private const val MAX_ACCESSIBILITY_DEPTH = 24
        private const val MAX_ACCESSIBILITY_NODES = 600
    }
}
