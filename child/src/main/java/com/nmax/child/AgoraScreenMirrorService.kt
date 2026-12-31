package com.nmax.child

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.IBinder
import android.util.Log
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import io.agora.rtc2.ChannelMediaOptions
import io.agora.rtc2.Constants
import io.agora.rtc2.IRtcEngineEventHandler
import io.agora.rtc2.RtcEngine
import io.agora.rtc2.RtcEngineConfig
import io.agora.rtc2.ScreenCaptureParameters
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

/** Isolated Agora sender. Credentials and tokens are issued by the Worker, never stored locally. */
class AgoraScreenMirrorService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var engine: RtcEngine? = null
    private var projection: MediaProjection? = null
    private var projectionCallback: MediaProjection.Callback? = null
    private var commandListener: ListenerRegistration? = null
    private var sessionCommandAtMs: Long = 0L
    private var ownsAgoraEngineLease = false
    private var started = false
    private var lastAppliedResolution = "720p"
    private var lastResolutionCommandAtMs = 0L
    private var audioCaptureEnabled = false
    private var lastParentHeartbeatAtMs = 0L
    private var parentHeartbeatWatchJob: Job? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        startForegroundCompat("Menyiapkan pencerminan layar Agora…")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (intent?.action != ACTION_START || started) return START_NOT_STICKY
        started = true
        sessionCommandAtMs = intent.getLongExtra(EXTRA_SESSION_COMMAND_AT_MS, System.currentTimeMillis())
        if (!AgoraRtcEngineLease.acquire("screen_mirror")) {
            startForegroundCompat("Agora sedang digunakan fitur lain. Tutup sesi Agora lain terlebih dahulu.")
            stopSelf()
            return START_NOT_STICKY
        }
        ownsAgoraEngineLease = true

        val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, 0)
        val resultData = if (Build.VERSION.SDK_INT >= 33) {
            intent.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(EXTRA_RESULT_DATA)
        }
        if (resultCode != android.app.Activity.RESULT_OK || resultData == null) {
            stopSelf()
            return START_NOT_STICKY
        }

        serviceScope.launch {
            try {
                val code = NmaxPreferences.get(this@AgoraScreenMirrorService)
                    .getString("paired_code", null)?.takeIf { it.matches(Regex("^[0-9]{8}$")) }
                    ?: throw IllegalStateException("Kode pemasangan nmaX tidak tersedia.")
                check(startListeningForStopCommand(code, sessionCommandAtMs)) {
                    "Listener perintah Cermin Agora tidak dapat dimulai."
                }

                // Worker resolves the exact slot from the session created by Parent.
                // No server-slot field is written to or read from Firestore.
                audioCaptureEnabled = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
                    checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED
                val tokenSession = AgoraScreenMirrorTokenClient.requestToken(code)
                val commandSnapshot = FirebaseFirestore.getInstance()
                    .collection("pairingCodes").document(code).get().await()
                val requestedResolution = commandSnapshot.getString("remoteScreenResolutionCommand")
                    ?.takeIf { it in setOf("360p", "480p", "720p") } ?: "720p"
                val captureWidth = when (requestedResolution) {
                    "360p" -> 360
                    "480p" -> 480
                    else -> 720
                }
                lastAppliedResolution = requestedResolution
                lastResolutionCommandAtMs = commandSnapshot.getTimestamp("remoteScreenResolutionCommandAt")
                    ?.toDate()?.time ?: 0L
                val manager = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                val mediaProjection = manager.getMediaProjection(resultCode, resultData)
                    ?: throw IllegalStateException("Izin MediaProjection tidak dapat digunakan.")
                projection = mediaProjection
                val callback = object : MediaProjection.Callback() {
                    override fun onStop() {
                        Log.w(TAG, "MediaProjection dihentikan sistem.")
                        stopSelf()
                    }
                }
                projectionCallback = callback
                mediaProjection.registerCallback(callback, android.os.Handler(mainLooper))

                val handler = object : IRtcEngineEventHandler() {
                    override fun onJoinChannelSuccess(channel: String?, uid: Int, elapsed: Int) {
                        startForegroundCompat(
                        if (audioCaptureEnabled) "Layar dan audio internal nmaX sedang dibagikan melalui Agora."
                        else "Layar nmaX dibagikan. Izin audio internal belum diberikan."
                    )
                    }
                    override fun onError(err: Int) {
                        Log.e(TAG, "Agora sender error=$err ${RtcEngine.getErrorDescription(err)}")
                        startForegroundCompat("Agora gagal mengirim layar (kode $err).")
                    }
                }
                val engineConfig = RtcEngineConfig().apply {
                    mContext = applicationContext
                    mAppId = tokenSession.appId
                    mEventHandler = handler
                    mChannelProfile = Constants.CHANNEL_PROFILE_LIVE_BROADCASTING
                }
                val rtc = RtcEngine.create(engineConfig)
                engine = rtc
                rtc.enableVideo()

                if (audioCaptureEnabled) {
                    check(rtc.setAudioScenario(Constants.AUDIO_SCENARIO_GAME_STREAMING) == 0) {
                        "Agora tidak dapat mengatur skenario audio sistem."
                    }
                    check(rtc.enableAudio() == 0) {
                        "Modul audio Agora tidak dapat diaktifkan."
                    }
                }
                val capture = createCaptureParameters(captureWidth)
                check(rtc.setExternalMediaProjection(mediaProjection) == 0) {
                    "Agora tidak dapat memakai izin MediaProjection Android."
                }
                check(rtc.startScreenCapture(capture) == 0) { "Agora tidak dapat memulai screen capture." }
                // Re-read after capture starts so a resolution command received during
                // engine initialization is not lost by the Firestore listener.
                syncLatestResolution(code)

                val options = ChannelMediaOptions().apply {
                    clientRoleType = Constants.CLIENT_ROLE_BROADCASTER
                    publishScreenCaptureVideo = true
                    publishScreenCaptureAudio = audioCaptureEnabled
                    publishCameraTrack = false
                    publishMicrophoneTrack = false
                    autoSubscribeAudio = false
                    autoSubscribeVideo = false
                }
                check(rtc.joinChannel(tokenSession.token, tokenSession.channel, tokenSession.uid, options) == 0) {
                    "Agora gagal bergabung ke channel."
                }
            } catch (error: Throwable) {
                Log.e(TAG, "Unable to start Agora screen mirror", error)
                startForegroundCompat("Pencerminan Agora gagal: ${error.localizedMessage ?: "periksa konfigurasi"}")
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    private fun startListeningForStopCommand(code: String, sessionStartedAtMs: Long): Boolean {
        commandListener?.remove()
        commandListener = FirebaseFirestore.getInstance().collection("pairingCodes").document(code)
            .addSnapshotListener { snapshot, error ->
                if (error != null || snapshot == null || !snapshot.exists()) return@addSnapshotListener
                val command = snapshot.getString("remoteScreenCommand")
                val commandAtMs = snapshot.getTimestamp("remoteScreenCommandAt")?.toDate()?.time ?: return@addSnapshotListener
                snapshot.getTimestamp("remoteScreenResolutionCommandAt")?.toDate()?.time?.let {
                    lastParentHeartbeatAtMs = it
                }
                if (command == "screen_off" && commandAtMs > sessionStartedAtMs) {
                    Log.i(TAG, "Stopping for current-session screen_off command.")
                    stopSelf()
                    return@addSnapshotListener
                }
                val resolutionAtMs = snapshot.getTimestamp("remoteScreenResolutionCommandAt")?.toDate()?.time ?: 0L
                val resolution = snapshot.getString("remoteScreenResolutionCommand")
                    ?.takeIf { it in setOf("360p", "480p", "720p") } ?: return@addSnapshotListener
                if (resolutionAtMs > lastResolutionCommandAtMs && resolution != lastAppliedResolution) {
                    // Do not consume the command until the Agora capture engine is ready
                    // and confirms that the new parameters were accepted.
                    if (applyScreenCaptureResolution(resolution)) {
                        lastResolutionCommandAtMs = resolutionAtMs
                        lastAppliedResolution = resolution
                        startForegroundCompat("Resolusi layar diubah ke $resolution.")
                    }
                }
            }
        parentHeartbeatWatchJob?.cancel()
        parentHeartbeatWatchJob = serviceScope.launch {
            val watchStartedAt = System.currentTimeMillis()
            while (isActive) {
                delay(5_000)
                val lastHeartbeat = lastParentHeartbeatAtMs
                val referenceTime = if (lastHeartbeat > 0L) lastHeartbeat else watchStartedAt
                if (System.currentTimeMillis() - referenceTime > 75_000L) {
                    Log.w(TAG, "Parent heartbeat expired; stopping screen sharing.")
                    stopSelf()
                    break
                }
            }
        }
        return true
    }

    private fun createCaptureParameters(width: Int): ScreenCaptureParameters =
        ScreenCaptureParameters().apply {
            captureVideo = true
            captureAudio = audioCaptureEnabled
            val display = resources.displayMetrics
            videoCaptureParameters.width = width
            videoCaptureParameters.height = (width.toFloat() * display.heightPixels / display.widthPixels)
                .toInt().coerceIn(width, width * 2)
            videoCaptureParameters.framerate = 15
            videoCaptureParameters.bitrate = when (width) {
                360 -> 450
                480 -> 600
                else -> 900
            }
        }

    private suspend fun syncLatestResolution(code: String) {
        try {
            val snapshot = FirebaseFirestore.getInstance().collection("pairingCodes")
                .document(code).get().await()
            val resolutionAtMs = snapshot.getTimestamp("remoteScreenResolutionCommandAt")
                ?.toDate()?.time ?: return
            val resolution = snapshot.getString("remoteScreenResolutionCommand")
                ?.takeIf { it in setOf("360p", "480p", "720p") } ?: return
            if (resolutionAtMs > lastResolutionCommandAtMs && resolution != lastAppliedResolution) {
                if (applyScreenCaptureResolution(resolution)) {
                    lastResolutionCommandAtMs = resolutionAtMs
                    lastAppliedResolution = resolution
                }
            }
        } catch (error: Exception) {
            Log.w(TAG, "Unable to sync latest screen resolution command", error)
        }
    }

    private fun applyScreenCaptureResolution(resolution: String): Boolean {
        val width = when (resolution) {
            "360p" -> 360
            "480p" -> 480
            "720p" -> 720
            else -> return false
        }
        val rtc = engine ?: return false
        return try {
            // Agora 4.x exposes an in-place update API. This keeps the existing
            // MediaProjection session alive instead of stopping and restarting it.
            rtc.updateScreenCaptureParameters(createCaptureParameters(width)) == 0
        } catch (error: Exception) {
            Log.e(TAG, "Unable to change screen capture resolution", error)
            false
        }
    }

    private fun startForegroundCompat(message: String) {
        val notification = (if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, CHANNEL_ID)
            else Notification.Builder(this))
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .setContentTitle("nmaX • Agora Screen Mirror")
            .setContentText(message)
            .setOngoing(true)
            .setCategory(Notification.CATEGORY_SERVICE)
            .build()
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        } else startForeground(NOTIFICATION_ID, notification)
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel(CHANNEL_ID, "Agora Screen Mirror", NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    override fun onDestroy() {
        serviceScope.cancel()
        commandListener?.remove()
        commandListener = null
        parentHeartbeatWatchJob?.cancel()
        parentHeartbeatWatchJob = null
        projectionCallback?.let { callback -> try { projection?.unregisterCallback(callback) } catch (_: Exception) {} }
        projectionCallback = null
        engine?.let { rtc ->
            try { rtc.stopScreenCapture() } catch (_: Exception) {}
            try { rtc.leaveChannel() } catch (_: Exception) {}
        }
        engine = null
        if (ownsAgoraEngineLease) {
            try { RtcEngine.destroy() } catch (_: Exception) {}
            AgoraRtcEngineLease.release("screen_mirror")
        }
        ownsAgoraEngineLease = false
        try { projection?.stop() } catch (_: Exception) {}
        projection = null
        stopForeground(true)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_START = "com.nmax.child.AGORASCREEN_START"
        const val ACTION_STOP = "com.nmax.child.AGORASCREEN_STOP"
        const val EXTRA_RESULT_CODE = "agora_screen_result_code"
        const val EXTRA_RESULT_DATA = "agora_screen_result_data"
        const val EXTRA_SESSION_COMMAND_AT_MS = "agora_screen_session_command_at_ms"
        private const val CHANNEL_ID = "nmax_agora_screen_mirror"
        private const val NOTIFICATION_ID = 7520
        private const val TAG = "AgoraScreenMirror"
    }
}
