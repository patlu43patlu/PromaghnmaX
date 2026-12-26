package com.promagh.parent

import android.util.Base64
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

/**
 * Persistent thumbnail cache for the Parent gallery.
 *
 * Cache naming, size limits, access-time updates, and per-item stale-file
 * cleanup intentionally match the previous MainActivity implementation.
 */
class RemoteGalleryThumbnailCache(private val filesDir: File) {
    private fun cacheFile(item: RemoteGalleryItem): File {
        val folder = File(filesDir, "gallery-thumbnails")
        if (!folder.exists()) folder.mkdirs()
        return File(folder, "${item.kind}_${item.id}_${item.size}_${item.modified}.jpg")
    }

    fun load(item: RemoteGalleryItem): String {
        val file = cacheFile(item)
        if (!file.isFile || file.length() <= 0L) return ""
        return try {
            file.setLastModified(System.currentTimeMillis())
            Base64.encodeToString(FileInputStream(file).use { it.readBytes() }, Base64.NO_WRAP)
        } catch (_: Exception) {
            ""
        }
    }

    fun save(item: RemoteGalleryItem, encoded: String) {
        val bytes = try {
            Base64.decode(encoded, Base64.DEFAULT)
        } catch (_: Exception) {
            return
        }
        if (bytes.isEmpty() || bytes.size > 256 * 1024) return
        try {
            val folder = File(filesDir, "gallery-thumbnails")
            if (!folder.exists()) folder.mkdirs()
            folder.listFiles()
                ?.filter { it.name.startsWith("${item.kind}_${item.id}_") && it.name != cacheFile(item).name }
                ?.forEach { it.delete() }
            FileOutputStream(cacheFile(item)).use { it.write(bytes) }
        } catch (_: Exception) {
        }
    }
}
