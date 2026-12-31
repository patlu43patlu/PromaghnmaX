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
    private var isFullscreen = false
    private var selectedResolution = "360p"
    private var remoteUid = 0
    private var exitDialog: android.app.AlertDialog? = null
    private var resolutionPopup: android.widget.PopupWindow? = null
    private lateinit var status: TextView
    private lateinit var headerView: LinearLayout
    private lateinit var controlsBar: LinearLayout
    private lateinit var resolutionButton: TextView
    private lateinit var liveControls: LiveCameraControls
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
        headerView = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(12))
        }
        headerView.addView(TextView(this).apply {
            text = "Live Camera • Agora"
            textSize = 18f
            setTextColor(Color.WHITE)
        }, LinearLayout.LayoutParams(0, -2, 1f))
        root.addView(headerView)
        status = TextView(this).apply {
            text = "Menyiapkan koneksi…"
            textSize = 14f
            setTextColor(Color.WHITE)
            setPadding(dp(16), dp(8), dp(16), dp(8))
        }
        root.addView(status)
        videoContainer = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        root.addView(videoContainer, LinearLayout.LayoutParams(-1, 0, 1f))
        resolutionButton = TextView(this).apply {
            text = "$selectedResolution ▾"
            textSize = 13f
            setTextColor(Color.WHITE)
            setPadding(dp(12), dp(8), dp(12), dp(8))
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(Color.argb(170, 42, 48, 58))
                cornerRadius = dp(18).toFloat()
            }
        }
        resolutionButton.setOnClickListener { showResolutionPopup() }
        videoContainer.addView(resolutionButton, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.END).apply {
            topMargin = dp(12)
            marginEnd = dp(12)
        })
        liveControls = LiveCameraControls(
            activity = this,
            onClose = { confirmExit() },
            onZoomSelected = { value -> sendCameraCommand(codeOrEmpty(), "zoom_$value") },
            onSwitchCamera = { sendCameraCommand(codeOrEmpty(), "switch_camera") },
            onFullscreen = { setFullscreen(!isFullscreen) },
            onAudioToggle = { enabled -> requestAudio(enabled) },
            onFlashToggle = { enabled ->
                flashEnabled = enabled
                liveControls.setFlashEnabled(enabled)
                sendCameraCommand(codeOrEmpty(), if (enabled) "flash_on" else "flash_off")
            }
        )
        controlsBar = liveControls.create()
        root.addView(controlsBar)
        videoContainer.setOnClickListener {
            if (isFullscreen) setFullscreen(false)
        }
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
                            showStatus("Terhubung ke Server ${session.serverSlot}. Menunggu kamera tarjet…")
                            if (!requestedChild) {
                                requestedChild = true
                                sendCameraCommand(code, "start")
                            }
                        }
                    }

                    override fun onUserJoined(uid: Int, elapsed: Int) {
                        runOnUiThread {
                            attachRemoteVideo(uid)
                            sendResolutionCommand(code, selectedResolution)
                            liveControls.setEnabled(true)
                            showStatus("Kamera tarjet sedang diterima.")
                        }
                    }

                    override fun onUserOffline(uid: Int, reason: Int) {
                        runOnUiThread {
                            remoteSurface?.let { videoContainer.removeView(it) }
                            remoteSurface = null
                            liveControls.setEnabled(false)
                            engine?.muteAllRemoteAudioStreams(true)
                            audioRequested = false
                            liveControls.setAudioEnabled(false)
                            showStatus("Kamera tarjet terputus.")
                        }
                    }

                    override fun onError(err: Int) {
                        if (err == 101) {
                            connectionScope.launch {
                                AgoraLiveCameraServerClient.reportInvalidCredentials(code, "parent", session.serverSlot)
                            }
                        }
                        runOnUiThread {
                            showStatus("Koneksi Server gagal (kode $err): ${RtcEngine.getErrorDescription(err)}")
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
                check(rtc.enableVideo() == 0) { "Tidak dapat mengaktifkan video." }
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
                check(result == 0) { "Gagal bergabung ke channel (kode $result)." }
            } catch (error: Throwable) {
                if (error is CancellationException) throw error
                showStatus("Tidak dapat memulai Live Camera: ${error.localizedMessage ?: "periksa koneksi Worker"}")
            }
        }
    }

    private fun showResolutionPopup() {
        resolutionPopup?.dismiss()
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(6), dp(6), dp(6), dp(6))
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(Color.rgb(32, 34, 40))
                cornerRadius = dp(14).toFloat()
            }
        }
        listOf("360p", "540p", "720p").forEach { resolution ->
            panel.addView(TextView(this).apply {
                text = resolution
                textSize = 14f
                gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
                if (resolution == selectedResolution) setBackgroundColor(Color.rgb(65, 105, 225))
                setOnClickListener {
                    selectedResolution = resolution
                    resolutionButton.text = "$resolution ▾"
                    resolutionPopup?.dismiss()
                    sendResolutionCommand(codeOrEmpty(), resolution)
                }
            }, LinearLayout.LayoutParams(dp(96), dp(42)))
        }
        resolutionPopup = android.widget.PopupWindow(panel, -2, -2, true).apply {
            isOutsideTouchable = true
            setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))
            showAsDropDown(resolutionButton, 0, dp(6), Gravity.END)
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
        val surface = SurfaceView(this).apply {
            setOnClickListener { if (isFullscreen) setFullscreen(false) }
        }
        remoteSurface = surface
        remoteUid = uid
        videoContainer.addView(surface, 0, FrameLayout.LayoutParams(-1, -1))
        applyRenderMode()
    }

    /** Layar penuh: gambar mengisi layar (tepi bisa terpotong). Biasa: gambar utuh. */
    private fun applyRenderMode() {
        val surface = remoteSurface ?: return
        val mode = if (isFullscreen) Constants.RENDER_MODE_HIDDEN else Constants.RENDER_MODE_FIT
        engine?.setupRemoteVideo(VideoCanvas(surface, mode, remoteUid))
    }

    private fun confirmExit() {
        if (exitDialog?.isShowing == true) return
        exitDialog = android.app.AlertDialog.Builder(this)
            .setTitle("Keluar dari sesi?")
            .setMessage("Live Camera akan dihentikan.")
            .setNegativeButton("Batal", null)
            .setPositiveButton("Keluar") { _, _ -> endSessionByUser() }
            .show()
    }

    private fun requestAudio(enable: Boolean) {
        val code = codeOrEmpty()
        if (sessionId == null) return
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
                liveControls.setAudioEnabled(enable)
            }
            .addOnFailureListener {
                liveControls.setAudioEnabled(audioRequested)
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
                showStatus("Perintah ke tarjet gagal dikirim: ${it.localizedMessage ?: "coba lagi"}")
            }
    }


    private fun setFullscreen(enabled: Boolean) {
        isFullscreen = enabled
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode = if (enabled) {
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                } else {
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_DEFAULT
                }
            }
        }
        applyRenderMode()
        headerView.visibility = if (enabled) View.GONE else View.VISIBLE
        status.visibility = if (enabled) View.GONE else View.VISIBLE
        controlsBar.visibility = if (enabled) View.GONE else View.VISIBLE
        resolutionPopup?.dismiss()
        // Tombol resolusi tetap terlihat; di layar penuh diturunkan agar tidak kena poni.
        (resolutionButton.layoutParams as FrameLayout.LayoutParams).topMargin = dp(if (enabled) 36 else 12)
        resolutionButton.requestLayout()
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = if (enabled) {
            (View.SYSTEM_UI_FLAG_FULLSCREEN or
                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE)
        } else {
            (window.decorView.systemUiVisibility and
                View.SYSTEM_UI_FLAG_FULLSCREEN.inv() and
                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION.inv() and
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY.inv() and
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN.inv() and
                View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION.inv() and
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE.inv())
        }
        window.statusBarColor = Color.BLACK
        window.navigationBarColor = Color.BLACK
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
        if (isFullscreen) setFullscreen(false) else confirmExit()
    }

    override fun onDestroy() {
        if (!ownsInstance) {
            super.onDestroy()
            return
        }
        exitDialog?.dismiss()
        resolutionPopup?.dismiss()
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
        const val EXTRA_PAIRING_CODE = "agora_live_camera_pairing_code"
    }
}
