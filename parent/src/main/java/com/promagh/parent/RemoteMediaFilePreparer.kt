package com.promagh.parent

import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

internal data class PreparedRemoteMediaUpload(
    val file: File,
    val displayName: String,
    val mime: String
)

internal suspend fun prepareRemoteMediaUpload(
    resolver: ContentResolver,
    cacheDir: File,
    uri: Uri,
    allowedExtensions: Set<String>?
): PreparedRemoteMediaUpload = withContext(Dispatchers.IO) {
    var displayName = "media_file"
    try {
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (index >= 0) displayName = cursor.getString(index) ?: displayName
            }
        }
    } catch (_: Exception) { }
    displayName = displayName.substringAfterLast('/').filter {
        it.isLetterOrDigit() || it in " ._-()[]"
    }.take(180).ifBlank { "media_file" }
    val suppliedMime = (resolver.getType(uri) ?: "application/octet-stream")
        .substringBefore(';').trim().lowercase()
    val extension = displayName.substringAfterLast('.', "").lowercase()
    val inferredMime = if (extension.isNotBlank()) {
        android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension)
    } else null
    val photoVideoMimeByExtension = mapOf(
        "jpg" to "image/jpeg",
        "jpeg" to "image/jpeg",
        "png" to "image/png",
        "webp" to "image/webp",
        "mp4" to "video/mp4",
        "3gp" to "video/3gpp",
        "webm" to "video/webm"
    )
    val photoVideoMimeByProvider = mapOf(
        "image/jpeg" to "image/jpeg",
        "image/jpg" to "image/jpeg",
        "image/png" to "image/png",
        "image/webp" to "image/webp",
        "video/mp4" to "video/mp4",
        "video/3gpp" to "video/3gpp",
        "video/3gp" to "video/3gpp",
        "video/webm" to "video/webm"
    )
    val photoVideoMime = if (extension.isNotBlank()) {
        photoVideoMimeByExtension[extension]
    } else {
        photoVideoMimeByProvider[suppliedMime]
    }
    if (allowedExtensions != null && photoVideoMime == null) {
        throw IllegalArgumentException(
            "Format tidak didukung. Gunakan JPG, JPEG, PNG, WEBP, MP4, 3GP, atau WEBM."
        )
    }
    val mime = (photoVideoMime
        ?: inferredMime
        ?: suppliedMime.takeIf { it.contains("/") && it != "application/octet-stream" }
        ?: "application/octet-stream").take(120)
    val folder = File(cacheDir, "remote-media-outgoing").apply { mkdirs() }
    val target = File(folder, UUID.randomUUID().toString().replace("-", "") + ".upload")
    var copied = 0L
    try {
        resolver.openInputStream(uri)?.use { input ->
            FileOutputStream(target).use { output ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    copied += count
                    if (copied > 524288000L) throw IllegalArgumentException("Ukuran file melebihi batas 500 MB.")
                    output.write(buffer, 0, count)
                }
            }
        } ?: throw IllegalStateException("File tidak dapat dibaca dari penyimpanan Promagh.")
        if (copied <= 0L) throw IllegalArgumentException("File kosong atau tidak dapat dibaca.")
        PreparedRemoteMediaUpload(target, displayName, mime)
    } catch (error: Throwable) {
        target.delete()
        throw error
    }
}
