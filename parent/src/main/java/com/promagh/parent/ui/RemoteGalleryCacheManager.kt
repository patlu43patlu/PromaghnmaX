package com.promagh.parent.ui

import java.io.File

/**
 * Handles deletion of the Parent gallery's persistent thumbnail cache.
 * Bitmap-cache eviction and user feedback remain supplied by the activity.
 */
internal class RemoteGalleryCacheManager(
    private val filesDir: File,
    private val evictBitmapCache: () -> Unit,
    private val onResult: (String) -> Unit
) {
    fun clear() {
        val cacheFolder = File(filesDir, "gallery-thumbnails")
        val entries = cacheFolder.listFiles().orEmpty()
        val deletedCount = entries.sumOf { entry ->
            if (entry.isFile) 1 else entry.walkTopDown().count { it.isFile }
        }
        val deletedBytes = entries.sumOf { entry ->
            if (entry.isFile) entry.length() else entry.walkTopDown().filter { it.isFile }.sumOf { it.length() }
        }
        val allDeleted = entries.all { it.deleteRecursively() }
        val folderDeleted = !cacheFolder.exists() || cacheFolder.delete()
        evictBitmapCache()

        if (allDeleted && folderDeleted) {
            onResult("Cache Galeri berhasil dihapus ($deletedCount file, ${deletedBytes / 1024} KB)")
        } else {
            onResult("Sebagian cache Galeri tidak dapat dihapus. Silakan coba lagi.")
        }
    }
}
