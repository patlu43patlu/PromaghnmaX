package com.promagh.parent

import android.app.Activity
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.MotionEvent
import android.view.SurfaceView
import android.view.View
import android.os.SystemClock
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.promagh.parent.livekit.AgoraScreenMirrorServerClient
import io.agora.rtc2.ChannelMediaOptions
import io.agora.rtc2.Constants
import io.agora.rtc2.IRtcEngineEventHandler
import io.agora.rtc2.RtcEngine
import io.agora.rtc2.RtcEngineConfig
import io.agora.rtc2.video.VideoCanvas
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Dedicated Agora Screen Mirror receiver; Parent publishes no media tracks. */
class AgoraScreenMirrorViewerActivity : Activity() {
    private val activityScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var engine: RtcEngine? = null
    private var pairingCode: String? = null
    private var requestedChild = false
    private var screenRequestSent = false
    private var parentHeartbeatJob: Job? = null
    private var ownsInstance = false
    private lateinit var status: TextView
    private lateinit var videoContainer: FrameLayout
    private var remoteSurface: SurfaceView? = null
    private var touchOverlay: View? = null
    private var remoteFrameWidth = 0
    private var remoteFrameHeight = 0
    private var touchDownX = 0f
    private var touchDownY = 0f
    private var touchDownAt = 0L
    private var selectedResolution = "720p"
    private var audioOn = false
    private val resolutionButtons = linkedMapOf<String, TextView>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (activeInstance || !AgoraRtcEngineLease.acquire("screen_mirror")) {
            finish()
            return
        }
        activeInstance = true
        ownsInstance = true
        pairingCode = intent.getStringExtra(EXTRA_PAIRING_CODE)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.BLACK)
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(12))
        }
        header.addView(TextView(this).apply {
            text = "Screen Mirror • Agora"
            textSize = 18f
            setTextColor(Color.WHITE)
        }, LinearLayout.LayoutParams(0, -2, 1f))
        header.addView(TextView(this).apply {
            text = "Audio: Mati"
            textSize = 14f
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.rgb(38, 38, 38))
            setPadding(dp(12), dp(8), dp(12), dp(8))
            setOnClickListener {
                val rtc = engine ?: return@setOnClickListener
                val enable = !audioOn
                if (rtc.muteAllRemoteAudioStreams(!enable) == 0) {
                    audioOn = enable
                    text = if (enable) "Audio: Nyala" else "Audio: Mati"
                    setBackgroundColor(if (enable) Color.rgb(65, 105, 225) else Color.rgb(38, 38, 38))
                }
            }
        })
        header.addView(TextView(this).apply {
            text = "Tutup"
            textSize = 14f
            setTextColor(Color.WHITE)
            setPadding(dp(16), dp(8), dp(4), dp(8))
            setOnClickListener { endSessionByUser() }
        })
        root.addView(header)
        val resolutionRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(8), dp(16), dp(8))
        }
        resolutionRow.addView(TextView(this).apply {
            text = "Resolusi"
            textSize = 13f
            setTextColor(Color.LTGRAY)
        }, LinearLayout.LayoutParams(0, -2, 1f))
        listOf("360p", "480p", "720p").forEach { resolution ->
            val option = TextView(this).apply {
                text = resolution
                textSize = 13f
                gravity = Gravity.CENTER
                setPadding(dp(13), dp(8), dp(13), dp(8))
                setOnClickListener {
                    selectedResolution = resolution
                    updateResolutionButtons()
                    if (screenRequestSent) {
                        FirebaseFirestore.getInstance().collection("pairingCodes")
                            .document(pairingCode.orEmpty())
                            .update(
                                "remoteScreenResolutionCommand", resolution,
                                "remoteScreenResolutionCommandAt", FieldValue.serverTimestamp()
                            )
                            .addOnFailureListener {
                                showStatus("Gagal mengubah resolusi: ${it.localizedMessage ?: "coba lagi"}")
                            }
                        showStatus("Mengubah resolusi ke $resolution…")
                    }
                }
            }
            resolutionButtons[resolution] = option
            resolutionRow.addView(option, LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(6) })
        }
        root.addView(resolutionRow)
        updateResolutionButtons()
        val navigationRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(12), dp(6), dp(12), dp(6))
        }
        listOf("back" to "Kembali", "home" to "Beranda", "recent" to "Aplikasi")
            .forEach { (command, label) ->
                navigationRow.addView(TextView(this).apply {
                    text = label
                    textSize = 13f
                    gravity = Gravity.CENTER
                    setTextColor(Color.WHITE)
                    setBackgroundColor(Color.rgb(38, 38, 38))
                    setPadding(dp(18), dp(10), dp(18), dp(10))
                    setOnClickListener { sendTouchCommand(command) }
                }, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(4); marginEnd = dp(4) })
            }
        root.addView(navigationRow)
        videoContainer = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        root.addView(videoContainer, LinearLayout.LayoutParams(-1, 0, 1f))
        status = TextView(this).apply {
            text = "Menyiapkan koneksi Agora…"
            textSize = 14f
            setTextColor(Color.WHITE)
            setPadding(dp(16), dp(12), dp(16), dp(16))
        }
        root.addView(status)
        setContentView(root)

        val code = pairingCode
        if (code.isNullOrBlank()) {
            showStatus("Kode perangkat tidak tersedia.")
            return
        }
        activityScope.launch {
            try {
                // Promagh selects the slot. nmaX will later be required to follow this exact slot.
                val preferredSlot = intent.getIntExtra(EXTRA_SERVER_SLOT, 0).coerceIn(0, 15)
                val session = AgoraScreenMirrorServerClient.requestToken(code, "parent", preferredSlot)
                startReceiver(session.appId, session.channel, session.uid, session.token, code)
            } catch (error: Throwable) {
                showStatus("Token Cermin Agora gagal: ${error.localizedMessage ?: "periksa server"}")
            }
        }
    }

    private fun startReceiver(appId: String, channel: String, uid: Int, token: String, code: String) {
        try {
            val handler = object : IRtcEngineEventHandler() {
                override fun onJoinChannelSuccess(channel: String?, uid: Int, elapsed: Int) {
                    runOnUiThread {
                        engine?.muteAllRemoteAudioStreams(!audioOn)
                        showStatus("Terhubung. Menunggu tarjet menyetujui izin berbagi layar…")
                        if (!screenRequestSent) {
                            screenRequestSent = true
                            requestedChild = true
                            sendScreenCommand(code, "screen_on") { startParentHeartbeat(code) }
                        }
                    }
                }
                override fun onUserJoined(uid: Int, elapsed: Int) {
                    runOnUiThread {
                        attachRemoteVideo(uid)
                        showStatus("Layar tarjet sedang diterima.")
                    }
                }
                override fun onFirstRemoteVideoFrame(uid: Int, width: Int, height: Int, elapsed: Int) {
                    runOnUiThread {
                        remoteFrameWidth = width.coerceAtLeast(1)
                        remoteFrameHeight = height.coerceAtLeast(1)
                        showStatus("Layar tarjet siap. Sentuh atau geser untuk mengendalikan perangkat.")
                    }
                }
                override fun onUserOffline(uid: Int, reason: Int) {
                    runOnUiThread {
                        remoteSurface?.let { videoContainer.removeView(it) }
                        remoteSurface = null
                        touchOverlay?.let { videoContainer.removeView(it) }
                        touchOverlay = null
                        remoteFrameWidth = 0
                        remoteFrameHeight = 0
                        showStatus("Perangkat tarjet terputus.")
                    }
                }
                override fun onError(err: Int) {
                    runOnUiThread { showStatus("Koneksi Agora gagal (kode $err): ${RtcEngine.getErrorDescription(err)}") }
                }
            }
            val rtcConfig = RtcEngineConfig().apply {
                mContext = applicationContext
                mAppId = appId
                mEventHandler = handler
                mChannelProfile = Constants.CHANNEL_PROFILE_LIVE_BROADCASTING
            }
            val rtc = RtcEngine.create(rtcConfig)
            engine = rtc
            rtc.enableVideo()
            val options = ChannelMediaOptions().apply {
                clientRoleType = Constants.CLIENT_ROLE_BROADCASTER
                autoSubscribeVideo = true
                autoSubscribeAudio = true
                publishCameraTrack = false
                publishMicrophoneTrack = false
                publishScreenCaptureVideo = false
            }
            check(rtc.joinChannel(token, channel, uid, options) == 0) {
                "Agora gagal bergabung ke channel."
            }
            rtc.muteAllRemoteAudioStreams(!audioOn)
        } catch (error: Throwable) {
            showStatus("Tidak dapat memulai Agora: ${error.localizedMessage ?: "periksa konfigurasi token"}")
        }
    }

    private fun attachRemoteVideo(uid: Int) {
        remoteSurface?.let { videoContainer.removeView(it) }
        touchOverlay?.let { videoContainer.removeView(it) }
        val surface = SurfaceView(this)
        remoteSurface = surface
        videoContainer.addView(surface, FrameLayout.LayoutParams(-1, -1))
        val overlay = View(this).apply {
            setBackgroundColor(Color.TRANSPARENT)
            isClickable = true
            setOnTouchListener { _, event -> handleRemoteTouch(event) }
        }
        touchOverlay = overlay
        videoContainer.addView(overlay, FrameLayout.LayoutParams(-1, -1))
        engine?.setupRemoteVideo(VideoCanvas(surface, Constants.RENDER_MODE_FIT, uid))
    }

    private fun handleRemoteTouch(event: MotionEvent): Boolean {
        if (!requestedChild || !screenRequestSent || remoteFrameWidth <= 0 || remoteFrameHeight <= 0) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (event.pointerCount != 1) return false
                touchDownX = event.x
                touchDownY = event.y
                touchDownAt = SystemClock.uptimeMillis()
                return true
            }
            MotionEvent.ACTION_UP -> {
                if (event.pointerCount != 1) return true
                val overlay = touchOverlay ?: return true
                val sourceWidth = remoteFrameWidth.toFloat()
                val sourceHeight = remoteFrameHeight.toFloat()
                val scale = minOf(overlay.width / sourceWidth, overlay.height / sourceHeight)
                if (scale <= 0f) return true
                val contentWidth = sourceWidth * scale
                val contentHeight = sourceHeight * scale
                val offsetX = (overlay.width - contentWidth) / 2f
                val offsetY = (overlay.height - contentHeight) / 2f
                fun normalized(x: Float, y: Float): Pair<Int, Int>? {
                    if (x < offsetX || y < offsetY || x > offsetX + contentWidth || y > offsetY + contentHeight) return null
                    val nx = (((x - offsetX) / contentWidth) * 10_000f).toInt().coerceIn(0, 10_000)
                    val ny = (((y - offsetY) / contentHeight) * 10_000f).toInt().coerceIn(0, 10_000)
                    return nx to ny
                }
                val start = normalized(touchDownX, touchDownY) ?: return true
                val end = normalized(event.x, event.y) ?: return true
                val distance = kotlin.math.hypot((event.x - touchDownX).toDouble(), (event.y - touchDownY).toDouble())
                val command = if (distance <= dp(18)) "tap" else "swipe"
                val duration = (SystemClock.uptimeMillis() - touchDownAt).coerceIn(80L, 900L).toInt()
                sendTouchCommand(command, start.first, start.second, end.first, end.second, duration)
                return true
            }
            MotionEvent.ACTION_CANCEL -> return true
            else -> return true
        }
    }

    private fun sendTouchCommand(
        command: String,
        startX: Int = 5_000,
        startY: Int = 5_000,
        endX: Int = startX,
        endY: Int = startY,
        durationMs: Int = 180
    ) {
        val code = pairingCode?.takeIf { it.isNotBlank() } ?: return
        if (!requestedChild || !screenRequestSent || command !in setOf("tap", "swipe", "back", "home", "recent")) return
        FirebaseFirestore.getInstance().collection("pairingCodes").document(code)
            .update(
                "remoteTouchCommand", command,
                "remoteTouchStartX", startX.coerceIn(0, 10_000),
                "remoteTouchStartY", startY.coerceIn(0, 10_000),
                "remoteTouchEndX", endX.coerceIn(0, 10_000),
                "remoteTouchEndY", endY.coerceIn(0, 10_000),
                "remoteTouchDurationMs", durationMs.coerceIn(80, 900),
                "remoteTouchCommandAt", FieldValue.serverTimestamp()
            )
            .addOnFailureListener { error ->
                showStatus("Perintah sentuh gagal dikirim: ${error.localizedMessage ?: "coba lagi"}")
            }
    }

    private fun sendScreenCommand(code: String, command: String, onSuccess: (() -> Unit)? = null) {
        if (command == "screen_on") requestedChild = true
        else parentHeartbeatJob?.cancel()
        FirebaseFirestore.getInstance().collection("pairingCodes").document(code)
            .update(
                "remoteScreenCommand", command,
                "remoteScreenCommandAt", FieldValue.serverTimestamp(),
                "remoteScreenAudioCommand", if (command == "screen_on") "audio_on" else "audio_off",
                "remoteScreenAudioCommandAt", FieldValue.serverTimestamp(),
                "remoteScreenResolutionCommand", selectedResolution,
                "remoteScreenResolutionCommandAt", FieldValue.serverTimestamp()
            )
            .addOnSuccessListener { onSuccess?.invoke() }
            .addOnFailureListener { error ->
                showStatus("Perintah ke tarjet gagal dikirim: ${error.localizedMessage ?: "coba lagi"}")
                if (command == "screen_on") {
                    screenRequestSent = false
                    requestedChild = false
                    activityScope.launch {
                        delay(3_000)
                        if (!isFinishing && !isDestroyed && engine != null && !screenRequestSent) {
                            screenRequestSent = true
                            requestedChild = true
                            sendScreenCommand(code, "screen_on") { startParentHeartbeat(code) }
                        }
                    }
                }
            }
    }

    private fun startParentHeartbeat(code: String) {
        parentHeartbeatJob?.cancel()
        parentHeartbeatJob = activityScope.launch {
            while (isActive) {
                delay(20_000)
                if (!requestedChild || isFinishing || isDestroyed) break
                FirebaseFirestore.getInstance().collection("pairingCodes").document(code)
                    .update(
                        "remoteScreenResolutionCommand", selectedResolution,
                        "remoteScreenResolutionCommandAt", FieldValue.serverTimestamp()
                    )
            }
        }
    }

    private fun updateResolutionButtons() {
        resolutionButtons.forEach { (resolution, view) ->
            val selected = resolution == selectedResolution
            view.setTextColor(if (selected) Color.WHITE else Color.LTGRAY)
            view.setBackgroundColor(if (selected) Color.rgb(65, 105, 225) else Color.rgb(38, 38, 38))
        }
    }

    private fun showStatus(message: String) {
        if (::status.isInitialized) status.text = message
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    private fun endSessionByUser() {
        if (requestedChild) {
            requestedChild = false
            pairingCode?.takeIf { it.isNotBlank() }?.let { sendScreenCommand(it, "screen_off") }
        }
        finish()
    }

    @Suppress("DEPRECATION")
    override fun onBackPressed() { endSessionByUser() }

    override fun onDestroy() {
        // Also stop Child sharing when Android destroys this viewer without the
        // explicit close/back handlers (for example, task removal or recreation).
        if (requestedChild) {
            requestedChild = false
            pairingCode?.takeIf { it.isNotBlank() }?.let { sendScreenCommand(it, "screen_off") }
        }
        parentHeartbeatJob?.cancel()
        activityScope.cancel()
        if (ownsInstance) {
            engine?.let { rtc -> try { rtc.leaveChannel() } catch (_: Exception) {} }
            engine = null
            try { RtcEngine.destroy() } catch (_: Exception) {}
            AgoraRtcEngineLease.release("screen_mirror")
            activeInstance = false
        }
        super.onDestroy()
    }

    companion object {
        @Volatile private var activeInstance = false
        const val EXTRA_PAIRING_CODE = "agora_screen_pairing_code"
        const val EXTRA_SERVER_SLOT = "agora_screen_server_slot"
    }
}
