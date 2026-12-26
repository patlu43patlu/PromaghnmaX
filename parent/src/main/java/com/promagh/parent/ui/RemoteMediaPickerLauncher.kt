package com.promagh.parent.ui

import android.app.Activity
import android.content.Intent
import android.os.Build

/** Opens the appropriate Android picker for remote media transfers. */
internal class RemoteMediaPickerLauncher(
    private val activity: Activity,
    private val requestCode: Int,
    private val pendingCode: () -> String?,
    private val setPendingMode: (String) -> Unit,
    private val setPendingExtensions: (Set<String>?) -> Unit,
    private val toast: (String) -> Unit
) {
    fun launch(
        mode: String,
        mimeType: String,
        extraMimeTypes: Array<String>? = null,
        allowedExtensions: Set<String>? = null
    ) {
        if (pendingCode().isNullOrBlank()) {
            toast("Koneksi nmaX tidak tersedia.")
            return
        }
        setPendingMode(mode)
        setPendingExtensions(allowedExtensions)
        val picker = if (allowedExtensions != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Intent(android.provider.MediaStore.ACTION_PICK_IMAGES).apply {
                type = "*/*"
                putExtra(android.provider.MediaStore.EXTRA_PICK_IMAGES_MAX, 1)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        } else {
            Intent(Intent.ACTION_GET_CONTENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = mimeType
                if (!extraMimeTypes.isNullOrEmpty()) putExtra(Intent.EXTRA_MIME_TYPES, extraMimeTypes)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
        try {
            activity.startActivityForResult(picker, requestCode)
        } catch (_: Exception) {
            setPendingExtensions(null)
            toast("Pemilih file tidak tersedia di perangkat ini.")
        }
    }
}
