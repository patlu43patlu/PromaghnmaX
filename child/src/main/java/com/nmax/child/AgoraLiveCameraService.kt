package com.nmax.child

import android.app.Notification
import android.app.PendingIntent
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.MetadataChanges
import io.agora.rtc2.ChannelMediaOptions
import io.agora.rtc2.Constants
import io.agora.rtc2.IRtcEngineEventHandler
import io.agora.rtc2.RtcEngine
import io.agora.rtc2.RtcEngineConfig
import io.agora.rtc2.video.VideoEncoderConfiguration
import io.agora.rtc2.video.VideoDenoiserOptions
import io.agora.rtc2.video.LowLightEnhanceOptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Dedicated Agora camera publisher. It does not use MediaProjection and does
 * not share the LiveKit RemoteMediaService or Screen Mirror command channel.
 */
class AgoraLiveCameraService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var isStarting = false
    private var rearmStandbyAfterDestroy = false
    private var engine: RtcEngine? = null
    private var commandListener: ListenerRegistration? = null
    private var standbyCommandListener: ListenerRegistration? = null
    private var hasInitialStandbySnapshot = false
    private var lastStandbyCommandAt = 0L
    private var activeSessionId: String? = null
    private var ownsAgoraEngineLease = false
    private var hasSeenViewer = false
    private var lastCommandAt = 0L
    private var lastAudioCommandAt = 0L
    private var hasAudioCommandBaseline = false
    private var audioEnabled = false
    private var audioActivationPending = false
    private var lastResolutionCommandAt = 0L
    private var hasResolutionCommandBaseline = false

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_PREPARE_STANDBY) {
            val prefs = NmaxPreferences.get(this)
            if (!prefs.getBoolean("remote_standby_enabled", false) ||
                prefs.getBoolean("remote_standby_disabled_by_user", false) ||
                checkSelfPermission(android.Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
                stopSelf()
                return START_NOT_STICKY
            }
            startForegroundCompat("Agora Live Camera siap menerima permintaan Promagh.")
            listenForStandbyCameraRequests()
            return START_STICKY
        }
        if (intent?.action == ACTION_ENABLE_AUDIO) {
            enableAudio()
            return START_NOT_STICKY
        }
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (intent?.action != ACTION_START || engine != null || isStarting) return START_NOT_STICKY

        val sessionId = intent.getStringExtra(EXTRA_SESSION_ID).orEmpty()
        if (!RemoteCameraSessionId.isAgora(sessionId)) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (checkSelfPermission(android.Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            startForegroundCompat("Agora Live Camera gagal: izin kamera belum diberikan.")
            stopSelf()
            return START_NOT_STICKY
        }
        if (!RemoteCameraCaptureLease.acquire("agora", sessionId)) {
            startForegroundCompat("Kamera sedang digunakan provider lain. Akhiri sesi aktif terlebih dahulu.")
            stopSelf()
            return START_NOT_STICKY
        }

        activeSessionId = sessionId
        if (!AgoraRtcEngineLease.acquire("live_camera")) {
            startForegroundCompat("Agora sedang digunakan fitur lain. Tutup sesi Agora lain terlebih dahulu.")
            stopSelf()
            return START_NOT_STICKY
        }
        ownsAgoraEngineLease = true
        startForegroundCompat("Menyiapkan Agora Live Camera…")
        isStarting = true
        val code = NmaxPreferences.get(this).getString("paired_code", null)
            ?.takeIf { it.isNotBlank() }
        if (code == null || !listenForSessionEnd(sessionId)) {
            startForegroundCompat("Kode pemasangan nmaX tidak tersedia.")
            stopSelf()
            return START_NOT_STICKY
        }
        val selectedSlot = RemoteCameraSessionId.agoraSlot(sessionId)
        if (selectedSlot == null) {
            startForegroundCompat("Slot server Agora dari Promagh tidak valid.")
            stopSelf()
            return START_NOT_STICKY
        }

        serviceScope.launch {
            try {
                // nmaX is a follower: it requests only the exact slot encoded by Promagh.
                val session = AgoraLiveCameraTokenClient.requestToken(code, selectedSlot)
                val handler = object : IRtcEngineEventHandler() {
                    override fun onJoinChannelSuccess(channel: String?, uid: Int, elapsed: Int) {
                        serviceScope.launch {
                            AgoraLiveCameraTokenClient.reportActive(code, session.serverSlot)
                        }
                        startForegroundCompat("Kamera nmaX sedang dikirim melalui Agora Server ${session.serverSlot}.")
                    }

                    override fun onUserJoined(uid: Int, elapsed: Int) {
                        hasSeenViewer = true
                        startForegroundCompat("Promagh menerima kamera nmaX melalui Agora.")
                    }

                    override fun onUserOffline(uid: Int, reason: Int) {
                        if (hasSeenViewer) {
                            Log.i(TAG, "Agora viewer left; returning camera service to standby.")
                            rearmStandbyAfterDestroy = true
                            stopSelf()
                        }
                    }

                    override fun onError(err: Int) {
                        if (err == 101) {
                            serviceScope.launch {
                                AgoraLiveCameraTokenClient.reportInvalidCredentials(code, session.serverSlot)
                            }
                        }
                        Log.e(TAG, "Agora camera error=$err ${RtcEngine.getErrorDescription(err)}")
                        startForegroundCompat("Agora Live Camera gagal (kode $err).")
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
                // Apply the default 540p encoder profile before enabling video,
                // so the first frames do not use Agora's implicit encoder defaults.
                val initialVideoConfig = VideoEncoderConfiguration(
                    VideoEncoderConfiguration.VD_960x540,
                    VideoEncoderConfiguration.FRAME_RATE.FRAME_RATE_FPS_15,
                    VideoEncoderConfiguration.STANDARD_BITRATE,
                    VideoEncoderConfiguration.ORIENTATION_MODE.ORIENTATION_MODE_ADAPTIVE
                ).apply {
                    degradationPrefer =
                        VideoEncoderConfiguration.DEGRADATION_PREFERENCE.MAINTAIN_QUALITY
                    advanceOptions = VideoEncoderConfiguration.AdvanceOptions(
                        VideoEncoderConfiguration.ENCODING_PREFERENCE.PREFER_AUTO,
                        VideoEncoderConfiguration.COMPRESSION_PREFERENCE.PREFER_QUALITY,
                        false
                    )
                }
                check(rtc.setVideoEncoderConfiguration(initialVideoConfig) == 0) {
                    "Agora tidak dapat menerapkan konfigurasi encoder awal."
                }
                check(rtc.enableVideo() == 0) { "Agora tidak dapat mengaktifkan video kamera." }
                configureVideoEnhancements(rtc)
                check(rtc.enableLocalAudio(false) == 0) { "Mikrofon nmaX tidak dapat dinonaktifkan saat awal sesi." }
                val options = ChannelMediaOptions().apply {
                    clientRoleType = Constants.CLIENT_ROLE_BROADCASTER
                    publishCameraTrack = true
                    publishMicrophoneTrack = false
                    publishScreenCaptureVideo = false
                    autoSubscribeAudio = false
                    autoSubscribeVideo = false
                }
                val result = rtc.joinChannel(session.token, session.channel, session.uid, options)
                check(result == 0) { "Agora gagal bergabung ke channel (kode $result)." }
            } catch (error: Throwable) {
                if (error is CancellationException) throw error
                Log.e(TAG, "Unable to start Agora Live Camera", error)
                startForegroundCompat("Agora Live Camera gagal: ${error.localizedMessage ?: "periksa koneksi Worker"}")
                stopSelf()
            } finally {
                isStarting = false
            }
        }
        return START_NOT_STICKY
    }

    /**
     * Keep Agora's camera foreground service alive during user-enabled standby.
     * The Firestore listener receives Parent's start command even while nmaX's
     * screen is locked; camera capture begins inside this already-running FGS.
     */
    private fun listenForStandbyCameraRequests() {
        val code = NmaxPreferences.get(this).getString("paired_code", null)
            ?.takeIf { it.isNotBlank() } ?: return
        standbyCommandListener?.remove()
        hasInitialStandbySnapshot = false
        lastStandbyCommandAt = 0L
        standbyCommandListener = FirebaseFirestore.getInstance()
            .collection("pairingCodes").document(code)
            .addSnapshotListener(MetadataChanges.INCLUDE) { snapshot, error ->
                if (error != null || snapshot == null || !snapshot.exists() || snapshot.metadata.isFromCache) {
                    return@addSnapshotListener
                }
                val command = snapshot.getString("remoteCameraCommand") ?: return@addSnapshotListener
                val timestamp = snapshot.getTimestamp("remoteCameraCommandAt") ?: return@addSnapshotListener
                val commandAt = timestamp.seconds * 1_000_000_000L + timestamp.nanoseconds
                val sessionId = snapshot.getString("remoteCameraSessionId").orEmpty()
                if (!RemoteCameraSessionId.isAgora(sessionId)) return@addSnapshotListener
                if (!hasInitialStandbySnapshot) {
                    hasInitialStandbySnapshot = true
                    lastStandbyCommandAt = commandAt
                    val ageMs = System.currentTimeMillis() - timestamp.toDate().time
                    if (command == "start" && ageMs in 0..120_000L) {
                        startRequestedSession(sessionId)
                    }
                    return@addSnapshotListener
                }
                if (commandAt <= lastStandbyCommandAt) return@addSnapshotListener
                lastStandbyCommandAt = commandAt
                if (command == "start") startRequestedSession(sessionId)
            }
    }

    private fun startRequestedSession(sessionId: String) {
        if (!RemoteCameraSessionId.isAgora(sessionId) || engine != null || isStarting) return
        val startIntent = Intent(this, AgoraLiveCameraService::class.java)
            .setAction(ACTION_START)
            .putExtra(EXTRA_SESSION_ID, sessionId)
        onStartCommand(startIntent, 0, 0)
    }

    private fun listenForSessionEnd(sessionId: String): Boolean {
        val code = NmaxPreferences.get(this).getString("paired_code", null)
            ?.takeIf { it.isNotBlank() } ?: return false
        commandListener?.remove()
        commandListener = FirebaseFirestore.getInstance()
            .collection("pairingCodes").document(code)
            .addSnapshotListener(MetadataChanges.INCLUDE) { snapshot, error ->
                if (error != null || snapshot == null || !snapshot.exists()) return@addSnapshotListener
                val currentSessionId = snapshot.getString("remoteCameraSessionId").orEmpty()
                if (currentSessionId != sessionId) {
                    stopSelf()
                    return@addSnapshotListener
                }
                applyAudioCommand(snapshot)
                applyResolutionCommand(snapshot)
                // Run each camera command once: other writes to this document (e.g. heartbeat) re-fire the listener.
                val at = snapshot.getTimestamp("remoteCameraCommandAt") ?: return@addSnapshotListener
                val atNs = at.seconds * 1_000_000_000L + at.nanoseconds
                if (atNs <= lastCommandAt) return@addSnapshotListener
                lastCommandAt = atNs
                when (snapshot.getString("remoteCameraCommand")) {
                    "stop" -> stopSelf()
                    "switch_camera" -> {
                        val result = engine?.switchCamera() ?: -1
                        if (result != 0) startForegroundCompat("Agora gagal mengganti kamera (kode $result).")
                    }
                    "flash_on", "flash_off" -> {
                        val enabled = snapshot.getString("remoteCameraCommand") == "flash_on"
                        val result = engine?.setCameraTorchOn(enabled) ?: -1
                        if (result != 0) startForegroundCompat("Flash tidak tersedia atau kamera belum siap (kode $result).")
                    }
                    else -> {
                        val command = snapshot.getString("remoteCameraCommand").orEmpty()
                        if (command.startsWith("zoom_")) {
                            val requested = command.removePrefix("zoom_").toFloatOrNull()
                            if (requested != null) {
                                val rtc = engine
                                val maximum = rtc?.getCameraMaxZoomFactor() ?: 1f
                                val factor = requested.coerceIn(1f, maximum.coerceAtLeast(1f))
                                val result = rtc?.setCameraZoomFactor(factor) ?: -1
                                if (result < 0) startForegroundCompat("Agora gagal mengubah zoom (kode $result).")
                            }
                        }
                    }
                }
            }
        return true
    }

    private fun applyAudioCommand(snapshot: com.google.firebase.firestore.DocumentSnapshot) {
        if (snapshot.metadata.isFromCache) return
        val at = snapshot.getTimestamp("remoteAudioCommandAt")
        if (!hasAudioCommandBaseline) {
            hasAudioCommandBaseline = true
            lastAudioCommandAt = at?.let { it.seconds * 1_000_000_000L + it.nanoseconds } ?: 0L
            return
        }
        if (at == null) return
        val atNs = at.seconds * 1_000_000_000L + at.nanoseconds
        if (atNs <= lastAudioCommandAt) return
        lastAudioCommandAt = atNs
        when (snapshot.getString("remoteAudioCommand")) {
            "audio_on" -> {
                if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                    audioActivationPending = true
                    startForegroundCompat("Permintaan audio diterima. Ketuk notifikasi ini untuk memberi izin mikrofon.")
                } else {
                    // Match LiveKit: this service already has microphone foreground capability.
                    // The Parent command can enable capture without a notification handoff.
                    enableAudio()
                }
            }
            "audio_off" -> disableAudio()
        }
    }

    private fun applyResolutionCommand(snapshot: com.google.firebase.firestore.DocumentSnapshot) {
        if (snapshot.metadata.isFromCache) return
        val at = snapshot.getTimestamp("remoteCameraResolutionCommandAt")
        if (!hasResolutionCommandBaseline) {
            hasResolutionCommandBaseline = true
            lastResolutionCommandAt = at?.let { it.seconds * 1_000_000_000L + it.nanoseconds } ?: 0L
            return
        }
        if (at == null) return
        val atNs = at.seconds * 1_000_000_000L + at.nanoseconds
        if (atNs <= lastResolutionCommandAt) return
        lastResolutionCommandAt = atNs
        applyResolution(snapshot.getString("remoteCameraResolutionCommand").orEmpty())
    }

    private fun enableAudio() {
        if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            audioActivationPending = true
            startForegroundCompat("Izin mikrofon belum diberikan. Ketuk notifikasi untuk memberi izin.")
            return
        }
        // Ensure microphone FGS capability is active before opening the audio capturer.
        startForegroundCompat("Mengaktifkan mikrofon nmaX…")
        val rtc = engine ?: run {
            startForegroundCompat("Agora belum siap menerima audio.")
            return
        }
        try {
            val enabled = rtc.enableLocalAudio(true)
            if (enabled != 0) {
                startForegroundCompat("nmaX gagal mengaktifkan mikrofon (kode $enabled).")
                return
            }
            val published = rtc.updateChannelMediaOptions(
                ChannelMediaOptions().apply {
                        clientRoleType = Constants.CLIENT_ROLE_BROADCASTER
                        publishCameraTrack = true
                        publishMicrophoneTrack = true
                        publishScreenCaptureVideo = false
                        autoSubscribeAudio = false
                        autoSubscribeVideo = false
                        enableAudioRecordingOrPlayout = true
                    }
            )
            if (published != 0) {
                rtc.enableLocalAudio(false)
                startForegroundCompat("nmaX gagal menerbitkan audio (kode $published).")
                return
            }
            audioEnabled = true
            audioActivationPending = false
            startForegroundCompat("Mikrofon nmaX aktif dan audio dikirim ke Promagh.")
        } catch (error: SecurityException) {
            try {
                rtc.updateChannelMediaOptions(ChannelMediaOptions().apply {
                        clientRoleType = Constants.CLIENT_ROLE_BROADCASTER
                        publishCameraTrack = true
                        publishMicrophoneTrack = false
                        publishScreenCaptureVideo = false
                        autoSubscribeAudio = false
                        autoSubscribeVideo = false
                        enableAudioRecordingOrPlayout = true
                    })
                rtc.enableLocalAudio(false)
            } catch (_: Exception) {}
            audioEnabled = false
            audioActivationPending = true
            startForegroundCompat("Android menolak akses mikrofon. Ketuk notifikasi untuk mengaktifkan ulang audio.")
        } catch (error: Exception) {
            try {
                rtc.updateChannelMediaOptions(ChannelMediaOptions().apply {
                        clientRoleType = Constants.CLIENT_ROLE_BROADCASTER
                        publishCameraTrack = true
                        publishMicrophoneTrack = false
                        publishScreenCaptureVideo = false
                        autoSubscribeAudio = false
                        autoSubscribeVideo = false
                        enableAudioRecordingOrPlayout = true
                    })
                rtc.enableLocalAudio(false)
            } catch (_: Exception) {}
            audioEnabled = false
            audioActivationPending = true
            startForegroundCompat("Gagal mengaktifkan mikrofon: ${error.localizedMessage ?: "kesalahan sistem"}.")
        }
    }

    private fun disableAudio() {
        val rtc = engine
        if (rtc != null) {
            try {
                rtc.updateChannelMediaOptions(
                    ChannelMediaOptions().apply {
                        clientRoleType = Constants.CLIENT_ROLE_BROADCASTER
                        publishCameraTrack = true
                        publishMicrophoneTrack = false
                        publishScreenCaptureVideo = false
                        autoSubscribeAudio = false
                        autoSubscribeVideo = false
                        enableAudioRecordingOrPlayout = true
                    }
                )
                rtc.enableLocalAudio(false)
            } catch (error: Exception) {
                Log.w(TAG, "Unable to disable Agora microphone cleanly", error)
            }
        }
        audioEnabled = false
        audioActivationPending = false
        startForegroundCompat("Mikrofon nmaX mati.")
    }

    private fun configureVideoEnhancements(rtc: RtcEngine) {
        // Apply denoising first: Agora requires high-quality AUTO denoising
        // before high-quality AUTO low-light enhancement.
        val denoiserResult = try {
            rtc.setVideoDenoiserOptions(
                true,
                VideoDenoiserOptions(
                    VideoDenoiserOptions.VIDEO_DENOISER_AUTO,
                    VideoDenoiserOptions.VIDEO_DENOISER_LEVEL_HIGH_QUALITY
                )
            )
        } catch (error: LinkageError) {
            Log.w(TAG, "Agora video denoiser extension is unavailable; continuing without it.", error)
            -1
        } catch (error: Exception) {
            Log.w(TAG, "Unable to enable Agora video denoiser; continuing without it.", error)
            -1
        }

        if (denoiserResult != 0) {
            Log.w(TAG, "Agora video denoiser was not enabled (code $denoiserResult). Low-light enhancement skipped.")
            return
        }

        val lowLightResult = try {
            rtc.setLowlightEnhanceOptions(
                true,
                LowLightEnhanceOptions(
                    LowLightEnhanceOptions.LOW_LIGHT_ENHANCE_AUTO,
                    LowLightEnhanceOptions.LOW_LIGHT_ENHANCE_LEVEL_HIGH_QUALITY
                )
            )
        } catch (error: LinkageError) {
            Log.w(TAG, "Agora low-light extension is unavailable; continuing without it.", error)
            -1
        } catch (error: Exception) {
            Log.w(TAG, "Unable to enable Agora low-light enhancement; continuing without it.", error)
            -1
        }

        if (lowLightResult != 0) {
            Log.w(TAG, "Agora low-light enhancement was not enabled (code $lowLightResult).")
        }
    }

    private fun applyResolution(resolution: String) {
        val dimensions = when (resolution) {
            "360p" -> VideoEncoderConfiguration.VD_640x360
            "540p" -> VideoEncoderConfiguration.VD_960x540
            "720p" -> VideoEncoderConfiguration.VD_1280x720
            else -> return
        }
        val config = VideoEncoderConfiguration(
            dimensions,
            VideoEncoderConfiguration.FRAME_RATE.FRAME_RATE_FPS_15,
            VideoEncoderConfiguration.STANDARD_BITRATE,
            VideoEncoderConfiguration.ORIENTATION_MODE.ORIENTATION_MODE_ADAPTIVE
        )
        // Prioritize image detail: under constrained bandwidth, reduce frame rate before sacrificing resolution.
        config.degradationPrefer = VideoEncoderConfiguration.DEGRADATION_PREFERENCE.MAINTAIN_QUALITY
        config.advanceOptions = VideoEncoderConfiguration.AdvanceOptions(
            VideoEncoderConfiguration.ENCODING_PREFERENCE.PREFER_AUTO,
            VideoEncoderConfiguration.COMPRESSION_PREFERENCE.PREFER_QUALITY,
            false
        )
        val result = engine?.setVideoEncoderConfiguration(config) ?: -1
        if (result != 0) startForegroundCompat("Agora gagal mengubah resolusi (kode $result).")
    }

    private fun startForegroundCompat(message: String) {
        val notificationBuilder = (if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, CHANNEL_ID)
            else Notification.Builder(this))
            .setSmallIcon(android.R.drawable.ic_menu_camera)
            .setContentTitle("nmaX • Agora Live Camera")
            .setContentText(message)
            .setOngoing(true)
            .setCategory(Notification.CATEGORY_SERVICE)
        if (Build.VERSION.SDK_INT >= 23 && audioActivationPending) {
            val openAudioIntent = Intent(this, AgoraLiveCameraAudioActivationActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            val pendingIntent = PendingIntent.getActivity(
                this, 7531, openAudioIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            notificationBuilder.setContentIntent(pendingIntent)
        }
        val notification = notificationBuilder.build()
        if (Build.VERSION.SDK_INT >= 29) {
            // Match RemoteMediaService's LiveKit standby service: retain microphone
            // foreground capability for the camera session while capture stays disabled.
            val hasMicrophonePermission =
                checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
            val serviceTypes = ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA or
                (if (hasMicrophonePermission) ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else 0)
            startForeground(NOTIFICATION_ID, notification, serviceTypes)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel(CHANNEL_ID, "Agora Live Camera", NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    override fun onDestroy() {
        commandListener?.remove()
        commandListener = null
        standbyCommandListener?.remove()
        standbyCommandListener = null
        engine?.let { rtc ->
            try { rtc.leaveChannel() } catch (_: Exception) {}
        }
        engine = null
        serviceScope.cancel()
        if (ownsAgoraEngineLease) {
            try { RtcEngine.destroy() } catch (_: Exception) {}
            AgoraRtcEngineLease.release("live_camera")
        }
        ownsAgoraEngineLease = false
        activeSessionId?.let { RemoteCameraCaptureLease.release("agora", it) }
        activeSessionId = null
        stopForeground(true)
        if (rearmStandbyAfterDestroy) {
            val prefs = NmaxPreferences.get(this)
            if (prefs.getBoolean("remote_standby_enabled", false) &&
                !prefs.getBoolean("remote_standby_disabled_by_user", false)) {
                android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                    try {
                        val prepareIntent = Intent(
                            applicationContext,
                            AgoraLiveCameraService::class.java
                        ).setAction(ACTION_PREPARE_STANDBY)
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                            applicationContext.startForegroundService(prepareIntent)
                        } else {
                            applicationContext.startService(prepareIntent)
                        }
                    } catch (error: Exception) {
                        Log.w(TAG, "Unable to restore Agora camera standby", error)
                    }
                }, 900L)
            }
        }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_PREPARE_STANDBY = "com.nmax.child.AGORALIVE_CAMERA_PREPARE_STANDBY"
        const val ACTION_START = "com.nmax.child.AGORALIVE_CAMERA_START"
        const val ACTION_STOP = "com.nmax.child.AGORALIVE_CAMERA_STOP"
        const val ACTION_ENABLE_AUDIO = "com.nmax.child.AGORALIVE_CAMERA_ENABLE_AUDIO"
        const val EXTRA_SESSION_ID = "agora_live_camera_session_id"
        private const val CHANNEL_ID = "nmax_agora_live_camera"
        private const val NOTIFICATION_ID = 7530
        private const val TAG = "AgoraLiveCamera"
    }
}
