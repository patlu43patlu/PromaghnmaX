package com.nmax.child

import android.app.Activity
import android.graphics.BitmapFactory
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import android.widget.VideoView
import android.media.MediaPlayer
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import java.io.File

class RemoteMediaViewerActivity : Activity() {
    private var player: MediaPlayer? = null
    private var videoView: VideoView? = null
    private var currentFile: File? = null
    private var code: String = ""
    private var fileId: String = ""
    private var fileName: String = ""
    private var contentType: String = ""
    private val stopReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            releaseCurrentMedia(deleteFile = true)
            finish()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.BLACK
        window.navigationBarColor = Color.BLACK
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_FULLSCREEN or
            View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            registerReceiver(stopReceiver, IntentFilter(ACTION_STOP), Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            registerReceiver(stopReceiver, IntentFilter(ACTION_STOP))
        }
        loadMedia(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        releaseCurrentMedia(deleteFile = true)
        loadMedia(intent)
    }

    private fun loadMedia(source: Intent?) {
        code = source?.getStringExtra(EXTRA_CODE).orEmpty()
        fileId = source?.getStringExtra(EXTRA_FILE_ID).orEmpty()
        fileName = source?.getStringExtra(EXTRA_FILE_NAME) ?: "Remote Media"
        contentType = source?.getStringExtra(EXTRA_CONTENT_TYPE).orEmpty()
        val path = source?.getStringExtra(EXTRA_LOCAL_PATH)
        if (code.isBlank() || fileId.isBlank() || path.isNullOrBlank()) {
            finish()
            return
        }
        currentFile = File(path)
        if (!currentFile!!.isFile) {
            reportStatus("error", "File sementara tidak ditemukan.")
            finish()
            return
        }
        when {
            contentType.startsWith("image/") -> showImage(currentFile!!)
            contentType.startsWith("video/") -> showVideo(currentFile!!)
            contentType.startsWith("audio/") -> playAudio(currentFile!!)
            else -> {
                reportStatus("error", "Jenis media tidak didukung untuk pemutaran otomatis.")
                showMessage("Format tidak didukung", fileName)
            }
        }
    }

    private fun showImage(file: File) {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        val maxSide = 2048
        var sample = 1
        while (bounds.outWidth / sample > maxSide || bounds.outHeight / sample > maxSide) sample *= 2
        val bitmap = BitmapFactory.decodeFile(file.absolutePath, BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.RGB_565
        })
        if (bitmap == null) {
            reportStatus("error", "Foto tidak dapat dibuka.")
            showMessage("Foto tidak dapat dibuka", fileName)
            return
        }
        val image = ImageView(this).apply {
            setBackgroundColor(Color.BLACK)
            scaleType = ImageView.ScaleType.FIT_CENTER
            setImageBitmap(bitmap)
            contentDescription = fileName
        }
        val root = FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
            addView(image, FrameLayout.LayoutParams(-1, -1))
            addView(closeLabel(), FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.END))
        }
        setContentView(root)
        reportStatus("displayed", "Foto sedang ditampilkan di nmaX.")
    }

    private fun showVideo(file: File) {
        val video = VideoView(this)
        videoView = video
        video.setVideoPath(file.absolutePath)
        video.setOnPreparedListener { media ->
            media.isLooping = false
            video.start()
            reportStatus("playing", "Video mulai diputar di nmaX.")
        }
        video.setOnCompletionListener {
            reportStatus("finished", "Pemutaran video selesai.")
            currentFile?.delete()
            finish()
        }
        video.setOnErrorListener { _, _, _ ->
            reportStatus("error", "Video gagal diputar.")
            true
        }
        val root = FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
            addView(video, FrameLayout.LayoutParams(-1, -1))
            addView(closeLabel(), FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.END))
        }
        setContentView(root)
    }

    private fun playAudio(file: File) {
        val title = TextView(this).apply {
            text = "♫\n\n" + fileName + "\n\nSedang menyiapkan audio…"
            textSize = 20f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(32, 32, 32, 32)
        }
        val root = FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
            addView(title, FrameLayout.LayoutParams(-1, -1))
            addView(closeLabel(), FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.END))
        }
        setContentView(root)
        try {
            player = MediaPlayer().apply {
                setDataSource(file.absolutePath)
                setOnPreparedListener {
                    it.start()
                    title.text = "♫\n\n" + fileName + "\n\nSedang diputar di nmaX"
                    reportStatus("playing", "Audio mulai diputar di nmaX.")
                }
                setOnCompletionListener {
                    reportStatus("finished", "Pemutaran audio selesai.")
                    currentFile?.delete()
                    finish()
                }
                setOnErrorListener { _, _, _ ->
                    reportStatus("error", "Audio gagal diputar.")
                    true
                }
                prepareAsync()
            }
        } catch (error: Exception) {
            reportStatus("error", "Audio gagal dibuka.")
            title.text = "Audio tidak dapat diputar"
        }
    }

    private fun showMessage(title: String, message: String) {
        val text = TextView(this).apply {
            this.text = title + "\n\n" + message + "\n\nKetuk kembali untuk menutup."
            textSize = 18f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(28, 28, 28, 28)
        }
        setContentView(FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
            addView(text, FrameLayout.LayoutParams(-1, -1))
        })
    }

    private fun closeLabel() = TextView(this).apply {
        text = "✕"
        textSize = 24f
        setTextColor(Color.WHITE)
        setPadding(24, 18, 24, 18)
        setOnClickListener { finish() }
    }

    private fun reportStatus(status: String, message: String) {
        if (code.isBlank()) return
        FirebaseFirestore.getInstance().collection("pairingCodes").document(code)
            .update(
                mapOf(
                    "remoteMediaStatus" to status,
                    "remoteMediaStatusAt" to FieldValue.serverTimestamp(),
                    "remoteMediaStatusMessage" to message.take(200)
                )
            )
    }

    private fun releaseCurrentMedia(deleteFile: Boolean) {
        try { player?.stop() } catch (_: Exception) { }
        try { player?.release() } catch (_: Exception) { }
        player = null
        try { videoView?.stopPlayback() } catch (_: Exception) { }
        videoView = null
        if (deleteFile) currentFile?.delete()
        currentFile = null
    }

    override fun onDestroy() {
        try { unregisterReceiver(stopReceiver) } catch (_: Exception) { }
        releaseCurrentMedia(deleteFile = true)
        super.onDestroy()
    }

    companion object {
        const val ACTION_STOP = "com.nmax.child.REMOTE_MEDIA_STOP"
        const val EXTRA_CODE = "remote_media_code"
        const val EXTRA_FILE_ID = "remote_media_file_id"
        const val EXTRA_FILE_NAME = "remote_media_file_name"
        const val EXTRA_CONTENT_TYPE = "remote_media_content_type"
        const val EXTRA_LOCAL_PATH = "remote_media_local_path"
    }
}
