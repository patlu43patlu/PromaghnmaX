package com.promagh.parent

import android.app.AlertDialog
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.util.Base64
import android.util.LruCache
import android.graphics.Typeface
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.View
import android.widget.CheckBox
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestoreException

private fun DocumentSnapshot.blockedApps(): List<String> =
    (get("blockedApps") as? List<*>)?.filterIsInstance<String>().orEmpty()

private fun MainActivity.showAppBlockError(error: Exception) {
    val denied = (error as? FirebaseFirestoreException)?.code ==
        FirebaseFirestoreException.Code.PERMISSION_DENIED
    toast(
        if (denied) "Ditolak Firestore Rules: izinkan blockedApps dan appBlockEnabled."
        else "Gagal mengatur blokir: ${error.localizedMessage}"
    )
}

internal fun MainActivity.bindInstantBlockSwitch(toggle: Switch) {
    val code = selectedChildCode ?: return
    val document = db.collection("pairingCodes").document(code)
    document.get()
        .addOnSuccessListener { snapshot ->
            toggle.isChecked = snapshot.getBoolean("appBlockEnabled") == true
            toggle.isEnabled = true
            toggle.setOnClickListener {
                val enabled = toggle.isChecked
                toggle.isEnabled = false
                document.update("appBlockEnabled", enabled)
                    .addOnSuccessListener {
                        toggle.isEnabled = true
                        toast(if (enabled) "Blokir aplikasi aktif." else "Blokir aplikasi nonaktif.")
                    }
                    .addOnFailureListener { error ->
                        toggle.isChecked = !enabled
                        toggle.isEnabled = true
                        showAppBlockError(error)
                    }
            }
        }
        .addOnFailureListener { showAppBlockError(it) }
}

internal fun MainActivity.openAppManagement() {
    val code = selectedChildCode ?: run {
        toast("Pilih perangkat anak terlebih dahulu.")
        return
    }
    val document = db.collection("pairingCodes").document(code)
    document.get()
        .addOnSuccessListener { snapshot ->
            if (isFinishing || isDestroyed) return@addOnSuccessListener
            val blocked = snapshot.blockedApps().toMutableSet()
            val names = linkedMapOf<String, String>()
            val iconPngByPackage = mutableMapOf<String, String>()
            val iconVersionByPackage = mutableMapOf<String, String>()
            // Prefer the split `deviceData/installedApps` document; fall back to
            // legacy root fields for older Child APKs.
            val installedApps = snapshot.get("installedApps") as? List<*>
                ?: snapshot.get("recentApps") as? List<*>
                ?: emptyList<Any>()
            fun populateInventory(items: List<*>): Boolean {
                var changed = false
                items.forEach { item ->
                    val app = item as? Map<*, *> ?: return@forEach
                    val packageName = (app["packageName"] as? String)?.takeIf { it.isNotBlank() }
                        ?: return@forEach
                    val nextName = (app["appName"] as? String)?.takeIf { it.isNotBlank() }
                        ?: packageName
                    if (names[packageName] != nextName) {
                        names[packageName] = nextName
                        changed = true
                    }
                    (app["iconPng"] as? String)?.takeIf { it.isNotBlank() }?.let {
                        if (iconPngByPackage[packageName] != it) {
                            iconPngByPackage[packageName] = it
                            changed = true
                        }
                    }
                    (app["iconVersion"] as? String)?.let {
                        iconVersionByPackage[packageName] = it
                    }
                }
                return changed
            }
            populateInventory(installedApps)
            val installedPackages = names.keys.toMutableSet()
            // Previously blocked packages remain available even when uninstalled.
            blocked.forEach { if (it !in names) names[it] = it }
            val density = resources.displayMetrics.density
            fun dp(value: Int): Int = (value * density).toInt()
            val iconCache = object : LruCache<String, Bitmap>(3 * 1024 * 1024) {
                override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
            }
            fun loadAppIcon(packageName: String): Bitmap? {
                iconCache.get(packageName)?.let { return it }
                val encoded = iconPngByPackage[packageName] ?: return null
                return try {
                    val bytes = Base64.decode(encoded, Base64.DEFAULT)
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.also {
                        iconCache.put(packageName, it)
                    }
                } catch (_: Exception) {
                    null
                }
            }
            val content = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(20), dp(8), dp(20), dp(4))
            }
            val search = EditText(this).apply {
                hint = "Cari nama atau package name"
                setSingleLine(true)
                textSize = 14f
                setPadding(dp(12), dp(10), dp(12), dp(10))
                background = rounded(page, 14).also {
                    it.setStroke(dp(1), Color.rgb(226, 236, 248))
                }
            }
            val addPackage = TextView(this).apply {
                text = "+  Tambah Package Name"
                textSize = 14f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(blue)
                gravity = android.view.Gravity.CENTER_VERTICAL
                setPadding(dp(14), 0, dp(14), 0)
                minHeight = dp(46)
                background = rounded(pastelBlue, 14)
                isClickable = true
                isFocusable = true
                applyPressFeedback(this)
            }
            val count = TextView(this).apply {
                setTextColor(muted)
                textSize = 12f
                setPadding(dp(2), dp(10), 0, dp(8))
            }
            val list = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
            }
            val scroll = ScrollView(this).apply {
                isFillViewport = true
                clipToPadding = false
                addView(
                    list,
                    FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT,
                        FrameLayout.LayoutParams.WRAP_CONTENT
                    )
                )
            }
            content.addView(search, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(10) })
            content.addView(addPackage, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(46)
            ))
            content.addView(count, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ))
            content.addView(scroll, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(420)
            ))

            fun renderChoices(query: String) {
                list.removeAllViews()
                val entries = names.entries
                    .filter {
                        it.value.contains(query, ignoreCase = true) ||
                            it.key.contains(query, ignoreCase = true)
                    }
                    .sortedWith(compareBy<Map.Entry<String, String>>(
                        { it.value.lowercase() },
                        { it.key }
                    ))
                count.text = "${entries.size} dari ${names.size} aplikasi"
                if (entries.isEmpty()) {
                    list.addView(TextView(this).apply {
                        text = "Aplikasi tidak ditemukan."
                        setTextColor(muted)
                        textSize = 13f
                        setPadding(dp(4), dp(20), dp(4), dp(20))
                    })
                    return
                }

                entries.chunked(2).forEachIndexed { rowIndex, rowEntries ->
                    val row = LinearLayout(this).apply {
                        orientation = LinearLayout.HORIZONTAL
                    }
                    rowEntries.forEachIndexed { columnIndex, entry ->
                        val packageName = entry.key
                        val isInstalled = packageName in installedPackages
                        val displayName = if (isInstalled) entry.value else packageName
                        val item = LinearLayout(this).apply {
                            orientation = LinearLayout.VERTICAL
                            gravity = android.view.Gravity.CENTER_VERTICAL
                            setPadding(dp(10), dp(8), dp(10), dp(8))
                            minimumHeight = dp(88)
                            isClickable = true
                            isFocusable = true
                            applyPressFeedback(this)
                        }
                        val top = LinearLayout(this).apply {
                            orientation = LinearLayout.HORIZONTAL
                            gravity = android.view.Gravity.CENTER_VERTICAL
                        }
                        val appIcon = loadAppIcon(packageName)
                        val iconView = ImageView(this).apply {
                            scaleType = ImageView.ScaleType.FIT_CENTER
                            if (appIcon != null) {
                                setImageBitmap(appIcon)
                            } else {
                                // Placeholder is shown only when the Child has not
                                // supplied a usable PNG; real app icons remain preferred.
                                setImageResource(android.R.drawable.sym_def_app_icon)
                                alpha = 0.55f
                            }
                        }
                        top.addView(iconView, LinearLayout.LayoutParams(dp(36), dp(36)))
                        val spacer = View(this)
                        top.addView(spacer, LinearLayout.LayoutParams(0, 1, 1f))
                        val checkbox = CheckBox(this).apply {
                            isChecked = packageName in blocked
                            buttonTintList = ColorStateList.valueOf(blue)
                            setPadding(0, 0, 0, 0)
                            setOnCheckedChangeListener { button, checked ->
                                if (checked && packageName !in blocked && blocked.size >= 200) {
                                    button.isChecked = false
                                    toast("Maksimal 200 package name dapat diblokir.")
                                } else if (checked) {
                                    blocked.add(packageName)
                                } else {
                                    blocked.remove(packageName)
                                }
                            }
                        }
                        top.addView(checkbox, LinearLayout.LayoutParams(
                            dp(34), dp(42)
                        ))
                        item.addView(top, LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT, dp(38)
                        ))
                        item.addView(TextView(this).apply {
                            text = displayName
                            setTextColor(ink)
                            textSize = 12f
                            typeface = Typeface.DEFAULT_BOLD
                            maxLines = 2
                            ellipsize = android.text.TextUtils.TruncateAt.END
                        }, LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT
                        ))
                        if (displayName != packageName) {
                            item.addView(TextView(this).apply {
                                text = packageName
                                setTextColor(muted)
                                textSize = 10f
                                maxLines = 2
                                ellipsize = android.text.TextUtils.TruncateAt.END
                                setPadding(0, dp(3), 0, 0)
                            }, LinearLayout.LayoutParams(
                                LinearLayout.LayoutParams.MATCH_PARENT,
                                LinearLayout.LayoutParams.WRAP_CONTENT
                            ))
                        }
                        item.setOnClickListener { checkbox.isChecked = !checkbox.isChecked }
                        val params = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                            if (columnIndex == 0) rightMargin = dp(5)
                            else leftMargin = dp(5)
                        }
                        row.addView(item, params)
                        item.alpha = 0f
                        item.translationY = dp(5).toFloat()
                        item.animate().alpha(1f).translationY(0f)
                            .setStartDelay((rowIndex * 28L) + (columnIndex * 18L))
                            .setDuration(180L)
                            .start()
                    }
                    if (rowEntries.size == 1) {
                        row.addView(View(this), LinearLayout.LayoutParams(0, dp(88), 1f).apply {
                            leftMargin = dp(5)
                        })
                    }
                    list.addView(row, LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ))
                    if (rowIndex < (entries.size + 1) / 2 - 1) {
                        list.addView(View(this).apply {
                            setBackgroundColor(Color.rgb(226, 236, 248))
                        }, LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT, dp(1)
                        ).apply {
                            topMargin = dp(3)
                            bottomMargin = dp(3)
                        })
                    }
                }
            }

            addPackage.setOnClickListener {
                val packageInput = EditText(this).apply {
                    hint = "contoh: com.example.game"
                    inputType = InputType.TYPE_CLASS_TEXT or
                        InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                    setSingleLine(true)
                    textSize = 14f
                }
                val inputContainer = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(22), dp(8), dp(22), dp(4))
                    addView(packageInput, LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ))
                }
                val addDialog = AlertDialog.Builder(this)
                    .setTitle("Tambah Package Name")
                    .setMessage("Masukkan package name aplikasi yang ingin ditambahkan.")
                    .setView(inputContainer)
                    .setNegativeButton("Batal", null)
                    .setPositiveButton("Tambah", null)
                    .create()
                addDialog.show()
                stylePromaghDialog(addDialog)
                addDialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                    val packageName = packageInput.text.toString().trim()
                    val validPackage = packageName.length <= 255 &&
                        packageName.matches(Regex("[A-Za-z_][A-Za-z0-9_]*(\\.[A-Za-z_][A-Za-z0-9_]*)+"))
                    when {
                        !validPackage -> toast("Format package name tidak valid.")
                        packageName in names -> toast("Package name sudah ada di daftar.")
                        blocked.size >= 200 -> toast("Maksimal 200 package name dapat diblokir.")
                        else -> {
                            names[packageName] = packageName
                            blocked.add(packageName)
                            renderChoices(search.text.toString().trim())
                            toast("Package name ditambahkan dan dipilih untuk diblokir.")
                            addDialog.dismiss()
                        }
                    }
                }
            }

            search.addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    renderChoices(s?.toString().orEmpty().trim())
                }
                override fun afterTextChanged(s: Editable?) = Unit
            })
            renderChoices("")

            val dialog = AlertDialog.Builder(this)
                .setTitle("Pilih aplikasi yang diblokir")
                .setView(content)
                .setNegativeButton("Batal", null)
                .setPositiveButton("Simpan", null)
                .create()
            dialog.show()
            stylePromaghDialog(dialog)
            val installedAppsRegistration = document.collection("deviceData")
                .document("installedApps")
                .addSnapshotListener { latest, error ->
                    if (error != null || latest == null || !latest.exists() || !dialog.isShowing) {
                        return@addSnapshotListener
                    }
                    val latestApps = latest.get("items") as? List<*> ?: return@addSnapshotListener
                val nextNames = linkedMapOf<String, String>()
                val nextIcons = mutableMapOf<String, String>()
                val nextVersions = mutableMapOf<String, String>()
                latestApps.forEach { item ->
                    val app = item as? Map<*, *> ?: return@forEach
                    val packageName = (app["packageName"] as? String)?.takeIf { it.isNotBlank() }
                        ?: return@forEach
                    nextNames[packageName] = (app["appName"] as? String)?.takeIf { it.isNotBlank() }
                        ?: packageName
                    (app["iconPng"] as? String)?.takeIf { it.isNotBlank() }?.let {
                        nextIcons[packageName] = it
                    }
                    (app["iconVersion"] as? String)?.let {
                        nextVersions[packageName] = it
                    }
                }

                var changed = installedPackages != nextNames.keys
                installedPackages.filter { it !in nextNames }.forEach { packageName ->
                    if (packageName !in blocked) names.remove(packageName)
                    iconPngByPackage.remove(packageName)
                    iconVersionByPackage.remove(packageName)
                    iconCache.remove(packageName)
                }
                nextNames.forEach { (packageName, appName) ->
                    if (names[packageName] != appName) changed = true
                    names[packageName] = appName
                }
                blocked.forEach { if (it !in names) names[it] = it }

                nextNames.keys.forEach { packageName ->
                    val nextVersion = nextVersions[packageName]
                    val oldVersion = iconVersionByPackage[packageName]
                    val nextIcon = nextIcons[packageName]
                    if (oldVersion != null && nextVersion != null &&
                        oldVersion != nextVersion && nextIcon == null) {
                        iconPngByPackage.remove(packageName)
                        iconCache.remove(packageName)
                        changed = true
                    }
                    if (nextIcon != null && iconPngByPackage[packageName] != nextIcon) {
                        iconPngByPackage[packageName] = nextIcon
                        iconCache.remove(packageName)
                        changed = true
                    }
                    if (nextVersion != null) iconVersionByPackage[packageName] = nextVersion
                }
                installedPackages.clear()
                installedPackages.addAll(nextNames.keys)
                if (changed) renderChoices(search.text.toString().trim())
            }
            dialog.setOnDismissListener {
                installedAppsRegistration.remove()
                iconCache.evictAll()
            }
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener { button ->
                button.isEnabled = false
                document.update("blockedApps", blocked.toList())
                    .addOnSuccessListener {
                        dialog.dismiss()
                        toast("Tersimpan. Berlaku saat Blokir Instan aktif.")
                    }
                    .addOnFailureListener { error ->
                        button.isEnabled = true
                        showAppBlockError(error)
                    }
            }
        }
        .addOnFailureListener { showAppBlockError(it) }
}
