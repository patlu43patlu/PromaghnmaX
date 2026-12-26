package com.promagh.parent.audio
import android.content.Context
import android.os.Environment
import livekit.org.webrtc.AudioTrackSink
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Records only the received LiveKit microphone track as a standard PCM WAV file.
 * Audio samples are copied quickly on the WebRTC callback and written on a worker thread.
 */
internal class RemoteAudioWavRecorder(context: Context) : AudioTrackSink {
    private val appContext = context.applicationContext
    private val active = AtomicBoolean(false)
    private val writer = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "Promagh-Audio-WAV").apply { isDaemon = true }
    }
    private val lock = Any()
    private var output: RandomAccessFile? = null
    private var outputFile: File? = null
    private var dataBytes = 0L
    private var sampleRate = 48_000
    private var channels = 1
    private var bitsPerSample = 16

    fun start(): File {
        synchronized(lock) {
            check(active.compareAndSet(false, true)) { "Perekaman sedang berlangsung." }
            try {
                val directory = appContext.getExternalFilesDir(Environment.DIRECTORY_MUSIC)
                    ?: appContext.filesDir
                if (!directory.exists() && !directory.mkdirs()) {
                    throw IllegalStateException("Folder penyimpanan rekaman tidak dapat dibuat.")
                }
                val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
                val file = File(directory, "Promagh-Audio-$stamp.wav")
                outputFile = file
                dataBytes = 0L
                sampleRate = 48_000
                channels = 1
                bitsPerSample = 16
                output = RandomAccessFile(file, "rw").apply {
                    setLength(0L)
                    writeWavHeader(this, 0L, sampleRate, channels, bitsPerSample)
                }
                return file
            } catch (error: Throwable) {
                active.set(false)
                try { output?.close() } catch (_: Exception) { }
                output = null
                throw error
            }
        }
    }

    fun isRecording(): Boolean = active.get()

    fun stop(): File? {
        if (!active.compareAndSet(true, false)) return outputFile
        val future = writer.submit<File?> {
            synchronized(lock) {
                val file = outputFile
                val stream = output
                if (stream != null) {
                    writeWavHeader(stream, dataBytes, sampleRate, channels, bitsPerSample)
                    stream.close()
                }
                output = null
                file
            }
        }
        return try {
            future.get(5, TimeUnit.SECONDS)
        } catch (_: Exception) {
            synchronized(lock) {
                try { output?.close() } catch (_: Exception) { }
                output = null
                outputFile
            }
        }
    }

    override fun onData(
        audioData: ByteBuffer,
        bitsPerSample: Int,
        sampleRate: Int,
        numberOfChannels: Int,
        numberOfFrames: Int,
        absoluteCaptureTimestampMs: Long
    ) {
        if (!active.get() || bitsPerSample != 16 || numberOfChannels !in 1..2) return
        val source = audioData.duplicate()
        val bytes = ByteArray(source.remaining())
        source.get(bytes)
        if (bytes.isEmpty()) return
        val safeRate = sampleRate.takeIf { it > 0 } ?: 48_000
        try {
            writer.execute {
                synchronized(lock) {
                    val stream = output ?: return@synchronized
                    this.sampleRate = safeRate
                    this.channels = numberOfChannels
                    this.bitsPerSample = bitsPerSample
                    stream.seek(44L + dataBytes)
                    stream.write(bytes)
                    dataBytes += bytes.size
                }
            }
        } catch (_: java.util.concurrent.RejectedExecutionException) {
            // The session is already closing; ignore any final in-flight callback.
        }
    }

    fun release() {
        stop()
        writer.shutdown()
        try {
            writer.awaitTermination(2, TimeUnit.SECONDS)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        }
    }

    private fun writeWavHeader(
        stream: RandomAccessFile,
        audioBytes: Long,
        sampleRate: Int,
        channels: Int,
        bitsPerSample: Int
    ) {
        val byteRate = sampleRate * channels * bitsPerSample / 8
        val blockAlign = channels * bitsPerSample / 8
        stream.seek(0L)
        stream.writeBytes("RIFF")
        writeIntLe(stream, (36L + audioBytes).coerceAtMost(0xFFFFFFFFL).toInt())
        stream.writeBytes("WAVE")
        stream.writeBytes("fmt ")
        writeIntLe(stream, 16)
        writeShortLe(stream, 1)
        writeShortLe(stream, channels)
        writeIntLe(stream, sampleRate)
        writeIntLe(stream, byteRate)
        writeShortLe(stream, blockAlign)
        writeShortLe(stream, bitsPerSample)
        stream.writeBytes("data")
        writeIntLe(stream, audioBytes.coerceAtMost(0xFFFFFFFFL).toInt())
        stream.seek(44L + audioBytes)
    }

    private fun writeIntLe(stream: RandomAccessFile, value: Int) {
        stream.write(value and 0xFF)
        stream.write((value ushr 8) and 0xFF)
        stream.write((value ushr 16) and 0xFF)
        stream.write((value ushr 24) and 0xFF)
    }

    private fun writeShortLe(stream: RandomAccessFile, value: Int) {
        stream.write(value and 0xFF)
        stream.write((value ushr 8) and 0xFF)
    }
}
