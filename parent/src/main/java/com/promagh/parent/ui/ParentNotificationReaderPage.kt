package com.promagh.parent.ui

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Color
import android.graphics.BitmapFactory
import android.util.Base64
import android.text.TextUtils
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.widget.CheckBox
import android.widget.EditText
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.LinearLayout
import android.widget.ImageView
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query

/** Activity-scoped installed-app forwarding controls. */
internal class ParentNotificationReaderPage(
    private val activity: Activity,
    private val db: FirebaseFirestore,
    private val root: LinearLayout,
    private val selectedCode: () -> String?,
    private val ink: Int,
    private val muted: Int,
    private val blue: Int,
    private val dp: (Int) -> Int,
    private val rounded: (Int, Int) -> android.graphics.drawable.GradientDrawable,
    private val label: (String, Float, Int, Boolean) -> TextView,
    private val onClose: () -> Unit
) {
    private var registration: ListenerRegistration? = null
    private var records: List<com.google.firebase.firestore.DocumentSnapshot> = emptyList()
    private var settingsRegistration: ListenerRegistration? = null
    private var catalogRegistration: ListenerRegistration? = null
    private var catalogApps: List<Triple<String, String, String?>> = emptyList()
    private val enabledByPackage = mutableMapOf<String, Boolean>()
    private var allAppsEnabled = false
    private var settingsReady = false
    private var settingsError: String? = null
    private var catalogLoaded = false
    private var catalogError: String? = null
    private var content: LinearLayout? = null
    private var markAllReadInProgress = false
    private val selectedNotificationIds = linkedSetOf<String>()
    private var selectionMode = false
    private var searchQuery = ""

    fun show() {
        val code = selectedCode()
        if (code.isNullOrBlank()) {
            Toast.makeText(activity, "Pilih perangkat nmaX terlebih dahulu.", Toast.LENGTH_LONG).show()
            return
        }
        release()
        catalogApps = emptyList()
        records = emptyList()
        selectedNotificationIds.clear()
        selectionMode = false
        searchQuery = ""
        enabledByPackage.clear()
        allAppsEnabled = false
        settingsReady = false
        settingsError = null
        catalogLoaded = false
        catalogError = null
        root.removeAllViews()
        root.setBackgroundColor(Color.rgb(244, 247, 253))
        val page = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(14), dp(18), dp(18))
        }
        val top = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val back = TextView(activity).apply {
            text = "‹"
            textSize = 32f
            setTextColor(blue)
            gravity = Gravity.CENTER
            contentDescription = "Kembali ke dashboard"
            setPadding(dp(8), 0, dp(14), 0)
            setOnClickListener { close() }
        }
        top.addView(back, LinearLayout.LayoutParams(dp(42), dp(48)))
        val heading = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        heading.addView(label("Pemantauan Notifikasi", 17f, ink, true))
        top.addView(heading, LinearLayout.LayoutParams(0, -2, 1f))
        val settingsButton = TextView(activity).apply {
            text = "☷"
            textSize = 22f
            gravity = Gravity.CENTER
            setTextColor(ink)
            contentDescription = "Pengaturan aplikasi notifikasi"
            setPadding(dp(10), 0, dp(4), 0)
            setOnClickListener { showAppFilterDialog() }
        }
        top.addView(settingsButton, LinearLayout.LayoutParams(dp(42), dp(44)))
        page.addView(top)

        val search = EditText(activity).apply {
            hint = "Pencarian"
            textSize = 13f
            singleLine = true
            setTextColor(ink)
            setHintTextColor(muted)
            background = rounded(Color.rgb(235, 237, 243), dp(24))
            setPadding(dp(15), dp(2), dp(15), dp(2))
            setCompoundDrawablesWithIntrinsicBounds(android.R.drawable.ic_menu_search, 0, 0, 0)
            compoundDrawablePadding = dp(8)
            setText(searchQuery)
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    searchQuery = s?.toString().orEmpty()
                    renderControls()
                }
                override fun afterTextChanged(s: Editable?) = Unit
            })
        }
        page.addView(search, LinearLayout.LayoutParams(-1, dp(42)).apply {
            topMargin = dp(10)
            bottomMargin = dp(8)
        })
        // Keep the title and search field fixed while the notification list scrolls independently.
        val scroll = ScrollView(activity).apply {
            isFillViewport = false
            clipToPadding = false
            setPadding(0, 0, 0, dp(12))
        }
        val body = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        content = body
        scroll.addView(body, LinearLayout.LayoutParams(-1, -2))
        page.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(page, LinearLayout.LayoutParams(-1, -1))

        val pairing = db.collection("pairingCodes").document(code)
        catalogRegistration = pairing.collection("notificationAppCatalog")
            .orderBy("appName", Query.Direction.ASCENDING)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    catalogError = "Daftar aplikasi belum dapat dimuat. Periksa aturan Firestore."
                    renderControls()
                    return@addSnapshotListener
                }
                catalogError = null
                catalogLoaded = true
                catalogApps = snapshot?.documents.orEmpty().mapNotNull { doc ->
                    val name = doc.getString("appName")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                    Triple(doc.id, name, doc.getString("iconPng"))
                }.sortedBy { it.second.lowercase() }
                renderControls()
            }
        settingsRegistration = pairing.collection("notificationAppSettings")
            .addSnapshotListener { snapshot, error ->
                if (error != null || snapshot == null) {
                    settingsReady = false
                    settingsError = "Pengaturan belum dapat dimuat. Periksa koneksi dan aturan Firebase."
                    renderControls()
                    return@addSnapshotListener
                }
                settingsError = null
                enabledByPackage.clear()
                snapshot.documents.forEach { doc ->
                    if (doc.id != ALL_APPS_SETTING_ID) {
                        enabledByPackage[doc.id] = doc.getBoolean("enabled") == true
                    }
                }
                allAppsEnabled = snapshot.documents
                    .firstOrNull { it.id == ALL_APPS_SETTING_ID }
                    ?.getBoolean("enabled") == true
                settingsReady = true
                renderControls()
                markVisibleNotificationsAsRead()
            }
        registration = pairing.collection("notifications")
            .orderBy("postedAt", Query.Direction.DESCENDING)
            .limit(100)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    showMessage("Notifikasi belum dapat dimuat. Periksa koneksi dan aturan Firebase.")
                    return@addSnapshotListener
                }
                records = snapshot?.documents.orEmpty()
                renderControls()
                markVisibleNotificationsAsRead()
            }
    }

    private fun markVisibleNotificationsAsRead() {
        if (!settingsReady || markAllReadInProgress) return
        val code = selectedCode()?.takeIf { it.isNotBlank() } ?: return
        val visibleUnread = records.filter { doc ->
            doc.getBoolean("read") == false &&
                (allAppsEnabled || doc.getString("packageName") in enabledByPackage.filterValues { it }.keys)
        }
        if (visibleUnread.isEmpty()) return

        // The badge counts the same 100 newest records, so mark that same visible set as read.
        val batch = db.batch()
        visibleUnread.forEach { doc ->
            batch.update(doc.reference, "read", true)
        }
        markAllReadInProgress = true
        batch.commit()
            .addOnSuccessListener { markAllReadInProgress = false }
            .addOnFailureListener {
                markAllReadInProgress = false
                Toast.makeText(activity, "Nilai notifikasi gagal dikosongkan. Coba buka ikon notifikasi lagi.", Toast.LENGTH_SHORT).show()
            }
    }

    private fun renderControls() {
        val target = content ?: return
        target.removeAllViews()
        val selectedPackages = enabledByPackage.filterValues { it }.keys
        val allowed = records.filter { doc ->
            allAppsEnabled || doc.getString("packageName") in selectedPackages
        }
        val query = searchQuery.trim().lowercase(java.util.Locale.ROOT)
        val visible = allowed.filter { doc ->
            query.isBlank() || listOf(
                doc.getString("appName").orEmpty(),
                doc.getString("title").orEmpty(),
                doc.getString("body").orEmpty()
            ).any { it.lowercase(java.util.Locale.ROOT).contains(query) }
        }

        selectedNotificationIds.retainAll(allowed.map { it.id }.toSet())
        if (selectedNotificationIds.isEmpty()) selectionMode = false

        if (selectionMode) {
            val selectionBar = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(13), dp(10), dp(13), dp(10))
                background = rounded(Color.rgb(255, 240, 242), dp(16))
            }
            selectionBar.addView(label("${selectedNotificationIds.size} dipilih", 14f, Color.rgb(151, 65, 78), true),
                LinearLayout.LayoutParams(0, -2, 1f))
            val selectAll = TextView(activity).apply {
                text = if (selectedNotificationIds.size == visible.size) "Batal pilih semua" else "Pilih semua"
                textSize = 12f
                setTextColor(Color.rgb(177, 76, 91))
                setPadding(dp(7), dp(8), dp(7), dp(8))
                setOnClickListener {
                    if (selectedNotificationIds.size == visible.size) selectedNotificationIds.clear()
                    else selectedNotificationIds.addAll(visible.map { it.id })
                    renderControls()
                }
            }
            selectionBar.addView(selectAll)
            val cancelSelection = TextView(activity).apply {
                text = "Batal"
                textSize = 12f
                setTextColor(muted)
                setPadding(dp(7), dp(8), 0, dp(8))
                setOnClickListener {
                    selectedNotificationIds.clear()
                    selectionMode = false
                    renderControls()
                }
            }
            selectionBar.addView(cancelSelection)
            target.addView(selectionBar, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
            val deleteSelected = TextView(activity).apply {
                text = "Hapus ${selectedNotificationIds.size} pilihan"
                textSize = 13f
                typeface = android.graphics.Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
                setPadding(dp(14), dp(12), dp(14), dp(12))
                background = rounded(Color.rgb(197, 91, 105), dp(15))
                setOnClickListener { if (selectedNotificationIds.isNotEmpty()) showDeleteSelectedConfirmation() }
            }
            target.addView(deleteSelected, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
        }

        if (!settingsReady) {
            target.addView(label(settingsError ?: "Memuat notifikasi…", 13f, muted, false)
                .apply { setPadding(dp(4), dp(16), dp(4), dp(12)) })
            return
        }
        if (!allAppsEnabled && selectedPackages.isEmpty()) {
            target.addView(label("Belum ada aplikasi yang dipilih. Buka pengaturan untuk memilih aplikasi.", 13f, muted, false)
                .apply { setPadding(dp(4), dp(16), dp(4), dp(12)) })
            return
        }
        if (visible.isEmpty()) {
            target.addView(label(
                if (query.isNotBlank()) "Tidak ada notifikasi yang cocok dengan pencarian."
                else "Belum ada notifikasi dari aplikasi yang dipilih.",
                13f, muted, false
            ).apply { setPadding(dp(4), dp(16), dp(4), dp(12)) })
            return
        }

        val today = java.util.Calendar.getInstance()
        val yesterday = (today.clone() as java.util.Calendar).apply { add(java.util.Calendar.DAY_OF_YEAR, -1) }
        fun dayKey(millis: Long): String {
            val c = java.util.Calendar.getInstance().apply { timeInMillis = millis }
            return "${c.get(java.util.Calendar.YEAR)}-${c.get(java.util.Calendar.DAY_OF_YEAR)}"
        }
        val todayKey = dayKey(today.timeInMillis)
        val yesterdayKey = dayKey(yesterday.timeInMillis)
        val groups = visible.groupBy { doc ->
            val millis = doc.getLong("postedAt") ?: doc.getTimestamp("postedAt")?.toDate()?.time ?: 0L
            dayKey(millis)
        }
        val sortedGroups = groups.entries.sortedByDescending { entry ->
            entry.value.maxOfOrNull { it.getLong("postedAt") ?: it.getTimestamp("postedAt")?.toDate()?.time ?: 0L } ?: 0L
        }
        sortedGroups.forEach { (key, docs) ->
            val newest = docs.maxOfOrNull { it.getLong("postedAt") ?: it.getTimestamp("postedAt")?.toDate()?.time ?: 0L } ?: 0L
            val headingText = when (key) {
                todayKey -> "Hari ini"
                yesterdayKey -> "Kemarin"
                else -> java.text.SimpleDateFormat("EEEE, dd MMMM", java.util.Locale("id", "ID"))
                    .format(java.util.Date(newest))
            }
            target.addView(label(headingText, 11f, muted, false).apply {
                setPadding(dp(3), dp(9), 0, dp(3))
            })
            docs.sortedByDescending { it.getLong("postedAt") ?: it.getTimestamp("postedAt")?.toDate()?.time ?: 0L }
                .forEach { doc ->
                    val app = doc.getString("appName").orEmpty().ifBlank { "Aplikasi" }
                    val title = doc.getString("title").orEmpty()
                    val body = doc.getString("body").orEmpty()
                    val isRead = doc.getBoolean("read") == true
                    val postedAtMillis = doc.getLong("postedAt") ?: doc.getTimestamp("postedAt")?.toDate()?.time
                    val pkg = doc.getString("packageName").orEmpty()
                    val iconEncoded = catalogApps.firstOrNull { it.first == pkg }?.third
                    val selected = doc.id in selectedNotificationIds
                    val card = LinearLayout(activity).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        setPadding(dp(11), dp(10), dp(12), dp(10))
                        background = rounded(
                            if (selected) Color.rgb(252, 228, 231) else Color.WHITE,
                            dp(16)
                        )
                        setOnClickListener {
                            if (selectionMode) {
                                if (selected) selectedNotificationIds.remove(doc.id) else selectedNotificationIds.add(doc.id)
                                if (selectedNotificationIds.isEmpty()) selectionMode = false
                                renderControls()
                            } else {
                                showNotificationDetail(app, title, body, doc)
                                if (!isRead) doc.reference.update("read", true)
                                    .addOnFailureListener {
                                        Toast.makeText(activity, "Status sudah dibaca gagal diperbarui.", Toast.LENGTH_SHORT).show()
                                    }
                            }
                        }
                        setOnLongClickListener {
                            selectionMode = true
                            selectedNotificationIds.add(doc.id)
                            renderControls()
                            true
                        }
                    }
                    val icon = ImageView(activity).apply {
                        scaleType = ImageView.ScaleType.FIT_CENTER
                        val bitmap = iconEncoded?.let {
                            try {
                                val bytes = Base64.decode(it, Base64.DEFAULT)
                                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                            } catch (_: Exception) { null }
                        }
                        if (bitmap != null) setImageBitmap(bitmap)
                        else setImageResource(android.R.drawable.sym_def_app_icon)
                    }
                    card.addView(icon, LinearLayout.LayoutParams(dp(34), dp(34)).apply {
                        rightMargin = dp(10)
                    })
                    val textColumn = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
                    val appRow = LinearLayout(activity).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                    }
                    appRow.addView(label(app, 11f, ink, true), LinearLayout.LayoutParams(0, -2, 1f))
                    if (postedAtMillis != null && postedAtMillis > 0L) {
                        appRow.addView(label(
                            java.text.SimpleDateFormat("HH:mm", java.util.Locale("id", "ID"))
                                .format(java.util.Date(postedAtMillis)),
                            10f, muted, false
                        ))
                    }
                    textColumn.addView(appRow)
                    if (title.isNotBlank()) textColumn.addView(label(title, 13f, ink, true).apply {
                        maxLines = 1
                        ellipsize = TextUtils.TruncateAt.END
                        setPadding(0, dp(3), 0, 0)
                    })
                    if (body.isNotBlank()) textColumn.addView(label(body, 12f, muted, false).apply {
                        maxLines = 2
                        ellipsize = TextUtils.TruncateAt.END
                        setPadding(0, dp(2), 0, 0)
                    })
                    if (!isRead) textColumn.addView(label("Belum dibaca", 9f, blue, true).apply {
                        setPadding(0, dp(3), 0, 0)
                    })
                    card.addView(textColumn, LinearLayout.LayoutParams(0, -2, 1f))
                    target.addView(card, LinearLayout.LayoutParams(-1, -2).apply {
                        topMargin = dp(6)
                    })
                }
        }
    }

    private fun showDeleteSelectedConfirmation() {
        val selectedDocs = records.filter { it.id in selectedNotificationIds }
        if (selectedDocs.isEmpty()) {
            selectedNotificationIds.clear()
            selectionMode = false
            renderControls()
            return
        }
        val count = selectedDocs.size
        val dialog = AlertDialog.Builder(activity)
            .setTitle("Hapus $count notifikasi?")
            .setMessage("Sebanyak $count notifikasi terpilih akan dihapus secara permanen dari riwayat Promagh.")
            .setNegativeButton("Batal", null)
            .setPositiveButton("Hapus", null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener { button ->
                button.isEnabled = false
                val batch = db.batch()
                selectedDocs.forEach { batch.delete(it.reference) }
                batch.commit()
                    .addOnSuccessListener {
                        val deletedIds = selectedDocs.map { it.id }.toSet()
                        records = records.filterNot { it.id in deletedIds }
                        selectedNotificationIds.clear()
                        selectionMode = false
                        renderControls()
                        Toast.makeText(activity, "$count notifikasi berhasil dihapus.", Toast.LENGTH_SHORT).show()
                        dialog.dismiss()
                    }
                    .addOnFailureListener {
                        button.isEnabled = true
                        Toast.makeText(activity, "Notifikasi gagal dihapus. Periksa koneksi lalu coba lagi.", Toast.LENGTH_LONG).show()
                    }
            }
        }
        dialog.show()
        styleHyperOsDialog(dialog)
    }

    private fun styleHyperOsDialog(dialog: AlertDialog) {
        dialog.window?.setBackgroundDrawable(rounded(Color.rgb(250, 252, 255), dp(24)))
        val titleId = activity.resources.getIdentifier("alertTitle", "id", "android")
        dialog.findViewById<TextView>(titleId)?.apply {
            setTextColor(ink)
            textSize = 18f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
        }
        dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.apply {
            setTextColor(blue)
            isAllCaps = false
            textSize = 14f
        }
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE)?.apply {
            setTextColor(muted)
            isAllCaps = false
            textSize = 14f
        }
    }

    private fun showNotificationDetail(
        app: String,
        title: String,
        body: String,
        doc: com.google.firebase.firestore.DocumentSnapshot
    ) {
        val postedAtMillis = doc.getLong("postedAt") ?: doc.getTimestamp("postedAt")?.toDate()?.time
        val timeText = postedAtMillis?.takeIf { it > 0L }?.let {
            java.text.SimpleDateFormat("EEEE, dd MMMM yyyy • HH:mm", java.util.Locale("id", "ID"))
                .format(java.util.Date(it))
        }.orEmpty()
        val detail = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), dp(16))
        }
        detail.addView(label(app, 13f, blue, true))
        if (timeText.isNotBlank()) detail.addView(label(timeText, 11f, muted, false)
            .apply { setPadding(0, dp(4), 0, dp(12)) })
        detail.addView(label(body.ifBlank { "Notifikasi ini tidak menyertakan isi pesan." }, 15f, ink, false)
            .apply {
                setTextIsSelectable(true)
                setLineSpacing(dp(3).toFloat(), 1f)
            })
        val scroll = ScrollView(activity).apply {
            isFillViewport = true
            addView(detail)
        }
        val fullText = buildString {
            if (app.isNotBlank()) append(app).append("\n")
            if (title.isNotBlank()) append(title).append("\n")
            if (body.isNotBlank()) append(body)
        }.trim()
        val dialog = AlertDialog.Builder(activity)
            .setTitle(title.ifBlank { "Detail notifikasi" })
            .setView(scroll)
            .setNegativeButton("Salin", null)
            .setPositiveButton("Tutup", null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setOnClickListener {
                val clipboard = activity.getSystemService(Activity.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                clipboard.setPrimaryClip(android.content.ClipData.newPlainText("Notifikasi", fullText))
                Toast.makeText(activity, "Isi notifikasi disalin.", Toast.LENGTH_SHORT).show()
            }
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener { dialog.dismiss() }
        }
        dialog.show()
        styleHyperOsDialog(dialog)
        dialog.window?.setLayout(
            (activity.resources.displayMetrics.widthPixels * 0.92f).toInt(),
            (activity.resources.displayMetrics.heightPixels * 0.78f).toInt()
        )
    }

    private fun showAppFilterDialog() {
        if (!settingsReady) {
            Toast.makeText(activity, settingsError ?: "Pengaturan filter masih dimuat.", Toast.LENGTH_SHORT).show()
            return
        }
        val options = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(12), dp(20), dp(12))
        }
        val mode = RadioGroup(activity).apply { orientation = RadioGroup.VERTICAL }
        val allOption = RadioButton(activity).apply {
            text = "Semua aplikasi"
            textSize = 14f
            id = View.generateViewId()
        }
        val selectedOption = RadioButton(activity).apply {
            text = "Pilih aplikasi tertentu"
            textSize = 14f
            id = View.generateViewId()
        }
        mode.addView(allOption)
        mode.addView(selectedOption)
        allOption.isChecked = allAppsEnabled
        selectedOption.isChecked = !allAppsEnabled
        options.addView(mode)

        options.addView(label(
            "Atur notifikasi aplikasi yang akan dikirim dari nmaX ke Promagh. Pilih semua aplikasi atau tentukan sendiri dari daftar di bawah.",
            11f, muted, false
        ).apply { setPadding(0, dp(8), 0, dp(8)) })

        val appGrid = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        val checks = linkedMapOf<String, CheckBox>()
        catalogApps.chunked(4).forEach { rowApps ->
            val row = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.TOP
            }
            rowApps.forEach { (pkg, app, iconPng) ->
                val check = CheckBox(activity).apply {
                    isChecked = enabledByPackage[pkg] == true
                    isEnabled = true
                    buttonTintList = android.content.res.ColorStateList.valueOf(blue)
                    contentDescription = "Pilih $app"
                }
                checks[pkg] = check

                val tile = LinearLayout(activity).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    setPadding(dp(3), dp(8), dp(3), dp(6))
                    background = rounded(
                        if (check.isChecked) Color.rgb(232, 242, 255) else Color.TRANSPARENT,
                        dp(12)
                    )
                    isClickable = true
                    isFocusable = true
                }
                val icon = ImageView(activity).apply {
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    val childIcon = iconPng?.let { encoded ->
                        try {
                            val bytes = Base64.decode(encoded, Base64.DEFAULT)
                            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                        } catch (_: Exception) {
                            null
                        }
                    }
                    if (childIcon != null) {
                        setImageBitmap(childIcon)
                    } else {
                        try {
                            setImageDrawable(activity.packageManager.getApplicationIcon(pkg))
                        } catch (_: Exception) {
                            setImageResource(android.R.drawable.sym_def_app_icon)
                        }
                    }
                }
                tile.addView(icon, LinearLayout.LayoutParams(dp(42), dp(42)))
                tile.addView(TextView(activity).apply {
                    text = app
                    textSize = 10f
                    setTextColor(ink)
                    gravity = Gravity.CENTER
                    maxLines = 2
                    ellipsize = TextUtils.TruncateAt.END
                    setPadding(0, dp(4), 0, 0)
                }, LinearLayout.LayoutParams(-1, dp(34)))
                tile.addView(check, LinearLayout.LayoutParams(-2, dp(30)).apply {
                    gravity = Gravity.CENTER
                })
                check.setOnCheckedChangeListener { _, checked ->
                    tile.background = rounded(
                        if (checked) Color.rgb(232, 242, 255) else Color.TRANSPARENT,
                        dp(12)
                    )
                }
                tile.setOnClickListener { check.isChecked = !check.isChecked }
                row.addView(tile, LinearLayout.LayoutParams(0, -2, 1f))
            }
            repeat(4 - rowApps.size) {
                row.addView(View(activity), LinearLayout.LayoutParams(0, 1, 1f))
            }
            appGrid.addView(row, LinearLayout.LayoutParams(-1, -2))
        }
        if (catalogApps.isEmpty()) {
            appGrid.addView(label(
                catalogError ?: "Daftar aplikasi belum tersedia dari nmaX.",
                12f, muted, false
            ).apply { setPadding(0, dp(8), 0, dp(8)) })
        }
        val appScroll = ScrollView(activity).apply {
            isFillViewport = false
            addView(appGrid)
        }
        options.addView(appScroll, LinearLayout.LayoutParams(-1, dp(280)))
        val updateEnabled = {
            val enabled = selectedOption.isChecked && catalogApps.isNotEmpty()
            appScroll.alpha = if (enabled) 1f else 0.45f
            appScroll.isEnabled = enabled
            checks.values.forEach { it.isEnabled = enabled }
        }
        mode.setOnCheckedChangeListener { _, _ -> updateEnabled() }
        updateEnabled()

        val dialog = AlertDialog.Builder(activity)
            .setTitle("Pilih aplikasi")
            .setView(options)
            .setNegativeButton("Batal", null)
            .setPositiveButton("Simpan", null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val code = selectedCode()
                if (code.isNullOrBlank()) {
                    Toast.makeText(activity, "Perangkat nmaX belum dipilih.", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                if (selectedOption.isChecked && (catalogError != null || !catalogLoaded || catalogApps.isEmpty())) {
                    Toast.makeText(activity, "Daftar aplikasi belum tersedia. Pengaturan tidak diubah.", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                val stalePackages = if (selectedOption.isChecked) {
                    enabledByPackage.keys.filter { it !in checks.keys }
                } else emptyList()
                if (1 + stalePackages.size + (if (selectedOption.isChecked) checks.size else 0) > 500) {
                    Toast.makeText(activity, "Daftar pengaturan terlalu besar untuk disimpan sekaligus. Tidak ada perubahan yang diterapkan.", Toast.LENGTH_LONG).show()
                    return@setOnClickListener
                }
                val batch = db.batch()
                val settings = db.collection("pairingCodes").document(code)
                    .collection("notificationAppSettings")
                batch.set(settings.document(ALL_APPS_SETTING_ID), mapOf(
                    "enabled" to allOption.isChecked,
                    "updatedAt" to FieldValue.serverTimestamp()
                ))
                if (selectedOption.isChecked) {
                    // Disable stale package entries too, so an old selection cannot remain active.
                    stalePackages.forEach { pkg ->
                        batch.set(settings.document(pkg), mapOf(
                            "enabled" to false,
                            "updatedAt" to FieldValue.serverTimestamp()
                        ))
                    }
                    checks.forEach { (pkg, check) ->
                        batch.set(settings.document(pkg), mapOf(
                            "enabled" to check.isChecked,
                            "updatedAt" to FieldValue.serverTimestamp()
                        ))
                    }
                }
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled = false
                batch.commit()
                    .addOnSuccessListener {
                        Toast.makeText(activity, "Filter aplikasi berhasil disimpan.", Toast.LENGTH_SHORT).show()
                        dialog.dismiss()
                    }
                    .addOnFailureListener {
                        dialog.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled = true
                        Toast.makeText(activity, "Filter aplikasi gagal disimpan.", Toast.LENGTH_SHORT).show()
                    }
            }
        }
        dialog.show()
        styleHyperOsDialog(dialog)
        dialog.window?.setLayout(
            (activity.resources.displayMetrics.widthPixels * 0.94f).toInt(),
            (activity.resources.displayMetrics.heightPixels * 0.86f).toInt()
        )
    }

    private fun showMessage(message: String) {
        content?.removeAllViews()
        content?.addView(label(message, 13f, muted, false).apply { setPadding(dp(8), dp(20), dp(8), dp(20)) })
    }

    fun close() {
        release()
        onClose()
    }

    fun release() {
        selectedNotificationIds.clear()
        selectionMode = false
        registration?.remove()
        registration = null
        settingsRegistration?.remove()
        settingsRegistration = null
        catalogRegistration?.remove()
        catalogRegistration = null
        content = null
    }

    companion object {
        private const val ALL_APPS_SETTING_ID = "_all_apps"
    }
}
