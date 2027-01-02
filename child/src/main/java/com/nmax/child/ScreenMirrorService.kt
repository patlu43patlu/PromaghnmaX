package com.nmax.child

import android.app.Notification
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.IntentFilter
import android.os.PowerManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.pm.PackageManager
import android.media.AudioManager
import android.media.MediaRecorder
import android.os.Build
import android.os.IBinder
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.ListenerRegistration
import io.livekit.android.AudioOptions
import io.livekit.android.LiveKit
import io.livekit.android.LiveKitOverrides
import io.livekit.android.audio.NoAudioHandler
import livekit.org.webrtc.audio.JavaAudioDeviceModule
import io.livekit.android.audio.ScreenAudioCapturer
import io.livekit.android.events.RoomEvent
import io.livekit.android.events.collect
import io.livekit.android.room.Room
import org.json.JSONObject
import io.livekit.android.room.track.LocalScreencastVideoTrack
import io.livekit.android.room.track.LocalAudioTrack
import io.livekit.android.room.track.Track
import io.livekit.android.room.network.DefaultReconnectPolicy
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import io.livekit.android.room.track.VideoCaptureParameter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay

/** Persistent user-approved screen capture; frames are sent only on Parent command. */
class ScreenMirrorService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var room: Room? = null
    private var screenTrack: LocalScreencastVideoTrack? = null
    private var commandListener: ListenerRegistration? = null
    private var published = false
    private var activeScreenResolution = "240p"
    private var startJob: kotlinx.coroutines.Job? = null
    private var screenStateReceiver: BroadcastReceiver? = null
    private var screenAudioCapturer: ScreenAudioCapturer? = null
    private var roomEventJob: kotlinx.coroutines.Job? = null
    private var dataChannelJob: kotlinx.coroutines.Job? = null
    private var lastReportedScreenState: String? = null
    private val publicationMutex = Mutex()
    @Volatile private var screenRequested = false
    @Volatile private var projectionCaptureReady = false

    override fun onCreate() {
        super.onCreate()
        instance = this
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (intent?.action != ACTION_START || startJob?.isActive == true || screenTrack != null) {
            if (screenTrack != null) updateNotification("Pencerminan siap. Layar hanya dikirim saat Parent membuka.")
            return START_NOT_STICKY
        }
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

        startVisibleForeground("Menyiapkan sesi izin layar. Parent belum menerima gambar.")
        startJob = scope.launch {
            try {
                val code = NmaxPreferences.get(this@ScreenMirrorService)
                    .getString("paired_code", null)
                    ?: throw IllegalStateException("Perangkat Child belum dipasangkan.")
                // Keep the one-time MediaProjection consent alive while trying
                // each configured LiveKit server. The Worker skips empty slots.
                val newRoom = RemoteTokenClient.connectWithFailover(code, "child", "screen") { session ->
                    val candidate = createScreenRoom()
                    try {
                        kotlinx.coroutines.withTimeout(25_000L) {
                            candidate.connect(session.serverUrl, session.participantToken)
                        }
                        candidate
                    } catch (error: Throwable) {
                        try { candidate.disconnect() } catch (_: Throwable) {}
                        try { candidate.release() } catch (_: Throwable) {}
                        throw error
                    }
                }
                room = newRoom
                observeRoomConnection(newRoom)
                observeScreenControlData(newRoom)
                val track = newRoom.localParticipant.createScreencastTrack(
                    name = "nmaX Screen",
                    mediaProjectionPermissionResultData = resultData,
                    options = newRoom.screenShareTrackCaptureDefaults.copy(captureParams = screenCaptureParams("240p")),
                    onStop = {
                        projectionCaptureReady = false
                        NmaxPreferences.get(this@ScreenMirrorService)
                            .edit().putBoolean("screen_mirror_ready", false).apply()
                        stopSelf()
                    }
                )
                screenTrack = track
                track.start()
                track.startCapture()
                projectionCaptureReady = true
                newRoom.localParticipant.setMicrophoneEnabled(false)
                NmaxPreferences.get(this@ScreenMirrorService)
                    .edit().putBoolean("screen_mirror_ready", true).apply()
                updateNotification("Pencerminan siap. Layar hanya dikirim saat Parent membuka.")
                listenForParentCommands(code)
                registerScreenStateReceiver(code)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Throwable) {
                NmaxPreferences.get(this@ScreenMirrorService)
                    .edit().putBoolean("screen_mirror_ready", false).apply()
                updateNotification("Pencerminan belum siap: ${error.localizedMessage ?: "periksa koneksi dan izin"}")
                stopSelf()
            } finally {
                startJob = null
            }
        }
        return START_NOT_STICKY
    }

    /**
     * Reuse the existing user-approved projection while its capture track is still
     * alive and LiveKit has not entered a terminal DISCONNECTED state. A network
     * handover (RECONNECTING) must not trigger another Android consent dialog.
     */
    private fun tryReuseActiveProjectionForParentRequest(): Boolean {
        val activeRoom = room ?: return false
        val activeTrack = screenTrack ?: return false
        if (!projectionCaptureReady || activeRoom.state == Room.State.DISCONNECTED) return false
        if (activeTrack !== screenTrack) return false

        screenRequested = true
        updateNotification(
            if (activeRoom.state == Room.State.CONNECTED)
                "Sesi layar masih aktif. Menghubungkan kembali ke Parent tanpa meminta izin ulang…"
            else
                "LiveKit sedang menyambung ulang. Izin layar tetap aktif; menunggu koneksi pulih…"
        )
        publishScreen()
        return true
    }

    private fun createScreenRoom(): Room {
        // Screen mirroring sends captured playback audio only. Do not alter the
        // device audio mode, route, or focus used by YouTube and other media apps.
        val screenAudioHandler = NoAudioHandler()
        return LiveKit.create(
            appContext = applicationContext,
            overrides = LiveKitOverrides(
                audioOptions = AudioOptions(
                    audioHandler = screenAudioHandler,
                    javaAudioDeviceModuleCustomizer = { builder ->
                        builder
                            .setAudioSource(MediaRecorder.AudioSource.MIC)
                            .setUseHardwareAcousticEchoCanceler(false)
                            .setUseHardwareNoiseSuppressor(false)
                    }
                )
            )
        ).apply {
            // The SDK default gives up after about 60 seconds. A mobile-network handover
            // can take longer; keep the Room (and its MediaProjection track) alive while
            // LiveKit is still attempting its supported automatic reconnect.
            reconnectPolicy = DefaultReconnectPolicy(
                retryDelays = List(30) { 5.seconds },
                maxReconnectionTimeout = 10.minutes
            )
        }
    }

    private fun registerScreenStateReceiver(code: String) {
        if (screenStateReceiver != null) return
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                reportScreenDeviceState(code, intent?.action == Intent.ACTION_USER_PRESENT)
            }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            registerReceiver(receiver, filter)
        }
        screenStateReceiver = receiver
        reportScreenDeviceState(code)
    }

    private fun reportScreenDeviceState(code: String, justUnlocked: Boolean = false) {
        val keyguard = getSystemService(KeyguardManager::class.java)
        val power = getSystemService(PowerManager::class.java)
        val state = when {
            justUnlocked -> "unlocked"
            keyguard?.isKeyguardLocked == true -> "locked"
            power?.isInteractive == false -> "screen_off"
            else -> "unlocked"
        }
        if (state == lastReportedScreenState) return
        lastReportedScreenState = state
        FirebaseFirestore.getInstance().collection("pairingCodes").document(code).update(mapOf(
            "screenDeviceState" to state,
            "screenDeviceStateAt" to FieldValue.serverTimestamp()
        )).addOnFailureListener {
            if (lastReportedScreenState == state) lastReportedScreenState = null
        }
    }

    private fun listenForParentCommands(code: String) {
        commandListener?.remove()
        var firstSnapshot = true
        var lastCommandAt = 0L
        var lastResolutionCommandAt = 0L
        var lastAudioCommandAt = 0L
        var lastVolumeCommandAt = 0L
        commandListener = PairingDocObserver.subscribe(code) { snapshot, error ->
                if (error != null || snapshot == null || !snapshot.exists()) {
                    if (error != null) updateNotification("Pencerminan siap, menunggu koneksi perintah.")
                    return@subscribe
                }
                val audioCommand = snapshot.getString("remoteScreenAudioCommand")
                val audioTimestamp = snapshot.getTimestamp("remoteScreenAudioCommandAt")
                if (audioCommand != null && audioTimestamp != null) {
                    val audioAt = audioTimestamp.seconds * 1_000_000_000L + audioTimestamp.nanoseconds
                    if (firstSnapshot) lastAudioCommandAt = audioAt
                    if (audioAt > lastAudioCommandAt) {
                        lastAudioCommandAt = audioAt
                        when (audioCommand) {
                            "audio_on" -> setScreenAudioEnabled(true)
                            "audio_off" -> setScreenAudioEnabled(false)
                        }
                    }
                }
                val volumeCommand = snapshot.getString("remoteScreenVolumeCommand")
                val volumeTimestamp = snapshot.getTimestamp("remoteScreenVolumeCommandAt")
                if (volumeCommand != null && volumeTimestamp != null) {
                    val volumeAt = volumeTimestamp.seconds * 1_000_000_000L + volumeTimestamp.nanoseconds
                    if (firstSnapshot) lastVolumeCommandAt = volumeAt
                    if (volumeAt > lastVolumeCommandAt) {
                        lastVolumeCommandAt = volumeAt
                        when (volumeCommand) {
                            "volume_up" -> adjustMediaVolume(true)
                            "volume_down" -> adjustMediaVolume(false)
                        }
                    }
                }
                val resolution = snapshot.getString("remoteScreenResolutionCommand")
                val resolutionTimestamp = snapshot.getTimestamp("remoteScreenResolutionCommandAt")
                if (resolution in listOf("240p", "360p", "480p", "720p") && resolutionTimestamp != null) {
                    val resolutionAt = resolutionTimestamp.seconds * 1_000_000_000L + resolutionTimestamp.nanoseconds
                    if (resolutionAt > lastResolutionCommandAt) {
                        lastResolutionCommandAt = resolutionAt
                        applyScreenResolution(resolution!!)
                    }
                }
                val command = snapshot.getString("remoteScreenCommand")
                val timestamp = snapshot.getTimestamp("remoteScreenCommandAt")
                if (command == null || timestamp == null) return@subscribe
                val commandAt = timestamp.seconds * 1_000_000_000L + timestamp.nanoseconds
                if (firstSnapshot) {
                    firstSnapshot = false
                    lastCommandAt = commandAt
                    val recent = System.currentTimeMillis() - timestamp.toDate().time < 90_000L
                    if (command == "screen_on" && recent) publishScreen()
                    return@subscribe
                }
                if (commandAt <= lastCommandAt) return@subscribe
                lastCommandAt = commandAt
                when (command) {
                    "screen_on" -> publishScreen()
                    // Release MediaProjection and the LiveKit room when Parent ends the session.
                    "screen_off" -> stopSelf()
                }
            }
    }

    private fun setScreenAudioEnabled(enabled: Boolean) {
        scope.launch {
            val activeRoom = room ?: return@launch
            val track = screenTrack ?: return@launch
            if (enabled) {
                if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                    updateNotification("Audio tidak aktif: izin mikrofon belum diberikan.")
                    return@launch
                }
                try {
                    // Keep a LiveKit audio publication for the captured system audio,
                    // but disable the physical microphone recorder. ScreenAudioCapturer
                    // supplies the audio buffer directly from this MediaProjection.
                    val audioDeviceModule = activeRoom.lkObjects.audioDeviceModule as? JavaAudioDeviceModule
                    audioDeviceModule?.setAudioRecordEnabled(false)
                    val microphoneEnabled = activeRoom.localParticipant.setMicrophoneEnabled(true)
                    if (!microphoneEnabled) {
                        updateNotification("Audio tidak dapat diaktifkan. Periksa izin mikrofon Child.")
                        return@launch
                    }
                    val audioTrack = activeRoom.localParticipant
                        .getTrackPublication(Track.Source.MICROPHONE)?.track as? LocalAudioTrack
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && audioTrack != null) {
                        val capturer = ScreenAudioCapturer.createFromScreenShareTrack(track)
                        if (capturer != null) {
                            capturer.gain = 1.0f
                            audioTrack.setAudioBufferCallback(capturer)
                            screenAudioCapturer = capturer
                            updateNotification("Audio internal layar aktif atas permintaan Parent.")
                        } else {
                            audioDeviceModule?.setAudioRecordEnabled(true)
                            activeRoom.localParticipant.setMicrophoneEnabled(false)
                            updateNotification("Audio internal tidak tersedia pada sesi ini.")
                        }
                    } else {
                        audioDeviceModule?.setAudioRecordEnabled(true)
                        activeRoom.localParticipant.setMicrophoneEnabled(false)
                        updateNotification("Audio internal memerlukan Android 10 atau lebih baru.")
                    }
                } catch (error: Throwable) {
                    screenAudioCapturer?.releaseAudioResources()
                    screenAudioCapturer = null
                    (activeRoom.lkObjects.audioDeviceModule as? JavaAudioDeviceModule)
                        ?.setAudioRecordEnabled(true)
                    try { activeRoom.localParticipant.setMicrophoneEnabled(false) } catch (_: Throwable) {}
                    updateNotification("Gagal mengaktifkan audio internal: " + (error.localizedMessage ?: "periksa izin Child"))
                }
            } else {
                try {
                    val audioTrack = activeRoom.localParticipant
                        .getTrackPublication(Track.Source.MICROPHONE)?.track as? LocalAudioTrack
                    audioTrack?.setAudioBufferCallback(null)
                    screenAudioCapturer?.releaseAudioResources()
                    screenAudioCapturer = null
                    activeRoom.localParticipant.setMicrophoneEnabled(false)
                    (activeRoom.lkObjects.audioDeviceModule as? JavaAudioDeviceModule)
                        ?.setAudioRecordEnabled(true)
                    updateNotification("Audio internal Screen Mirroring dimatikan.")
                } catch (error: Throwable) {
                    updateNotification("Gagal mematikan audio: " + (error.localizedMessage ?: "coba lagi"))
                }
            }
        }
    }

    private fun adjustMediaVolume(increase: Boolean) {
        try {
            val audioManager = getSystemService(AudioManager::class.java)
            audioManager.adjustStreamVolume(
                AudioManager.STREAM_MUSIC,
                if (increase) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER,
                0
            )
        } catch (error: Throwable) {
            updateNotification("Volume media tidak dapat diubah: " + (error.localizedMessage ?: "coba lagi"))
        }
    }

    private fun screenCaptureParams(resolution: String): VideoCaptureParameter {
        val metrics = resources.displayMetrics
        val screenWidth = metrics.widthPixels.coerceAtLeast(1)
        val screenHeight = metrics.heightPixels.coerceAtLeast(1)
        val longEdge = when (resolution) {
            "240p" -> 426
            "360p" -> 640
            "720p" -> 1280
            else -> 854
        }
        val scale = minOf(1f, longEdge.toFloat() / maxOf(screenWidth, screenHeight).toFloat())
        val width = ((screenWidth * scale).toInt() / 2 * 2).coerceAtLeast(2)
        val height = ((screenHeight * scale).toInt() / 2 * 2).coerceAtLeast(2)
        val fps = when (resolution) {
            "240p" -> 8
            "360p" -> 12
            "720p" -> 20
            else -> 15
        }
        return VideoCaptureParameter(width, height, fps, true)
    }

    private fun applyScreenResolution(resolution: String) {
        if (resolution == activeScreenResolution) return
        val track = screenTrack ?: return
        try {
            // Resize the existing MediaProjection virtual display in place. Do not call
            // restartTrack(): it disposes the capturer and would require a new projection.
            val params = screenCaptureParams(resolution)
            track.capturer.changeCaptureFormat(params.width, params.height, params.maxFps)
            track.options = track.options.copy(captureParams = params)
            activeScreenResolution = resolution
            updateNotification("Pencerminan aktif • kualitas $resolution.")
        } catch (error: Throwable) {
            updateNotification("Gagal mengubah kualitas layar: ${error.localizedMessage ?: "coba lagi"}")
        }
    }

    private fun observeScreenControlData(activeRoom: Room) {
        dataChannelJob?.cancel()
        dataChannelJob = scope.launch {
            activeRoom.events.collect { event ->
                if (event is RoomEvent.DataReceived && event.topic == SCREEN_CONTROL_TOPIC) {
                    val text = try { event.data.toString(Charsets.UTF_8) } catch (_: Throwable) { return@collect }
                    try {
                        val json = JSONObject(text)
                        when (val type = json.optString("type")) {
                            "volume_up" -> adjustMediaVolume(true)
                            "volume_down" -> adjustMediaVolume(false)
                            "back", "home", "recent" -> RemoteScreenControlBus.dispatch(
                                RemoteScreenControlBus.Command(type = type)
                            )
                            "tap", "swipe" -> RemoteScreenControlBus.dispatch(
                                RemoteScreenControlBus.Command(
                                    type = type,
                                    startX = json.optInt("startX"),
                                    startY = json.optInt("startY"),
                                    endX = json.optInt("endX"),
                                    endY = json.optInt("endY"),
                                    durationMs = json.optLong("durationMs", 100L)
                                )
                            )
                        }
                    } catch (_: Throwable) { }
                }
            }
        }
    }

    private fun observeRoomConnection(activeRoom: Room) {
        roomEventJob?.cancel()
        roomEventJob = scope.launch {
            var previousState = activeRoom.state
            while (true) {
                delay(1000)
                val currentState = activeRoom.state
                if (currentState == previousState) continue

                when (currentState) {
                    Room.State.RECONNECTING -> {
                        // Network handover is not a dead session. LiveKit performs
                        // ICE/signaling recovery and republishes existing tracks itself.
                        // Keep MediaProjection and the publication state intact.
                        if (screenRequested) {
                            updateNotification("Jaringan berubah. LiveKit menyambung ulang; sesi izin layar tetap aktif…")
                        }
                    }
                    Room.State.CONNECTED -> {
                        if (previousState == Room.State.RECONNECTING) {
                            // Verify the actual SDK publication after automatic recovery.
                            // The SDK may have republished it, or Parent may have closed
                            // the session while the Room was reconnecting.
                            scope.launch {
                                delay(500)
                                if (room !== activeRoom || activeRoom.state != Room.State.CONNECTED) return@launch
                                val currentTrack = activeRoom.localParticipant
                                    .getTrackPublication(Track.Source.SCREEN_SHARE)?.track
                                published = currentTrack === screenTrack
                                if (screenRequested && !published) {
                                    publishScreen()
                                } else if (!screenRequested && currentTrack != null) {
                                    unpublishScreen()
                                } else {
                                    updateNotification(
                                        if (published) "Koneksi pulih. Pengiriman layar dilanjutkan otomatis."
                                        else "Koneksi pulih. Menunggu Parent membuka pencerminan layar."
                                    )
                                }
                            }
                        }
                    }
                    Room.State.DISCONNECTED -> {
                        // LiveKit has exhausted its reconnect policy. Its terminal cleanup
                        // disposes the local screencast track, so this service cannot safely
                        // reuse the old MediaProjection track or Room. Tear down the stale
                        // session; the next Parent request will go through fresh Android consent.
                        published = false
                        screenRequested = false
                        projectionCaptureReady = false
                        NmaxPreferences.get(this@ScreenMirrorService)
                            .edit().putBoolean("screen_mirror_ready", false).apply()
                        updateNotification("Sesi pencerminan berakhir. Buka ulang dari Parent untuk menyambung kembali.")
                        stopSelf()
                    }
                    else -> Unit
                }
                previousState = currentState
            }
        }
    }

    /**
     * Serializes publication changes. Do not cancel a publish halfway through:
     * LiveKit may still be completing its signaling cleanup while the next
     * screen_on/screen_off command arrives.
     */
    private fun publishScreen() {
        screenRequested = true
        scope.launch {
            publicationMutex.withLock {
                val activeRoom = room ?: return@withLock
                val track = screenTrack ?: return@withLock

                // Parent may request the screen while LiveKit is still recovering
                // from a mobile-network handover. Do not drop that request: wait for
                // the same Room to become CONNECTED, while still allowing screen_off
                // to cancel the wait through screenRequested.
                var connectionWaits = 0
                while (
                    activeRoom.state != Room.State.CONNECTED &&
                    activeRoom.state != Room.State.DISCONNECTED &&
                    screenRequested &&
                    room === activeRoom &&
                    screenTrack === track &&
                    connectionWaits < 300
                ) {
                    updateNotification("Menunggu koneksi pulih untuk mengirim layar…")
                    delay(2_000)
                    connectionWaits++
                }
                if (!screenRequested || room !== activeRoom || screenTrack !== track) return@withLock
                if (activeRoom.state != Room.State.CONNECTED) {
                    updateNotification("Sesi LiveKit berakhir atau belum pulih. Izin layar tetap aktif.")
                    return@withLock
                }

                // Re-check after waiting: LiveKit may already have republished the
                // existing screen track as part of its automatic reconnect.
                val existingTrack = activeRoom.localParticipant
                    .getTrackPublication(Track.Source.SCREEN_SHARE)?.track
                if (existingTrack === track) {
                    published = true
                    updateNotification("Layar sedang dibagikan ke Parent.")
                    return@withLock
                }
                if (existingTrack != null) {
                    activeRoom.localParticipant.unpublishTrack(existingTrack, stopOnUnpublish = false)
                }
                published = false

                repeat(6) { attempt ->
                    if (!screenRequested) {
                        val staleTrack = activeRoom.localParticipant
                            .getTrackPublication(Track.Source.SCREEN_SHARE)?.track
                        if (staleTrack != null) {
                            activeRoom.localParticipant.unpublishTrack(staleTrack, stopOnUnpublish = false)
                        }
                        published = false
                        updateNotification("Pencerminan siap. Layar tidak sedang dikirim.")
                        return@withLock
                    }
                    if (room !== activeRoom || screenTrack !== track) return@withLock
                    if (activeRoom.state != Room.State.CONNECTED) {
                        updateNotification("Menunggu koneksi pulih untuk mengirim layar…")
                        return@withLock
                    }
                    try {
                        if (activeRoom.localParticipant.publishVideoTrack(track)) {
                            published = true
                            if (!screenRequested) {
                                activeRoom.localParticipant.unpublishTrack(track, stopOnUnpublish = false)
                                published = false
                                updateNotification("Pencerminan siap. Layar tidak sedang dikirim.")
                            } else {
                                updateNotification("Layar sedang dibagikan ke Parent.")
                            }
                            return@withLock
                        }
                        updateNotification("Pengiriman layar belum berhasil. Mencoba lagi (${attempt + 1}/6)…")
                    } catch (error: Throwable) {
                        if (error is CancellationException) throw error
                        updateNotification("Koneksi belum siap. Mencoba kirim layar lagi (${attempt + 1}/6)…")
                    }
                    delay(2000)
                }
                if (screenRequested && !published) {
                    updateNotification("Layar belum terkirim. Koneksi masih dipulihkan; izin layar tidak diminta ulang.")
                }
            }
        }
    }

    private fun unpublishScreen() {
        screenRequested = false
        setScreenAudioEnabled(false)
        scope.launch {
            publicationMutex.withLock {
                // A newer screen_on may have arrived while this close was waiting.
                if (screenRequested) return@withLock
                val activeRoom = room ?: return@withLock
                val currentTrack = activeRoom.localParticipant
                    .getTrackPublication(Track.Source.SCREEN_SHARE)?.track
                if (currentTrack != null) {
                    try {
                        activeRoom.localParticipant.unpublishTrack(currentTrack, stopOnUnpublish = false)
                    } catch (_: Throwable) {
                        updateNotification("Layar belum dapat dihentikan dengan sempurna.")
                        return@withLock
                    }
                }
                published = false
                updateNotification("Pencerminan siap. Layar tidak sedang dikirim.")
            }
        }
    }

    private fun startVisibleForeground(message: String) {
        val notification = notificationBuilder()
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .setContentTitle("nmaX: Pencerminan Layar")
            .setContentText(message)
            .setContentIntent(openAppPendingIntent())
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Matikan", stopPendingIntent())
            .setOngoing(true).setCategory(Notification.CATEGORY_SERVICE).build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val foregroundTypes = if (Build.VERSION.SDK_INT >= 30) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION or
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            } else {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            }
            startForeground(NOTIFICATION_ID, notification, foregroundTypes)
        } else startForeground(NOTIFICATION_ID, notification)
    }

    private fun updateNotification(message: String) {
        val notification = notificationBuilder()
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .setContentTitle("nmaX: Pencerminan Layar")
            .setContentText(message)
            .setContentIntent(openAppPendingIntent())
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Matikan", stopPendingIntent())
            .setOngoing(true).setCategory(Notification.CATEGORY_SERVICE).build()
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification)
    }

    private fun stopPendingIntent() = PendingIntent.getService(
        this, STOP_REQUEST_CODE, Intent(this, ScreenMirrorService::class.java).setAction(ACTION_STOP),
        PendingIntent.FLAG_UPDATE_CURRENT or immutableFlag()
    )

    private fun openAppPendingIntent() = PendingIntent.getActivity(
        this, 0, Intent(this, MainActivity::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or immutableFlag()
    )

    private fun notificationBuilder(): Notification.Builder =
        if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, CHANNEL_ID) else Notification.Builder(this)

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel(CHANNEL_ID, "Pencerminan Layar", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Menampilkan status sesi pencerminan layar nmaX."
                setShowBadge(false)
            }
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun immutableFlag() = if (Build.VERSION.SDK_INT >= 23) PendingIntent.FLAG_IMMUTABLE else 0

    override fun onDestroy() {
        if (instance === this) instance = null
        projectionCaptureReady = false
        commandListener?.remove()
        commandListener = null
        roomEventJob?.cancel()
        roomEventJob = null
        dataChannelJob?.cancel()
        dataChannelJob = null
        lastReportedScreenState = null
        screenRequested = false
        screenStateReceiver?.let { receiver -> try { unregisterReceiver(receiver) } catch (_: Throwable) {} }
        screenStateReceiver = null
        startJob?.cancel()
        val activeRoom = room
        val track = screenTrack
        if (track != null) {
            try { if (published) activeRoom?.localParticipant?.unpublishTrack(track, stopOnUnpublish = false) } catch (_: Throwable) {}
            try { track.stopCapture() } catch (_: Throwable) {}
            try { track.dispose() } catch (_: Throwable) {}
        }
        screenAudioCapturer?.releaseAudioResources()
        screenAudioCapturer = null
        screenTrack = null
        published = false
        activeRoom?.disconnect()
        activeRoom?.release()
        room = null
        NmaxPreferences.get(this@ScreenMirrorService).edit().putBoolean("screen_mirror_ready", false).apply()
        scope.cancel()
        stopForeground(true)
        super.onDestroy()
    }

    override fun onBind(intent: Intent): IBinder? = null

    companion object {
        private const val SCREEN_CONTROL_TOPIC = "promagh-screen-control"
        @Volatile private var instance: ScreenMirrorService? = null

        /**
         * Returns true only when this process still owns a live MediaProjection
         * capture and its LiveKit room can recover without a new consent token.
         */
        fun tryReuseActiveSessionForParentRequest(): Boolean =
            instance?.tryReuseActiveProjectionForParentRequest() ?: false

        const val ACTION_START = "com.nmax.child.START_SCREEN_MIRROR"
        const val ACTION_STOP = "com.nmax.child.STOP_SCREEN_MIRROR"
        const val EXTRA_RESULT_CODE = "screen_mirror_result_code"
        const val EXTRA_RESULT_DATA = "screen_mirror_result_data"
        private const val CHANNEL_ID = "nmax_screen_mirror"
        private const val NOTIFICATION_ID = 7510
        private const val STOP_REQUEST_CODE = 7511
    }
}
