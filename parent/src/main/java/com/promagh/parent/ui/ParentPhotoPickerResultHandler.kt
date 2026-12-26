package com.promagh.parent.ui

import android.app.Activity
import android.content.Intent

/**
 * Handles the result of the local child-photo picker.
 * Keeps URI permission and local preference behavior outside MainActivity.
 */
internal class ParentPhotoPickerResultHandler(
    private val activity: Activity,
    private val pendingCode: () -> String?,
    private val clearPendingCode: () -> Unit,
    private val onPhotoUpdated: () -> Unit,
    private val showToast: (String) -> Unit
) {
    fun handle(
        requestCode: Int,
        resultCode: Int,
        data: Intent?,
        photoPickerRequest: Int
    ): Boolean {
        if (requestCode != photoPickerRequest) return false

        if (resultCode == Activity.RESULT_OK && data?.data != null) {
            val uri = data.data ?: return true
            val code = pendingCode()
            try {
                activity.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: Exception) {
                // Some document providers do not grant persistable permissions.
            }

            if (code != null) {
                activity.getSharedPreferences("child_photos", Activity.MODE_PRIVATE)
                    .edit()
                    .putString(code, uri.toString())
                    .apply()
                showToast("Foto anak diperbarui di HP ini.")
                onPhotoUpdated()
            }
        }

        clearPendingCode()
        return true
    }
}
