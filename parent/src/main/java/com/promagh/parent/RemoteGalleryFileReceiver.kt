package com.promagh.parent

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import io.livekit.android.room.datastream.incoming.ByteStreamReceiver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

internal suspend fun receiveRemoteGalleryFile(
    context: Context,
    reader: ByteStreamReceiver,
    showToast: (String) -> Unit
) {
    val info = reader.info
    val name = info.name.orEmpty().substringAfterLast('/')
        .filter { it.isLetterOrDigit() || it in " ._-()[]" }
        .take(180).ifBlank { "media_nmax" }
    val mime = info.mimeType.orEmpty().ifBlank { "application/octet-stream" }
    val declared = info.totalSize ?: 0L
    if (declared <= 0L || declared > 524288000L) {
        withContext(Dispatchers.Main) { showToast("Ukuran media galeri tidak valid atau melebihi 500 MB.") }
        return
    }
    var received = 0L
    var destination: Uri? = null
    try {
        val output: java.io.OutputStream
        if (Build.VERSION.SDK_INT >= 29) {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                put(MediaStore.MediaColumns.MIME_TYPE, mime)
                put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/Promagh/Galeri Anak")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            destination = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("Folder Unduhan tidak dapat dibuat.")
            output = context.contentResolver.openOutputStream(destination!!)
                ?: throw IllegalStateException("File tujuan tidak dapat dibuka.")
        } else {
            val folder = File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), "Promagh/Galeri Anak")
            if (!folder.exists() && !folder.mkdirs()) throw IllegalStateException("Folder unduhan tidak dapat dibuat.")
            output = FileOutputStream(File(folder, name))
        }
        output.use { stream ->
            reader.flow.collect { chunk ->
                received += chunk.size
                if (received > 524288000L) throw IllegalArgumentException("Media melebihi 500 MB.")
                stream.write(chunk)
            }
        }
        if (received != declared) throw IllegalStateException("Unduhan tidak lengkap.")
        destination?.let {
            context.contentResolver.update(it, ContentValues().apply {
                put(MediaStore.MediaColumns.IS_PENDING, 0)
            }, null, null)
        }
        withContext(Dispatchers.Main) { showToast("Berhasil diunduh: " + name) }
    } catch (error: Throwable) {
        destination?.let { try { context.contentResolver.delete(it, null, null) } catch (_: Exception) { } }
        withContext(Dispatchers.Main) {
            showToast("Unduhan gagal: " + (error.localizedMessage ?: "periksa koneksi"))
        }
    }
}
