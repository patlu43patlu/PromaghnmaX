package com.promagh.parent

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import java.io.File
import java.security.MessageDigest

/**
 * Versioned on-device cache for Child launcher icons.
 * Unchanged icons are reused without another Firestore read.
 */
internal class AppIconDiskCache(private val directory: File) {
    fun has(packageName: String, version: String): Boolean {
        val file = cacheFile(packageName, version)
        if (!file.isFile) return false
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        val valid = bounds.outWidth in 1..128 && bounds.outHeight in 1..128
        if (!valid) file.delete()
        return valid
    }

    fun load(packageName: String, version: String): Bitmap? {
        val file = cacheFile(packageName, version)
        if (!file.isFile) return null
        val bitmap = BitmapFactory.decodeFile(file.absolutePath)
        if (bitmap == null) file.delete()
        return bitmap
    }

    fun save(packageName: String, version: String, encodedPng: String): Bitmap? {
        if (encodedPng.isBlank() || encodedPng.length > MAX_ICON_BASE64_CHARS) return null
        val bytes = try {
            Base64.decode(encodedPng, Base64.DEFAULT)
        } catch (_: IllegalArgumentException) {
            return null
        }
        if (bytes.isEmpty() || bytes.size > MAX_ICON_BYTES) return null
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
        if (!directory.exists() && !directory.mkdirs()) {
            bitmap.recycle()
            return null
        }

        val target = cacheFile(packageName, version)
        val temporary = File(directory, target.name + ".tmp")
        return try {
            temporary.outputStream().use { it.write(bytes) }
            if (target.exists()) target.delete()
            if (!temporary.renameTo(target)) {
                temporary.delete()
                bitmap.recycle()
                return null
            }
            val prefix = packageKey(packageName) + "-"
            directory.listFiles().orEmpty()
                .filter { it.isFile && it.name.startsWith(prefix) && it != target }
                .forEach { it.delete() }
            bitmap
        } catch (_: Exception) {
            temporary.delete()
            bitmap.recycle()
            null
        }
    }

    fun retainPackages(installedPackages: Set<String>) {
        if (!directory.isDirectory) return
        val allowedPrefixes = installedPackages.mapTo(mutableSetOf()) { packageKey(it) + "-" }
        directory.listFiles().orEmpty()
            .filter { it.isFile && it.name.endsWith(".png") &&
                allowedPrefixes.none { prefix -> it.name.startsWith(prefix) } }
            .forEach { it.delete() }
    }

    private fun cacheFile(packageName: String, version: String): File {
        val versionKey = sha256(version).take(16)
        return File(directory, packageKey(packageName) + "-" + versionKey + ".png")
    }

    private fun packageKey(packageName: String): String = sha256(packageName)

    private fun sha256(value: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(value.toByteArray(Charsets.UTF_8))
            .joinToString("") { byte -> "%02x".format(byte.toInt() and 0xff) }

    private companion object {
        const val MAX_ICON_BASE64_CHARS = 96 * 1024
        const val MAX_ICON_BYTES = 72 * 1024
    }
}
