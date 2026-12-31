package com.promagh.parent.ui

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.animation.AnimationUtils
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.QuerySnapshot
import com.promagh.parent.DashboardVectorIcon
import com.promagh.parent.R

/** Device-selection popup, including cache-first loading and live Firestore updates. */
internal class ParentDevicePickerDialog(
    private val activity: Activity,
    private val root: LinearLayout,
    private val db: FirebaseFirestore,
    private val ownerUid: () -> String,
    private val isOwner: () -> Boolean,
    private val selectedChildCode: () -> String?,
    private val selectedChildName: () -> String,
    private val dp: (Int) -> Int,
    private val rounded: (Int, Int, Int, Int, Int, Int) -> GradientDrawable,
    private val label: (String, Float, Int, Boolean) -> TextView,
    private val childAvatar: (String?, Int) -> View,
    private val buildStatusCluster: (String, Boolean, Boolean, String, String, String, Int, Int) -> View,
    private val statusVectorIcon: (String) -> ImageView,
    private val networkStatus: (Boolean, String, String, String) -> Pair<String, String>,
    private val onPlaceholderToast: (String) -> Unit,
    private val onNavigate: (Int, String) -> Unit,
    private val onSaveSelectedChild: (String, String) -> Unit,
    private val onWatchSelectedChildAvatar: (String) -> Unit,
    private val onShowDashboard: () -> Unit
) {
    fun show() {
        val popupBackground = Color.rgb(250, 252, 255)
        val content = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(16), dp(18), dp(18))
            background = rounded(popupBackground, 0, 0, 0, 22, 22)
        }
        val picker = Dialog(activity)
        val titleView = label("Perangkat target", 17f, inkColor(), true)
        val loadingView = label("Memuat perangkat…", 13f, mutedColor(), false)
        content.addView(titleView)
        content.addView(loadingView.apply { setPadding(0, dp(12), 0, dp(12)) })
        picker.setContentView(content)
        picker.setCancelable(true)

        val previousRootForeground = root.foreground
        root.foreground = ColorDrawable(Color.argb(97, 0, 0, 0))
        picker.window?.apply {
            setBackgroundDrawableResource(android.R.color.transparent)
            setLayout(-1, -2)
            setGravity(Gravity.TOP)
            addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
            clearFlags(WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS or WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            statusBarColor = popupBackground
            decorView.systemUiVisibility = decorView.systemUiVisibility or View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
        }
        val previousStatusBarColor = activity.window.statusBarColor
        val previousSystemUiVisibility = activity.window.decorView.systemUiVisibility
        var popupListener: ListenerRegistration? = null
        picker.setOnDismissListener {
            popupListener?.remove()
            popupListener = null
            root.foreground = previousRootForeground
            activity.window.statusBarColor = previousStatusBarColor
            activity.window.decorView.systemUiVisibility = previousSystemUiVisibility
        }
        activity.window.statusBarColor = popupBackground
        activity.window.decorView.systemUiVisibility =
            previousSystemUiVisibility or View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
        picker.show()
        picker.window?.apply {
            setLayout(-1, -2)
            addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
            clearFlags(WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS or WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            statusBarColor = popupBackground
            decorView.systemUiVisibility = decorView.systemUiVisibility or View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
        }
        content.startAnimation(AnimationUtils.loadAnimation(activity, R.anim.soft_enter))

        val currentOwnerUid = ownerUid()
        val owner = isOwner()
        var query = db.collection("pairingCodes").whereEqualTo("parentUid", currentOwnerUid)
            .whereEqualTo("status", "connected")
        if (!owner) query = query.whereEqualTo("isLocked", false)

        fun online(doc: com.google.firebase.firestore.DocumentSnapshot): Boolean {
            val last = doc.getTimestamp("lastStatusAt")?.toDate()?.time ?: 0L
            val network = doc.getString("networkType") ?: "Offline"
            return doc.getString("status") == "connected" && last > 0L &&
                System.currentTimeMillis() - last < 120_000L && network != "Offline"
        }

        fun divider() {
            content.addView(View(activity).apply { setBackgroundColor(Color.rgb(231, 237, 245)) },
                LinearLayout.LayoutParams(-1, dp(1)).apply { topMargin = dp(2); bottomMargin = dp(2) })
        }

        fun renderDevices(result: QuerySnapshot) {
            if (!picker.isShowing) return
            content.removeAllViews()
            content.addView(titleView)
            val selected = result.documents.firstOrNull { it.id == selectedChildCode() }
            if (selected != null) {
                val name = selected.getString("childName") ?: selectedChildName()
                syncAvatar(selected.id, selected.getString("avatarId"))
                val header = LinearLayout(activity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, dp(10), 0, dp(10))
                }
                header.addView(childAvatar(selected.id, 42), LinearLayout.LayoutParams(dp(42), dp(42)))
                val info = LinearLayout(activity).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(9), 0, 0, 0)
                }
                info.addView(label(name, 14f, Color.rgb(35, 67, 105), true))
                // Data cache yang terlihat offline belum tentu benar.
                if (!online(selected) && result.metadata.isFromCache) {
                    info.addView(label("Memeriksa…", 10f, mutedColor(), false))
                } else {
                    info.addView(buildStatusCluster(
                        selected.getLong("batteryPercent")?.let { "$it%" } ?: "--%",
                        selected.getBoolean("isCharging") == true,
                        online(selected),
                        selected.getString("networkType") ?: "Offline",
                        selected.getString("wifiName") ?: "",
                        selected.getString("networkName") ?: "",
                        260, 32
                    ))
                }
                header.addView(info, LinearLayout.LayoutParams(0, -2, 1f))
                header.addView(DashboardVectorIcon(activity, "bell", Color.rgb(57, 118, 193)).apply {
                    contentDescription = "Notifikasi"
                    setPadding(dp(2), dp(2), dp(2), dp(2))
                    setOnClickListener { onPlaceholderToast("Notifikasi akan tersedia pada pembaruan berikutnya.") }
                }, LinearLayout.LayoutParams(dp(38), dp(38)))
                header.addView(DashboardVectorIcon(activity, "plus", Color.rgb(57, 118, 193)).apply {
                    contentDescription = "Tambah perangkat"
                    setPadding(dp(2), dp(2), dp(2), dp(2))
                    setOnClickListener { picker.dismiss(); onNavigate(4, "devices") }
                }, LinearLayout.LayoutParams(dp(38), dp(38)))
                content.addView(header)
                divider()
            } else {
                content.addView(label("Pilih perangkat Target", 13f, mutedColor(), false).apply {
                    setPadding(0, dp(10), 0, dp(10))
                })
                divider()
            }

            val others = result.documents
            if (others.isEmpty()) {
                content.addView(label("Tidak ada perangkat Target lainnya.", 13f, mutedColor(), false).apply {
                    setPadding(dp(2), dp(14), 0, dp(14))
                })
            }
            others.forEachIndexed { index, doc ->
                syncAvatar(doc.id, doc.getString("avatarId"))
                val name = doc.getString("childName") ?: "Perangkat Target"
                val isOnline = online(doc)
                val checking = !isOnline && result.metadata.isFromCache
                val actualNetwork = networkStatus(
                    isOnline,
                    doc.getString("networkType") ?: "Offline",
                    doc.getString("wifiName") ?: "",
                    doc.getString("networkName") ?: ""
                )
                val network = if (checking) actualNetwork.first to "Memeriksa…" else actualNetwork
                val item = LinearLayout(activity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, dp(10), 0, dp(10))
                    setBackgroundResource(android.R.drawable.list_selector_background)
                    setOnClickListener {
                        onSaveSelectedChild(doc.id, name)
                        onWatchSelectedChildAvatar(doc.id)
                        picker.dismiss()
                        onShowDashboard()
                    }
                }
                item.addView(childAvatar(doc.id, 38), LinearLayout.LayoutParams(dp(38), dp(38)))
                val info = LinearLayout(activity).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(11), 0, dp(5), 0)
                }
                info.addView(label(name, 13f, inkColor(), true).apply {
                    maxLines = 1
                    ellipsize = android.text.TextUtils.TruncateAt.END
                })
                val detail = LinearLayout(activity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                detail.addView(statusVectorIcon("battery"), LinearLayout.LayoutParams(dp(13), dp(13)))
                detail.addView(label(doc.getLong("batteryPercent")?.let { "$it%" } ?: "--%", 10f, mutedColor(), false).apply {
                    setPadding(dp(3), 0, dp(7), 0)
                })
                detail.addView(statusVectorIcon(network.first), LinearLayout.LayoutParams(dp(14), dp(14)))
                detail.addView(label(network.second, 10f, mutedColor(), false).apply {
                    setPadding(dp(3), 0, 0, 0)
                    maxLines = 1
                    ellipsize = android.text.TextUtils.TruncateAt.END
                }, LinearLayout.LayoutParams(0, -2, 1f))
                info.addView(detail)
                item.addView(info, LinearLayout.LayoutParams(0, -2, 1f))
                val stateColor = if (isOnline) Color.rgb(43, 145, 83) else Color.rgb(148, 156, 168)
                val stateText = when {
                    isOnline -> "Online"
                    checking -> "Memeriksa…"
                    else -> "Offline"
                }
                item.addView(label(stateText, 10f, stateColor, true).apply {
                    setPadding(dp(6), dp(4), dp(6), dp(4))
                    background = rounded(
                        if (isOnline) Color.rgb(232, 247, 237) else Color.rgb(239, 241, 244),
                        9, 9, 9, 9, 9
                    )
                })
                content.addView(item)
                if (index != others.lastIndex) divider()
            }
            divider()
            val add = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(14), 0, dp(4))
                setOnClickListener { picker.dismiss(); onNavigate(4, "devices") }
            }
            add.addView(label("+", 24f, blueColor(), true))
            add.addView(label("  Tambah Perangkat", 15f, blueColor(), true))
            content.addView(add)
        }

        query.get(com.google.firebase.firestore.Source.CACHE).addOnSuccessListener { cached ->
            if (cached.isEmpty) loadingView.text = "Menghubungkan ke daftar perangkat…" else renderDevices(cached)
            query.get(com.google.firebase.firestore.Source.SERVER).addOnSuccessListener { latest ->
                renderDevices(latest)
                if (picker.isShowing && popupListener == null) {
                    popupListener = query.addSnapshotListener { snapshot, error ->
                        if (error == null && snapshot != null && picker.isShowing) {
                        renderDevices(snapshot)
                    }
                    }
                }
            }.addOnFailureListener { error ->
                if (cached.isEmpty && picker.isShowing) showLoadError(content, titleView, error.localizedMessage)
            }
        }.addOnFailureListener {
            query.get(com.google.firebase.firestore.Source.SERVER).addOnSuccessListener { result ->
                renderDevices(result)
                if (picker.isShowing && popupListener == null) {
                    popupListener = query.addSnapshotListener { snapshot, error ->
                        if (error == null && snapshot != null && picker.isShowing) {
                        renderDevices(snapshot)
                    }
                    }
                }
            }.addOnFailureListener { error ->
                if (picker.isShowing) showLoadError(content, titleView, error.localizedMessage)
            }
        }
    }

    private fun syncAvatar(code: String, avatarId: String?) {
        val prefs = activity.getSharedPreferences("child_avatars", Context.MODE_PRIVATE)
        if (prefs.getString(code, null) != avatarId) {
            if (avatarId.isNullOrBlank()) prefs.edit().remove(code).apply()
            else prefs.edit().putString(code, avatarId).apply()
        }
    }

    private fun showLoadError(content: LinearLayout, titleView: TextView, message: String?) {
        content.removeAllViews()
        content.addView(titleView)
        content.addView(label("Gagal memuat perangkat: " + (message ?: "periksa koneksi"), 13f, mutedColor(), false))
    }

    private fun inkColor() = Color.rgb(37, 62, 91)
    private fun mutedColor() = Color.rgb(111, 130, 151)
    private fun blueColor() = Color.rgb(57, 118, 193)
}
