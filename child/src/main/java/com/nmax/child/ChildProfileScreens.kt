package com.nmax.child

import android.app.Activity
import com.nmax.child.MainActivity.PermissionStep
import android.app.Dialog
import android.app.DatePickerDialog
import android.app.ActivityManager
import android.accessibilityservice.AccessibilityServiceInfo
import android.app.AlarmManager
import android.app.AppOpsManager
import android.content.Context
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.media.projection.MediaProjectionManager
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.PowerManager
import android.os.Looper
import android.provider.Settings
import android.telephony.TelephonyManager
import android.view.Gravity
import android.view.View
import android.view.animation.AnimationUtils
import android.view.accessibility.AccessibilityManager
import android.widget.Button
import android.widget.GridLayout
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.ProgressBar
import android.widget.Toast
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration

internal fun MainActivity.showProfileSetup() {
    if (profileDialog?.isShowing == true) return
    val prefs = NmaxPreferences.get(this)
    var selectedAvatar = prefs.getString("child_avatar", avatars.first()) ?: avatars.first()
    var chosenDob = prefs.getString("child_dob", "") ?: ""
    val dialog = Dialog(this)
    profileDialog = dialog
    val panel = verticalCard().apply {
        setPadding(dp(22), dp(20), dp(22), dp(18))
    }
    panel.addView(text("Kenalan dulu yuk!", 23f, true))
    panel.addView(text("Lengkapi profil anak.", 13f).apply { setTextColor(0xFF7B8698.toInt()) })
    val avatarPreview = text(selectedAvatar, 42f).apply {
        gravity = Gravity.CENTER
        setPadding(0, dp(10), 0, dp(8))
    }
    panel.addView(avatarPreview)
    panel.addView(text("Pilih avatar", 13f, true))
    panel.addView(avatarGrid(selectedAvatar) { value ->
        selectedAvatar = value
        avatarPreview.text = value
    })
    val nameInput = EditText(this).apply {
        hint = "Nama anak"
        textSize = 16f
        setSingleLine(true)
        setText(prefs.getString("child_name", "") ?: "")
        background = roundedBackground(0xFFF3F5F9.toInt(), 14)
        setPadding(dp(14), dp(8), dp(14), dp(8))
    }
    panel.addView(nameInput, LinearLayout.LayoutParams(-1, dp(52)).apply { topMargin = dp(14) })
    lateinit var dobButton: Button
    dobButton = secondaryButton(if (chosenDob.isBlank()) "Tanggal lahir" else chosenDob) {
        val cal = java.util.Calendar.getInstance()
        DatePickerDialog(this, { _, year, month, day ->
            chosenDob = "%02d/%02d/%04d".format(day, month + 1, year)
            dobButtonLabelUpdate(dobButton, chosenDob)
        }, cal.get(java.util.Calendar.YEAR) - 10, cal.get(java.util.Calendar.MONTH),
            cal.get(java.util.Calendar.DAY_OF_MONTH)).show()
    }
    panel.addView(dobButton, LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(10) })
    panel.addView(primaryButton("OK") {
        val name = nameInput.text.toString().trim()
        if (name.isBlank()) {
            nameInput.error = "Nama belum diisi"
            return@primaryButton
        }
        if (chosenDob.isBlank()) {
            toast("Pilih tanggal lahir terlebih dahulu.")
            return@primaryButton
        }
        prefs.edit().putString("child_name", name.take(40))
            .putString("child_avatar", selectedAvatar)
            .putString("child_dob", chosenDob)
            .putBoolean("child_profile_ready", true)
            .putBoolean("permission_guide_done", false)
            .putInt("permission_step_index", 0).apply()
        dialog.dismiss()
        profileDialog = null
        permissionGuideActive = true
        showPermissions()
    }, LinearLayout.LayoutParams(-1, dp(50)).apply { topMargin = dp(16) })

    dialog.setContentView(panel)
    dialog.setCancelable(false)
    dialog.window?.apply {
        setBackgroundDrawableResource(android.R.color.transparent)
        setLayout(-1, -2)
        setGravity(Gravity.BOTTOM)
        addFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        attributes = attributes.apply { dimAmount = 0.35f }
    }
    dialog.show()
    dialog.window?.setLayout(-1, -2)
    dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
    animateScreenEntrance(panel, force = true)
}

internal fun MainActivity.dobButtonLabelUpdate(button: Button, value: String) {
    button.text = value
}

internal fun MainActivity.avatarGrid(selected: String, onSelect: (String) -> Unit): GridLayout {
    val grid = GridLayout(this).apply { columnCount = 3; rowCount = 3 }
    avatars.forEach { avatar ->
        val item = TextView(this).apply {
            text = avatar
            textSize = 27f
            gravity = Gravity.CENTER
            background = roundedBackground(
                if (avatar == selected) 0xFFE5EEFF.toInt() else 0xFFF3F5F9.toInt(), 18)
            setOnClickListener { onSelect(avatar) }
        }
        val params = GridLayout.LayoutParams().apply {
            width = 0
            height = dp(58)
            columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
            setMargins(dp(4), dp(4), dp(4), dp(4))
        }
        grid.addView(item, params)
    }
    return grid
}

internal fun MainActivity.showAvatarPicker() {
    val dialog = Dialog(this)
    val panel = verticalCard().apply { setPadding(dp(20), dp(18), dp(20), dp(18)) }
    panel.addView(text("Pilih avatar", 20f, true))
    val current = NmaxPreferences.get(this).getString("child_avatar", avatars.first()) ?: avatars.first()
    panel.addView(avatarGrid(current) { avatar ->
        NmaxPreferences.get(this).edit().putString("child_avatar", avatar).apply()
        dialog.dismiss()
        showHome()
    })
    panel.addView(secondaryButton("Tutup") { dialog.dismiss() })
    dialog.setContentView(panel)
    dialog.show()
    dialog.window?.apply {
        setBackgroundDrawableResource(android.R.color.transparent)
        setLayout(-1, -2)
        setGravity(Gravity.BOTTOM)
    }
    animateScreenEntrance(panel, force = true)
}

internal fun MainActivity.addProfileHeader(parent: LinearLayout, compact: Boolean) {
    val prefs = NmaxPreferences.get(this)
    val avatar = prefs.getString("child_avatar", avatars.first()) ?: avatars.first()
    val name = prefs.getString("child_name", "Anak") ?: "Anak"
    val dob = prefs.getString("child_dob", "") ?: ""
    val row = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }
    val icon = text(avatar, if (compact) 32f else 42f).apply {
        gravity = Gravity.CENTER
        background = roundedBackground(0xFFEAF0FA.toInt(), 50)
        setOnClickListener { showAvatarPicker() }
    }
    row.addView(icon, LinearLayout.LayoutParams(dp(if (compact) 58 else 72), dp(if (compact) 58 else 72)))
    val details = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    details.addView(text(name, if (compact) 17f else 20f, true))
    details.addView(text(dob, 12f).apply { setTextColor(0xFF7B8698.toInt()) })
    row.addView(details, LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = dp(14) })
    parent.addView(row)
}
