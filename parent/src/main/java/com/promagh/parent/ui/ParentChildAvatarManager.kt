package com.promagh.parent.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

/** Owns local Child avatar assets and the view used to display a Child avatar. */
internal class ParentChildAvatarManager(
    private val context: Context,
    private val dp: (Int) -> Int,
    private val rounded: (Int, Int) -> android.graphics.drawable.Drawable
) {
    private var localAssetsReady = false

    fun ensureLocalAssets() {
        if (localAssetsReady) return
        val avatarDir = File(context.filesDir, "avatars").apply { mkdirs() }
        val iconDir = File(context.filesDir, "icons").apply { mkdirs() }
        listOf("1.png", "2.png").forEach { name ->
            val target = File(avatarDir, name)
            if (!target.exists()) try {
                context.assets.open("avatars/$name").use { input ->
                    FileOutputStream(target).use { output -> input.copyTo(output) }
                }
            } catch (_: Exception) {}
        }
        listOf("baterai.png", "wifi-router.png", "signal.png").forEach { name ->
            val target = File(iconDir, name)
            if (!target.exists()) try {
                context.assets.open("icons/$name").use { input ->
                    FileOutputStream(target).use { output -> input.copyTo(output) }
                }
            } catch (_: Exception) {}
        }
        localAssetsReady = true
    }

    private fun decodeAvatarBitmap(file: File): Bitmap? {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            val options = BitmapFactory.Options().apply {
                inSampleSize = if (bounds.outWidth > 512 || bounds.outHeight > 512) 4 else 1
                inPreferredConfig = Bitmap.Config.RGB_565
            }
            BitmapFactory.decodeFile(file.absolutePath, options)
        } catch (_: Exception) { null }
    }

    fun childAvatar(code: String?, sizeDp: Int): View {
        ensureLocalAssets()
        val avatar = ImageView(context).apply {
            layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = rounded(Color.WHITE, 50)
            clipToOutline = true
        }
        val uriText = code?.let {
            context.getSharedPreferences("child_photos", Context.MODE_PRIVATE).getString(it, null)
        }
        val avatarId = code?.let {
            context.getSharedPreferences("child_avatars", Context.MODE_PRIVATE).getString(it, null)
        }
        val avatarFile = avatarId?.let { File(File(context.filesDir, "avatars"), it) }
        if (!uriText.isNullOrBlank()) {
            try {
                avatar.setImageURI(Uri.parse(uriText))
                if (avatar.drawable == null) throw IOException("Foto lokal tidak tersedia")
            } catch (_: Exception) {
                if (avatarFile?.isFile == true) avatar.setImageBitmap(decodeAvatarBitmap(avatarFile))
                else avatar.setImageResource(android.R.drawable.ic_menu_myplaces)
            }
        } else if (avatarFile?.isFile == true) {
            avatar.setImageBitmap(BitmapFactory.decodeFile(avatarFile.absolutePath))
        } else {
            avatar.setImageResource(android.R.drawable.ic_menu_myplaces)
            avatar.setColorFilter(Color.WHITE)
            avatar.background = rounded(Color.rgb(35, 72, 205), 50)
        }
        return avatar
    }
}
