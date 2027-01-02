package com.nmax.child

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.CameraSelector
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleService
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioManager
import android.media.MediaRecorder
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Source
import io.livekit.android.AudioOptions
import io.livekit.android.LiveKit
import io.livekit.android.LiveKitOverrides
import io.livekit.android.RoomOptions
import io.livekit.android.audio.AudioSwitchHandler
import io.livekit.android.room.Room
import io.livekit.android.events.RoomEvent
import io.livekit.android.events.collect
import io.livekit.android.room.participant.VideoTrackPublishDefaults
import io.livekit.android.room.participant.VideoTrackPublishOptions
import io.livekit.android.room.track.CameraPosition
import io.livekit.android.room.track.LocalVideoTrack
import io.livekit.android.room.track.LocalVideoTrackOptions
import io.livekit.android.room.track.Track
import io.livekit.android.room.track.VideoPreset169
import io.livekit.android.room.track.VideoPreset
import io.livekit.android.room.track.VideoCaptureParameter
import io.livekit.android.room.track.VideoEncoding
import io.livekit.android.room.track.video.CameraCapturerUtils
import livekit.org.webrtc.CameraXHelper
import livekit.org.webrtc.CameraXProvider
import livekit.org.webrtc.getCameraX
import livekit.org.webrtc.VideoSink
import livekit.org.webrtc.RtpParameters
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.tasks.await
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * User-enabled, visible foreground standby. Parent commands may start/stop a
 * media session while this service is active. Android's persistent notification
 * keeps the Child informed and provides an immediate disable action.
 */
@OptIn(ExperimentalCamera2Interop::class)
class RemoteMediaService : LifecycleService() {
    private var cameraProvider: CameraXProvider? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var room: Room? = null
    // Separate LiveKit room for the standalone microphone-only audio feature.
    // It never shares the camera room or camera command state.
    private var standaloneAudioRoom: Room? = null
    private var standaloneAudioMicEnabled = false
    private var standaloneAudioParentWaitJob: Job? = null
    private var standaloneAudioConnectJob: Job? = null
    private var standaloneAudioEventsJob: Job? = null
    private var lastStandaloneAudioCommandAt = 0L
    private var roomEventsJob: Job? = null
    private var cameraViewerWaitJob: Job? = null
    private var networkRecoveryJob: Job? = null
    private var cameraSessionLimitJob: Job? = null
    private var defaultNetworkCallback: ConnectivityManager.NetworkCallback? = null
    private var lastDefaultNetwork: Network? = null
    private var lastRoomReconnectedAt = 0L
    private var currentServerSlot = 0
    private var pendingCameraPosition: CameraPosition? = null
    private var connectJob: Job? = null
    private var connectingSlot = 0
    private var cameraZoomRatio = 1f
    private var cameraSwitchJob: Job? = null
    private var pendingCameraSwitches = 0
    private var commandListener: ListenerRegistration? = null
    private var lastCommandAt = 0L
    private var activeCameraSessionId: String? = null
    private var lastAudioCommandAt = 0L
    private var lastResolutionCommandAt = 0L
    private var resolutionChangeJob: Job? = null
    private var currentCameraResolution = "540p"
    private var pendingRemoteResolution: String? = null
    private var pendingAudioEnabled = false
    private var remoteCameraReady = false
    private var adaptiveExposureSink: VideoSink? = null
    private var adaptiveExposureTrack: LocalVideoTrack? = null
    private var adaptiveExposureCamera: androidx.camera.core.Camera? = null
    private var adaptiveExposureJob: Job? = null
    private var processedCameraTrack: LocalVideoTrack? = null
    private var cameraEnhancementProcessor: NaturalCameraEnhancementProcessor? = null
    private var cameraFpsTrack: LocalVideoTrack? = null
    private var cameraFpsJob: Job? = null
    private var cameraRtcStatsJob: Job? = null
    private val cameraFpsFrameCount = AtomicInteger(0)
    @Volatile private var cameraSourceFps: Int? = null
    @Volatile private var cameraSourceWidth = 0
    @Volatile private var cameraSourceHeight = 0
    @Volatile private var cameraSourceMaxFrameGapMs = 0L
    private val cameraSourceLastFrameAt = AtomicLong(0L)

    override fun onCreate() {
        super.onCreate()
        lastStandaloneAudioCommandAt = NmaxPreferences.get(this)
            .getLong("last_standalone_audio_command_at", 0L)
        CameraDiagnostics.record(this@RemoteMediaService, "SERVICE_CREATED", "RemoteMediaService dibuat")
        createNotificationChannel()
        val provider = CameraXHelper.createCameraProvider(this)
        if (provider.isSupported(application)) {
            CameraCapturerUtils.registerCameraProvider(provider)
            cameraProvider = provider
            CameraDiagnostics.record(this@RemoteMediaService, "CAMERAX_PROVIDER_READY", "CameraX provider didukung")
        } else {
            CameraDiagnostics.record(this@RemoteMediaService, "CAMERAX_PROVIDER_UNSUPPORTED", "CameraX provider tidak didukung")
        }
        registerDefaultNetworkMonitor()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // LifecycleService must receive this callback so its Lifecycle reaches STARTED.
        // CameraX binds its Preview use case to this lifecycle; without super, the
        // camera may appear opened while no frames are delivered to WebRTC.
        super.onStartCommand(intent, flags, startId)
        CameraDiagnostics.record(this@RemoteMediaService, "SERVICE_START_COMMAND", "action=${intent?.action ?: "null"}")
        val prefs = NmaxPreferences.get(this)
        if (intent?.action == ACTION_DISABLE_STANDBY) {
            prefs.edit()
                .putBoolean("remote_standby_enabled", false)
                .putBoolean("remote_standby_disabled_by_user", true)
                .apply()
            stopSelf()
            return START_NOT_STICKY
        }
        val retryCameraRequest = intent?.action == ACTION_RETRY_CAMERA_SESSION
        val shouldRun = intent?.action == ACTION_ENABLE_STANDBY || retryCameraRequest ||
            (intent == null && prefs.getBoolean("remote_standby_enabled", false))
        if (!shouldRun) {
            stopSelf()
            return START_NOT_STICKY
        }
        prefs.edit().putBoolean("remote_standby_enabled", true).apply()
        if (checkSelfPermission(android.Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED ||
            checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            prefs.edit().putBoolean("remote_standby_enabled", false).apply()
            stopSelf()
            return START_NOT_STICKY
        }

        CameraDiagnostics.record(this@RemoteMediaService, "STANDBY_STARTED", "Mode siaga kamera aktif")
        startVisibleForeground("Mode siaga aktif. Parent dapat meminta sesi Remote Camera.")
        // Arm an independent recovery alarm for the media service as well as the
        // device-status watchdog. This covers task removal while a camera session is live.
        scheduleMediaRecovery(WATCHDOG_INTERVAL_MS)
        val code = NmaxPreferences.get(this)
            .getString("paired_code", null)
        if (code.isNullOrBlank()) {
            updateNotification("Perangkat Child belum dipasangkan.")
            prefs.edit().putBoolean("remote_standby_enabled", false).apply()
            stopSelf()
            return START_NOT_STICKY
        }

        commandListener?.remove()
        commandListener = FirebaseFirestore.getInstance()
            .collection("pairingCodes").document(code)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    updateNotification("Mode siaga: koneksi perintah terputus. Menunggu tersambung kembali.")
                    return@addSnapshotListener
                }
                if (snapshot == null || !snapshot.exists()) return@addSnapshotListener

                // Standalone one-way audio is isolated from Live Camera's microphone toggle.
                val standaloneAudioCommand = snapshot.getString("remoteAudioSessionCommand")
                val standaloneAudioTimestamp = snapshot.getTimestamp("remoteAudioSessionCommandAt")
                if (standaloneAudioCommand != null && standaloneAudioTimestamp != null) {
                    val commandAt = standaloneAudioTimestamp.seconds * 1_000_000_000L + standaloneAudioTimestamp.nanoseconds
                    if (commandAt > lastStandaloneAudioCommandAt) {
                        lastStandaloneAudioCommandAt = commandAt
                        NmaxPreferences.get(this@RemoteMediaService).edit()
                            .putLong("last_standalone_audio_command_at", commandAt)
                            .apply()
                        when (standaloneAudioCommand) {
                            "start" -> beginStandaloneAudioSession(code)
                            "stop" -> stopStandaloneAudioSession()
                        }
                    }
                }

                // Audio has its own command and timestamp. It is intentionally
                // independent from the camera command so video never starts the mic.
                val audioCommand = snapshot.getString("remoteAudioCommand")
                val audioTimestamp = snapshot.getTimestamp("remoteAudioCommandAt")
                if (audioCommand != null && audioTimestamp != null) {
                    val audioAt = audioTimestamp.seconds * 1_000_000_000L + audioTimestamp.nanoseconds
                    if (audioAt > lastAudioCommandAt) {
                        lastAudioCommandAt = audioAt
                        when (audioCommand) {
                            "audio_on" -> setRemoteMicrophone(true)
                            "audio_off" -> setRemoteMicrophone(false)
                        }
                    }
                }

                val command = snapshot.getString("remoteCameraCommand")
                val commandTimestamp = snapshot.getTimestamp("remoteCameraCommandAt")
                val commandSessionId = snapshot.getString("remoteCameraSessionId").orEmpty()
                if (command != null && commandTimestamp != null &&
                    RemoteCameraSessionId.isLiveKit(commandSessionId)) {
                    val commandAt = commandTimestamp.seconds * 1_000_000_000L + commandTimestamp.nanoseconds
                    if (commandAt > lastCommandAt) {
                        lastCommandAt = commandAt
                        when (command) {
                            "start" -> {
                                val commandExpiryMs = snapshot.getTimestamp("remoteCameraCommandExpiresAt")
                                    ?.toDate()?.time ?: 0L
                                val expiredSessionId = NmaxPreferences.get(this@RemoteMediaService)
                                    .getString(KEY_CAMERA_SESSION_EXPIRED_ID, null)
                                // Expiry is evaluated against Worker time after nmaX
                                // obtains its own authoritative time sample with the token response.
                                if (commandExpiryMs > 0L && expiredSessionId != commandSessionId) {
                                    val sharedStartedAt = snapshot.getTimestamp("remoteCameraSessionStartedAt")
                                        ?.toDate()?.time ?: commandTimestamp.toDate().time
                                    beginRemoteSession(
                                        code,
                                        snapshot.getLong("remoteCameraServerSlot")?.toInt() ?: 0,
                                        commandSessionId,
                                        sessionStartedAtWallClockMs = sharedStartedAt,
                                        commandExpiresAtWallClockMs = commandExpiryMs
                                    )
                                } else {
                                    CameraDiagnostics.record(
                                        this@RemoteMediaService,
                                        "STALE_CAMERA_START_IGNORED",
                                        "START diabaikan karena kedaluwarsa, terlalu lama, atau sesi sudah berakhir"
                                    )
                                }
                            }
                            "stop" -> if (activeCameraSessionId == commandSessionId) stopRemoteSession()
                            "switch_camera" -> if (activeCameraSessionId == commandSessionId) switchRemoteCamera()
                            "flash_on" -> if (activeCameraSessionId == commandSessionId) setRemoteFlash(true)
                            "flash_off" -> if (activeCameraSessionId == commandSessionId) setRemoteFlash(false)
                            else -> if (activeCameraSessionId == commandSessionId && command.startsWith("zoom_")) {
                                command.removePrefix("zoom_").toFloatOrNull()?.let {
                                    cameraZoomRatio = it.coerceIn(1f, 3f)
                                    applyCameraZoom()
                                }
                            }
                        }
                    }
                }
                val resolutionCommand = snapshot.getString("remoteCameraResolutionCommand")
                val resolutionTimestamp = snapshot.getTimestamp("remoteCameraResolutionCommandAt")
                if (resolutionCommand != null && resolutionTimestamp != null &&
                    RemoteCameraSessionId.isLiveKit(activeCameraSessionId)) {
                    val resolutionAt = resolutionTimestamp.seconds * 1_000_000_000L + resolutionTimestamp.nanoseconds
                    if (resolutionAt > lastResolutionCommandAt) {
                        lastResolutionCommandAt = resolutionAt
                        if (resolutionCommand in listOf("360p", "540p", "720p")) {
                            applyRemoteResolution(resolutionCommand)
                        }
                    }
                }
            }
        if (retryCameraRequest) {
            val requestedSlot = intent?.getIntExtra(EXTRA_SERVER_SLOT, 0) ?: 0
            val requestedSessionId = intent?.getStringExtra(EXTRA_SESSION_ID).orEmpty()
            beginRemoteSession(code, requestedSlot, requestedSessionId)
        }
        return START_STICKY
    }

    /** Starts an independent microphone-only LiveKit publisher for Audio Satu Arah. */
    private fun beginStandaloneAudioSession(code: String) {
        if (room != null || connectJob?.isActive == true) {
            updateNotification("Audio Satu Arah tidak dapat dimulai selama sesi Live Camera aktif.")
            return
        }
        if (standaloneAudioRoom != null || standaloneAudioConnectJob?.isActive == true) return
        if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            updateNotification("Audio Satu Arah gagal: izin mikrofon nmaX belum diberikan.")
            return
        }
        standaloneAudioConnectJob = scope.launch {
            var candidateRoom: Room? = null
            try {
                updateNotification("Menghubungkan Audio Satu Arah. Mikrofon nmaX akan aktif.")
                val connectedRoom = RemoteTokenClient.connectWithFailover(code, "child", FEATURE_AUDIO) { session ->
                    val audioHandler = AudioSwitchHandler(applicationContext).apply {
                        // Match the proven Remote Camera microphone configuration:
                        // Child publishes capture audio but must not take voice-call focus.
                        // Let Android/AudioSwitch select the active headset or built-in mic
                        // without forcing a separate routing override.
                        manageAudioFocus = false
                        loggingEnabled = true
                        registerAudioDeviceChangeListener { availableDevices, selectedDevice ->
                            val audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
                            val inputDevices = audioManager.getDevices(AudioManager.GET_DEVICES_INPUTS)
                            android.util.Log.i(
                                "nmaX-AudioRoute",
                                "available=${availableDevices.joinToString { it::class.java.simpleName }}; " +
                                    "selected=${selectedDevice?.javaClass?.simpleName ?: "none"}; " +
                                    "inputs=${inputDevices.joinToString { "${it.productName}:${it.type}" }}; " +
                                    "mode=${audioManager.mode}"
                            )
                        }
                    }
                    val room = LiveKit.create(
                        appContext = applicationContext,
                        options = RoomOptions(),
                        overrides = LiveKitOverrides(
                            audioOptions = AudioOptions(
                                audioHandler = audioHandler,
                                javaAudioDeviceModuleCustomizer = { builder ->
                                    builder
                                        .setAudioSource(MediaRecorder.AudioSource.VOICE_RECOGNITION)
                                        // Enable hardware echo cancellation only for standalone one-way audio.
                                        .setUseHardwareAcousticEchoCanceler(false)
                                        // Keep hardware noise suppression enabled for standalone mic audio.
                                        .setUseHardwareNoiseSuppressor(true)
                                }
                            )
                        )
                    )
                    candidateRoom = room
                    try {
                        kotlinx.coroutines.withTimeout(25_000L) {
                            room.connect(session.serverUrl, session.participantToken)
                        }
                        room
                    } catch (error: Throwable) {
                        try { room.disconnect() } catch (_: Throwable) { }
                        try { room.release() } catch (_: Throwable) { }
                        throw error
                    }
                }
                standaloneAudioRoom = connectedRoom
                standaloneAudioMicEnabled = false
                standaloneAudioEventsJob?.cancel()
                standaloneAudioEventsJob = scope.launch {
                    connectedRoom.events.collect { event ->
                        when (event) {
                            is RoomEvent.ParticipantDisconnected -> {
                                if (isStandaloneAudioParentIdentity(event.participant.identity?.value) &&
                                    connectedRoom.remoteParticipants.values.none {
                                        isStandaloneAudioParentIdentity(it.identity?.value)
                                    }) {
                                    stopStandaloneAudioSession()
                                }
                            }
                            is RoomEvent.Reconnecting, is RoomEvent.Disconnected -> {
                                stopStandaloneAudioSession()
                            }
                            else -> Unit
                        }
                    }
                }

                // Audio Satu Arah is a microphone-only publisher. Start capture as soon
                // as the Child joins successfully; do not wait for the Parent participant
                // event, which can be missed when the Parent joined first or identities
                // are shared by the current Worker across media features.
                enableStandaloneAudioMicrophone(connectedRoom)
            } catch (error: Throwable) {
                if (error is CancellationException) return@launch
                candidateRoom?.let {
                    try { it.disconnect() } catch (_: Throwable) { }
                    try { it.release() } catch (_: Throwable) { }
                }
                standaloneAudioRoom = null
                updateNotification("Audio Satu Arah gagal: ${error.localizedMessage ?: "koneksi tidak tersedia"}.")
            } finally {
                standaloneAudioConnectJob = null
            }
        }
    }

    // The current Worker uses parent-<uid> for camera/audio and parent-screen-<uid> for screen.
    private fun isStandaloneAudioParentIdentity(identity: String?): Boolean =
        identity?.startsWith("parent-") == true && !identity.startsWith("parent-screen-")

    // Camera and standalone-audio viewers use parent-<uid>. Screen viewers
    // use parent-screen-<uid> and must not keep the camera publisher alive.

    /** Publishes the microphone only after the authorized Parent joins the isolated audio room. */
    private fun enableStandaloneAudioMicrophone(expectedRoom: Room) {
        if (standaloneAudioRoom !== expectedRoom || standaloneAudioMicEnabled) return
        standaloneAudioMicEnabled = true
        scope.launch {
            try {
                val microphoneEnabled = expectedRoom.localParticipant.setMicrophoneEnabled(true)
                if (!microphoneEnabled) {
                    throw IllegalStateException("LiveKit tidak berhasil mengaktifkan mikrofon nmaX.")
                }
                if (standaloneAudioRoom !== expectedRoom) {
                    // A stop command may race the asynchronous microphone activation.
                    expectedRoom.localParticipant.setMicrophoneEnabled(false)
                    return@launch
                }
                updateNotification("Audio Satu Arah aktif. Mikrofon nmaX sedang mengirim suara.")
            } catch (error: Throwable) {
                standaloneAudioMicEnabled = false
                updateNotification("Audio Satu Arah gagal mengaktifkan mikrofon: ${error.localizedMessage ?: "izin mikrofon tidak tersedia"}.")
                stopStandaloneAudioSession()
            }
        }
    }

    /** Stops only the standalone audio room; camera and screen-mirror rooms are untouched. */
    private fun stopStandaloneAudioSession() {
        standaloneAudioConnectJob?.cancel()
        standaloneAudioConnectJob = null
        standaloneAudioParentWaitJob?.cancel()
        standaloneAudioParentWaitJob = null
        standaloneAudioEventsJob?.cancel()
        standaloneAudioEventsJob = null
        val activeRoom = standaloneAudioRoom
        standaloneAudioRoom = null
        standaloneAudioMicEnabled = false
        if (activeRoom == null) return
        scope.launch {
            try {
                activeRoom.localParticipant.setMicrophoneEnabled(false)
            } catch (_: Throwable) {
                // Disconnect/release below is the final microphone cleanup fallback.
            } finally {
                try { activeRoom.disconnect() } catch (_: Throwable) { }
                try { activeRoom.release() } catch (_: Throwable) { }
                updateNotification("Sesi Audio Satu Arah berakhir. Mikrofon nmaX dilepas.")
            }
        }
    }

    private fun beginRemoteSession(
        code: String,
        preferredServerSlot: Int = 0,
        sessionId: String = "",
        preserveSessionSettings: Boolean = false,
        sessionStartedAtWallClockMs: Long? = null,
        commandExpiresAtWallClockMs: Long? = null
    ) {
        val activeSessionId = sessionId.takeIf { RemoteCameraSessionId.isLiveKit(it) }
            ?: run {
                updateNotification("Sesi kamera ditolak: identitas LiveKit tidak valid.")
                return
            }
        // Do not open two simultaneous LiveKit audio capture paths on the same Child device.
        if (standaloneAudioRoom != null || standaloneAudioConnectJob?.isActive == true) {
            updateNotification("Live Camera tidak dapat dimulai selama Audio Satu Arah aktif.")
            return
        }
        // Promagh selects the server; nmaX must join that exact slot.
        CameraDiagnostics.record(this@RemoteMediaService, "SESSION_START_REQUESTED", "serverSlot=$preferredServerSlot")
        // Duplicate STARTs are idempotent only when both the session and slot match.
        if (connectJob?.isActive == true) {
            if (activeCameraSessionId == activeSessionId && connectingSlot == preferredServerSlot) return
            connectJob?.cancel()
            disconnectRoom()
        }
        if (room != null) {
            if (activeCameraSessionId == activeSessionId &&
                (preferredServerSlot <= 0 || currentServerSlot == preferredServerSlot)) return
            disconnectRoom()
        }
        val previousSessionId = activeCameraSessionId
        if (previousSessionId != null && previousSessionId != activeSessionId) {
            RemoteCameraCaptureLease.release("livekit", previousSessionId)
        }
        if (!RemoteCameraCaptureLease.acquire("livekit", activeSessionId)) {
            updateNotification("Kamera sedang digunakan sesi provider lain. Hentikan sesi tersebut sebelum membuka Live Camera LiveKit.")
            return
        }
        connectingSlot = preferredServerSlot
        activeCameraSessionId = activeSessionId
        connectJob = scope.launch {
            var selectedServerSlot = preferredServerSlot.coerceIn(1, 15)
            var selectedRoomName = ""
            try {
                updateNotification("Permintaan Parent diterima. Mengaktifkan kamera. Mikrofon tetap mati.")
                // Every new camera session starts with the Child microphone disabled.
                if (!preserveSessionSettings) pendingAudioEnabled = false
                if (cameraProvider == null) {
                    CameraDiagnostics.record(this@RemoteMediaService, "CAMERAX_PROVIDER_NOT_READY", "Provider kamera belum siap")
                    throw IllegalStateException("Penyedia kamera CameraX belum siap pada perangkat Child.")
                }
                val selectedSlot = preferredServerSlot.coerceIn(1, 15)
                val initialCameraPosition = pendingCameraPosition ?: CameraPosition.FRONT
                var establishedSession: RemoteTokenClient.Session? = null
                val newRoom = RemoteTokenClient.connectWithFailover(
                    pairingCode = code,
                    role = "child",
                    feature = FEATURE_CAMERA,
                    preferredServerSlot = selectedSlot,
                    maxAttempts = 1,
                    // The command deadline is checked with Worker time inside the
                    // token callback; never compare it with this device's wall clock.
                    attemptTimeoutMs = 10_000L,
                    serverSlotStart = selectedSlot,
                    serverSlotEnd = selectedSlot
                ) { session ->
                    establishedSession = session
                    selectedServerSlot = session.serverSlot
                    selectedRoomName = session.room
                    if (commandExpiresAtWallClockMs != null &&
                        !isCurrentCameraStart(code, activeSessionId, selectedServerSlot, commandExpiresAtWallClockMs, session)) {
                        throw IllegalStateException("Perintah START sudah kedaluwarsa atau telah digantikan slot baru.")
                    }
                    reportCameraConnectionStatus(
                        code, activeSessionId, selectedServerSlot, selectedRoomName, "connecting"
                    )
                    CameraDiagnostics.record(this@RemoteMediaService, "LIVEKIT_CONNECTING", "serverSlot=$selectedServerSlot room=$selectedRoomName")
                    // The Child is a media sender, not an audio-focus owner. Do not request
                    // voice-call audio focus when the camera room starts, otherwise Android
                    // may pause other media (for example YouTube) on the Child device.
                    val childAudioHandler = AudioSwitchHandler(applicationContext).apply {
                        manageAudioFocus = false
                    }
                    val candidateRoom = LiveKit.create(
                        appContext = applicationContext,
                        options = RoomOptions(dynacast = true),
                        overrides = LiveKitOverrides(
                            audioOptions = AudioOptions(
                                audioHandler = childAudioHandler,
                                javaAudioDeviceModuleCustomizer = { builder ->
                                    // Capture ambient/media sound instead of applying voice-call
                                    // hardware echo cancellation and noise suppression.
                                    builder
                                        .setAudioSource(MediaRecorder.AudioSource.MIC)
                                        .setUseHardwareAcousticEchoCanceler(false)
                                        .setUseHardwareNoiseSuppressor(false)
                                }
                            )
                        )
                    )
                    // Default manual profile is 540p. A 360p simulcast layer
                    // lets LiveKit step down for a constrained receiving network.
                    candidateRoom.localParticipant.videoTrackCaptureDefaults = LocalVideoTrackOptions(
                        position = CameraPosition.FRONT,
                        captureParams = VideoPreset169.H540.capture
                    )
                    candidateRoom.localParticipant.videoTrackPublishDefaults = VideoTrackPublishDefaults(
                        videoEncoding = VideoPreset169.H540.encoding,
                        simulcast = true,
                        simulcastLayers = listOf(VideoPreset169.H360),
                        degradationPreference = RtpParameters.DegradationPreference.MAINTAIN_FRAMERATE
                    )
                    val commandBoundConnectTimeoutMs = commandExpiresAtWallClockMs
                        ?.let { (it - session.estimatedServerNowMs()).coerceAtLeast(1L) }
                        ?.let { minOf(25_000L, it) } ?: 25_000L
                    try {
                        kotlinx.coroutines.withTimeout(commandBoundConnectTimeoutMs) {
                            if (commandExpiresAtWallClockMs != null &&
                                !isCurrentCameraStart(code, activeSessionId, selectedServerSlot, commandExpiresAtWallClockMs, session)) {
                                throw IllegalStateException("Perintah START sudah tidak berlaku sebelum koneksi LiveKit.")
                            }
                            candidateRoom.connect(session.serverUrl, session.participantToken)
                            if (commandExpiresAtWallClockMs != null &&
                                !isCurrentCameraStart(code, activeSessionId, selectedServerSlot, commandExpiresAtWallClockMs, session)) {
                                throw IllegalStateException("Perintah START digantikan saat nmaX menghubungkan LiveKit.")
                            }
                            room = candidateRoom
                            candidateRoom.localParticipant.setMicrophoneEnabled(false)
                            currentCameraResolution = "540p"
                            CameraDiagnostics.record(
                                this@RemoteMediaService,
                                "CAMERA_CAPTURE_START",
                                "serverSlot=$selectedServerSlot position=$initialCameraPosition resolution=540p"
                            )
                            // Treat a server as selected only after nmaX can publish
                            // its camera track on that same LiveKit room.
                            publishCameraAtResolution("540p", initialCameraPosition)
                            if (commandExpiresAtWallClockMs != null &&
                                !isCurrentCameraStart(code, activeSessionId, selectedServerSlot, commandExpiresAtWallClockMs, session)) {
                                throw IllegalStateException("Perintah START kedaluwarsa saat kamera sedang disiapkan.")
                            }
                        }
                        CameraDiagnostics.record(this@RemoteMediaService, "LIVEKIT_CONNECTED", "serverSlot=$selectedServerSlot")
                        candidateRoom
                    } catch (error: Throwable) {
                        if (room === candidateRoom) room = null
                        try { candidateRoom.disconnect() } catch (_: Throwable) {}
                        try { candidateRoom.release() } catch (_: Throwable) {}
                        throw error
                    }
                }
                val session = establishedSession
                    ?: throw IllegalStateException("Sesi token LiveKit tidak tersedia setelah koneksi.")
                if (commandExpiresAtWallClockMs != null &&
                    !isCurrentCameraStart(code, activeSessionId, selectedServerSlot, commandExpiresAtWallClockMs, session)) {
                    try { newRoom.disconnect() } catch (_: Throwable) { }
                    try { newRoom.release() } catch (_: Throwable) { }
                    throw IllegalStateException("Perintah START kedaluwarsa sebelum sesi siap.")
                }
                if (commandExpiresAtWallClockMs != null &&
                    !isCurrentCameraStart(code, activeSessionId, selectedServerSlot, commandExpiresAtWallClockMs, session)) {
                    try { newRoom.disconnect() } catch (_: Throwable) { }
                    try { newRoom.release() } catch (_: Throwable) { }
                    throw IllegalStateException("Perintah START tidak lagi aktif sebelum konfirmasi ready.")
                }
                room = newRoom
                currentServerSlot = selectedServerSlot
                startRoomEventMonitor(newRoom)
                // Every new session starts at the selected default: 540p.
                // Lower simulcast layers allow LiveKit to step down to 360p
                // when the receiver/network cannot sustain the selected quality.
                currentCameraResolution = "540p"
                pendingCameraPosition = null
                remoteCameraReady = true
                startCameraSessionLimit(code, activeSessionId, sessionStartedAtWallClockMs)
                CameraDiagnostics.record(this@RemoteMediaService, "CAMERA_READY", "video track berhasil dipublikasikan")
                reportCameraConnectionStatus(
                    code, activeSessionId, selectedServerSlot, selectedRoomName, "ready"
                )
                // A failed Parent connection may never produce a ParticipantDisconnected
                // event. Give the Parent time to join, then stop an orphaned publisher.
                cameraViewerWaitJob?.cancel()
                cameraViewerWaitJob = scope.launch {
                    delay(45_000L)
                    if (room === newRoom && remoteCameraReady &&
                        newRoom.remoteParticipants.values.none {
                            isStandaloneAudioParentIdentity(it.identity?.value)
                        }) {
                        CameraDiagnostics.record(
                            this@RemoteMediaService,
                            "NO_CAMERA_VIEWERS",
                            "tidak ada peserta Promagh di room setelah masa tunggu"
                        )
                        stopRemoteSession()
                    }
                }
                val queuedResolution = pendingRemoteResolution
                pendingRemoteResolution = null
                if (queuedResolution != null && queuedResolution != currentCameraResolution) {
                    applyRemoteResolution(queuedResolution)
                }
                FirebaseFirestore.getInstance().collection("pairingCodes").document(code).update(
                    mapOf(
                        "remoteCameraResolution" to currentCameraResolution,
                        "remoteCameraResolutionAt" to FieldValue.serverTimestamp()
                    )
                )

                if (pendingAudioEnabled) {
                    val microphoneEnabled = newRoom.localParticipant.setMicrophoneEnabled(true)
                    if (!microphoneEnabled) {
                        pendingAudioEnabled = false
                        updateNotification("Kamera aktif, tetapi mikrofon gagal diaktifkan. Periksa izin mikrofon.")
                    } else {
                        updateNotification("Kamera dan mikrofon AKTIF atas permintaan Parent.")
                    }
                } else {
                    updateNotification("Kamera AKTIF • Server ${selectedServerSlot}. Mikrofon MATI.")
                }
            } catch (cancelled: CancellationException) {
                if (activeCameraSessionId == activeSessionId) {
                    disconnectRoom()
                    RemoteCameraCaptureLease.release("livekit", activeSessionId)
                    activeCameraSessionId = null
                }
                throw cancelled
            } catch (error: Throwable) {
                if (activeCameraSessionId == activeSessionId) {
                    reportCameraConnectionStatus(
                        code, activeSessionId, selectedServerSlot, selectedRoomName, "failed"
                    )
                    CameraDiagnostics.record(this@RemoteMediaService, "SESSION_START_FAILED", error.localizedMessage ?: error.javaClass.simpleName)
                    disconnectRoom()
                    RemoteCameraCaptureLease.release("livekit", activeSessionId)
                    activeCameraSessionId = null
                    updateNotification("Sesi tidak dapat dimulai pada kelompok Server ${preferredServerSlot.coerceIn(1, 15)}–${minOf(preferredServerSlot.coerceIn(1, 15) + 2, 15)}: " + (error.localizedMessage ?: "periksa izin dan koneksi"))
                }
            } finally {
                if (connectJob === coroutineContext[Job]) connectJob = null
            }
        }
    }

    /**
     * Re-reads the authoritative pairing document before publishing. This rejects a
     * delayed START if Promagh has already advanced to another slot/session or its
     * shared acknowledgement deadline has elapsed.
     */
    private suspend fun isCurrentCameraStart(
        code: String,
        sessionId: String,
        serverSlot: Int,
        expiresAtWallClockMs: Long,
        workerSession: RemoteTokenClient.Session
    ): Boolean {
        val workerNowMs = workerSession.estimatedServerNowMs()
        if (workerNowMs <= 0L || expiresAtWallClockMs <= workerNowMs ||
            activeCameraSessionId != sessionId) return false
        val snapshot = FirebaseFirestore.getInstance()
            .collection("pairingCodes")
            .document(code)
            .get(Source.SERVER)
            .await()
        val currentExpiry = snapshot.getTimestamp("remoteCameraCommandExpiresAt")?.toDate()?.time ?: 0L
        return snapshot.exists() &&
            snapshot.getString("remoteCameraCommand") == "start" &&
            snapshot.getString("remoteCameraSessionId") == sessionId &&
            snapshot.getLong("remoteCameraServerSlot")?.toInt() == serverSlot &&
            currentExpiry == expiresAtWallClockMs &&
            currentExpiry > workerNowMs
    }

    private fun reportCameraConnectionStatus(
        code: String,
        sessionId: String,
        serverSlot: Int,
        roomName: String,
        status: String
    ) {
        if (sessionId.isBlank() || serverSlot !in 1..15) return
        FirebaseFirestore.getInstance()
            .collection("pairingCodes")
            .document(code)
            .update(
                mapOf(
                    "remoteCameraConnectionSessionId" to sessionId,
                    "remoteCameraConnectionServerSlot" to serverSlot,
                    "remoteCameraConnectionRoom" to roomName,
                    "remoteCameraConnectionStatus" to status,
                    "remoteCameraConnectionStatusAt" to FieldValue.serverTimestamp()
                )
            )
            .addOnFailureListener { error ->
                CameraDiagnostics.record(
                    this@RemoteMediaService,
                    "SESSION_STATUS_REPORT_FAILED",
                    error.localizedMessage ?: error.javaClass.simpleName
                )
            }
    }

    private fun applyRemoteResolution(requested: String) {
        if (requested !in listOf("360p", "540p", "720p")) return
        if (room == null || !remoteCameraReady) {
            pendingRemoteResolution = requested
            updateNotification("Resolusi diterima. Kamera akan menerapkannya saat sesi aktif.")
            return
        }
        if (requested == currentCameraResolution && resolutionChangeJob?.isActive != true) return
        if (resolutionChangeJob?.isActive == true) {
            pendingRemoteResolution = requested
            return
        }

        resolutionChangeJob = scope.launch {
            val activeRoom = room ?: return@launch
            val participant = activeRoom.localParticipant
            val oldTrack = participant.getTrackPublication(Track.Source.CAMERA)?.track as? LocalVideoTrack
            val previousResolution = currentCameraResolution
            val cameraPosition = oldTrack?.options?.position ?: CameraPosition.FRONT
            stopAdaptiveExposure()
            stopCameraFpsDiagnostics()

            try {
                if (oldTrack != null) {
                    participant.unpublishTrack(oldTrack)
                    oldTrack.dispose()
                }
                processedCameraTrack = null
                publishCameraAtResolution(requested, cameraPosition)
                updateNotification("Kualitas utama $currentCameraResolution aktif; LiveKit dapat menurunkan lapisan video saat jaringan melemah.")
            } catch (error: Throwable) {
                updateNotification("Perubahan kualitas gagal. Mengembalikan kualitas sebelumnya.")
                val failedTrack = participant.getTrackPublication(Track.Source.CAMERA)?.track as? LocalVideoTrack
                if (failedTrack != null) {
                    try {
                        participant.unpublishTrack(failedTrack)
                        failedTrack.dispose()
                    } catch (_: Throwable) {
                        // Best-effort cleanup before restoring the last working resolution.
                    }
                }
                processedCameraTrack = null
                try {
                    publishCameraAtResolution(previousResolution, cameraPosition)
                } catch (restoreError: Throwable) {
                    remoteCameraReady = false
                    updateNotification("Kamera perlu dimulai ulang. ${restoreError.localizedMessage ?: "Periksa perangkat Child."}")
                }
            } finally {
                resolutionChangeJob = null
                val pending = pendingRemoteResolution
                pendingRemoteResolution = null
                if (pending != null && pending != currentCameraResolution) applyRemoteResolution(pending)
            }
        }
    }

    private suspend fun publishCameraAtResolution(
        resolution: String,
        position: CameraPosition
    ) {
        val activeRoom = room ?: throw IllegalStateException("Sesi kamera sudah berakhir.")
        val preset = when (resolution) {
            "360p" -> VideoPreset169.H360
            "540p" -> VideoPreset169.H540
            "720p" -> VideoPreset169.H720
            else -> throw IllegalArgumentException("Resolusi kamera tidak didukung.")
        }
        // The selected resolution is the top layer. Lower simulcast layers
        // let LiveKit/SFU adapt down without changing the selected quality.
        val lowerLayers = emptyList<VideoPreset169>()
        val enhancementProcessor = NaturalCameraEnhancementProcessor(position, enabled = false)
        val track = activeRoom.localParticipant.createVideoTrack(
            options = LocalVideoTrackOptions(
                position = position,
                captureParams = preset.capture
            ),
            videoProcessor = enhancementProcessor
        )
        cameraEnhancementProcessor = enhancementProcessor
        CameraDiagnostics.record(this@RemoteMediaService, "CAMERAX_TRACK_STARTING", "position=$position resolution=$resolution adaptiveLayers=${lowerLayers.size}")
        track.start()
        track.startCapture()
        val publishDefaults = VideoTrackPublishDefaults(
            videoEncoding = preset.encoding,
            simulcast = lowerLayers.isNotEmpty(),
            simulcastLayers = lowerLayers.takeIf { it.isNotEmpty() },
            degradationPreference = if (resolution == "360p") RtpParameters.DegradationPreference.MAINTAIN_FRAMERATE else RtpParameters.DegradationPreference.MAINTAIN_RESOLUTION
        )
        val published = activeRoom.localParticipant.publishVideoTrack(
            track,
            options = VideoTrackPublishOptions(
                base = publishDefaults,
                source = Track.Source.CAMERA
            )
        )
        if (!published) {
            CameraDiagnostics.record(this@RemoteMediaService, "LIVEKIT_PUBLISH_FAILED", "resolution=$resolution position=$position")
            track.stopCapture()
            track.dispose()
            throw IllegalStateException("LiveKit gagal menerbitkan kamera pada $resolution.")
        }
        processedCameraTrack = track
        CameraDiagnostics.record(this@RemoteMediaService, "LIVEKIT_TRACK_PUBLISHED", "resolution=$resolution adaptiveLayers=${lowerLayers.joinToString { it.toString() }}")
        awaitCameraHardwareReady(track, position)
        CameraDiagnostics.record(this@RemoteMediaService, "CAMERA_HARDWARE_READY", "position=$position")
        awaitFirstCameraFrame(track)
        CameraDiagnostics.record(this@RemoteMediaService, "CAMERA_FIRST_FRAME", "frame kamera pertama diterima")
        currentCameraResolution = resolution
        startAdaptiveExposure(track)
        startCameraFpsDiagnostics(track)
        startCameraRtcStatsDiagnostics(track)
        val code = NmaxPreferences.get(this).getString("paired_code", null)
        if (!code.isNullOrBlank()) {
            FirebaseFirestore.getInstance().collection("pairingCodes").document(code).update(
                mapOf(
                    "remoteCameraResolution" to currentCameraResolution,
                    "remoteCameraResolutionAt" to FieldValue.serverTimestamp()
                )
            )
        }
    }


    private fun setRemoteMicrophone(enabled: Boolean) {
        pendingAudioEnabled = enabled
        val activeRoom = room
        if (activeRoom == null || !remoteCameraReady) {
            if (enabled) updateNotification("Permintaan suara diterima. Mikrofon menunggu sesi kamera siap.")
            return
        }
        if (enabled && checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            pendingAudioEnabled = false
            updateNotification("Mikrofon tidak diaktifkan: izin mikrofon Android belum diberikan.")
            return
        }
        scope.launch {
            try {
                val changed = activeRoom.localParticipant.setMicrophoneEnabled(enabled)
                if (!changed && enabled) {
                    pendingAudioEnabled = false
                    updateNotification("Android menolak aktivasi mikrofon. Periksa izin dan status perangkat.")
                } else {
                    updateNotification(if (enabled) {
                        "Kamera dan mikrofon AKTIF atas permintaan Parent."
                    } else {
                        "Kamera AKTIF. Mikrofon MATI atas perintah Parent."
                    })
                }
            } catch (error: Throwable) {
                if (enabled) pendingAudioEnabled = false
                updateNotification("Gagal mengubah mikrofon: ${error.localizedMessage ?: "periksa izin Android"}")
            }
        }
    }

    private suspend fun awaitLocalCameraTrack(targetRoom: Room): LocalVideoTrack {
        repeat(40) {
            val track = targetRoom.localParticipant
                .getTrackPublication(Track.Source.CAMERA)?.track as? LocalVideoTrack
            if (track != null) return track
            delay(250)
        }
        throw IllegalStateException("LiveKit belum menerbitkan track video dari kamera Child.")
    }

    private suspend fun awaitCameraHardwareReady(
        track: LocalVideoTrack,
        position: CameraPosition
    ) {
        val expectedFacing = when (position) {
            CameraPosition.FRONT -> CameraSelector.LENS_FACING_FRONT
            CameraPosition.BACK -> CameraSelector.LENS_FACING_BACK
        }
        val cameraFlow = track.capturer.getCameraX()
            ?: throw IllegalStateException("Jalur kamera CameraX tidak tersedia.")

        val activeCamera = withTimeoutOrNull(CAMERA_START_TIMEOUT_MS) {
            cameraFlow.first { camera ->
                camera?.cameraInfo?.lensFacing == expectedFacing
            }
        }
        if (activeCamera == null) {
            throw IllegalStateException("Kamera fisik belum terbuka. Periksa apakah kamera sedang dipakai aplikasi lain.")
        }
    }

    /**
     * CameraX reporting an open lens is not proof that frames reach WebRTC.
     * Attach a temporary sink to the actual LocalVideoTrack and wait for a
     * decoded camera frame callback. This distinguishes an open CameraX device
     * from a capturer that is really delivering image frames.
     */
    private suspend fun awaitFirstCameraFrame(track: LocalVideoTrack) {
        val frameCount = AtomicInteger(0)
        val diagnosticSink = VideoSink { _ ->
            frameCount.incrementAndGet()
        }
        track.addRenderer(diagnosticSink)
        try {
            repeat(40) {
                if (frameCount.get() > 0) return
                delay(250)
            }
        } finally {
            track.removeRenderer(diagnosticSink)
        }
        throw IllegalStateException(
            "CameraX tidak mengirim frame ke track LiveKit setelah layanan kamera aktif."
        )
    }

    /**
     * Uses one lightweight renderer for both source-FPS counting and sparse
     * exposure sampling. This avoids attaching separate renderers to every frame.
     */
    private fun startAdaptiveExposure(track: LocalVideoTrack) {
        stopAdaptiveExposure()
        cameraFpsFrameCount.set(0)
        cameraSourceFps = null
        cameraSourceWidth = 0
        cameraSourceHeight = 0
        cameraSourceMaxFrameGapMs = 0L
        cameraSourceLastFrameAt.set(0L)
        val camera = track.capturer.getCameraX()?.value
        val exposureRange = camera?.cameraInfo?.exposureState?.exposureCompensationRange
        val exposureSupported = exposureRange != null &&
            (exposureRange.lower != 0 || exposureRange.upper != 0)
        if (camera != null) {
            val zoom = camera.cameraInfo.zoomState.value
            CameraDiagnostics.record(
                this,
                "CAMERA_CAPTURE_PROFILE",
                "position=${track.options.position} flash=${camera.cameraInfo.hasFlashUnit()} exposureSupported=$exposureSupported exposureRange=${exposureRange?.lower ?: "?"}..${exposureRange?.upper ?: "?"} exposureIndex=${camera.cameraInfo.exposureState.exposureCompensationIndex} zoom=${zoom?.minZoomRatio ?: "?"}..${zoom?.maxZoomRatio ?: "?"}"
            )
        } else {
            CameraDiagnostics.record(this, "CAMERA_CAPTURE_PROFILE", "position=${track.options.position} CameraX camera info unavailable")
        }

        val latestLuma = AtomicInteger(128)
        val lastSampleAt = AtomicLong(0L)
        val exposureRequestPending = AtomicBoolean(false)
        val sink = VideoSink { frame ->
            cameraFpsFrameCount.incrementAndGet()
            val frameNow = SystemClock.elapsedRealtime()
            val previousFrameAt = cameraSourceLastFrameAt.getAndSet(frameNow)
            if (previousFrameAt > 0L) {
                cameraSourceMaxFrameGapMs = maxOf(cameraSourceMaxFrameGapMs, frameNow - previousFrameAt)
            }
            cameraSourceWidth = frame.buffer.width
            cameraSourceHeight = frame.buffer.height
            if (exposureSupported) {
                val now = SystemClock.elapsedRealtime()
                val previous = lastSampleAt.get()
                if (now - previous >= EXPOSURE_SAMPLE_INTERVAL_MS &&
                    lastSampleAt.compareAndSet(previous, now)) {
                    val i420 = try {
                        frame.buffer.toI420()
                    } catch (_: Throwable) {
                        null
                    }
                    if (i420 != null) {
                        try {
                            val yPlane = i420.dataY
                            val width = i420.width
                            val height = i420.height
                            val stride = i420.strideY
                            // Sparse center sampling: enough to follow room lighting
                            // without scanning a large part of every converted frame.
                            val left = width / 4
                            val right = (width * 3 / 4).coerceAtMost(width - 1)
                            val top = height / 5
                            val bottom = (height * 4 / 5).coerceAtMost(height - 1)
                            var total = 0L
                            var count = 0
                            for (gy in 0 until 4) {
                                val y = (top + gy * (bottom - top) / 4).coerceIn(0, height - 1)
                                for (gx in 0 until 6) {
                                    val x = (left + gx * (right - left) / 6).coerceIn(0, width - 1)
                                    total += yPlane.get(y * stride + x).toInt() and 0xFF
                                    count++
                                }
                            }
                            if (count > 0) latestLuma.set((total / count).toInt())
                        } catch (_: Throwable) {
                            // Ignore a malformed/transient frame; the next sample can recover.
                        } finally {
                            i420.release()
                        }
                    }
                }
            }
        }
        track.addRenderer(sink)
        adaptiveExposureTrack = track
        adaptiveExposureSink = sink
        adaptiveExposureCamera = camera
        // A republished track (resolution change) keeps the requested zoom.
        applyCameraZoom()
        // camera?.let { applyMinimumFrameRate(it) }

        if (!exposureSupported || camera == null || exposureRange == null) return

        adaptiveExposureJob = scope.launch {
            var smoothedLuma = 128.0
            while (true) {
                delay(EXPOSURE_ADJUST_INTERVAL_MS)
                smoothedLuma = smoothedLuma * 0.70 + latestLuma.get() * 0.30
                adjustFrameRateForLight(camera, cameraSourceFps, smoothedLuma)
                val desiredIndex = when {
                    smoothedLuma < 52 -> minOf(6, exposureRange.upper)
                    smoothedLuma < 72 -> minOf(4, exposureRange.upper)
                    smoothedLuma < 94 -> minOf(2, exposureRange.upper)
                    smoothedLuma > 190 -> maxOf(-6, exposureRange.lower)
                    smoothedLuma > 175 -> maxOf(-4, exposureRange.lower)
                    smoothedLuma > 158 -> maxOf(-2, exposureRange.lower)
                    else -> 0
                }.coerceIn(exposureRange.lower, exposureRange.upper)

                val actualIndex = camera.cameraInfo.exposureState.exposureCompensationIndex
                val nextIndex = when {
                    actualIndex < desiredIndex -> actualIndex + 1
                    actualIndex > desiredIndex -> actualIndex - 1
                    else -> actualIndex
                }.coerceIn(exposureRange.lower, exposureRange.upper)

                if (nextIndex != actualIndex && exposureRequestPending.compareAndSet(false, true)) {
                    try {
                        val request = camera.cameraControl.setExposureCompensationIndex(nextIndex)
                        request.addListener({
                            try {
                                request.get()
                            } catch (_: Throwable) {
                                // Retry from CameraX's actual state on a later interval.
                            } finally {
                                exposureRequestPending.set(false)
                            }
                        }, ContextCompat.getMainExecutor(this@RemoteMediaService))
                    } catch (_: Throwable) {
                        exposureRequestPending.set(false)
                    }
                }
            }
        }
    }

    /** Zooms the physical camera, limited to what this lens supports. */
    private fun applyCameraZoom() {
        val camera = adaptiveExposureCamera ?: return
        val zoom = camera.cameraInfo.zoomState.value ?: return
        val ratio = cameraZoomRatio.coerceIn(zoom.minZoomRatio, zoom.maxZoomRatio)
        camera.cameraControl.setZoomRatio(ratio)
        CameraDiagnostics.record(this@RemoteMediaService, "CAMERA_ZOOM", "requested=$cameraZoomRatio applied=$ratio")
    }

    /** Reports source FPS using the shared frame renderer installed by adaptive exposure. */
    private fun startCameraFpsDiagnostics(track: LocalVideoTrack) {
        stopCameraFpsDiagnostics()
        cameraFpsTrack = track
        cameraFpsFrameCount.set(0)
        cameraSourceFps = null
        cameraSourceWidth = 0
        cameraSourceHeight = 0
        cameraSourceMaxFrameGapMs = 0L
        cameraSourceLastFrameAt.set(0L)
        cameraFpsJob = scope.launch {
            var sampleAt = SystemClock.elapsedRealtime()
            while (cameraFpsTrack === track && room != null) {
                delay(FPS_DIAGNOSTICS_INTERVAL_MS)
                val now = SystemClock.elapsedRealtime()
                val elapsed = (now - sampleAt).coerceAtLeast(1L)
                val frames = cameraFpsFrameCount.getAndSet(0)
                val fps = (frames * 1_000L / elapsed).toInt()
                cameraSourceFps = fps
                val maxFrameGapMs = cameraSourceMaxFrameGapMs
                CameraDiagnostics.record(this@RemoteMediaService, "CAMERA_TRACK_SAMPLE", "fps=$fps size=${cameraSourceWidth}x${cameraSourceHeight} maxFrameGapMs=$maxFrameGapMs intervalMs=$elapsed")
                updateNotification("Kamera aktif • sumber ${fps} FPS")
                sampleAt = now
            }
        }
    }

    /** Reads outbound video RTP, encoder and active ICE-path stats without changing publishing behavior. */
    private fun startCameraRtcStatsDiagnostics(track: LocalVideoTrack) {
        cameraRtcStatsJob?.cancel()
        CameraDiagnostics.record(this, "CHILD_WEBRTC_STATS_STARTED", "membaca statistik track, encoder, RTP, dan ICE")
        cameraRtcStatsJob = scope.launch {
            var previousBytes: Long? = null
            var previousPacketsSent: Long? = null
            var previousFramesEncoded: Long? = null
            var previousEncodeTime: Double? = null
            var previousPacketSendDelay: Double? = null
            var previousNack: Long? = null
            var previousPli: Long? = null
            var previousFir: Long? = null
            var previousQpSum: Long? = null
            var previousRetransmittedPackets: Long? = null
            var previousRetransmittedBytes: Long? = null
            var previousAt = SystemClock.elapsedRealtime()
            var lastRuntimeSampleAt = 0L
            while (cameraFpsTrack === track && room != null && processedCameraTrack === track) {
                delay(RTC_STATS_INTERVAL_MS)
                if (cameraFpsTrack !== track || room == null || processedCameraTrack !== track) break
                try {
                    val stats = RtcVideoStatsSnapshot.from(track.getRTCStats(), "outbound")
                    val now = SystemClock.elapsedRealtime()
                    if (lastRuntimeSampleAt == 0L || now - lastRuntimeSampleAt >= 30_000L) {
                        CameraDiagnostics.recordRuntimeState(this@RemoteMediaService, "CHILD_DEVICE_STATE")
                        lastRuntimeSampleAt = now
                    }
                    val elapsed = (now - previousAt).coerceAtLeast(1L)
                    val bitrate = stats?.bitrateBpsSince(previousBytes, elapsed)
                    if (stats?.bytes != null) previousBytes = stats.bytes
                    previousAt = now
                    if (stats == null) {
                        CameraDiagnostics.recordVideoStats(this@RemoteMediaService, "${System.currentTimeMillis()} | TX | statistik WebRTC belum tersedia | track FPS ${cameraSourceFps ?: "?"}")
                    } else {
                        fun delta(current: Long?, previous: Long?): Long? =
                            if (current != null && previous != null && current >= previous) current - previous else null
                        fun deltaDouble(current: Double?, previous: Double?): Double? =
                            if (current != null && previous != null && current >= previous) current - previous else null
                        val packetsSentDelta = delta(stats.packetsReceived, previousPacketsSent)
                        val framesEncodedDelta = delta(stats.framesEncoded, previousFramesEncoded)
                        val encodeTimeDelta = deltaDouble(stats.totalEncodeTimeSeconds, previousEncodeTime)
                        val packetSendDelayDelta = deltaDouble(stats.totalPacketSendDelaySeconds, previousPacketSendDelay)
                        val qpDelta = delta(stats.qpSum, previousQpSum)
                        val retransmittedPacketsDelta = delta(stats.retransmittedPackets, previousRetransmittedPackets)
                        val retransmittedBytesDelta = delta(stats.retransmittedBytes, previousRetransmittedBytes)
                        val encodeMsPerFrame = if (encodeTimeDelta != null && framesEncodedDelta != null && framesEncodedDelta > 0L)
                            encodeTimeDelta * 1_000.0 / framesEncodedDelta else null
                        val packetSendDelayMs = if (packetSendDelayDelta != null && packetsSentDelta != null && packetsSentDelta > 0L)
                            packetSendDelayDelta * 1_000.0 / packetsSentDelta else null
                        val averageQp = if (qpDelta != null && framesEncodedDelta != null && framesEncodedDelta > 0L) qpDelta.toDouble() / framesEncodedDelta else null
                        val icePath = "ICE ${stats.localProtocol ?: "?"}/${stats.remoteProtocol ?: "?"}" +
                            " | kandidat ${stats.localCandidateType ?: "?"}->${stats.remoteCandidateType ?: "?"}" +
                            " | TURN ${stats.relayProtocol ?: "-"} | pair ${stats.candidatePairState ?: "?"}"
                        val line = "${System.currentTimeMillis()} | TX | track FPS ${cameraSourceFps ?: "?"} gap max ${cameraSourceMaxFrameGapMs}ms size ${cameraSourceWidth}x${cameraSourceHeight} | encoded FPS ${formatVideoMetric(stats.fps, "")} size ${stats.frameWidth ?: "?"}x${stats.frameHeight ?: "?"} | bitrate ${formatVideoBitrate(bitrate)} | encoded Δ/total ${framesEncodedDelta ?: "?"}/${stats.framesEncoded ?: "?"} | encode ${formatVideoMetric(encodeMsPerFrame, " ms/frame")} | packet send ${formatVideoMetric(packetSendDelayMs, " ms/packet")} | packets sent Δ ${packetsSentDelta ?: "?"} | NACK/PLI/FIR Δ ${delta(stats.nackCount, previousNack) ?: "?"}/${delta(stats.pliCount, previousPli) ?: "?"}/${delta(stats.firCount, previousFir) ?: "?"} | avg QP ${formatVideoMetric(averageQp, "")} | retransmit ${retransmittedPacketsDelta ?: "?"} pkt/${formatVideoBitrate(if (retransmittedBytesDelta != null && elapsed > 0L) retransmittedBytesDelta * 8_000L / elapsed else null)} | codec ${stats.codecMimeType ?: "?"} | encoder ${stats.encoderImplementation ?: "?"} hw=${stats.powerEfficientCodec ?: "?"} | target ${formatVideoBitrate(stats.targetBitrateBps)} | quality ${stats.qualityLimitationReason ?: "none/unknown"} | avail out/in ${formatVideoBitrate(stats.availableOutgoingBitrateBps)}/${formatVideoBitrate(stats.availableIncomingBitrateBps)} | RTT ${formatVideoMetric(stats.rttMs, " ms")} | ${icePath}"
                        CameraDiagnostics.recordVideoStats(this@RemoteMediaService, line)
                        if (stats.packetsReceived != null) previousPacketsSent = stats.packetsReceived
                        if (stats.framesEncoded != null) previousFramesEncoded = stats.framesEncoded
                        if (stats.totalEncodeTimeSeconds != null) previousEncodeTime = stats.totalEncodeTimeSeconds
                        if (stats.totalPacketSendDelaySeconds != null) previousPacketSendDelay = stats.totalPacketSendDelaySeconds
                        if (stats.nackCount != null) previousNack = stats.nackCount
                        if (stats.pliCount != null) previousPli = stats.pliCount
                        if (stats.firCount != null) previousFir = stats.firCount
                        if (stats.qpSum != null) previousQpSum = stats.qpSum
                        if (stats.retransmittedPackets != null) previousRetransmittedPackets = stats.retransmittedPackets
                        if (stats.retransmittedBytes != null) previousRetransmittedBytes = stats.retransmittedBytes
                    }
                } catch (error: Exception) {
                    CameraDiagnostics.recordVideoStats(this@RemoteMediaService, "${System.currentTimeMillis()} | TX | pembacaan gagal: ${error.localizedMessage ?: error.javaClass.simpleName}")
                }
            }
        }
    }

    private fun stopCameraFpsDiagnostics() {
        cameraRtcStatsJob?.cancel()
        cameraRtcStatsJob = null
        cameraFpsJob?.cancel()
        cameraFpsJob = null
        cameraFpsTrack = null
        cameraFpsFrameCount.set(0)
        cameraSourceFps = null
    }

    private fun stopAdaptiveExposure() {
        adaptiveExposureJob?.cancel()
        adaptiveExposureJob = null
        val track = adaptiveExposureTrack
        val sink = adaptiveExposureSink
        if (track != null && sink != null) {
            try {
                track.removeRenderer(sink)
            } catch (_: Throwable) {
                // Track may already have been released during shutdown.
            }
        }
        adaptiveExposureTrack = null
        adaptiveExposureSink = null
        adaptiveExposureCamera?.let { camera ->
            try {
                val range = camera.cameraInfo.exposureState.exposureCompensationRange
                if (range.contains(0)) camera.cameraControl.setExposureCompensationIndex(0)
            } catch (_: Throwable) {
                // Camera may already be closed.
            }
        }
        adaptiveExposureCamera = null
    }

    private fun switchRemoteCamera() {
        if (room?.localParticipant
                ?.getTrackPublication(Track.Source.CAMERA)?.track !is LocalVideoTrack) {
            updateNotification("Kamera belum aktif; perintah ganti kamera belum dapat dijalankan.")
            return
        }

        // Queue rapid requests until LiveKit confirms the previous switch by receiving
        // the first frame from the new camera.
        pendingCameraSwitches++
        cameraZoomRatio = 1f
        applyCameraZoom()
        if (cameraSwitchJob?.isActive == true) return

        cameraSwitchJob = scope.launch {
            try {
                while (pendingCameraSwitches > 0) {
                    pendingCameraSwitches--
                    val videoTrack = room?.localParticipant
                        ?.getTrackPublication(Track.Source.CAMERA)?.track as? LocalVideoTrack
                    if (videoTrack == null) {
                        updateNotification("Kamera tidak aktif; perintah ganti kamera dilewati.")
                        continue
                    }

                    val targetPosition = if (videoTrack.options.position == CameraPosition.BACK) {
                        CameraPosition.FRONT
                    } else {
                        CameraPosition.BACK
                    }

                    try {
                        videoTrack.switchCamera(position = targetPosition)

                        // LiveKit updates options after the new camera produces its first frame.
                        var switched = false
                        var attempts = 0
                        while (attempts < 40 && !switched) {
                            delay(100)
                            switched = videoTrack.options.position == targetPosition
                            attempts++
                        }

                        if (switched) {
                            cameraEnhancementProcessor?.setCameraPosition(targetPosition)
                            startAdaptiveExposure(videoTrack)
                            startCameraFpsDiagnostics(videoTrack)
                            startCameraRtcStatsDiagnostics(videoTrack)
                        }
                        updateNotification(
                            if (switched) {
                                "Kamera Child berhasil berganti ke posisi ${targetPosition.name}."
                            } else {
                                "Perpindahan kamera belum terkonfirmasi. Coba lagi sebentar."
                            }
                        )
                    } catch (error: Throwable) {
                        updateNotification("Gagal mengganti kamera: ${error.localizedMessage ?: "kamera tidak tersedia"}")
                    }
                }
            } finally {
                cameraSwitchJob = null
            }
        }
    }

    private fun setRemoteFlash(enabled: Boolean) {
        val videoTrack = room?.localParticipant
            ?.getTrackPublication(Track.Source.CAMERA)?.track as? LocalVideoTrack
        val camera = videoTrack?.capturer?.getCameraX()?.value
        if (camera == null) {
            updateNotification("Kamera belum siap untuk mengendalikan flash.")
            return
        }
        if (!camera.cameraInfo.hasFlashUnit()) {
            updateNotification("Flash tidak tersedia pada kamera yang sedang dipakai. Ganti ke kamera belakang.")
            return
        }
        val torchRequest = camera.cameraControl.enableTorch(enabled)
        torchRequest.addListener({
            try {
                torchRequest.get()
                updateNotification(if (enabled) {
                    "Flash kamera Child AKTIF atas permintaan Parent."
                } else {
                    "Flash kamera Child MATI."
                })
            } catch (error: Throwable) {
                updateNotification("Tidak dapat mengubah flash: ${error.cause?.localizedMessage ?: error.localizedMessage ?: "kamera sedang sibuk"}")
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun startCameraSessionLimit(
        code: String,
        sessionId: String,
        sharedStartedAtWallClockMs: Long?
    ) {
        val prefs = NmaxPreferences.get(this)
        val nowWallClock = System.currentTimeMillis()
        val nowElapsed = SystemClock.elapsedRealtime()
        val storedSessionId = prefs.getString(KEY_CAMERA_SESSION_LIMIT_ID, null)
        val storedStartedAtWall = prefs.getLong(KEY_CAMERA_SESSION_STARTED_AT, 0L)
        val storedStartedAtElapsed = prefs.getLong(KEY_CAMERA_SESSION_STARTED_ELAPSED, 0L)
        val startedAtWall = if (storedSessionId == sessionId && storedStartedAtWall > 0L) {
            storedStartedAtWall
        } else {
            (sharedStartedAtWallClockMs ?: nowWallClock).coerceAtMost(nowWallClock)
        }
        // elapsedRealtime is monotonic during this boot and survives service/process
        // recreation. Reconnects reuse this original baseline rather than resetting it.
        val startedAtElapsed = if (storedSessionId == sessionId &&
            storedStartedAtElapsed in 1L..nowElapsed) {
            storedStartedAtElapsed
        } else {
            (nowElapsed - (nowWallClock - startedAtWall).coerceAtLeast(0L)).coerceAtLeast(0L)
        }
        prefs.edit()
            .putString(KEY_CAMERA_SESSION_LIMIT_ID, sessionId)
            .putLong(KEY_CAMERA_SESSION_STARTED_AT, startedAtWall)
            .putLong(KEY_CAMERA_SESSION_STARTED_ELAPSED, startedAtElapsed)
            .apply()
        cameraSessionLimitJob?.cancel()
        val remainingMs = (CAMERA_SESSION_LIMIT_MS - (nowElapsed - startedAtElapsed)).coerceAtLeast(0L)
        cameraSessionLimitJob = scope.launch {
            if (remainingMs > 0L) delay(remainingMs)
            if (activeCameraSessionId != sessionId) return@launch
            cameraSessionLimitJob = null
            CameraDiagnostics.record(
                this@RemoteMediaService,
                "CAMERA_SESSION_LIMIT_REACHED",
                "batas durasi Live Camera 60 menit tercapai; kamera dan mikrofon dihentikan"
            )
            stopRemoteSession(sessionLimitReached = true)
        }
    }

    private fun clearCameraSessionLimitState() {
        cameraSessionLimitJob?.cancel()
        cameraSessionLimitJob = null
        NmaxPreferences.get(this).edit()
            .remove(KEY_CAMERA_SESSION_LIMIT_ID)
            .remove(KEY_CAMERA_SESSION_STARTED_AT)
            .remove(KEY_CAMERA_SESSION_STARTED_ELAPSED)
            .apply()
    }

    private fun stopRemoteSession(sessionLimitReached: Boolean = false) {
        val stoppingSessionId = activeCameraSessionId
        activeCameraSessionId = null
        if (sessionLimitReached && !stoppingSessionId.isNullOrBlank()) {
            NmaxPreferences.get(this).edit()
                .putString(KEY_CAMERA_SESSION_EXPIRED_ID, stoppingSessionId)
                .apply()
        }
        clearCameraSessionLimitState()
        CameraDiagnostics.record(this@RemoteMediaService, "SESSION_STOP_REQUESTED", "sesi kamera dihentikan setelah penonton terakhir keluar")
        networkRecoveryJob?.cancel()
        networkRecoveryJob = null
        // Clear the requested state immediately, then stop the microphone before
        // releasing LiveKit. Disconnecting first can race the asynchronous
        // audio_off command and leave Android's audio capture/routing active.
        pendingAudioEnabled = false
        pendingRemoteResolution = null
        connectJob?.cancel()
        connectJob = null
        resolutionChangeJob?.cancel()
        resolutionChangeJob = null

        val activeRoom = room
        if (activeRoom == null) {
            disconnectRoom()
            stoppingSessionId?.let { RemoteCameraCaptureLease.release("livekit", it) }
            updateNotification(if (sessionLimitReached) {
                "Batas Live Camera 60 menit tercapai. Kamera dan mikrofon dimatikan; tunggu permintaan baru dari Promagh."
            } else {
                "Mode siaga aktif. Kamera dan mikrofon mati; tidak ada media yang dikirim."
            })
            return
        }

        scope.launch {
            try {
                activeRoom.localParticipant.setMicrophoneEnabled(false)
            } catch (_: Throwable) {
                // Releasing the Room below remains the final cleanup fallback.
            } finally {
                if (room === activeRoom) {
                    disconnectRoom()
                }
                stoppingSessionId?.let { RemoteCameraCaptureLease.release("livekit", it) }
                updateNotification(if (sessionLimitReached) {
                    "Batas Live Camera 60 menit tercapai. Kamera dan mikrofon dimatikan; tunggu permintaan baru dari Promagh."
                } else {
                    "Mode siaga aktif. Kamera dan mikrofon mati; tidak ada media yang dikirim."
                })
            }
        }
    }

    private fun disconnectRoom() {
        CameraDiagnostics.record(this@RemoteMediaService, "SESSION_DISCONNECT", "room kamera diputus")
        networkRecoveryJob?.cancel()
        networkRecoveryJob = null
        roomEventsJob?.cancel()
        roomEventsJob = null
        cameraViewerWaitJob?.cancel()
        cameraViewerWaitJob = null
        stopCameraFpsDiagnostics()
        stopAdaptiveExposure()
        cameraZoomRatio = 1f
        remoteCameraReady = false
        cameraSwitchJob?.cancel()
        cameraSwitchJob = null
        resolutionChangeJob?.cancel()
        resolutionChangeJob = null
        pendingCameraSwitches = 0
        val activeRoom = room
        val customTrack = processedCameraTrack
        val publishedTrack = activeRoom?.localParticipant
            ?.getTrackPublication(Track.Source.CAMERA)?.track
        if (customTrack != null) {
            // Stop the physical camera capturer explicitly even when the track is
            // still the published track; releasing the Room alone is not our
            // session-termination guarantee.
            try {
                customTrack.stopCapture()
            } catch (_: Throwable) {
                // Capture may not have started yet.
            }
            if (publishedTrack !== customTrack) {
                try {
                    customTrack.dispose()
                } catch (_: Throwable) {
                    // Ignore cleanup errors during a failed startup.
                }
            }
        }
        processedCameraTrack = null
        cameraEnhancementProcessor = null
        activeRoom?.disconnect()
        activeRoom?.release()
        room = null
        currentServerSlot = 0
    }

    /**
     * Tracks Android's active default network. A handover can leave an existing
     * WebRTC publisher attached to a stale route even when Android reports that
     * mobile data is available. We give LiveKit time to perform its native
     * reconnect first; only a handover that remains unrecovered is rebuilt.
     */
    private fun registerDefaultNetworkMonitor() {
        val connectivity = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                val previous = lastDefaultNetwork
                lastDefaultNetwork = network
                if (previous != null && previous != network && room != null) {
                    CameraDiagnostics.record(
                        this@RemoteMediaService,
                        "NETWORK_HANDOVER_OBSERVED",
                        "jaringan default berubah; mempertahankan room dan menunggu status reconnect LiveKit"
                    )
                }
            }

            override fun onLost(network: Network) {
                if (lastDefaultNetwork == network) {
                    lastDefaultNetwork = null
                    if (room != null) {
                        scheduleCameraNetworkRecovery("Jaringan default terputus; menunggu pemulihan selama 30 detik.")
                    }
                }
            }
        }
        try {
            connectivity.registerDefaultNetworkCallback(callback)
            defaultNetworkCallback = callback
        } catch (error: Exception) {
            CameraDiagnostics.record(this@RemoteMediaService, "NETWORK_MONITOR_FAILED", error.localizedMessage ?: "Android")
            updateNotification("Pemantau perpindahan jaringan tidak tersedia: ${error.localizedMessage ?: "Android"}")
        }
    }

    private fun startRoomEventMonitor(targetRoom: Room) {
        roomEventsJob?.cancel()
        roomEventsJob = scope.launch {
            targetRoom.events.collect { event ->
                when (event) {
                    is RoomEvent.DataReceived -> {
                        if (event.topic == CAMERA_ZOOM_TOPIC &&
                            isStandaloneAudioParentIdentity(event.participant?.identity?.value)) {
                            val ratio = event.data.toString(Charsets.UTF_8).toFloatOrNull()
                            if (ratio != null && ratio >= 1f && ratio <= 3f) {
                                cameraZoomRatio = ratio
                                applyCameraZoom()
                            }
                        }
                    }
                    is RoomEvent.ParticipantDisconnected -> {
                        val disconnectedIdentity = event.participant.identity?.value
                        if (isStandaloneAudioParentIdentity(disconnectedIdentity) &&
                            targetRoom.remoteParticipants.values.none {
                                isStandaloneAudioParentIdentity(it.identity?.value)
                            }) {
                            CameraDiagnostics.record(
                                this@RemoteMediaService,
                                "LAST_CAMERA_VIEWER_LEFT",
                                "penonton Promagh terakhir terputus; memberi waktu 30 detik untuk kembali"
                            )
                            scheduleCameraNetworkRecovery("Promagh terputus dari room. Menunggu Promagh bergabung kembali selama 30 detik.")
                        }
                    }
                    is RoomEvent.Reconnecting -> {
                        CameraDiagnostics.record(this@RemoteMediaService, "LIVEKIT_RECONNECTING", "LiveKit mencoba memulihkan koneksi; kamera dipertahankan selama 30 detik")
                        scheduleCameraNetworkRecovery("LiveKit sedang menyambungkan kembali. Kamera tetap aktif selama masa pemulihan.")
                    }
                    is RoomEvent.Reconnected -> {
                        cancelCameraNetworkRecovery("LIVEKIT_RECONNECTED", "Koneksi LiveKit pulih; room dan sesi kamera yang sama dilanjutkan.")
                    }
                    is RoomEvent.Disconnected -> {
                        if (room === targetRoom && remoteCameraReady) {
                            scheduleCameraNetworkRecovery("Koneksi LiveKit terputus. Menunggu pemulihan room yang sama.")
                        }
                    }
                    is RoomEvent.ParticipantConnected -> {
                        if (isStandaloneAudioParentIdentity(event.participant.identity?.value)) {
                            cancelCameraNetworkRecovery("PARENT_VIEWER_RETURNED", "Promagh kembali ke room; sesi kamera dilanjutkan.")
                        }
                    }
                    else -> Unit
                }
            }
        }
    }

    private fun scheduleCameraNetworkRecovery(reason: String) {
        val expectedRoom = room ?: return
        if (!remoteCameraReady || networkRecoveryJob?.isActive == true) return
        CameraDiagnostics.record(this@RemoteMediaService, "NETWORK_RECOVERY_GRACE_STARTED", reason)
        updateNotification("Koneksi terganggu. Kamera dipertahankan; mencoba menyambungkan kembali selama 30 detik…")
        networkRecoveryJob = scope.launch {
            delay(NETWORK_HANDOVER_GRACE_MS)
            if (room !== expectedRoom || !remoteCameraReady) return@launch
            networkRecoveryJob = null
            CameraDiagnostics.record(this@RemoteMediaService, "NETWORK_RECOVERY_GRACE_EXPIRED", "koneksi tidak pulih dalam 30 detik; sesi kamera dihentikan")
            stopRemoteSession()
            updateNotification("Koneksi tidak pulih dalam 30 detik. Kamera dan mikrofon dimatikan; tunggu permintaan baru dari Promagh.")
        }
    }

    private fun cancelCameraNetworkRecovery(event: String, detail: String) {
        if (networkRecoveryJob?.isActive == true) {
            networkRecoveryJob?.cancel()
            networkRecoveryJob = null
            CameraDiagnostics.record(this@RemoteMediaService, event, detail)
            updateNotification("Koneksi pulih. Kamera Live Camera tetap aktif; mikrofon mengikuti pengaturan sebelumnya.")
        }
    }

    /**
     * Last-resort recovery after LiveKit's own reconnect grace period. The same
     * pairing code, camera room feature and selected server are requested again.
     * Manual resolution, camera facing and the explicit microphone state survive
     * the rebuild; the microphone is never enabled unless it was already enabled.
     */
    private fun recoverCameraSession(expectedRoom: Room) {
        if (room !== expectedRoom || !remoteCameraReady || connectJob?.isActive == true) return
        val code = NmaxPreferences.get(this).getString("paired_code", null)
        if (code.isNullOrBlank()) {
            updateNotification("Koneksi kamera terputus. Perangkat perlu dipasangkan kembali.")
            return
        }
        val track = expectedRoom.localParticipant
            .getTrackPublication(Track.Source.CAMERA)?.track as? LocalVideoTrack
        val cameraPosition = track?.options?.position ?: CameraPosition.FRONT
        val previousResolution = currentCameraResolution
        val wasMicrophoneEnabled = pendingAudioEnabled
        val preferredSlot = currentServerSlot
        val sessionId = activeCameraSessionId ?: return

        CameraDiagnostics.record(this@RemoteMediaService, "NETWORK_RECOVERY_STARTED", "jaringan belum pulih setelah masa tunggu")
        updateNotification("Koneksi jaringan belum pulih. Menyambungkan ulang kamera…")
        pendingCameraPosition = cameraPosition
        pendingRemoteResolution = previousResolution
        pendingAudioEnabled = wasMicrophoneEnabled
        disconnectRoom()
        pendingCameraPosition = cameraPosition
        pendingRemoteResolution = previousResolution
        pendingAudioEnabled = wasMicrophoneEnabled
        beginRemoteSession(code, preferredSlot, sessionId, preserveSessionSettings = true)
    }

    private fun startVisibleForeground(message: String) {
        val openApp = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or immutableFlag()
        )
        val disableIntent = Intent(this, RemoteMediaService::class.java).setAction(ACTION_DISABLE_STANDBY)
        val disablePending = PendingIntent.getService(
            this, 7428, disableIntent, PendingIntent.FLAG_UPDATE_CURRENT or immutableFlag()
        )
        val notification = notificationBuilder()
            .setSmallIcon(android.R.drawable.ic_menu_camera)
            .setContentTitle("nmaX: kontrol jarak jauh siaga")
            .setContentText(message)
            .setContentIntent(openApp)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Nonaktifkan", disablePending)
            .setOngoing(true)
            .setCategory(Notification.CATEGORY_SERVICE)
            .build()
        if (Build.VERSION.SDK_INT >= 30) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun updateNotification(message: String) {
        val openApp = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or immutableFlag()
        )
        val disablePending = PendingIntent.getService(
            this, 7428, Intent(this, RemoteMediaService::class.java).setAction(ACTION_DISABLE_STANDBY),
            PendingIntent.FLAG_UPDATE_CURRENT or immutableFlag()
        )
        val notification = notificationBuilder()
            .setSmallIcon(android.R.drawable.ic_menu_camera)
            .setContentTitle("nmaX: kontrol jarak jauh")
            .setContentText(message)
            .setContentIntent(openApp)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Nonaktifkan", disablePending)
            .setOngoing(true)
            .setCategory(Notification.CATEGORY_SERVICE)
            .build()
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification)
    }

    private fun notificationBuilder(): Notification.Builder =
        if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, CHANNEL_ID)
        else Notification.Builder(this)

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel(CHANNEL_ID, "Kontrol Remote Camera", NotificationManager.IMPORTANCE_LOW)
            channel.description = "Menampilkan status siaga dan penggunaan kamera/mikrofon oleh nmaX."
            channel.setShowBadge(false)
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun immutableFlag() =
        if (Build.VERSION.SDK_INT >= 23) PendingIntent.FLAG_IMMUTABLE else 0


    override fun onTaskRemoved(rootIntent: Intent?) {
        // A Recents swipe must not leave the remote camera command listener dead.
        scheduleMediaRecovery(TASK_REMOVED_RECOVERY_DELAY_MS)
        super.onTaskRemoved(rootIntent)
    }

    private fun scheduleMediaRecovery(delayMs: Long) {
        try {
            val alarmManager = getSystemService(Context.ALARM_SERVICE) as AlarmManager
            val restartIntent = Intent(this, RemoteMediaRecoveryReceiver::class.java)
            val pendingIntent = PendingIntent.getBroadcast(
                this, RECOVERY_REQUEST_CODE, restartIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or immutableFlag()
            )
            val triggerAt = SystemClock.elapsedRealtime() + delayMs
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                !alarmManager.canScheduleExactAlarms()) {
                alarmManager.setAndAllowWhileIdle(
                    AlarmManager.ELAPSED_REALTIME_WAKEUP,
                    triggerAt,
                    pendingIntent
                )
            } else {
                alarmManager.setExact(
                    AlarmManager.ELAPSED_REALTIME_WAKEUP,
                    triggerAt,
                    pendingIntent
                )
            }
        } catch (_: Exception) {
            // DeviceStatusService maintains its own independent recovery alarm.
        }
    }

    override fun onDestroy() {
        commandListener?.remove()
        commandListener = null
        defaultNetworkCallback?.let { callback ->
            try {
                (getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager)
                    .unregisterNetworkCallback(callback)
            } catch (_: Exception) { }
        }
        defaultNetworkCallback = null
        cameraProvider?.let { CameraCapturerUtils.unregisterCameraProvider(it) }
        cameraProvider = null
        connectJob?.cancel()
        standaloneAudioConnectJob?.cancel()
        standaloneAudioParentWaitJob?.cancel()
        standaloneAudioEventsJob?.cancel()
        standaloneAudioRoom?.let { audioRoom ->
            try { audioRoom.disconnect() } catch (_: Throwable) { }
            try { audioRoom.release() } catch (_: Throwable) { }
        }
        standaloneAudioRoom = null
        standaloneAudioMicEnabled = false
        val endingSessionId = activeCameraSessionId
        activeCameraSessionId = null
        clearCameraSessionLimitState()
        disconnectRoom()
        endingSessionId?.let { RemoteCameraCaptureLease.release("livekit", it) }
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent): IBinder? = super.onBind(intent)

    companion object {
        const val ACTION_ENABLE_STANDBY = "com.nmax.child.ENABLE_REMOTE_STANDBY"
        const val ACTION_DISABLE_STANDBY = "com.nmax.child.DISABLE_REMOTE_STANDBY"
        const val ACTION_RETRY_CAMERA_SESSION = "com.nmax.child.RETRY_CAMERA_SESSION_FROM_VISIBLE_ACTIVITY"
        const val EXTRA_SERVER_SLOT = "com.nmax.child.extra.SERVER_SLOT"
        const val EXTRA_SESSION_ID = "com.nmax.child.extra.SESSION_ID"
        const val FEATURE_CAMERA = "camera"
        const val FEATURE_AUDIO = "audio"
        private const val CAMERA_ZOOM_TOPIC = "promagh-camera-zoom"
        private const val CHANNEL_ID = "nmax_remote_media"
        private const val NOTIFICATION_ID = 7430
        private const val RECOVERY_REQUEST_CODE = 7424
        private const val TASK_REMOVED_RECOVERY_DELAY_MS = 2_000L
        private const val WATCHDOG_INTERVAL_MS = 60_000L
        private const val CAMERA_START_TIMEOUT_MS = 12_000L
        private const val EXPOSURE_SAMPLE_INTERVAL_MS = 1_500L
        private const val EXPOSURE_ADJUST_INTERVAL_MS = 1_800L
        private const val FPS_DIAGNOSTICS_INTERVAL_MS = 5_000L
        private const val RTC_STATS_INTERVAL_MS = 5_000L
        private const val NETWORK_HANDOVER_GRACE_MS = 30_000L
        private const val CAMERA_SESSION_LIMIT_MS = 60 * 60 * 1_000L
        private const val KEY_CAMERA_SESSION_LIMIT_ID = "remote_camera_session_limit_id"
        private const val KEY_CAMERA_SESSION_STARTED_AT = "remote_camera_session_started_at"
        private const val KEY_CAMERA_SESSION_STARTED_ELAPSED = "remote_camera_session_started_elapsed"
        private const val KEY_CAMERA_SESSION_EXPIRED_ID = "remote_camera_session_expired_id"
    }
}
