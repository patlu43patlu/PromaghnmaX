package com.nmax.child

import android.app.AlarmManager
import android.app.ActivityManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.app.usage.UsageStatsManager
import android.app.AppOpsManager
import android.content.Context
import android.content.ContentResolver
import android.content.ContentValues
import android.content.ClipData
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Size
import android.content.ContentUris
import android.graphics.Canvas
import android.util.Base64
import android.util.Log
import java.io.ByteArrayOutputStream
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.location.LocationManager
import android.os.BatteryManager
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.provider.Settings
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import android.os.SystemClock
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.telephony.TelephonyManager
import android.webkit.MimeTypeMap
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import io.livekit.android.LiveKit
import io.livekit.android.events.RoomEvent
import io.livekit.android.events.collect
import io.livekit.android.room.datastream.StreamBytesOptions
import io.livekit.android.room.Room
import io.livekit.android.room.datastream.incoming.ByteStreamReceiver
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.flow.collect
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

class DeviceStatusService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private val maxInstalledAppIconPayloadChars = 420 * 1024
    private val statusScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var statusSyncJob: Job? = null
    private var installedAppsCache: List<Map<String, Any>>? = null
    private var installedAppsSourceSignature: String? = null
    private val recentAppIconCache = mutableMapOf<String, Pair<Long, String>>()
    private val installedAppIconCache = mutableMapOf<String, Pair<Long, String>>()
    private var remoteScreenListener: ListenerRegistration? = null
    private var hasInitialRemoteScreenSnapshot = false
    private var lastRemoteScreenCommandAt = 0L
    private var remoteCameraListener: ListenerRegistration? = null
    private var hasInitialRemoteCameraSnapshot = false
    private var lastRemoteCameraCommandAt = 0L
    private var remoteMediaListener: ListenerRegistration? = null
    private var hasInitialRemoteMediaSnapshot = false
    private var lastRemoteMediaCommandAt = 0L
    private var appBlockListener: ListenerRegistration? = null
    // Fallback enforcement path for a Child that has not turned on the
    // Accessibility service; see AppBlockOverlayMonitor for details.
    private val appBlockOverlayMonitor by lazy { AppBlockOverlayMonitor(this) }
    private val remoteMediaScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var remoteMediaRoom: Room? = null
    private var remoteGalleryEventJob: Job? = null
    private val remoteGalleryThumbnailMutex = Mutex()
    private var remoteMediaConnectJob: Job? = null
    private var lastRemoteMediaStatusError: String? = null
    private val tick = object : Runnable {
        override fun run() {
            sendStatus()
            handler.postDelayed(this, 30_000L)
        }
    }

    // Temporary received media is retained for five hours, independent of
    // whether an OEM gallery/video player reports its activity result correctly.
    private val remoteMediaCleanupTick = object : Runnable {
        override fun run() {
            cleanupExpiredRemoteMediaFiles()
            handler.postDelayed(this, REMOTE_MEDIA_CLEANUP_INTERVAL_MS)
        }
    }

    override fun onCreate() {
        super.onCreate()
        recordDiag("service_created")
        createNotificationChannel()
        startAsForeground()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        recordDiag("service_start_command")
        handler.removeCallbacks(tick)
        handler.post(tick)
        handler.removeCallbacks(remoteMediaCleanupTick)
        cleanupExpiredRemoteMediaFiles()
        handler.postDelayed(remoteMediaCleanupTick, REMOTE_MEDIA_CLEANUP_INTERVAL_MS)
        // Keep a one-shot recovery alarm armed even if MIUI kills the process
        // without delivering onTaskRemoved(). The receiver re-arms it on restart.
        scheduleServiceRecovery(WATCHDOG_INTERVAL_MS)
        listenForRemoteScreenRequests()
        listenForRemoteCameraRequests()
        listenForRemoteMediaRequests()
        listenForAppBlockRules()
        appBlockOverlayMonitor.start()
        return START_STICKY
    }

    private fun startAsForeground() {
        val openApp = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or
                (if (Build.VERSION.SDK_INT >= 23) PendingIntent.FLAG_IMMUTABLE else 0)
        )
        val builder = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, CHANNEL_ID)
            else Notification.Builder(this)
        val notification = builder
            .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
            .setContentTitle(if (isRemoteStandbyEnabled()) "nmaX: kontrol jarak jauh siaga" else "nmaX aktif")
            .setContentText(
                if (isRemoteStandbyEnabled()) "Mode siaga aktif. Parent dapat meminta sesi Remote Camera."
                else "Menjaga koneksi dan memperbarui status perangkat."
            )
            .setContentIntent(openApp)
            .setOngoing(true)
            .setCategory(Notification.CATEGORY_SERVICE)
            .build()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel(CHANNEL_ID, "Layanan nmaX", NotificationManager.IMPORTANCE_LOW)
            channel.description = "Menjaga status perangkat Child tetap diperbarui."
            channel.setShowBadge(false)
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun updateNotification(message: String) {
        val openApp = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or
                (if (Build.VERSION.SDK_INT >= 23) PendingIntent.FLAG_IMMUTABLE else 0)
        )
        val builder = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, CHANNEL_ID)
            else Notification.Builder(this)
        val notification = builder
            .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
            .setContentTitle(if (isRemoteStandbyEnabled()) "nmaX: kontrol jarak jauh siaga" else "nmaX aktif")
            .setContentText(message)
            .setContentIntent(openApp)
            .setOngoing(true)
            .setCategory(Notification.CATEGORY_SERVICE)
            .build()
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification)
    }

    /**
     * Receive Parent's screen-mirror request independently of Accessibility.
     * The request launches the transparent consent Activity directly. Android's
     * own MediaProjection dialog still requires the child to approve it.
     */
    private fun listenForRemoteScreenRequests() {
        val code = NmaxPreferences.get(this).getString("paired_code", null)
            ?.takeIf { it.isNotBlank() } ?: return
        remoteScreenListener?.remove()
        remoteScreenListener = FirebaseFirestore.getInstance()
            .collection("pairingCodes").document(code)
            .addSnapshotListener { snapshot, error ->
                if (error != null || snapshot == null || !snapshot.exists()) return@addSnapshotListener
                val command = snapshot.getString("remoteScreenCommand") ?: return@addSnapshotListener
                val timestamp = snapshot.getTimestamp("remoteScreenCommandAt") ?: return@addSnapshotListener
                val commandAt = timestamp.seconds * 1_000_000_000L + timestamp.nanoseconds
                if (!hasInitialRemoteScreenSnapshot) {
                    hasInitialRemoteScreenSnapshot = true
                    lastRemoteScreenCommandAt = commandAt
                    val ageMs = System.currentTimeMillis() - timestamp.toDate().time
                    if (command == "screen_on" && ageMs in 0..REMOTE_SCREEN_REQUEST_MAX_AGE_MS) {
                        // Same-update audio_on marks Agora; a later LiveKit audio toggle has a different timestamp.
                        // Same-update audio_on marks Agora; a later LiveKit audio toggle has a different timestamp.
                    val audioAt = snapshot.getTimestamp("remoteScreenAudioCommandAt")
                        val isAgora = snapshot.getString("remoteScreenAudioCommand") == "audio_on" &&
                            audioAt != null && audioAt == timestamp
                        showRemoteScreenRequestNotification(timestamp.toDate().time, isAgora)
                    }
                    return@addSnapshotListener
                }
                if (commandAt <= lastRemoteScreenCommandAt) return@addSnapshotListener
                lastRemoteScreenCommandAt = commandAt
                if (command == "screen_on") {
                    val audioAt = snapshot.getTimestamp("remoteScreenAudioCommandAt")
                    val isAgora = snapshot.getString("remoteScreenAudioCommand") == "audio_on" &&
                        audioAt != null && audioAt == timestamp
                    showRemoteScreenRequestNotification(timestamp.toDate().time, isAgora)
                }
            }
    }


    /**
     * Keep a lightweight listener alive after reboot. A camera request is
     * handed to a short-lived transparent Activity so the camera foreground
     * service is created while nmaX is visibly in the foreground, satisfying
     * Android's while-in-use camera permission rules.
     */
    private fun listenForRemoteCameraRequests() {
        val code = NmaxPreferences.get(this).getString("paired_code", null)
            ?.takeIf { it.isNotBlank() } ?: return
        remoteCameraListener?.remove()
        remoteCameraListener = FirebaseFirestore.getInstance()
            .collection("pairingCodes").document(code)
            .addSnapshotListener { snapshot, error ->
                if (error != null || snapshot == null || !snapshot.exists()) return@addSnapshotListener
                val command = snapshot.getString("remoteCameraCommand") ?: return@addSnapshotListener
                val timestamp = snapshot.getTimestamp("remoteCameraCommandAt") ?: return@addSnapshotListener
                val commandAt = timestamp.seconds * 1_000_000_000L + timestamp.nanoseconds
                if (!hasInitialRemoteCameraSnapshot) {
                    hasInitialRemoteCameraSnapshot = true
                    lastRemoteCameraCommandAt = commandAt
                    val ageMs = System.currentTimeMillis() - timestamp.toDate().time
                    val sessionId = snapshot.getString("remoteCameraSessionId").orEmpty()
                    if (command == "start" && ageMs in 0..REMOTE_CAMERA_REQUEST_MAX_AGE_MS) {
                        when {
                            RemoteCameraSessionId.isLiveKit(sessionId) ->
                                showRemoteCameraActivation(
                                    snapshot.getLong("remoteCameraServerSlot")?.toInt() ?: 0,
                                    sessionId
                                )
                            RemoteCameraSessionId.isAgora(sessionId) ->
                                showAgoraLiveCameraActivation(sessionId)
                        }
                    }
                    return@addSnapshotListener
                }
                if (commandAt <= lastRemoteCameraCommandAt) return@addSnapshotListener
                lastRemoteCameraCommandAt = commandAt
                val sessionId = snapshot.getString("remoteCameraSessionId").orEmpty()
                if (command == "start") {
                    when {
                        RemoteCameraSessionId.isLiveKit(sessionId) ->
                            showRemoteCameraActivation(
                                snapshot.getLong("remoteCameraServerSlot")?.toInt() ?: 0,
                                sessionId
                            )
                        RemoteCameraSessionId.isAgora(sessionId) ->
                            showAgoraLiveCameraActivation(sessionId)
                    }
                }
            }
    }

    private fun listenForRemoteMediaRequests() {
        val code = NmaxPreferences.get(this).getString("paired_code", null)
            ?.takeIf { it.isNotBlank() } ?: return
        remoteMediaListener?.remove()
        remoteMediaListener = FirebaseFirestore.getInstance()
            .collection("pairingCodes").document(code)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    val firestoreError = error as? FirebaseFirestoreException
                    recordRemoteMediaDiagnostic(
                        "NMAX_REMOTE_MEDIA_FIRESTORE_LISTENER_ERROR",
                        "code=${firestoreError?.code ?: error.javaClass.simpleName}; message=${error.localizedMessage ?: "tanpa detail"}"
                    )
                    Log.e("nmaX-RemoteMedia", "Listener perintah Remote Media gagal membaca Firestore", error)
                    return@addSnapshotListener
                }
                if (snapshot == null || !snapshot.exists()) {
                    recordRemoteMediaDiagnostic(
                        "NMAX_REMOTE_MEDIA_FIRESTORE_SNAPSHOT_EMPTY",
                        "snapshotNull=${snapshot == null}; exists=${snapshot?.exists()}"
                    )
                    return@addSnapshotListener
                }
                val command = snapshot.getString("remoteMediaCommand") ?: return@addSnapshotListener
                val timestamp = snapshot.getTimestamp("remoteMediaCommandAt") ?: return@addSnapshotListener
                val commandAt = timestamp.seconds * 1_000_000_000L + timestamp.nanoseconds
                val prefs = NmaxPreferences.get(this)
                if (!hasInitialRemoteMediaSnapshot) {
                    hasInitialRemoteMediaSnapshot = true
                    val storedAt = prefs.getLong("remote_media_last_command_at", 0L)
                    // Migrate the previous millisecond-based preference without
                    // losing compatibility with devices already running older builds.
                    val savedAt = if (storedAt in 1L..9_999_999_999_999L) storedAt * 1_000_000L else storedAt
                    lastRemoteMediaCommandAt = maxOf(savedAt, commandAt)
                    if (commandAt > savedAt &&
                        System.currentTimeMillis() - timestamp.toDate().time <= REMOTE_MEDIA_REQUEST_MAX_AGE_MS) {
                        prefs.edit().putLong("remote_media_last_command_at", commandAt).apply()
                        handleRemoteMediaCommand(code, snapshot)
                    }
                    return@addSnapshotListener
                }
                if (commandAt <= lastRemoteMediaCommandAt) return@addSnapshotListener
                lastRemoteMediaCommandAt = commandAt
                prefs.edit().putLong("remote_media_last_command_at", commandAt).apply()
                handleRemoteMediaCommand(code, snapshot)
            }
    }

    /**
     * Keeps the local app-block cache (AppBlockPreferences) current so both
     * enforcement paths act on the same rules even if only one of them
     * (Accessibility or this overlay fallback) is actually running.
     */
    private fun listenForAppBlockRules() {
        val code = NmaxPreferences.get(this).getString("paired_code", null)
            ?.takeIf { it.isNotBlank() } ?: return
        appBlockListener?.remove()
        appBlockListener = FirebaseFirestore.getInstance()
            .collection("pairingCodes").document(code)
            .addSnapshotListener { snapshot, error ->
                if (error != null || snapshot == null || !snapshot.exists()) return@addSnapshotListener
                val apps = (snapshot.get("blockedApps") as? List<*>)
                    ?.filterIsInstance<String>()?.toSet().orEmpty()
                AppBlockPreferences.applySnapshot(
                    this,
                    enabled = snapshot.getBoolean("appBlockEnabled") == true,
                    apps = apps
                )
            }
    }

    private fun handleRemoteMediaCommand(code: String, snapshot: com.google.firebase.firestore.DocumentSnapshot) {
        when (snapshot.getString("remoteMediaCommand")) {
            "connect" -> snapshot.getTimestamp("remoteMediaCommandAt")?.let { commandAt ->
                connectRemoteMediaRoom(code, commandAt)
            }
            "disconnect", "cancel" -> disconnectRemoteMediaRoom()
        }
    }

    private fun connectRemoteMediaRoom(code: String, commandAt: com.google.firebase.Timestamp) {
        if (remoteMediaRoom != null) {
            remoteMediaScope.launch {
                val statusSaved = updateRemoteMediaConnectionStatus(
                    code, commandAt, "connected", "Jalur Remote Media nmaX siap menerima file."
                )
                if (statusSaved) {
                    updateNotification("Remote Media siap menerima file dari Promagh.")
                } else {
                    val reason = lastRemoteMediaStatusError ?: "penyebab tidak diketahui"
                    updateNotification("Remote Media tersambung; status Firestore gagal: $reason")
                }
            }
            return
        }
        remoteMediaConnectJob?.cancel()
        remoteMediaConnectJob = remoteMediaScope.launch {
            var candidate: Room? = null
            try {
                // Do not publish a "connecting" status: Firestore Rules only allow
                // terminal/ready Remote Media statuses. Retry transient token/LiveKit
                // connection failures here so the first parent request is not lost.
                val user = FirebaseAuth.getInstance().currentUser
                    ?: throw IllegalStateException("Akun nmaX belum siap.")
                var connected = false
                var lastConnectionError: Throwable? = null
                for (attempt in 1..3) {
                    var liveKitConnectStarted = false
                    try {
                        val idToken = user.getIdToken(false).await().token
                            ?: throw IllegalStateException("Token autentikasi nmaX tidak tersedia.")
                        val session = withContext(Dispatchers.IO) {
                            val connection = (URL(BuildConfig.REMOTE_TOKEN_ENDPOINT).openConnection() as HttpURLConnection).apply {
                                requestMethod = "POST"
                                connectTimeout = 15_000
                                readTimeout = 15_000
                                doOutput = true
                                setRequestProperty("Authorization", "Bearer $idToken")
                                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                            }
                            try {
                                val body = JSONObject()
                                    .put("pairingCode", code)
                                    .put("role", "child")
                                    .put("feature", "media")
                                    .toString()
                                connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                                val status = connection.responseCode
                                val stream = if (status in 200..299) connection.inputStream else connection.errorStream
                                val responseText = stream?.use { it.readBytes().toString(Charsets.UTF_8) }.orEmpty()
                                val response = try { JSONObject(responseText) } catch (_: Exception) { JSONObject() }
                                if (status !in 200..299) {
                                    val message = "Worker menolak koneksi Remote Media ($status): ${response.optString("error", "token_request_failed")}"
                                    if (status == 429 || status in 500..599) throw java.io.IOException(message)
                                    throw IllegalStateException(message)
                                }
                                val serverUrl = response.optString("serverUrl")
                                val token = response.optString("participantToken")
                                if (serverUrl.isBlank() || token.isBlank()) {
                                    throw IllegalStateException("Token Remote Media dari Worker tidak lengkap.")
                                }
                                Pair(serverUrl, token)
                            } finally {
                                connection.disconnect()
                            }
                        }

                        val mediaRoom = LiveKit.create(applicationContext)
                        candidate = mediaRoom
                        mediaRoom.registerByteStreamHandler("promagh-remote-media") { reader, _ ->
                            remoteMediaScope.launch(Dispatchers.IO) {
                                receiveRemoteMediaStream(code, reader)
                            }
                        }
                        liveKitConnectStarted = true
                        withTimeout(25_000L) {
                            mediaRoom.connect(session.first, session.second)
                        }
                        remoteMediaRoom = mediaRoom
                        candidate = null
                        recordRemoteMediaDiagnostic("NMAX_ROOM_CONNECTED", "pairingCode=${code.takeLast(4)}; room=${mediaRoom.hashCode()}")
                        remoteGalleryEventJob?.cancel()
                        remoteGalleryEventJob = remoteMediaScope.launch {
                            mediaRoom.events.collect { event ->
                                if (event is RoomEvent.DataReceived) {
                                    val topic = event.topic ?: "<null>"
                                    recordRemoteMediaDiagnostic(
                                        "NMAX_GALLERY_LIVEKIT_DATA_RECEIVED",
                                        "topic=$topic; bytes=${event.data.size}; eventRoom=${event.room.hashCode()}; activeRoom=${remoteMediaRoom?.hashCode()}"
                                    )
                                    if (event.topic == "promagh-gallery-control") {
                                        val request = try {
                                            JSONObject(event.data.toString(Charsets.UTF_8))
                                        } catch (error: Exception) {
                                            recordRemoteMediaDiagnostic(
                                                "NMAX_GALLERY_CONTROL_INVALID_JSON",
                                                "bytes=${event.data.size}; type=${error.javaClass.simpleName}; message=${error.localizedMessage}"
                                            )
                                            return@collect
                                        }
                                        val action=request.optString("action")
                                        recordRemoteMediaDiagnostic(
                                            "NMAX_GALLERY_CONTROL_DECODED",
                                            "action=$action; kind=${request.optString("kind")}; requestId=${request.optString("requestId")}; bytes=${event.data.size}"
                                        )
                                        when (action) {
                                            "list" -> remoteMediaScope.launch(Dispatchers.IO) { sendRemoteGalleryPage(code, request) }
                                            "thumbs" -> remoteMediaScope.launch(Dispatchers.IO) { sendRemoteGalleryThumbnails(request) }
                                            "download" -> remoteMediaScope.launch(Dispatchers.IO) { sendRemoteGalleryFile(code, request) }
                                            else -> recordRemoteMediaDiagnostic(
                                                "NMAX_GALLERY_CONTROL_UNKNOWN_ACTION",
                                                "action=$action; bytes=${event.data.size}"
                                            )
                                        }
                                    } else {
                                        recordRemoteMediaDiagnostic(
                                            "NMAX_GALLERY_LIVEKIT_DATA_IGNORED_TOPIC",
                                            "topic=$topic; bytes=${event.data.size}"
                                        )
                                    }
                                }
                            }
                        }
                        val statusSaved = updateRemoteMediaConnectionStatus(
                            code, commandAt, "connected", "Jalur Remote Media nmaX siap menerima file."
                        )
                        if (!statusSaved) {
                            val reason = lastRemoteMediaStatusError ?: "penyebab tidak diketahui"
                            Log.e("nmaX-RemoteMedia", "LiveKit tersambung, tetapi status siap belum tersimpan: $reason")
                            // Keep the established room alive. Parent may still be waiting for
                            // the Firestore acknowledgement and can cancel the session itself.
                            updateNotification("LiveKit tersambung; status Firestore gagal: $reason")
                            return@launch
                        }
                        updateNotification("Remote Media siap menerima file dari Promagh.")
                        connected = true
                        break
                    } catch (attemptError: Throwable) {
                        try { candidate?.disconnect() } catch (_: Exception) { }
                        try { candidate?.release() } catch (_: Exception) { }
                        candidate = null
                        if (attemptError is kotlinx.coroutines.CancellationException) throw attemptError
                        lastConnectionError = attemptError
                        val retryable = attemptError is java.io.IOException || liveKitConnectStarted
                        if (!retryable || attempt == 3) throw attemptError
                        delay(900L * attempt)
                    }
                }
                if (!connected) throw (lastConnectionError
                    ?: IllegalStateException("Koneksi Remote Media nmaX gagal setelah beberapa percobaan."))
            } catch (error: Throwable) {
                try { candidate?.disconnect() } catch (_: Exception) { }
                try { candidate?.release() } catch (_: Exception) { }
                if (remoteMediaRoom === candidate) remoteMediaRoom = null
                if (error is kotlinx.coroutines.CancellationException) throw error
                updateRemoteMediaConnectionStatus(
                    code, commandAt, "error",
                    "Koneksi Remote Media gagal: ${error.localizedMessage ?: "periksa internet"}"
                )
                updateNotification("Koneksi Remote Media gagal.")
            }
        }
    }

    private fun disconnectRemoteMediaRoom() {
        recordRemoteMediaDiagnostic("NMAX_ROOM_DISCONNECT_REQUEST", "roomActive=${remoteMediaRoom != null}")
        remoteMediaConnectJob?.cancel()
        remoteMediaConnectJob = null
        remoteGalleryEventJob?.cancel()
        remoteGalleryEventJob = null
        val room = remoteMediaRoom
        remoteMediaRoom = null
        try { room?.disconnect() } catch (_: Exception) { }
        try { room?.release() } catch (_: Exception) { }
    }


    private fun encodeRemoteGalleryThumbnail(source: Bitmap): String {
        var bitmap = source
        try {
            while (true) {
                val output = ByteArrayOutputStream()
                // Use a 224px thumbnail source and allow up to 100KB to preserve visible detail.
                bitmap.compress(Bitmap.CompressFormat.JPEG, 76, output)
                val bytes = output.toByteArray()
                if (bytes.size <= 100 * 1024 || bitmap.width <= 32 || bitmap.height <= 32) {
                    return Base64.encodeToString(bytes, Base64.NO_WRAP)
                }
                val nextWidth = (bitmap.width / 2).coerceAtLeast(32)
                val nextHeight = (bitmap.height / 2).coerceAtLeast(32)
                val smaller = Bitmap.createScaledBitmap(bitmap, nextWidth, nextHeight, true)
                if (bitmap !== source) bitmap.recycle()
                bitmap = smaller
            }
        } finally {
            if (!source.isRecycled) source.recycle()
            if (bitmap !== source && !bitmap.isRecycled) bitmap.recycle()
        }
    }

    private suspend fun publishRemoteGalleryResponse(room:Room,payload:ByteArray,action:String,requestId:String){
        recordRemoteMediaDiagnostic("NMAX_GALLERY_RESPONSE_STREAM_START", "action=$action; requestId=$requestId; bytes=${payload.size}")
        room.localParticipant.sendBytes(payload,StreamBytesOptions(topic="promagh-gallery-control-response")).getOrThrow()
        recordRemoteMediaDiagnostic("NMAX_GALLERY_RESPONSE_STREAM_SUCCESS", "action=$action; requestId=$requestId; bytes=${payload.size}")
    }

    private suspend fun publishRemoteGalleryError(room:Room,kind:String,requestId:String,message:String){
        val payload=JSONObject().put("action","list_error").put("kind",kind).put("requestId",requestId)
            .put("message",message.take(220)).toString().toByteArray(Charsets.UTF_8)
        publishRemoteGalleryResponse(room,payload,"list_error",requestId)
    }

    private suspend fun sendRemoteGalleryPage(code:String,request:JSONObject){
        val room=remoteMediaRoom?:run{
            recordRemoteMediaDiagnostic("NMAX_GALLERY_LIST_ABORT_NO_ROOM", "requestId=${request.optString("requestId")}")
            return
        }
        updateNotification("Promagh sedang melihat galeri nmaX.")
        val kind=request.optString("kind").takeIf{it=="video"}?:"image";val requestId=request.optString("requestId");if(requestId.isBlank()){
            recordRemoteMediaDiagnostic("NMAX_GALLERY_LIST_ABORT_NO_REQUEST_ID", "kind=$kind");return
        }
        val offset=request.optInt("offset",0).coerceAtLeast(0);val limit=request.optInt("limit",20).coerceIn(1,20)
        val sort=request.optString("sort","newest").takeIf{it=="oldest"}?:"newest"
        recordRemoteMediaDiagnostic("NMAX_GALLERY_LIST_QUERY_START", "kind=$kind; requestId=$requestId; offset=$offset; limit=$limit; sort=$sort")
        val collection=if(kind=="video")MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val projection=arrayOf(MediaStore.MediaColumns._ID,MediaStore.MediaColumns.DISPLAY_NAME,MediaStore.MediaColumns.MIME_TYPE,
            MediaStore.MediaColumns.SIZE,MediaStore.MediaColumns.DATE_ADDED,MediaStore.MediaColumns.DATE_MODIFIED)
        val items=org.json.JSONArray();var hasMore=false
        try{
            // Read metadata first, then sort locally. This guarantees the requested
            // order even when an OEM MediaStore provider ignores query sort arguments.
            val cursor = contentResolver.query(collection, projection, null, null, null)
                ?: throw IllegalStateException("MediaStore tidak dapat membuka daftar media. Periksa izin foto dan video nmaX.")
            val allItems = ArrayList<JSONObject>()
            cursor.use {
                while (it.moveToNext()) {
                    val id=it.getLong(it.getColumnIndexOrThrow(MediaStore.MediaColumns._ID))
                    val name=it.getString(it.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)).orEmpty()
                    val mime=it.getString(it.getColumnIndexOrThrow(MediaStore.MediaColumns.MIME_TYPE))?:if(kind=="video")"video/*" else "image/*"
                    val size=it.getLong(it.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE))
                    val date=it.getLong(it.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_ADDED))
                    val modified=it.getLong(it.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_MODIFIED))
                    allItems.add(JSONObject().put("id",id.toString()).put("name",name.take(120)).put("mime",mime.take(80))
                        .put("size",size).put("date",date).put("modified",modified).put("thumb",""))
                }
            }
            val orderedItems = if (sort == "oldest") {
                allItems.sortedWith(compareBy<JSONObject> { it.optLong("date") }
                    .thenBy { it.optString("id").toLongOrNull() ?: 0L })
            } else {
                allItems.sortedWith(compareByDescending<JSONObject> { it.optLong("date") }
                    .thenByDescending { it.optString("id").toLongOrNull() ?: 0L })
            }
            val pageEnd = (offset + limit).coerceAtMost(orderedItems.size)
            for (index in offset.coerceAtMost(orderedItems.size) until pageEnd) {
                items.put(orderedItems[index])
            }
            hasMore = orderedItems.size > pageEnd
            val payload=JSONObject().put("action","list_result").put("kind",kind).put("requestId",requestId).put("items",items)
                .put("nextOffset",offset+items.length()).put("totalCount",orderedItems.size)
                .put("hasMore",hasMore).toString().toByteArray(Charsets.UTF_8)
            recordRemoteMediaDiagnostic("NMAX_GALLERY_LIST_QUERY_DONE", "kind=$kind; requestId=$requestId; items=${items.length()}; totalCount=${orderedItems.size}; hasMore=$hasMore; nextOffset=${offset+items.length()}; payloadBytes=${payload.size}")
            if(payload.size>48_000)throw IllegalStateException("Data galeri terlalu besar untuk dikirim. Coba muat ulang.")
            recordRemoteMediaDiagnostic("NMAX_GALLERY_LIST_STREAM_START", "kind=$kind; requestId=$requestId; items=${items.length()}; payloadBytes=${payload.size}; roomActive=${remoteMediaRoom===room}; senderIdentity=${room.localParticipant.identity}")
            publishRemoteGalleryResponse(room,payload,"list_result",requestId)
            recordRemoteMediaDiagnostic("NMAX_GALLERY_LIST_STREAM_SENT", "kind=$kind; requestId=$requestId; items=${items.length()}; payloadBytes=${payload.size}")
        }catch(error:Exception){
            val message="Galeri nmaX gagal dimuat: ${error.localizedMessage ?: "periksa izin dan penyimpanan media"}"
            recordRemoteMediaDiagnostic("NMAX_GALLERY_LIST_FAILED", "kind=$kind; requestId=$requestId; type=${error.javaClass.simpleName}; message=${error.localizedMessage}")
            updateRemoteMediaStatus(code,"error",message)
            try{
                publishRemoteGalleryError(room,kind,requestId,message)
                recordRemoteMediaDiagnostic("NMAX_GALLERY_ERROR_PUBLISHED", "kind=$kind; requestId=$requestId")
            }catch(sendError:Exception){
                recordRemoteMediaDiagnostic("NMAX_GALLERY_ERROR_PUBLISH_FAILED", "kind=$kind; requestId=$requestId; type=${sendError.javaClass.simpleName}; message=${sendError.localizedMessage}")
                Log.e("nmaX-Gallery","Gagal mengirim respons galeri ke Promagh",sendError)
            }
        }
    }
    private suspend fun sendRemoteGalleryThumbnails(request:JSONObject){
        remoteGalleryThumbnailMutex.lock()
        try{
            val room=remoteMediaRoom?:run{recordRemoteMediaDiagnostic("NMAX_GALLERY_THUMB_ABORT_NO_ROOM", "requestId=${request.optString("requestId")}");return}
            val kind=request.optString("kind").takeIf{it=="video"}?:"image"
            val requestId=request.optString("requestId")
            val requested=request.optJSONArray("items")?:run{recordRemoteMediaDiagnostic("NMAX_GALLERY_THUMB_ABORT_NO_ITEMS", "kind=$kind; requestId=$requestId");return}
            if(requestId.isBlank()){recordRemoteMediaDiagnostic("NMAX_GALLERY_THUMB_ABORT_NO_REQUEST_ID", "kind=$kind; items=${requested.length()}");return}
            recordRemoteMediaDiagnostic("NMAX_GALLERY_THUMB_BATCH_START", "kind=$kind; requestId=$requestId; items=${requested.length()}; roomActive=${remoteMediaRoom===room}")
            val collection=if(kind=="video")MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            for(index in 0 until requested.length()){
                val entry=requested.optJSONObject(index)?:continue;val id=entry.optString("id").toLongOrNull()?:continue
                val expectedModified=entry.optLong("modified",-1L)
                try{
                    recordRemoteMediaDiagnostic("NMAX_GALLERY_THUMB_START", "kind=$kind; requestId=$requestId; id=$id; index=${index+1}/${requested.length()}")
                    val uri=ContentUris.withAppendedId(collection,id)
                    val currentModified=contentResolver.query(uri,arrayOf(MediaStore.MediaColumns.DATE_MODIFIED),null,null,null)?.use{cur->
                        if(cur.moveToFirst())cur.getLong(cur.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_MODIFIED))else null
                    }?:continue
                    if(expectedModified>=0L&&currentModified!=expectedModified)continue
                    val bitmap=if(Build.VERSION.SDK_INT>=29)contentResolver.loadThumbnail(uri,Size(224,224),null)
                        else contentResolver.openInputStream(uri)?.use{input->BitmapFactory.decodeStream(input,null,BitmapFactory.Options().apply{inSampleSize=4})}
                    val thumb=if(bitmap==null)"" else encodeRemoteGalleryThumbnail(bitmap)
                    if(thumb.isNotBlank()){
                        val payload=JSONObject().put("action","thumb_update").put("kind",kind).put("requestId",requestId)
                            .put("id",id.toString()).put("modified",currentModified).put("thumb",thumb).toString().toByteArray(Charsets.UTF_8)
                        recordRemoteMediaDiagnostic("NMAX_GALLERY_THUMB_STREAM_START", "requestId=$requestId; id=$id; bytes=${payload.size}")
                        publishRemoteGalleryResponse(room,payload,"thumb_update",requestId)
                        recordRemoteMediaDiagnostic("NMAX_GALLERY_THUMB_STREAM_SENT", "requestId=$requestId; id=$id; bytes=${payload.size}")
                    } else {
                        recordRemoteMediaDiagnostic("NMAX_GALLERY_THUMB_EMPTY", "requestId=$requestId; id=$id; modified=$currentModified")
                    }
                }catch(error:Exception){
                    recordRemoteMediaDiagnostic("NMAX_GALLERY_THUMB_FAILED", "requestId=$requestId; id=$id; type=${error.javaClass.simpleName}; message=${error.localizedMessage}")
                    Log.w("nmaX-Gallery","Thumbnail gagal dibuat untuk media $id",error)
                }
            }
            recordRemoteMediaDiagnostic("NMAX_GALLERY_THUMB_BATCH_DONE", "kind=$kind; requestId=$requestId; requested=${requested.length()}")
        }finally{remoteGalleryThumbnailMutex.unlock()}
    }
    private suspend fun sendRemoteGalleryFile(code: String, request: JSONObject) {
        val room = remoteMediaRoom ?: return
        updateNotification("Promagh sedang mengunduh media galeri nmaX…")
        val kind = request.optString("kind").takeIf { it == "video" } ?: "image"
        val id = request.optString("id").toLongOrNull() ?: return
        val collection = if (kind == "video") MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val uri = ContentUris.withAppendedId(collection, id)
        var temp: File? = null
        try {
            val projection = arrayOf(MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.MIME_TYPE, MediaStore.MediaColumns.SIZE)
            var name = "nmax_media_$id"
            var mime = if (kind == "video") "video/mp4" else "image/jpeg"
            var size = 0L
            contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
                if (!cursor.moveToFirst()) throw IllegalStateException("Media sudah tidak tersedia di nmaX.")
                name = cursor.getString(cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)).orEmpty().ifBlank { name }
                mime = cursor.getString(cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.MIME_TYPE)).orEmpty().ifBlank { mime }
                size = cursor.getLong(cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE))
            } ?: throw IllegalStateException("Media tidak dapat dibaca.")
            if (size <= 0L || size > 524288000L) throw IllegalArgumentException("Ukuran media melebihi 500 MB.")
            temp = File(cacheDir, "gallery_${UUID.randomUUID()}.upload")
            contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(temp!!).use { output -> input.copyTo(output) }
            } ?: throw IllegalStateException("File galeri tidak dapat dibuka.")
            if (temp!!.length() != size) throw IllegalStateException("Media berubah saat disiapkan.")
            val result = room.localParticipant.sendFile(temp!!, StreamBytesOptions(
                topic = "promagh-gallery-file",
                attributes = mapOf("mode" to "gallery", "fileId" to UUID.randomUUID().toString().replace("-", "")),
                mimeType = mime, name = name, totalSize = temp!!.length()
            ))
            result.onSuccess {
                updateNotification("Media galeri berhasil dikirim ke Promagh.")
            }.onFailure { error ->
                updateRemoteMediaStatus(code, "error",
                    "Unduhan galeri gagal: ${error.localizedMessage ?: "koneksi terputus"}")
                updateNotification("Pengiriman galeri gagal.")
            }
        } catch (error: Exception) {
            updateRemoteMediaStatus(code, "error",
                "Media galeri gagal disiapkan: ${error.localizedMessage ?: "coba lagi"}")
        } finally {
            temp?.delete()
        }
    }

    private suspend fun receiveRemoteMediaStream(code: String, reader: ByteStreamReceiver) {
        val info = reader.info
        val attributes = info.attributes
        val mode = attributes["mode"].orEmpty()
        val fileId = attributes["fileId"].orEmpty()
        val declaredSize = info.totalSize ?: 0L
        val rawName = info.name.orEmpty()
        if (!fileId.matches(Regex("^[A-Za-z0-9_-]{12,80}$")) ||
            rawName.isBlank() || mode !in listOf("play", "save") ||
            declaredSize > 524288000L) {
            updateRemoteMediaStatus(code, "error", "Metadata media tidak valid atau melebihi 500 MB.")
            return
        }

        val safeName = rawName.substringAfterLast('/').filter {
            it.isLetterOrDigit() || it in " ._-()[]"
        }.take(180).ifBlank { "remote_media_file" }
        val contentType = resolveRemoteMediaMimeType(info.mimeType, safeName)
        val tempFolder = File(cacheDir, "remote-media").apply { mkdirs() }
        // Keep the real media extension on photos/videos so Android's gallery and
        // video apps recognize the file when opening the FileProvider URI. MP3 and
        // other temporary media retain the existing .download path and playback flow.
        val mediaExtension = if (
            contentType.startsWith("image/") || contentType.startsWith("video/")
        ) {
            safeName.substringAfterLast('.', "").lowercase().takeIf {
                it in setOf("jpg", "jpeg", "png", "webp", "mp4", "3gp", "webm")
            } ?: when (contentType) {
                "image/jpeg" -> "jpg"
                "image/png" -> "png"
                "image/webp" -> "webp"
                "video/mp4" -> "mp4"
                "video/3gpp" -> "3gp"
                "video/webm" -> "webm"
                else -> null
            }
        } else null
        val localFile = File(tempFolder, fileId + (mediaExtension?.let { ".$it" } ?: ".download"))
        var receivedBytes = 0L
        var lastDiagnosticBytes = 0L
        var lastDiagnosticAt = System.currentTimeMillis()
        val transferStartedAt = lastDiagnosticAt
        try {
            recordRemoteMediaDiagnostic(
                "NMAX_RECEIVE_START",
                "transferId=$fileId; nama=$safeName; ukuran=$declaredSize; mime=$contentType; mode=$mode; roomActive=${remoteMediaRoom != null}"
            )
            updateNotification("Menerima media dari Promagh…")
            Log.i(
                "nmaX-RemoteMedia",
                "Mulai menerima: nama=$safeName, ukuranDiharapkan=$declaredSize byte, mime=$contentType, mode=$mode"
            )
            FileOutputStream(localFile).use { output ->
                reader.flow.collect { chunk ->
                    receivedBytes += chunk.size
                    val now = System.currentTimeMillis()
                    if (receivedBytes - lastDiagnosticBytes >= 1_048_576L || now - lastDiagnosticAt >= 3_000L) {
                        recordRemoteMediaDiagnostic(
                            "NMAX_RECEIVE_PROGRESS",
                            "transferId=$fileId; diterima=$receivedBytes/$declaredSize; chunk=${chunk.size}; sejakMulaiMs=${now - transferStartedAt}"
                        )
                        lastDiagnosticBytes = receivedBytes
                        lastDiagnosticAt = now
                    }
                    if (receivedBytes > 524288000L) {
                        throw IllegalArgumentException("File melebihi batas 500 MB.")
                    }
                    output.write(chunk)
                }
            }
            if (receivedBytes <= 0L || (declaredSize > 0L && receivedBytes != declaredSize)) {
                throw IllegalStateException("Ukuran data tidak lengkap: diterima $receivedBytes dari $declaredSize byte.")
            }
            recordRemoteMediaDiagnostic(
                "NMAX_RECEIVE_STREAM_COMPLETE",
                "transferId=$fileId; diterima=$receivedBytes/$declaredSize; durasiMs=${System.currentTimeMillis() - transferStartedAt}"
            )
            Log.i(
                "nmaX-RemoteMedia",
                "Transfer byte selesai: transferId=$fileId, nama=$safeName, diterima=$receivedBytes, diharapkan=$declaredSize byte"
            )

            updateRemoteMediaStatus(
                code,
                "received",
                "File diterima; nama=$safeName; byte=$receivedBytes/$declaredSize; mime=$contentType; mode=$mode"
            )
            sendBroadcast(Intent(RemoteMediaViewerActivity.ACTION_STOP).setPackage(packageName))
            // A newly received item replaces any MP3 that is still playing.
            stopService(Intent(this, RemoteAudioPlaybackService::class.java))

            if (mode == "save") {
                try {
                    saveRemoteMediaFile(localFile, safeName, contentType)
                    localFile.delete()
                    updateRemoteMediaStatus(code, "saved", "File tersimpan di Penyimpanan Internal/nmaX/Remote Media.")
                    showRemoteMediaSavedNotification(safeName)
                } catch (error: Exception) {
                    localFile.delete()
                    updateRemoteMediaStatus(code, "error", "Gagal menyimpan file: " + (error.localizedMessage ?: "penyimpanan tidak tersedia"))
                }
            } else if (contentType.startsWith("audio/")) {
                // MP3 is played by a dedicated foreground service so playback survives
                // leaving nmaX or turning the screen off; no external music app is opened.
                val playIntent = Intent(this, RemoteAudioPlaybackService::class.java).apply {
                    action = RemoteAudioPlaybackService.ACTION_PLAY
                    putExtra(RemoteAudioPlaybackService.EXTRA_LOCAL_PATH, localFile.absolutePath)
                    putExtra(RemoteAudioPlaybackService.EXTRA_FILE_NAME, safeName)
                    putExtra(RemoteAudioPlaybackService.EXTRA_CODE, code)
                }
                try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(playIntent)
                    else startService(playIntent)
                    updateRemoteMediaStatus(code, "queued", "MP3 diterima; pemutaran latar belakang sedang disiapkan.")
                    updateNotification("Memutar MP3 dari Promagh di latar belakang.")
                } catch (error: Exception) {
                    localFile.delete()
                    updateRemoteMediaStatus(code, "error", "Layanan pemutar MP3 gagal dimulai: ${error.localizedMessage ?: "izin layanan tidak tersedia"}")
                    throw error
                }
            } else {
                val mediaUri = androidx.core.content.FileProvider.getUriForFile(
                    this,
                    "$packageName.fileprovider",
                    localFile
                )
                // Open the received file with Android's media app, not nmaX.
                // FileProvider grants temporary read access without exposing a raw file path.
                var openIntent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(mediaUri, contentType)
                    clipData = ClipData.newUri(contentResolver, safeName, mediaUri)
                    // Replace the currently displayed item in an already-open external
                    // viewer instead of stacking another viewer that can keep showing
                    // the previous image/video. CLEAR_TOP recreates standard viewer
                    // activities, while singleTask/singleTop viewers receive the new intent.
                    addFlags(
                        Intent.FLAG_GRANT_READ_URI_PERMISSION or
                            Intent.FLAG_ACTIVITY_NEW_TASK or
                            Intent.FLAG_ACTIVITY_CLEAR_TOP
                    )
                }
                // Replace brand-specific fallbacks with capability-based selection:
                // OEM gallery first, Photos Go second, then any compatible viewer.
                // Never force Android's chooser when a compatible activity exists.
                if (contentType.startsWith("image/") || contentType.startsWith("video/")) {
                    try {
                        val candidates = packageManager.queryIntentActivities(
                            openIntent, PackageManager.MATCH_DEFAULT_ONLY
                        ).filter { candidate ->
                            candidate.activityInfo.exported &&
                                candidate.activityInfo.packageName != packageName &&
                                !candidate.activityInfo.name.contains("ResolverActivity", ignoreCase = true) &&
                                !candidate.activityInfo.name.contains("ChooserActivity", ignoreCase = true)
                        }

                        val orderedCandidates = candidates.sortedWith(
                            compareByDescending<android.content.pm.ResolveInfo> { candidate ->
                                val activity = candidate.activityInfo
                                val appLabel = try {
                                    packageManager.getApplicationLabel(activity.applicationInfo).toString()
                                } catch (_: Exception) {
                                    ""
                                }
                                val identity = (
                                    activity.packageName + " " + activity.name + " " + appLabel
                                ).lowercase()
                                val galleryTerms = if (contentType.startsWith("image/")) {
                                    listOf("gallery", "galeri", "photos", "photo", "album")
                                } else {
                                    listOf("gallery", "galeri", "photos", "photo", "album", "video")
                                }
                                galleryTerms.any(identity::contains) &&
                                    activity.packageName != PHOTOS_GO_PACKAGE
                            }.thenByDescending { candidate ->
                                candidate.activityInfo.packageName == PHOTOS_GO_PACKAGE
                            }.thenByDescending { candidate ->
                                val activity = candidate.activityInfo
                                val resolved = packageManager.resolveActivity(
                                    openIntent, PackageManager.MATCH_DEFAULT_ONLY
                                )?.activityInfo
                                resolved != null &&
                                    activity.packageName == resolved.packageName &&
                                    activity.name == resolved.name
                            }.thenByDescending { candidate ->
                                (candidate.activityInfo.applicationInfo.flags and
                                    android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0
                            }.thenByDescending { it.isDefault }
                                .thenByDescending { it.priority }
                                .thenByDescending { it.preferredOrder }
                        )

                        val selected = orderedCandidates.firstOrNull()
                        if (selected != null) {
                            val activity = selected.activityInfo
                            openIntent.setClassName(activity.packageName, activity.name)
                            Log.i(
                                "nmaX-RemoteMedia",
                                "Selected compatible media viewer: ${activity.packageName}; candidates=${orderedCandidates.size}"
                            )
                        } else {
                            showRemoteMediaNoViewerNotification(safeName, contentType)
                            updateRemoteMediaStatus(
                                code,
                                "no_viewer",
                                "Tidak ada aplikasi yang kompatibel untuk membuka $safeName."
                            )
                            Log.w(
                                "nmaX-RemoteMedia",
                                "No compatible media viewer for $safeName ($contentType)"
                            )
                            return
                        }
                    } catch (error: Exception) {
                        // Keep ACTION_VIEW implicit as a last-resort OS resolution path;
                        // do not force a chooser merely because discovery threw an error.
                        Log.w(
                            "nmaX-RemoteMedia",
                            "Viewer discovery failed; retaining implicit ACTION_VIEW",
                            error
                        )
                    }
                }
                // Launch the external viewer for result. The transparent helper activity
                // remains underneath the viewer and deletes this temporary file only
                // after Android reports that the external viewer has closed.
                val launcherIntent = Intent(this, RemoteMediaOpenActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    putExtra(RemoteMediaOpenActivity.EXTRA_TARGET_INTENT, openIntent)
                    putExtra(RemoteMediaOpenActivity.EXTRA_LOCAL_PATH, localFile.absolutePath)
                    putExtra(RemoteMediaOpenActivity.EXTRA_CODE, code)
                    putExtra(RemoteMediaOpenActivity.EXTRA_FILE_NAME, safeName)
                    putExtra(
                        RemoteMediaOpenActivity.EXTRA_SET_MEDIA_VOLUME_MAX,
                        contentType.startsWith("video/")
                    )
                }
                // Keep nmaX in the background. If Android blocks background launches,
                // offer the same managed launcher through a notification.
                val canLaunchFromBackground = Build.VERSION.SDK_INT < Build.VERSION_CODES.M ||
                    android.provider.Settings.canDrawOverlays(this)
                if (isAppVisibleForMedia() || canLaunchFromBackground) {
                    try {
                        startActivity(launcherIntent)
                        Log.i("nmaX-RemoteMedia", "Opened external media app through managed launcher: $safeName ($contentType)")
                        updateRemoteMediaStatus(code, "opened", "Media dibuka dengan aplikasi Android: $safeName")
                    } catch (error: Exception) {
                        Log.w("nmaX-RemoteMedia", "External media app launch failed; showing notification", error)
                        showRemoteMediaOpenNotification(
                            openIntent, safeName, localFile, code,
                            contentType.startsWith("video/")
                        )
                    }
                } else {
                    Log.w("nmaX-RemoteMedia", "Background launch unavailable; notification fallback for $safeName")
                    showRemoteMediaOpenNotification(
                            openIntent, safeName, localFile, code,
                            contentType.startsWith("video/")
                        )
                }
            }
        } catch (error: Throwable) {
            localFile.delete()
            val reason = try {
                error.javaClass.methods.firstOrNull { it.name == "getReason" && it.parameterCount == 0 }
                    ?.invoke(error)?.toString()
            } catch (_: Exception) { null }
            val detail = "Penerimaan gagal (${error.javaClass.simpleName}): " +
                "${error.localizedMessage ?: "koneksi terputus"}; diterima $receivedBytes dari $declaredSize byte."
            recordRemoteMediaDiagnostic(
                "NMAX_RECEIVE_FAILED",
                "transferId=$fileId; diterima=$receivedBytes/$declaredSize; tipe=${error.javaClass.name}; pesan=${error.localizedMessage}; reason=$reason; durasiMs=${System.currentTimeMillis() - transferStartedAt}"
            )
            Log.e(
                "nmaX-RemoteMedia",
                "Penerimaan gagal: nama=$safeName, diterima=$receivedBytes/$declaredSize byte, tipe=${error.javaClass.simpleName}, pesan=${error.localizedMessage}",
                error
            )
            updateRemoteMediaStatus(code, "error", detail)
            updateNotification("Gagal menerima media dari Promagh.")
        }
    }

    private fun recordRemoteMediaDiagnostic(event: String, detail: String = "") {
        try {
            val prefs = getSharedPreferences("remote_media_diagnostics", MODE_PRIVATE)
            val stamp = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", java.util.Locale.US)
                .format(java.util.Date())
            val line = "[$stamp] $event" + if (detail.isBlank()) "" else " | $detail"
            val previous = prefs.getString("entries", "").orEmpty()
            val combined = (previous + (if (previous.isBlank()) "" else "\n") + line).takeLast(64000)
            prefs.edit().putString("entries", combined).apply()
            Log.i("nmaX-RemoteMedia-Diag", line)
        } catch (error: Exception) {
            Log.w("nmaX-RemoteMedia-Diag", "Gagal menyimpan diagnostik Remote Media", error)
        }
    }

    /**
     * Delete only temporary Remote Media cache files older than five hours.
     * Permanent files saved by "Kirim File" live in public Download storage
     * and are deliberately outside this directory.
     */
    private fun cleanupExpiredRemoteMediaFiles() {
        val folder = File(cacheDir, "remote-media")
        val files = folder.listFiles() ?: return
        val now = System.currentTimeMillis()
        for (file in files) {
            try {
                if (file.isFile && file.lastModified() > 0L &&
                    now - file.lastModified() >= REMOTE_MEDIA_TEMP_TTL_MS) {
                    if (file.delete()) {
                        Log.i("nmaX-RemoteMedia", "Deleted expired temporary media: ${file.name}")
                    }
                }
            } catch (error: Exception) {
                Log.w("nmaX-RemoteMedia", "Could not delete expired temporary media: ${file.name}", error)
            }
        }
    }

    private fun resolveRemoteMediaMimeType(rawMimeType: String, fileName: String): String {
        val supplied = rawMimeType.substringBefore(';').trim().lowercase()
        val extension = fileName.substringAfterLast('.', "").lowercase()
        // The filename extension is the reliable media-type hint for common files.
        // Some document providers incorrectly report MP4 as audio/mp4; trusting that
        // value would launch a music player instead of a video player.
        val inferred = if (extension.isNotBlank()) {
            MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension)
        } else null
        if (!inferred.isNullOrBlank()) return inferred
        return supplied.takeIf {
            it.contains("/") && it != "application/octet-stream"
        } ?: "application/octet-stream"
    }

    private fun isAppVisibleForMedia(): Boolean {
        val process = ActivityManager.RunningAppProcessInfo()
        ActivityManager.getMyMemoryState(process)
        return process.importance == ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND ||
            (Build.VERSION.SDK_INT >= 26 &&
                process.importance == ActivityManager.RunningAppProcessInfo.IMPORTANCE_VISIBLE)
    }

    /**
     * Only the currently active Remote Media connect command may publish its
     * ready/error acknowledgement. This prevents a delayed previous attempt from
     * overwriting the status for a newer request.
     */
    private suspend fun updateRemoteMediaConnectionStatus(
        code: String,
        commandAt: com.google.firebase.Timestamp,
        status: String,
        message: String
    ): Boolean {
        val document = FirebaseFirestore.getInstance().collection("pairingCodes").document(code)
        return try {
            // Use a single document update rather than a transaction. Include the
            // command timestamp unchanged in the write: Firestore Rules only allow
            // the status fields to change, so a stale command timestamp makes the
            // whole update fail atomically instead of acknowledging an older session.
            document.update(
                mapOf(
                    "remoteMediaCommandAt" to commandAt,
                    "remoteMediaStatus" to status,
                    "remoteMediaStatusAt" to FieldValue.serverTimestamp(),
                    "remoteMediaStatusMessage" to message.take(200)
                )
            ).await()
            lastRemoteMediaStatusError = null
            true
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            val firestoreError = error as? FirebaseFirestoreException
            lastRemoteMediaStatusError = if (firestoreError != null) {
                "${firestoreError.code}: ${error.localizedMessage ?: "tanpa detail"}"
            } else {
                "${error.javaClass.simpleName}: ${error.localizedMessage ?: "tanpa detail"}"
            }
            Log.e("nmaX-RemoteMedia", "Gagal mengirim acknowledgement Remote Media '$status': " + (lastRemoteMediaStatusError ?: ""), error)
            false
        }
    }

    private suspend fun updateRemoteMediaStatus(code: String, status: String, message: String): Boolean {
        val document = FirebaseFirestore.getInstance().collection("pairingCodes").document(code)
        var lastError: Exception? = null

        // Retry only transient transport/backend failures. Permission and authentication
        // errors are deterministic and must be surfaced immediately, not disguised as
        // a weak network connection.
        for (attempt in 1..4) {
            try {
                document.update(
                    mapOf(
                        "remoteMediaStatus" to status,
                        "remoteMediaStatusAt" to FieldValue.serverTimestamp(),
                        "remoteMediaStatusMessage" to message.take(200)
                    )
                ).await()
                lastRemoteMediaStatusError = null
                return true
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                lastError = error
                val firestoreError = error as? FirebaseFirestoreException
                val retryable = (firestoreError != null && firestoreError.code in setOf(
                    FirebaseFirestoreException.Code.UNAVAILABLE,
                    FirebaseFirestoreException.Code.DEADLINE_EXCEEDED,
                    FirebaseFirestoreException.Code.ABORTED,
                    FirebaseFirestoreException.Code.INTERNAL,
                    FirebaseFirestoreException.Code.RESOURCE_EXHAUSTED
                )) || error is java.io.IOException

                Log.e(
                    "nmaX-RemoteMedia",
                    "Gagal mengirim status '$status' ke Firestore (percobaan $attempt/4, " +
                        "code=${firestoreError?.code ?: error.javaClass.simpleName}): ${error.localizedMessage}",
                    error
                )
                if (!retryable || attempt == 4) break
                delay(750L * (1L shl (attempt - 1)))
            }
        }

        lastRemoteMediaStatusError = lastError?.let { error ->
            val firestoreCode = (error as? FirebaseFirestoreException)?.code?.name
            if (firestoreCode != null) "$firestoreCode: ${error.localizedMessage ?: "tanpa detail"}"
            else "${error.javaClass.simpleName}: ${error.localizedMessage ?: "tanpa detail"}"
        } ?: "Firestore tidak memberikan detail kesalahan"
        return false
    }

    private fun saveRemoteMediaFile(source: File, fileName: String, contentType: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                put(MediaStore.MediaColumns.MIME_TYPE, contentType.ifBlank { "application/octet-stream" })
                put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/nmaX/Remote Media/")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val uri = contentResolver.insert(MediaStore.Files.getContentUri("external"), values)
                ?: throw IllegalStateException("Android tidak dapat membuat file tujuan.")
            try {
                contentResolver.openOutputStream(uri)?.use { output ->
                    FileInputStream(source).use { input -> input.copyTo(output) }
                } ?: throw IllegalStateException("Tidak dapat membuka file tujuan.")
                val ready = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
                contentResolver.update(uri, ready, null, null)
            } catch (error: Exception) {
                contentResolver.delete(uri, null, null)
                throw error
            }
        } else {
            if (checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
                throw SecurityException("Izin penyimpanan Android belum diberikan.")
            }
            val folder = File(Environment.getExternalStorageDirectory(), "nmaX/Remote Media")
            if (!folder.exists() && !folder.mkdirs()) throw IllegalStateException("Folder tujuan tidak dapat dibuat.")
            FileInputStream(source).use { input ->
                File(folder, fileName).outputStream().use { output -> input.copyTo(output) }
            }
        }
    }

    private fun showRemoteMediaOpenNotification(
        openIntent: Intent,
        fileName: String,
        localFile: File,
        code: String,
        setMediaVolumeMax: Boolean
    ) {
        createRemoteMediaNotificationChannel()
        val launcherIntent = Intent(this, RemoteMediaOpenActivity::class.java).apply {
            putExtra(RemoteMediaOpenActivity.EXTRA_TARGET_INTENT, openIntent)
            putExtra(RemoteMediaOpenActivity.EXTRA_LOCAL_PATH, localFile.absolutePath)
            putExtra(RemoteMediaOpenActivity.EXTRA_CODE, code)
            putExtra(RemoteMediaOpenActivity.EXTRA_FILE_NAME, fileName)
            putExtra(RemoteMediaOpenActivity.EXTRA_SET_MEDIA_VOLUME_MAX, setMediaVolumeMax)
        }
        val pending = PendingIntent.getActivity(
            this, REMOTE_MEDIA_NOTIFICATION_ID, launcherIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or
                (if (Build.VERSION.SDK_INT >= 23) PendingIntent.FLAG_IMMUTABLE else 0)
        )
        val builder = (if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, REMOTE_MEDIA_CHANNEL_ID) else Notification.Builder(this))
            .setSmallIcon(android.R.drawable.ic_menu_slideshow)
            .setContentTitle("Media dari Promagh siap")
            .setContentText("Ketuk untuk membuka " + fileName)
            .setContentIntent(pending)
            .setAutoCancel(true)
            .setCategory(Notification.CATEGORY_TRANSPORT)
            .build()
        getSystemService(NotificationManager::class.java).notify(REMOTE_MEDIA_NOTIFICATION_ID, builder)
    }

    private fun showRemoteMediaNoViewerNotification(fileName: String, contentType: String) {
        createRemoteMediaNotificationChannel()
        val openApp = PendingIntent.getActivity(
            this, REMOTE_MEDIA_NOTIFICATION_ID + 2, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or
                (if (Build.VERSION.SDK_INT >= 23) PendingIntent.FLAG_IMMUTABLE else 0)
        )
        val notification = (if (Build.VERSION.SDK_INT >= 26) {
            Notification.Builder(this, REMOTE_MEDIA_CHANNEL_ID)
        } else {
            Notification.Builder(this)
        })
            .setSmallIcon(android.R.drawable.ic_menu_info_details)
            .setContentTitle("Tidak ada aplikasi penampil")
            .setContentText("File $fileName diterima, tetapi tidak ada aplikasi untuk $contentType.")
            .setContentIntent(openApp)
            .setAutoCancel(true)
            .build()
        getSystemService(NotificationManager::class.java)
            .notify(REMOTE_MEDIA_NOTIFICATION_ID + 2, notification)
    }

    private fun showRemoteMediaSavedNotification(fileName: String) {
        createRemoteMediaNotificationChannel()
        val openApp = PendingIntent.getActivity(
            this, REMOTE_MEDIA_NOTIFICATION_ID + 1, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or
                (if (Build.VERSION.SDK_INT >= 23) PendingIntent.FLAG_IMMUTABLE else 0)
        )
        val builder = (if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, REMOTE_MEDIA_CHANNEL_ID) else Notification.Builder(this))
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle("File tersimpan di nmaX")
            .setContentText(fileName + " • nmaX/Remote Media")
            .setContentIntent(openApp)
            .setAutoCancel(true)
            .build()
        getSystemService(NotificationManager::class.java).notify(REMOTE_MEDIA_NOTIFICATION_ID + 1, builder)
    }

    private fun createRemoteMediaNotificationChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel(
                REMOTE_MEDIA_CHANNEL_ID,
                "Remote Media",
                NotificationManager.IMPORTANCE_DEFAULT
            )
            channel.description = "Notifikasi media yang dikirim dari Promagh."
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun isRemoteStandbyEnabled(): Boolean {
        val prefs = NmaxPreferences.get(this)
        return prefs.getBoolean("remote_standby_enabled", false) &&
            !prefs.getBoolean("remote_standby_disabled_by_user", false)
    }

    private fun showAgoraLiveCameraActivation(sessionId: String) {
        if (!isRemoteStandbyEnabled()) return
        if (checkSelfPermission(android.Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            updateNotification("Parent meminta Agora Live Camera, tetapi izin kamera Android belum diberikan.")
            return
        }
        val activationIntent = Intent(this, AgoraLiveCameraActivationActivity::class.java).apply {
            putExtra(AgoraLiveCameraActivationActivity.EXTRA_SESSION_ID, sessionId)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_MULTIPLE_TASK or Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS)
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !android.provider.Settings.canDrawOverlays(this)) {
                showAgoraLiveCameraActivationNotification(sessionId)
            } else {
                startActivity(activationIntent)
            }
        } catch (_: Exception) {
            showAgoraLiveCameraActivationNotification(sessionId)
        }
    }

    private fun showAgoraLiveCameraActivationNotification(sessionId: String) {
        val activationIntent = Intent(this, AgoraLiveCameraActivationActivity::class.java).apply {
            putExtra(AgoraLiveCameraActivationActivity.EXTRA_SESSION_ID, sessionId)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_MULTIPLE_TASK or Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS)
        }
        val activationPending = PendingIntent.getActivity(
            this,
            AGORA_CAMERA_ACTIVATION_REQUEST_CODE,
            activationIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or
                (if (Build.VERSION.SDK_INT >= 23) PendingIntent.FLAG_IMMUTABLE else 0)
        )
        val builder = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, CHANNEL_ID)
            else Notification.Builder(this)
        val notification = builder
            .setSmallIcon(android.R.drawable.ic_menu_camera)
            .setContentTitle("Permintaan Agora Live Camera")
            .setContentText("Ketuk untuk mengaktifkan kamera nmaX melalui Agora.")
            .setContentIntent(activationPending)
            .addAction(android.R.drawable.ic_menu_camera, "Aktifkan kamera Agora", activationPending)
            .setAutoCancel(true)
            .setCategory(Notification.CATEGORY_SERVICE)
            .build()
        getSystemService(NotificationManager::class.java)
            .notify(AGORA_CAMERA_ACTIVATION_NOTIFICATION_ID, notification)
    }

    private fun showRemoteCameraActivation(serverSlot: Int, sessionId: String) {
        if (!isRemoteStandbyEnabled()) return
        if (checkSelfPermission(android.Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            updateNotification("Parent meminta kamera, tetapi izin kamera Android belum diberikan.")
            return
        }

        val activationIntent = Intent(this, CameraActivationActivity::class.java).apply {
            putExtra(CameraActivationActivity.EXTRA_SERVER_SLOT, serverSlot)
            putExtra(CameraActivationActivity.EXTRA_SESSION_ID, sessionId)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_MULTIPLE_TASK or Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS)
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !android.provider.Settings.canDrawOverlays(this)) {
                showCameraActivationNotification(serverSlot, sessionId)
            } else {
                startActivity(activationIntent)
            }
        } catch (_: Exception) {
            showCameraActivationNotification(serverSlot, sessionId)
        }
    }

    private fun showCameraActivationNotification(serverSlot: Int, sessionId: String) {
        val activationIntent = Intent(this, CameraActivationActivity::class.java).apply {
            putExtra(CameraActivationActivity.EXTRA_SERVER_SLOT, serverSlot)
            putExtra(CameraActivationActivity.EXTRA_SESSION_ID, sessionId)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_MULTIPLE_TASK or Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS)
        }
        val activationPending = PendingIntent.getActivity(
            this,
            CAMERA_ACTIVATION_REQUEST_CODE,
            activationIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or
                (if (Build.VERSION.SDK_INT >= 23) PendingIntent.FLAG_IMMUTABLE else 0)
        )
        val builder = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, CHANNEL_ID)
            else Notification.Builder(this)
        val notification = builder
            .setSmallIcon(android.R.drawable.ic_menu_camera)
            .setContentTitle("Permintaan Remote Camera")
            .setContentText("Ketuk untuk mengaktifkan kamera Child.")
            .setContentIntent(activationPending)
            .addAction(android.R.drawable.ic_menu_camera, "Aktifkan kamera", activationPending)
            .setAutoCancel(true)
            .setCategory(Notification.CATEGORY_SERVICE)
            .build()
        getSystemService(NotificationManager::class.java).notify(CAMERA_ACTIVATION_NOTIFICATION_ID, notification)
    }

    private fun showRemoteScreenRequestNotification(commandAtMs: Long, useAgora: Boolean) {
        // Reuse is supported only by the existing LiveKit path. Agora is separate
        // and always obtains a fresh MediaProjection grant.
        if (!useAgora && ScreenMirrorService.tryReuseActiveSessionForParentRequest()) return

        val consentIntent = Intent(this, ProjectionConsentActivity::class.java).apply {
            putExtra(ProjectionConsentActivity.EXTRA_SESSION_COMMAND_AT_MS, commandAtMs)
            putExtra(
                ProjectionConsentActivity.EXTRA_PROVIDER,
                if (useAgora) ProjectionConsentActivity.PROVIDER_AGORA
                else ProjectionConsentActivity.PROVIDER_LIVEKIT
            )
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS
            )
        }
        try {
            startActivity(consentIntent)
        } catch (_: Exception) {
            // The OS/OEM may block background Activity launches if its special
            // popup permission is disabled. The child can retry after enabling it.
        }
    }

    private fun isNmaxAccessibilityEnabled(): Boolean {
        val enabledServices = Settings.Secure.getString(
            contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ).orEmpty()
        return enabledServices.split(':').any { component ->
            component.substringBefore('/').equals(packageName, ignoreCase = true)
        }
    }

    private fun readPermissionStatus(): Map<String, Any> {
        fun granted(permission: String): Boolean =
            checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

        val appOps = getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        val usageAccess = try {
            appOps.checkOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                android.os.Process.myUid(),
                packageName
            ) == AppOpsManager.MODE_ALLOWED
        } catch (_: Exception) {
            false
        }
        val locationPermission = granted(android.Manifest.permission.ACCESS_FINE_LOCATION) ||
            granted(android.Manifest.permission.ACCESS_COARSE_LOCATION)
        val backgroundLocation = Build.VERSION.SDK_INT < Build.VERSION_CODES.Q ||
            (locationPermission && granted(android.Manifest.permission.ACCESS_BACKGROUND_LOCATION))
        val mediaAccess = if (Build.VERSION.SDK_INT >= 33) {
            granted(android.Manifest.permission.READ_MEDIA_IMAGES) &&
                granted(android.Manifest.permission.READ_MEDIA_VIDEO)
        } else {
            granted(android.Manifest.permission.READ_EXTERNAL_STORAGE)
        }
        val alarmManager = getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val exactAlarm = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            alarmManager.canScheduleExactAlarms()
        val powerManager = getSystemService(Context.POWER_SERVICE) as android.os.PowerManager
        val batteryExempt = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            powerManager.isIgnoringBatteryOptimizations(packageName)
        } else {
            true
        }

        return mapOf(
            "usageAccessEnabled" to usageAccess,
            "cameraPermissionEnabled" to granted(android.Manifest.permission.CAMERA),
            "microphonePermissionEnabled" to granted(android.Manifest.permission.RECORD_AUDIO),
            "locationPermissionEnabled" to locationPermission,
            "backgroundLocationEnabled" to backgroundLocation,
            "mediaAccessEnabled" to mediaAccess,
            "overlayPermissionEnabled" to Settings.canDrawOverlays(this),
            "exactAlarmEnabled" to exactAlarm,
            "batteryOptimizationExempt" to batteryExempt
        )
    }

    private fun sendStatus() {
        recordDiag("heartbeat_attempt")
        val code = NmaxPreferences.get(this).getString("paired_code", null)
        if (code.isNullOrBlank()) { stopSelf(); return }
        if (FirebaseAuth.getInstance().currentUser == null) {
            recordDiag("heartbeat_waiting_auth", "Firebase Child session is not ready")
            updateNotification("Menunggu sesi Firebase Child...")
            return
        }
        try {
            val battery = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val level = battery?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = battery?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
            val percent = if (level >= 0 && scale > 0) level * 100 / scale else -1
            val batteryState = battery?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
            val charging = batteryState == BatteryManager.BATTERY_STATUS_CHARGING || batteryState == BatteryManager.BATTERY_STATUS_FULL
            val connectivity = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val caps = connectivity.getNetworkCapabilities(connectivity.activeNetwork)
            val networkType = when {
                caps == null || !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) -> "Offline"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Data Seluler"
                else -> "Internet"
            }
            var operator = ""
            if (checkSelfPermission(android.Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED) {
                try { operator = (getSystemService(Context.TELEPHONY_SERVICE) as TelephonyManager).networkOperatorName.orEmpty().take(100) }
                catch (_: SecurityException) {}
            }
            val wifiName = readWifiName(networkType)
            val update = mutableMapOf<String, Any>(
                "lastStatusAt" to FieldValue.serverTimestamp(),
                "isCharging" to charging,
                "networkType" to networkType,
                "networkName" to operator,
                "wifiName" to wifiName,
                "accessibilityEnabled" to isNmaxAccessibilityEnabled()
            ).apply {
                putAll(readPermissionStatus())
            }
            if (percent >= 0) update["batteryPercent"] = percent

            // Package enumeration and PNG encoding run off the service main thread.
            // App-block icons travel with installedApps; recent-app icons remain
            // isolated in recentApps and retain their existing ten-item limit.
            if (statusSyncJob?.isActive == true) return
            statusSyncJob = statusScope.launch {
                try {
                    val installedApps = readInstalledApps()
                    val installedAppsSignature = installedApps?.joinToString("|") {
                        "${it["packageName"]}:${it["appName"]}:${it["iconVersion"]}"
                    }
                    val recentApps = readRecentApps()
                    val recentAppsSignature = recentApps?.joinToString("|") {
                        "${it["packageName"]}:${it["appName"]}:${it["appIcon"].hashCode()}:${it["lastUsedAt"]}"
                    }
                    val prefs = NmaxPreferences.get(this@DeviceStatusService)
                    // Versioned key forces an initial icon-inclusive inventory upload.
                    // Incomplete icon uploads are retried no more often than every 15 minutes.
                    val installedAppsSignatureKey = "installed_apps_icon_signature_v2_$code"
                    val installedAppsRetryAtKey = "installed_apps_icon_retry_at_v1_$code"
                    val signatureChanged = installedAppsSignature != prefs.getString(installedAppsSignatureKey, null)
                    val retryDue = System.currentTimeMillis() -
                        prefs.getLong(installedAppsRetryAtKey, 0L) >= 15 * 60 * 1000L
                    var installedAppsIconsComplete = true
                    if (installedApps != null && (signatureChanged || retryDue)) {
                        // Give every installed app the same share of the aggregate
                        // Base64 budget. Unused space from small icons is deliberately
                        // not reassigned to later apps, so list order cannot affect
                        // the maximum icon size allocated to an app.
                        val perAppIconBudget = if (installedApps.isNotEmpty()) {
                            maxInstalledAppIconPayloadChars / installedApps.size
                        } else {
                            0
                        }
                        update["installedApps"] = installedApps.map { app ->
                            val packageName = (app["packageName"] as? String).orEmpty()
                            val iconPng = if (packageName.isNotBlank() && perAppIconBudget > 0) {
                                encodeInstalledAppIcon(packageName, perAppIconBudget)
                            } else {
                                ""
                            }
                            if (iconPng.isBlank()) installedAppsIconsComplete = false

                            hashMapOf<String, Any>(
                                "packageName" to packageName,
                                "appName" to (app["appName"] as? String).orEmpty(),
                                "iconVersion" to (app["iconVersion"] as? String).orEmpty()
                            ).apply {
                                if (iconPng.isNotBlank()) put("iconPng", iconPng)
                            }
                        }
                    }
                    if (recentApps != null &&
                        recentAppsSignature != prefs.getString("recent_apps_signature", null)) {
                        update["recentApps"] = recentApps
                    }
                    FirebaseFirestore.getInstance().collection("pairingCodes").document(code).update(update)
                        .addOnSuccessListener {
                            recordDiag("heartbeat_success")
                            prefs.edit().apply {
                                if (installedAppsSignature != null && update.containsKey("installedApps")) {
                                    // Remember which inventory was attempted, even when partial;
                                    // retryDue below controls the next attempt without hammering
                                    // Firestore or repeatedly encoding icons every heartbeat.
                                    putString(installedAppsSignatureKey, installedAppsSignature)
                                    if (installedAppsIconsComplete) {
                                        remove(installedAppsRetryAtKey)
                                    } else {
                                        putLong(installedAppsRetryAtKey, System.currentTimeMillis())
                                    }
                                }
                                if (recentAppsSignature != null) {
                                    putString("recent_apps_signature", recentAppsSignature)
                                }
                            }
                            updateNotification("Status berhasil dikirim ke Parent")
                        }
                        .addOnFailureListener { error ->
                            recordDiag("heartbeat_failure", error.javaClass.simpleName + ": " + (error.message ?: ""))
                            updateNotification("Gagal kirim status. Periksa koneksi dan Rules Firestore.")
                        }
                } catch (error: Exception) {
                    recordDiag("heartbeat_local_error", error.javaClass.simpleName + ": " + (error.message ?: ""))
                    updateNotification("Gagal membaca status perangkat. Akan dicoba lagi.")
                }
            }
        } catch (e: Exception) {
            recordDiag("heartbeat_local_error", e.javaClass.simpleName + ": " + (e.message ?: ""))
            updateNotification("Gagal membaca status perangkat. Akan dicoba lagi.")
        }
    }

    private fun readWifiName(networkType: String): String {
        if (networkType != "Wi-Fi") return ""
        if (checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            return ""
        }
        // Android 10+ restricts location-derived Wi-Fi details while the app is in the background.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            checkSelfPermission(android.Manifest.permission.ACCESS_BACKGROUND_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            return ""
        }
        return try {
            val locationManager = getSystemService(Context.LOCATION_SERVICE) as LocationManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && !locationManager.isLocationEnabled) {
                return ""
            }
            val wifi = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
            val rawName = wifi.connectionInfo?.ssid.orEmpty().trim()
            val name = rawName.removePrefix("\"").removeSuffix("\"").trim()
            if (name.isBlank() || name == "<unknown ssid>" || name == "0x") "" else name.take(100)
        } catch (_: SecurityException) {
            ""
        } catch (_: Exception) {
            ""
        }
    }

    /**
     * Returns the complete launcher-app inventory for Parent's app-block picker.
     * This list is independent of Usage Access and is not capped at ten.
     */
    private fun readInstalledApps(): List<Map<String, Any>>? {
        return try {
            val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            @Suppress("DEPRECATION")
            val candidates = packageManager.queryIntentActivities(launcherIntent, 0)
                .asSequence()
                .mapNotNull { resolveInfo ->
                    val appInfo = resolveInfo.activityInfo?.applicationInfo ?: return@mapNotNull null
                    val pkg = appInfo.packageName
                    if (pkg.isBlank() || pkg == packageName || !appInfo.enabled) return@mapNotNull null
                    val appName = try {
                        packageManager.getApplicationLabel(appInfo).toString().trim()
                    } catch (_: Exception) { "" }
                    if (appName.isBlank()) return@mapNotNull null
                    appInfo to appName.take(80)
                }
                .distinctBy { it.first.packageName }
                .sortedWith(compareBy(
                    { it.second.lowercase() },
                    { it.first.packageName }
                ))
                .toList()

            val sourceSignature = candidates.joinToString("|") {
                "${it.first.packageName}:${it.second}:${File(it.first.sourceDir).lastModified()}"
            }
            if (sourceSignature == installedAppsSourceSignature &&
                installedAppsCache?.size == candidates.size) {
                return installedAppsCache
            }

            // Keep the complete launcher inventory lightweight in memory.
            // Bounded transparent PNGs are attached only when publishing the inventory.
            val apps = candidates.map { (appInfo, appName) ->
                mapOf(
                    "packageName" to appInfo.packageName,
                    "appName" to appName,
                    "iconVersion" to File(appInfo.sourceDir).lastModified().toString()
                )
            }
            installedAppsSourceSignature = sourceSignature
            installedAppsCache = apps
            apps
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Encodes a transparent PNG launcher icon for the blocked-app picker.
     * The aggregate Base64 budget keeps the pairing document comfortably below
     * Firestore's 1 MiB document limit, including the ten recent-app thumbnails.
     */
    private fun encodeInstalledAppIcon(packageName: String, maxEncodedChars: Int): String {
        if (maxEncodedChars <= 0) return ""
        return try {
            val appInfo = packageManager.getApplicationInfo(packageName, 0)
            val sourceModified = File(appInfo.sourceDir).lastModified()
            val cached = installedAppIconCache[packageName]
                ?.takeIf { it.first == sourceModified }
                ?.second
            if (cached != null && cached.length <= maxEncodedChars) return cached

            val drawable = packageManager.getApplicationIcon(appInfo)
            val perIconLimit = minOf(12 * 1024, maxEncodedChars)
            for (size in listOf(96, 80, 72, 64, 48, 32)) {
                val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
                try {
                    val canvas = Canvas(bitmap)
                    drawable.setBounds(0, 0, size, size)
                    drawable.draw(canvas)
                    val bytes = ByteArrayOutputStream().use { output ->
                        if (bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)) {
                            output.toByteArray()
                        } else {
                            ByteArray(0)
                        }
                    }
                    if (bytes.isNotEmpty()) {
                        val encoded = Base64.encodeToString(bytes, Base64.NO_WRAP)
                        if (encoded.length <= perIconLimit) {
                            if (cached == null || encoded.length > cached.length ||
                                cached.length > maxEncodedChars) {
                                installedAppIconCache[packageName] = sourceModified to encoded
                                if (installedAppIconCache.size > 500) {
                                    installedAppIconCache.keys.firstOrNull()?.let(installedAppIconCache::remove)
                                }
                            }
                            return encoded
                        }
                    }
                } finally {
                    if (!bitmap.isRecycled) bitmap.recycle()
                }
            }
            ""
        } catch (_: Exception) {
            ""
        }
    }

    /**
     * Encodes only the ten launcher icons displayed in Promagh's recent-app row.
     * A compact JPEG is embedded in recentApps, so reading icons uses the same
     * pairing-document permission already granted by the active Firestore Rules.
     */
    private fun encodeRecentAppIcon(appInfo: android.content.pm.ApplicationInfo): String {
        val packageName = appInfo.packageName
        val sourceModified = File(appInfo.sourceDir).lastModified()
        recentAppIconCache[packageName]?.takeIf { it.first == sourceModified }?.let {
            return it.second
        }

        val drawable = packageManager.getApplicationIcon(appInfo)
        for (size in listOf(96, 72, 64)) {
            val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.RGB_565)
            try {
                val canvas = Canvas(bitmap)
                canvas.drawColor(android.graphics.Color.rgb(246, 247, 251))
                drawable.setBounds(0, 0, size, size)
                drawable.draw(canvas)
                val bytes = ByteArrayOutputStream().use { output ->
                    if (bitmap.compress(Bitmap.CompressFormat.JPEG, 82, output)) {
                        output.toByteArray()
                    } else {
                        ByteArray(0)
                    }
                }
                if (bytes.isNotEmpty()) {
                    val encoded = Base64.encodeToString(bytes, Base64.NO_WRAP)
                    if (encoded.length <= MAX_RECENT_APP_ICON_BASE64_CHARS) {
                        recentAppIconCache[packageName] = sourceModified to encoded
                        if (recentAppIconCache.size > 40) {
                            recentAppIconCache.keys.firstOrNull()?.let(recentAppIconCache::remove)
                        }
                        return encoded
                    }
                }
            } finally {
                if (!bitmap.isRecycled) bitmap.recycle()
            }
        }
        return ""
    }

    /**
     * Returns up to ten launcher apps used during the last seven days, ordered
     * from most recently used to least recently used. Usage Access is required
     * for accurate ordering. Each entry includes its own compact launcher icon.
     */
    private fun readRecentApps(): List<Map<String, Any>>? {
        return try {
            val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            @Suppress("DEPRECATION")
            val launcherActivities = packageManager.queryIntentActivities(launcherIntent, 0)

            val lastUsedByPackage = try {
                val appOps = getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
                val hasUsageAccess = appOps.checkOpNoThrow(
                    AppOpsManager.OPSTR_GET_USAGE_STATS,
                    android.os.Process.myUid(),
                    packageName
                ) == AppOpsManager.MODE_ALLOWED
                if (hasUsageAccess) {
                    val now = System.currentTimeMillis()
                    val usageManager = getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
                    usageManager.queryUsageStats(
                        UsageStatsManager.INTERVAL_DAILY,
                        now - 7L * 24L * 60L * 60L * 1000L,
                        now
                    ).orEmpty()
                        .filter { it.lastTimeUsed > 0L }
                        .groupBy { it.packageName }
                        .mapValues { (_, entries) -> entries.maxOf { it.lastTimeUsed } }
                } else {
                    emptyMap()
                }
            } catch (_: Exception) {
                return null
            }

            if (lastUsedByPackage.isEmpty()) return emptyList()

            val recentCandidates = launcherActivities.asSequence()
                .mapNotNull { resolveInfo ->
                    val appInfo = resolveInfo.activityInfo?.applicationInfo ?: return@mapNotNull null
                    val pkg = appInfo.packageName
                    if (pkg.isBlank() || pkg == packageName || !appInfo.enabled) return@mapNotNull null
                    val lastUsedAt = lastUsedByPackage[pkg] ?: return@mapNotNull null
                    if (lastUsedAt <= 0L) return@mapNotNull null
                    val appName = try {
                        packageManager.getApplicationLabel(appInfo).toString().trim()
                    } catch (_: Exception) {
                        ""
                    }
                    if (appName.isBlank()) return@mapNotNull null
                    Triple(appInfo, appName.take(80), lastUsedAt)
                }
                .distinctBy { it.first.packageName }
                .sortedByDescending { it.third }
                .take(10)
                .toList()

            recentCandidates.map { (appInfo, appName, lastUsedAt) ->
                val icon = try {
                    encodeRecentAppIcon(appInfo)
                } catch (_: Exception) {
                    ""
                }
                mapOf(
                    "packageName" to appInfo.packageName,
                    "appName" to appName,
                    "appIcon" to icon,
                    "lastUsedAt" to lastUsedAt
                )
            }
        } catch (_: Exception) {
            null
        }
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        recordDiag("task_removed")
        scheduleServiceRecovery()
        super.onTaskRemoved(rootIntent)
    }

    private fun scheduleServiceRecovery(delayMs: Long = TASK_REMOVED_RECOVERY_DELAY_MS) {
        try {
            val alarmManager = getSystemService(Context.ALARM_SERVICE) as AlarmManager
            val restartIntent = Intent(this, NmaxRecoveryReceiver::class.java)
            val pendingIntent = PendingIntent.getBroadcast(
                this, RESTART_REQUEST_CODE, restartIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or
                    (if (Build.VERSION.SDK_INT >= 23) PendingIntent.FLAG_IMMUTABLE else 0)
            )
            val triggerAt = SystemClock.elapsedRealtime() + delayMs
            val exactAllowed = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
                alarmManager.canScheduleExactAlarms()
            val alarmMode = when {
                delayMs <= TASK_REMOVED_RECOVERY_DELAY_MS -> {
                    alarmManager.setExact(AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerAt, pendingIntent)
                    "exact_immediate"
                }
                exactAllowed -> {
                    // Allow the recovery alarm to wake the device from Doze.
                    // The recurring interval is deliberately longer than Android's
                    // allow-while-idle rate limit.
                    alarmManager.setExactAndAllowWhileIdle(
                        AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerAt, pendingIntent
                    )
                    "exact_allow_idle"
                }
                else -> {
                    // Best-effort fallback when exact-alarm access is unavailable.
                    alarmManager.setAndAllowWhileIdle(
                        AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerAt, pendingIntent
                    )
                    "inexact_allow_idle"
                }
            }
            recordDiag(
                "watchdog_scheduled",
                "mode=$alarmMode;delayMs=$delayMs;exactAllowed=$exactAllowed"
            )
            NmaxPreferences.get(this).edit()
                .putLong("diag_watchdog_next_at", System.currentTimeMillis() + delayMs)
                .putString("diag_watchdog_mode", alarmMode)
                .apply()
        } catch (e: Exception) {
            recordDiag("watchdog_schedule_failed", e.javaClass.simpleName + ": " + (e.message ?: ""))
            // START_STICKY remains as an additional recovery mechanism.
        }
    }
    override fun onDestroy() {
        recordDiag("service_destroyed")
        handler.removeCallbacks(tick)
        handler.removeCallbacks(remoteMediaCleanupTick)
        remoteScreenListener?.remove()
        remoteScreenListener = null
        remoteCameraListener?.remove()
        remoteCameraListener = null
        remoteMediaListener?.remove()
        remoteMediaListener = null
        appBlockListener?.remove()
        appBlockListener = null
        appBlockOverlayMonitor.stop()
        disconnectRemoteMediaRoom()
        remoteMediaScope.cancel()
        statusSyncJob?.cancel()
        statusScope.cancel()
        super.onDestroy()
    }

    private fun recordDiag(event: String, detail: String = "") {
        try {
            val prefs = NmaxPreferences.get(this)
            val now = System.currentTimeMillis()
            val edit = prefs.edit().putString("diag_last_event", event).putLong("diag_last_event_at", now)
            when (event) {
                "service_created" -> edit.putLong("diag_last_service_created_at", now)
                "service_start_command" -> edit.putLong("diag_last_start_command_at", now)
                "heartbeat_attempt" -> edit.putLong("diag_last_heartbeat_attempt_at", now)
                "heartbeat_waiting_auth" -> edit.putLong("diag_last_auth_wait_at", now)
                "watchdog_fired" -> edit.putLong("diag_last_watchdog_fired_at", now)
                "restart_requested" -> edit.putLong("diag_last_restart_requested_at", now)
                "restart_failed" -> edit.putLong("diag_last_restart_failed_at", now)
                "heartbeat_success" -> edit.putLong("diag_last_heartbeat_success_at", now).putString("diag_last_heartbeat_error", "")
                "heartbeat_failure" -> edit.putLong("diag_last_heartbeat_failure_at", now).putString("diag_last_heartbeat_error", detail.take(240))
            }
            if (detail.isNotBlank()) edit.putString("diag_last_detail", detail.take(240))
            edit.apply()
            Log.i("NmaxServiceDiag", event + if (detail.isBlank()) "" else " " + detail)
        } catch (e: Exception) {
            Log.w("NmaxServiceDiag", "Gagal menyimpan diagnostik", e)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val CHANNEL_ID = "nmax_device_status"
        private const val NOTIFICATION_ID = 7421
        private const val RESTART_REQUEST_CODE = 7422
        private const val TASK_REMOVED_RECOVERY_DELAY_MS = 2_000L
        private const val WATCHDOG_INTERVAL_MS = 10 * 60_000L
        private const val REMOTE_SCREEN_REQUEST_MAX_AGE_MS = 90_000L
        private const val REMOTE_CAMERA_REQUEST_MAX_AGE_MS = 120_000L
        private const val CAMERA_ACTIVATION_REQUEST_CODE = 7426
        private const val AGORA_CAMERA_ACTIVATION_REQUEST_CODE = 7429
        private const val AGORA_CAMERA_ACTIVATION_NOTIFICATION_ID = 7531
        private const val CAMERA_ACTIVATION_NOTIFICATION_ID = 7423
        private const val REMOTE_MEDIA_CHANNEL_ID = "nmax_remote_media_transfer"
        private const val REMOTE_MEDIA_NOTIFICATION_ID = 7428
        private const val PHOTOS_GO_PACKAGE = "com.google.android.apps.photosgo"
        private const val REMOTE_MEDIA_REQUEST_MAX_AGE_MS = 10 * 60_000L
        private const val REMOTE_MEDIA_TEMP_TTL_MS = 5 * 60 * 60 * 1000L
        private const val REMOTE_MEDIA_CLEANUP_INTERVAL_MS = 15 * 60 * 1000L
        private const val MAX_RECENT_APP_ICON_BASE64_CHARS = 12 * 1024
        private const val APP_ICON_BATCH_SIZE = 40

    }
}
