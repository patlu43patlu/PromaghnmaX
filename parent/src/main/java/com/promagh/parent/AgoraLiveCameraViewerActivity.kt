package com.promagh.parent

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.os.Build
import android.view.Gravity
import android.view.SurfaceView
import android.view.WindowManager
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.promagh.parent.livekit.RemoteCameraSessionId
import com.promagh.parent.livekit.AgoraLiveCameraServerClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import io.agora.rtc2.ChannelMediaOptions
import io.agora.rtc2.Constants
import io.agora.rtc2.IRtcEngineEventHandler
import io.agora.rtc2.RtcEngine
import io.agora.rtc2.RtcEngineConfig
import io.agora.rtc2.video.VideoCanvas

/**
 * Broadcaster-role Agora camera receiver. It does not publish camera or microphone;
 * the existing LiveKit Live Camera page remains untouched.
 */
class AgoraLiveCameraViewerActivity : Activity() {
    private val connectionScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var engine: RtcEngine? = null
    private var pairingCode: String? = null
    private var sessionId: String? = null
    private var requestedChild = false
    private var ownsInstance = false
    private var flashEnabled = false
    private var audioRequested = false
    private var zoomIndex = 0
    private var controlButtons: List<TextView> = emptyList()
    private lateinit var status: TextView
    private lateinit var audioStatus: TextView
    private lateinit var videoContainer: FrameLayout
    private var remoteSurface: SurfaceView? = null
    private var originalStatusBarColor: Int? = null
    private var originalNavigationBarColor: Int? = null
    private var originalSystemUiVisibility: Int? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (activeInstance || !AgoraRtcEngineLease.acquire("live_camera")) {
            android.widget.Toast.makeText(this, "Fitur Agora lain sedang aktif. Tutup sesi tersebut terlebih dahulu.", android.widget.Toast.LENGTH_LONG).show()
            finish()
            return
        }
        activeInstance = true
        ownsInstance = true
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        applyLiveBlackSystemBars()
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
            text = "Live Camera • Agora"
            textSize = 18f
            setTextColor(Color.WHITE)
        }, LinearLayout.LayoutParams(0, -2, 1f))
        header.addView(TextView(this).apply {
            text = "Tutup"
            textSize = 14f
            setTextColor(Color.WHITE)
            setPadding(dp(16), dp(8), dp(4), dp(8))
            setOnClickListener { endSessionByUser() }
        })
        root.addView(header)
        audioStatus = TextView(this).apply {
            text = "Audio: mati"
            textSize = 12f
            setTextColor(Color.LTGRAY)
            setSingleLine(true)
            ellipsize = android.text.TextUtils.TruncateAt.END
            setPadding(dp(16), dp(4), dp(16), dp(4))
        }
        root.addView(audioStatus, LinearLayout.LayoutParams(-1, LinearLayout.LayoutParams.WRAP_CONTENT))
        videoContainer = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        root.addView(videoContainer, LinearLayout.LayoutParams(-1, 0, 1f))
        val controls = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(8), dp(8), dp(4))
        }
        fun control(label: String, action: () -> Unit): TextView =
            TextView(this).apply {
                text = label
                textSize = 13f
                gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
                isEnabled = false
                setPadding(dp(12), dp(10), dp(12), dp(10))
                background = android.graphics.drawable.GradientDrawable().apply {
                    setColor(Color.rgb(42, 48, 58))
                    cornerRadius = dp(10).toFloat()
                }
                setOnClickListener { action() }
                controls.addView(this, LinearLayout.LayoutParams(0, dp(42), 1f).apply {
                    marginStart = dp(3)
                    marginEnd = dp(3)
                })
            }
        val switchButton = control("Ganti") { sendCameraCommand(codeOrEmpty(), "switch_camera") }
        val flashButton = control("Flash") {
            flashEnabled = !flashEnabled
            sendCameraCommand(codeOrEmpty(), if (flashEnabled) "flash_on" else "flash_off")
        }
        lateinit var audioButton: TextView
        audioButton = control("Mic OFF") { toggleAudioRequest(audioButton) }
        val zoomOutButton = control("−") {
            zoomIndex = (zoomIndex - 1).coerceAtLeast(0)
            sendCameraCommand(codeOrEmpty(), "zoom_${ZOOM_LEVELS[zoomIndex]}")
        }
        val zoomInButton = control("+") {
            zoomIndex = (zoomIndex + 1).coerceAtMost(ZOOM_LEVELS.lastIndex)
            sendCameraCommand(codeOrEmpty(), "zoom_${ZOOM_LEVELS[zoomIndex]}")
        }
        val resolutionButton = TextView(this).apply {
            text = "Resolusi ▾"
            textSize = 13f
            setTextColor(Color.WHITE)
            isEnabled = false
            setPadding(dp(12), dp(8), dp(12), dp(8))
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(Color.argb(170, 42, 48, 58))
                cornerRadius = dp(18).toFloat()
            }
        }
        resolutionButton.setOnClickListener {
            val menu = android.widget.PopupMenu(this, resolutionButton)
            listOf("360p", "540p", "720p").forEach { menu.menu.add(it) }
            menu.setOnMenuItemClickListener { item ->
                resolutionButton.text = "${item.title} ▾"
                sendResolutionCommand(codeOrEmpty(), item.title.toString())
                true
            }
            menu.show()
        }
        videoContainer.addView(resolutionButton, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.END).apply {
            topMargin = dp(12)
            marginEnd = dp(12)
        })
        controlButtons = listOf(switchButton, flashButton, audioButton, zoomOutButton, zoomInButton, resolutionButton)
        root.addView(controls)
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
            showStatus("Kode perangkat nmaX tidak tersedia.")
            return
        }
        connectionScope.launch {
            try {
                // Promagh asks the Worker to select an active/usable Agora slot.
                // nmaX later receives this exact slot through the existing session ID.
                val session = AgoraLiveCameraServerClient.requestToken(code, "parent", 0)
                sessionId = RemoteCameraSessionId.newAgora(session.serverSlot)

                val handler = object : IRtcEngineEventHandler() {
                    override fun onJoinChannelSuccess(channel: String?, uid: Int, elapsed: Int) {
                        connectionScope.launch {
                            AgoraLiveCameraServerClient.reportActive(code, "parent", session.serverSlot)
                        }
                        runOnUiThread {
                            showStatus("Terhubung ke Agora Server ${session.serverSlot}. Meminta kamera nmaX…")
                            if (!requestedChild) {
                                requestedChild = true
                                sendCameraCommand(code, "start")
                            }
                        }
                    }

                    override fun onUserJoined(uid: Int, elapsed: Int) {
                        runOnUiThread {
                            attachRemoteVideo(uid)
                            controlButtons.forEach { it.isEnabled = true }
                            showStatus("Kamera nmaX sedang diterima melalui Agora.")
                        }
                    }

                    override fun onUserOffline(uid: Int, reason: Int) {
                        runOnUiThread {
                            remoteSurface?.let { videoContainer.removeView(it) }
                            remoteSurface = null
                            controlButtons.forEach { it.isEnabled = false }
                            engine?.muteAllRemoteAudioStreams(true)
                            audioRequested = false
                            controlButtons.firstOrNull { it.text.toString().startsWith("Mic ") }?.text = "Mic OFF"
                            audioStatus.text = "Mic OFF • nmaX terputus"
                            showStatus("Kamera nmaX terputus.")
                        }
                    }

                    override fun onError(err: Int) {
                        if (err == 101) {
                            connectionScope.launch {
                                AgoraLiveCameraServerClient.reportInvalidCredentials(code, "parent", session.serverSlot)
                            }
                        }
                        runOnUiThread {
                            showStatus("Koneksi Agora gagal (kode $err): ${RtcEngine.getErrorDescription(err)}")
                        }
                    }
                }
                val rtcConfig = RtcEngineConfig().apply {
                    mContext = applicationContext
                    mAppId = session.appId
                    mEventHandler = handler
                    mChannelProfile = Constants.CHANNEL_PROFILE_LIVE_BROADCASTING
                }
                val rtc = RtcEngine.create(rtcConfig)
                engine = rtc
                check(rtc.enableVideo() == 0) { "Agora tidak dapat mengaktifkan video." }
                val options = ChannelMediaOptions().apply {
                    clientRoleType = Constants.CLIENT_ROLE_BROADCASTER
                    autoSubscribeVideo = true
                    autoSubscribeAudio = true
                    publishCameraTrack = false
                    publishMicrophoneTrack = false
                    publishScreenCaptureVideo = false
                }
                rtc.muteAllRemoteAudioStreams(true)
                val result = rtc.joinChannel(session.token, session.channel, session.uid, options)
                check(result == 0) { "Agora gagal bergabung ke channel (kode $result)." }
            } catch (error: Throwable) {
                if (error is CancellationException) throw error
                showStatus("Tidak dapat memulai Agora Live Camera: ${error.localizedMessage ?: "periksa koneksi Worker"}")
            }
        }
    }

    private fun applyLiveBlackSystemBars() {
        originalStatusBarColor = window.statusBarColor
        originalNavigationBarColor = window.navigationBarColor
        originalSystemUiVisibility = window.decorView.systemUiVisibility

        window.statusBarColor = Color.BLACK
        window.navigationBarColor = Color.BLACK
        @Suppress("DEPRECATION")
        run {
            window.decorView.systemUiVisibility =
                window.decorView.systemUiVisibility and
                    View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR.inv() and
                    View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR.inv()
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isStatusBarContrastEnforced = false
            window.isNavigationBarContrastEnforced = false
        }
    }

    private fun restoreSystemBars() {
        originalStatusBarColor?.let { window.statusBarColor = it }
        originalNavigationBarColor?.let { window.navigationBarColor = it }
        originalSystemUiVisibility?.let { window.decorView.systemUiVisibility = it }
    }

    private fun codeOrEmpty(): String = pairingCode.orEmpty()

    private fun attachRemoteVideo(uid: Int) {
        remoteSurface?.let { videoContainer.removeView(it) }
        val surface = SurfaceView(this)
        remoteSurface = surface
        videoContainer.addView(surface, 0, FrameLayout.LayoutParams(-1, -1))
        engine?.setupRemoteVideo(VideoCanvas(surface, Constants.RENDER_MODE_FIT, uid))
    }

    private fun toggleAudioRequest(button: TextView) {
        val code = codeOrEmpty()
        if (sessionId == null) return
        val enable = !audioRequested
        button.isEnabled = false
        if (!enable) engine?.muteAllRemoteAudioStreams(true)
        FirebaseFirestore.getInstance().collection("pairingCodes").document(code)
            .update(
                mapOf(
                    "remoteAudioCommand" to if (enable) "audio_on" else "audio_off",
                    "remoteAudioCommandAt" to FieldValue.serverTimestamp()
                )
            )
            .addOnSuccessListener {
                audioRequested = enable
                engine?.muteAllRemoteAudioStreams(!enable)
                button.text = if (enable) "Mic ON" else "Mic OFF"
                audioStatus.text = if (enable) {
                    "Mic ON diminta • menunggu nmaX"
                } else {
                    "Mic OFF diminta"
                }
                button.isEnabled = true
            }
            .addOnFailureListener {
                button.isEnabled = true
                button.text = if (audioRequested) "Mic ON" else "Mic OFF"
                showStatus("Perintah audio gagal dikirim: ${it.localizedMessage ?: "coba lagi"}")
            }
    }

    private fun sendResolutionCommand(code: String, resolution: String) {
        FirebaseFirestore.getInstance().collection("pairingCodes").document(code)
            .update(
                mapOf(
                    "remoteCameraResolutionCommand" to resolution,
                    "remoteCameraResolutionCommandAt" to FieldValue.serverTimestamp()
                )
            )
            .addOnFailureListener {
                showStatus("Perintah resolusi gagal dikirim: ${it.localizedMessage ?: "coba lagi"}")
            }
    }

    private fun sendCameraCommand(code: String, command: String) {
        val id = sessionId ?: return
        val updates = mutableMapOf<String, Any>(
            "remoteCameraCommand" to command,
            "remoteCameraCommandAt" to FieldValue.serverTimestamp(),
            "remoteCameraSessionId" to id
        )
        if (command == "stop") {
            updates["remoteAudioCommand"] = "audio_off"
            updates["remoteAudioCommandAt"] = FieldValue.serverTimestamp()
        }
        FirebaseFirestore.getInstance().collection("pairingCodes").document(code)
            .update(updates)
            .addOnFailureListener {
                showStatus("Perintah Agora ke nmaX gagal dikirim: ${it.localizedMessage ?: "coba lagi"}")
            }
    }

    private fun showStatus(message: String) {
        if (::status.isInitialized) status.text = message
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    private fun endSessionByUser() {
        if (requestedChild) {
            requestedChild = false
            pairingCode?.takeIf { it.isNotBlank() }?.let { sendCameraCommand(it, "stop") }
        }
        finish()
    }

    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        endSessionByUser()
    }

    override fun onDestroy() {
        if (!ownsInstance) {
            super.onDestroy()
            return
        }
        engine?.let { rtc ->
            try { rtc.muteAllRemoteAudioStreams(true) } catch (_: Exception) {}
            try { rtc.leaveChannel() } catch (_: Exception) {}
        }
        engine = null
        connectionScope.cancel()
        try { RtcEngine.destroy() } catch (_: Exception) {}
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        restoreSystemBars()
        AgoraRtcEngineLease.release("live_camera")
        activeInstance = false
        super.onDestroy()
    }

    companion object {
        @Volatile private var activeInstance = false
        private val ZOOM_LEVELS = listOf("1.0", "1.5", "2.0", "3.0")
        const val EXTRA_PAIRING_CODE = "agora_live_camera_pairing_code"
    }
}
