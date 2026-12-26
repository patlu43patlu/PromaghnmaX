package com.promagh.parent

import android.app.Activity
import android.app.ProgressDialog
import android.graphics.Color
import android.net.Uri
import io.livekit.android.room.Room
import io.livekit.android.room.datastream.StreamBytesOptions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.io.File

/** Handles Parent-to-Child media file preparation and LiveKit data-stream upload. */
internal class RemoteMediaUploadManager(
    private val activity: Activity,
    private val scope: CoroutineScope,
    private val pendingCode: () -> String?,
    private val room: () -> Room?,
    private val setPendingKind: (String?) -> Unit,
    private val setSendStartedAt: (Long) -> Unit,
    private val setStatus: (String, Int) -> Unit,
    private val recordDiagnostic: (String, String) -> Unit,
    private val startAnimation: (String) -> Unit,
    private val stopAnimation: () -> Unit,
    private val toast: (String) -> Unit
) {
    fun upload(uri: Uri, code: String?, mode: String, allowedExtensions: Set<String>? = null) {
        if (code.isNullOrBlank() || code != pendingCode()) {
            toast("Perangkat nmaX belum terhubung.")
            return
        }
        val activeRoom = room()
        if (activeRoom == null) {
            toast("Jalur transfer Remote Media belum siap.")
            return
        }
        val resolver = activity.contentResolver
        val trackedMediaTransfer = allowedExtensions != null || mode == "save"
        if (trackedMediaTransfer) {
            setPendingKind(null)
            setSendStartedAt(System.currentTimeMillis())
            setStatus("Menyiapkan gambar/video…", Color.rgb(110, 110, 110))
        }
        val dialog = if (trackedMediaTransfer) null else ProgressDialog(activity).apply {
            setTitle("Mengirim ke nmaX")
            setMessage("Menyiapkan file…")
            setCancelable(false)
            show()
        }
        scope.launch {
            var outgoing: File? = null
            try {
                val prepared = prepareRemoteMediaUpload(resolver, activity.cacheDir, uri, allowedExtensions)
                outgoing = prepared.file
                val fileId = outgoing.name.removeSuffix(".upload")
                if (trackedMediaTransfer) {
                    val kind = if (mode == "save") "File" else if (prepared.mime.startsWith("image/")) "Gambar" else "Video"
                    setPendingKind(kind)
                    setSendStartedAt(System.currentTimeMillis())
                    recordDiagnostic(
                        "PARENT_SEND_START",
                        "transferId=${fileId}; nama=${prepared.displayName}; ukuran=${outgoing.length()} byte; mime=${prepared.mime}; mode=${mode}"
                    )
                    startAnimation("Sedang mengirim $kind")
                }
                val options = StreamBytesOptions(
                    topic = "promagh-remote-media",
                    attributes = mapOf("mode" to mode, "fileId" to fileId),
                    mimeType = prepared.mime,
                    name = prepared.displayName,
                    totalSize = outgoing.length()
                )
                val sendCallStartedAt = System.currentTimeMillis()
                if (trackedMediaTransfer) recordDiagnostic(
                    "PARENT_SENDFILE_CALL_BEGIN",
                    "transferId=${fileId}; ukuran=${outgoing.length()} byte; room=${activeRoom.hashCode()}"
                )
                android.util.Log.i(
                    "Promagh-RemoteMedia",
                    "Mulai sendFile: transferId=$fileId, nama=${prepared.displayName}, ukuran=${outgoing.length()} byte, mime=${prepared.mime}"
                )
                val result = activeRoom.localParticipant.sendFile(outgoing, options)
                result.onSuccess {
                    android.util.Log.i(
                        "Promagh-RemoteMedia",
                        "sendFile berhasil: nama=${prepared.displayName}, ukuran=${outgoing.length()} byte"
                    )
                    if (trackedMediaTransfer) recordDiagnostic(
                        "PARENT_SENDFILE_OK",
                        "transferId=${fileId}; nama=${prepared.displayName}; ukuran=${outgoing.length()} byte; mime=${prepared.mime}; durasiMs=${System.currentTimeMillis() - sendCallStartedAt}"
                    )
                    if (!trackedMediaTransfer) toast("File berhasil dikirim. Menunggu nmaX menerima…")
                }.onFailure { error ->
                    android.util.Log.e(
                        "Promagh-RemoteMedia",
                        "sendFile gagal: nama=${prepared.displayName}, ukuran=${outgoing.length()} byte, tipe=${error.javaClass.simpleName}, pesan=${error.localizedMessage}",
                        error
                    )
                    if (trackedMediaTransfer) {
                        recordDiagnostic(
                            "PARENT_SENDFILE_FAILED",
                            "transferId=${fileId}; nama=${prepared.displayName}; ukuran=${outgoing.length()} byte; tipe=${error.javaClass.simpleName}; pesan=${error.localizedMessage}; durasiMs=${System.currentTimeMillis() - sendCallStartedAt}"
                        )
                        stopAnimation()
                        setStatus("Pengiriman gagal: ${error.localizedMessage ?: "koneksi terputus"}", Color.rgb(190, 45, 45))
                        setPendingKind(null)
                    }
                    toast("Pengiriman gagal: ${error.localizedMessage ?: "koneksi LiveKit terputus"}")
                }
            } catch (error: Throwable) {
                android.util.Log.e(
                    "Promagh-RemoteMedia",
                    "Persiapan/pengiriman gagal: tipe=${error.javaClass.simpleName}, pesan=${error.localizedMessage}",
                    error
                )
                if (trackedMediaTransfer) {
                    recordDiagnostic(
                        "PARENT_PREPARE_OR_SEND_EXCEPTION",
                        "transferId=${outgoing?.name?.removeSuffix(".upload") ?: "belum_ada"}; tipe=${error.javaClass.simpleName}; pesan=${error.localizedMessage}"
                    )
                    stopAnimation()
                    setStatus("Pengiriman gagal. Periksa file dan koneksi.", Color.rgb(190, 45, 45))
                    setPendingKind(null)
                }
                toast("Gagal mengirim media: ${error.localizedMessage ?: "periksa file dan koneksi"}")
            } finally {
                outgoing?.delete()
                dialog?.dismiss()
            }
        }
    }
}
