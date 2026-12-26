package com.nmax.child

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import java.io.File

/** Background MP3 playback, independent from the visual media viewer Activity. */
class RemoteAudioPlaybackService : Service() {
    private var player: MediaPlayer? = null
    private var currentFile: File? = null
    private var pairingCode: String = ""
    private var audioManager: AudioManager? = null
    private var focusRequest: AudioFocusRequest? = null
    private var hasAudioFocus = false
    private var resumeAfterFocus = false
    private var focusListener: AudioManager.OnAudioFocusChangeListener? = null
    private var originalMusicVolume: Int? = null

    override fun onCreate() {
        super.onCreate()
        audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopPlayback(deleteFile = true)
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_PLAY -> {
                try {
                    startAsForeground(intent.getStringExtra(EXTRA_FILE_NAME).orEmpty())
                    startPlayback(intent)
                } catch (error: Throwable) {
                    Log.e(TAG, "Gagal memulai layanan pemutar MP3", error)
                    pairingCode = intent.getStringExtra(EXTRA_CODE).orEmpty()
                    reportStatus("error", "Layanan pemutar MP3 gagal: " + error.javaClass.simpleName + ": " + (error.message ?: "tanpa pesan"))
                    stopPlayback(deleteFile = true)
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf(startId)
                }
            }
            else -> {
                stopSelf()
                return START_NOT_STICKY
            }
        }
        return START_NOT_STICKY
    }

    private fun startAsForeground(fileName: String) {
        val stopIntent = Intent(this, RemoteAudioPlaybackService::class.java).apply { action = ACTION_STOP }
        val stopPending = PendingIntent.getService(
            this, 7214, stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 23) PendingIntent.FLAG_IMMUTABLE else 0)
        )
        val openPending = PendingIntent.getActivity(
            this, 7215, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 23) PendingIntent.FLAG_IMMUTABLE else 0)
        )
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle("nmaX • Memutar MP3")
            .setContentText(fileName.ifBlank { "Audio dari Promagh" })
            .setContentIntent(openPending)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(Notification.CATEGORY_TRANSPORT)
            .addAction(android.R.drawable.ic_media_pause, "Hentikan", stopPending)
            .build()
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun startPlayback(intent: Intent) {
        stopPlayback(deleteFile = true)
        val path = intent.getStringExtra(EXTRA_LOCAL_PATH)
        pairingCode = intent.getStringExtra(EXTRA_CODE).orEmpty()
        val fileName = intent.getStringExtra(EXTRA_FILE_NAME).orEmpty()
        if (path.isNullOrBlank() || pairingCode.isBlank()) {
            reportStatus("error", "Data pemutaran MP3 tidak lengkap.")
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return
        }
        val file = File(path)
        if (!file.isFile || file.length() <= 0L) {
            reportStatus("error", "File MP3 tidak ditemukan atau kosong.")
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return
        }
        currentFile = file
        try {
            val attributes = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .build()
            requestAudioFocus(attributes)

            // Assign the player before configuring it so every failure can release it.
            val mediaPlayer = MediaPlayer()
            player = mediaPlayer
            mediaPlayer.setAudioAttributes(attributes)
            mediaPlayer.setWakeMode(applicationContext, PowerManager.PARTIAL_WAKE_LOCK)
            mediaPlayer.setVolume(1.0f, 1.0f)
            mediaPlayer.setOnPreparedListener { preparedPlayer ->
                try {
                    // Raise the device media stream to maximum for this remote MP3.
                    // Remember the previous level so it can be restored when playback ends.
                    audioManager?.let { manager ->
                        if (originalMusicVolume == null) {
                            originalMusicVolume = manager.getStreamVolume(AudioManager.STREAM_MUSIC)
                        }
                        val maxVolume = manager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                        manager.setStreamVolume(AudioManager.STREAM_MUSIC, maxVolume, 0)
                    }
                    preparedPlayer.setVolume(1.0f, 1.0f)
                    preparedPlayer.start()
                    reportStatus("playing", "MP3 diputar otomatis di latar belakang: $fileName")
                    Log.i(TAG, "Playback started: " + file.name + ", bytes=" + file.length())
                } catch (error: Throwable) {
                    Log.e(TAG, "MediaPlayer gagal mulai", error)
                    reportStatus("error", "MP3 gagal mulai diputar: " + error.javaClass.simpleName + ": " + (error.message ?: "tanpa pesan"))
                    stopPlayback(deleteFile = true)
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                }
            }
            mediaPlayer.setOnCompletionListener {
                reportStatus("finished", "Pemutaran MP3 selesai.")
                stopPlayback(deleteFile = true)
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
            mediaPlayer.setOnErrorListener { _, what, extra ->
                Log.e(TAG, "MediaPlayer error: what=$what extra=$extra")
                reportStatus("error", "MP3 gagal diputar (kode " + what + "/" + extra + ").")
                stopPlayback(deleteFile = true)
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                true
            }
            mediaPlayer.setDataSource(file.absolutePath)
            Log.i(TAG, "Preparing MP3: " + file.name + ", bytes=" + file.length())
            mediaPlayer.prepareAsync()
        } catch (error: Throwable) {
            Log.e(TAG, "Gagal menyiapkan MP3", error)
            reportStatus("error", "Pemutaran MP3 gagal: " + error.javaClass.simpleName + ": " + (error.message ?: "tanpa pesan"))
            stopPlayback(deleteFile = true)
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    private fun requestAudioFocus(attributes: AudioAttributes) {
        val manager = audioManager ?: return
        val listener = AudioManager.OnAudioFocusChangeListener { change ->
            when (change) {
                AudioManager.AUDIOFOCUS_LOSS_TRANSIENT,
                AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                    if (player?.isPlaying == true) {
                        resumeAfterFocus = true
                        try { player?.pause() } catch (_: Exception) { }
                    }
                }
                AudioManager.AUDIOFOCUS_GAIN -> {
                    if (resumeAfterFocus) {
                        resumeAfterFocus = false
                        try { player?.start() } catch (_: Exception) { }
                    }
                }
                AudioManager.AUDIOFOCUS_LOSS -> {
                    resumeAfterFocus = false
                    try { player?.pause() } catch (_: Exception) { }
                }
            }
        }
        focusListener = listener
        if (Build.VERSION.SDK_INT >= 26) {
            val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(attributes)
                .setOnAudioFocusChangeListener(listener)
                .setWillPauseWhenDucked(true)
                .build()
            focusRequest = request
            hasAudioFocus = manager.requestAudioFocus(request) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        } else {
            @Suppress("DEPRECATION")
            hasAudioFocus = manager.requestAudioFocus(
                listener, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN
            ) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        }
    }

    private fun abandonAudioFocus() {
        val manager = audioManager ?: return
        if (hasAudioFocus) {
            if (Build.VERSION.SDK_INT >= 26) {
                focusRequest?.let { manager.abandonAudioFocusRequest(it) }
            } else {
                @Suppress("DEPRECATION")
                focusListener?.let { manager.abandonAudioFocus(it) }
            }
        }
        hasAudioFocus = false
        focusRequest = null
        focusListener = null
    }

    private fun stopPlayback(deleteFile: Boolean) {
        try { player?.stop() } catch (_: Exception) { }
        try { player?.release() } catch (_: Exception) { }
        player = null
        abandonAudioFocus()
        resumeAfterFocus = false
        originalMusicVolume?.let { previousVolume ->
            try {
                audioManager?.setStreamVolume(AudioManager.STREAM_MUSIC, previousVolume, 0)
            } catch (error: Exception) {
                Log.w(TAG, "Tidak dapat memulihkan volume media sebelumnya", error)
            }
        }
        originalMusicVolume = null
        if (deleteFile) try { currentFile?.delete() } catch (_: Exception) { }
        currentFile = null
    }

    private fun reportStatus(status: String, message: String) {
        if (pairingCode.isBlank()) return
        FirebaseFirestore.getInstance().collection("pairingCodes").document(pairingCode)
            .update(
                mapOf(
                    "remoteMediaStatus" to status,
                    "remoteMediaStatusAt" to FieldValue.serverTimestamp(),
                    "remoteMediaStatusMessage" to message.take(200)
                )
            )
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel(CHANNEL_ID, "Pemutaran MP3", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Status pemutaran MP3 dari Promagh."
                setShowBadge(false)
            }
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        stopPlayback(deleteFile = true)
        super.onDestroy()
    }

    companion object {
        const val ACTION_PLAY = "com.nmax.child.REMOTE_AUDIO_PLAY"
        const val ACTION_STOP = "com.nmax.child.REMOTE_AUDIO_STOP"
        const val EXTRA_LOCAL_PATH = "remote_audio_local_path"
        const val EXTRA_FILE_NAME = "remote_audio_file_name"
        const val EXTRA_CODE = "remote_audio_pairing_code"
        private const val CHANNEL_ID = "nmax_remote_audio_playback"
        private const val NOTIFICATION_ID = 7402
        private const val TAG = "nmaX-RemoteAudio"
    }
}
