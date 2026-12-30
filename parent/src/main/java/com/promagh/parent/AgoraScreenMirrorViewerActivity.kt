package com.promagh.parent

import android.app.Activity
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.view.SurfaceView
import android.widget.TextView
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import io.agora.rtc2.ChannelMediaOptions
import io.agora.rtc2.Constants
import io.agora.rtc2.IRtcEngineEventHandler
import io.agora.rtc2.RtcEngine
import io.agora.rtc2.RtcEngineConfig
import io.agora.rtc2.video.VideoCanvas

/**
 * Separate audience-only viewer for the experimental Agora Screen Mirror path.
 * It intentionally does not instantiate or alter the existing LiveKit viewer.
 */
class AgoraScreenMirrorViewerActivity : Activity() {
    private var engine: RtcEngine? = null
    private var pairingCode: String? = null
    private var requestedChild = false
    private var screenRequestSent = false
    private var ownsInstance = false
    private lateinit var status: TextView
    private lateinit var videoContainer: FrameLayout
    private var remoteSurface: SurfaceView? = null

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
        val title = TextView(this).apply {
            text = "Screen Mirror • Agora"
            textSize = 18f
            setTextColor(Color.WHITE)
        }
        val close = TextView(this).apply {
            text = "Tutup"
            textSize = 14f
            setTextColor(Color.WHITE)
            setPadding(dp(16), dp(8), dp(4), dp(8))
            setOnClickListener { endSessionByUser() }
        }
        header.addView(title, LinearLayout.LayoutParams(0, -2, 1f))
        header.addView(close)
        root.addView(header)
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
        val config = AgoraScreenMirrorConfigStore.load(this)
        if (config == null || config.uid <= 0) {
            showStatus("Konfigurasi Agora penerima belum lengkap. Periksa App ID, channel, UID, dan token.")
            return
        }

        try {
            val handler = object : IRtcEngineEventHandler() {
                override fun onJoinChannelSuccess(channel: String?, uid: Int, elapsed: Int) {
                    runOnUiThread {
                        showStatus("Terhubung. Menunggu nmaX menyetujui izin berbagi layar…")
                        if (!screenRequestSent) {
                            screenRequestSent = true
                            requestedChild = true
                            sendScreenCommand(code, "screen_on")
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
                    runOnUiThread {
                        showStatus("Koneksi Agora gagal (kode $err): ${RtcEngine.getErrorDescription(err)}")
                    }
                }
            }
            val rtcConfig = RtcEngineConfig().apply {
                mContext = applicationContext
                mAppId = config.appId
                mEventHandler = handler
                mChannelProfile = Constants.CHANNEL_PROFILE_LIVE_BROADCASTING
            }
            val rtc = RtcEngine.create(rtcConfig)
            engine = rtc
            rtc.enableVideo()
            val options = ChannelMediaOptions().apply {
                clientRoleType = Constants.CLIENT_ROLE_AUDIENCE
                autoSubscribeVideo = true
                autoSubscribeAudio = false
                publishCameraTrack = false
                publishMicrophoneTrack = false
                publishScreenCaptureVideo = false
            }
            val result = rtc.joinChannel(config.token, config.channel, config.uid, options)
            check(result == 0) { "Agora gagal bergabung ke channel (kode $result)." }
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

    private fun sendScreenCommand(code: String, command: String) {
        if (command == "screen_on") requestedChild = true
        // Matching server timestamps mark Agora using only fields already allowed by Firestore Rules.
        // Agora captureAudio remains disabled; audio_on is only an internal provider marker.
        FirebaseFirestore.getInstance().collection("pairingCodes").document(code)
            .update(
                "remoteScreenCommand", command,
                "remoteScreenCommandAt", FieldValue.serverTimestamp(),
                "remoteScreenAudioCommand", if (command == "screen_on") "audio_on" else "audio_off",
                "remoteScreenAudioCommandAt", FieldValue.serverTimestamp(),
                "remoteScreenResolutionCommand", "240p",
                "remoteScreenResolutionCommandAt", FieldValue.serverTimestamp()
            )
            .addOnFailureListener { showStatus("Perintah ke nmaX gagal dikirim: ${it.localizedMessage ?: "coba lagi"}") }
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
    override fun onBackPressed() {
        endSessionByUser()
    }

    override fun onDestroy() {
        if (!ownsInstance) {
            super.onDestroy()
            return
        }
        // Lifecycle destruction alone must not terminate the Child's live session.
        engine?.let { rtc ->
            try { rtc.leaveChannel() } catch (_: Exception) {}
        }
        engine = null
        try { RtcEngine.destroy() } catch (_: Exception) {}
        AgoraRtcEngineLease.release("screen_mirror")
        activeInstance = false
        super.onDestroy()
    }

    companion object {
        @Volatile private var activeInstance = false
        const val EXTRA_PAIRING_CODE = "agora_screen_pairing_code"
    }
}
