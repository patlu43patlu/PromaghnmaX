package com.promagh.parent

import android.app.Activity
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.SurfaceView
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

/** Dedicated audience-only Agora Screen Mirror receiver. */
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
    private var selectedResolution = "720p"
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
        listOf("360p", "540p", "720p").forEach { resolution ->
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
                        showStatus("Terhubung. Menunggu nmaX menyetujui izin berbagi layar…")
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
                        showStatus("Layar nmaX sedang diterima.")
                    }
                }
                override fun onUserOffline(uid: Int, reason: Int) {
                    runOnUiThread {
                        remoteSurface?.let { videoContainer.removeView(it) }
                        remoteSurface = null
                        showStatus("Perangkat nmaX terputus.")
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
        } catch (error: Throwable) {
            showStatus("Tidak dapat memulai Agora: ${error.localizedMessage ?: "periksa konfigurasi token"}")
        }
    }

    private fun attachRemoteVideo(uid: Int) {
        remoteSurface?.let { videoContainer.removeView(it) }
        val surface = SurfaceView(this)
        remoteSurface = surface
        videoContainer.addView(surface, FrameLayout.LayoutParams(-1, -1))
        engine?.setupRemoteVideo(VideoCanvas(surface, Constants.RENDER_MODE_FIT, uid))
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
                showStatus("Perintah ke nmaX gagal dikirim: ${error.localizedMessage ?: "coba lagi"}")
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
