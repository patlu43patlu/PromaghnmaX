package com.promagh.parent.ui

import com.promagh.parent.DashboardVectorIcon
import com.promagh.parent.R
import com.promagh.parent.livekit.RemoteServerProbe
import com.promagh.parent.livekit.RemoteTokenClient
import android.app.Activity
import android.app.AlertDialog
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.animation.AnimationUtils
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Owns the Parent LiveKit server-management screen and its periodic status refresh.
 * The Activity supplies navigation and shared visual helpers; server state and views
 * remain local to this component.
 */
internal class ParentServerManager(
    private val context: Activity,
    private val root: LinearLayout,
    private val scope: CoroutineScope,
    private val isPageOpen: () -> Boolean,
    private val setPageOpen: (Boolean) -> Unit,
    private val page: Int,
    private val pastelBlue: Int,
    private val ink: Int,
    private val muted: Int,
    private val blue: Int,
    private val dp: (Int) -> Int,
    private val rounded: (Int, Int, Int, Int, Int, Int) -> Drawable,
    private val label: (String, Float, Int, Boolean) -> TextView,
    private val button: (String, () -> Unit) -> View,
    private val card: (LinearLayout, LinearLayout.() -> Unit) -> Unit,
    private val matchWrap: () -> LinearLayout.LayoutParams,
    private val updateStatusBar: (Int, Boolean, Int) -> Unit,
    private val styleDialog: (AlertDialog) -> Unit,
    private val toast: (String) -> Unit,
    private val onBack: () -> Unit
) {
    private val handler = Handler(Looper.getMainLooper())
    private var statusViews: Map<Int, TextView> = emptyMap()
    private var urlViews: Map<Int, TextView> = emptyMap()
    private var testViews: Map<Int, TextView> = emptyMap()
    private val testingSlots = mutableSetOf<Int>()

    private val refreshRunnable = object : Runnable {
        override fun run() {
            if (!isPageOpen()) return
            val task = this
            statusViews.forEach { (slot, view) ->
                if (slot !in testingSlots) {
                    view.text = "Memeriksa…"
                    view.setTextColor(muted)
                }
            }
            scope.launch {
                try {
                    val statuses = RemoteTokenClient.getServerStatuses().associateBy { it.slot }
                    statusViews.forEach { (slot, view) ->
                        val serverInfo = statuses[slot]
                        urlViews[slot]?.text = serverInfo?.url ?: "Belum ada alamat WSS"
                        testViews[slot]?.visibility =
                            if (serverInfo == null || serverInfo.status == "not_configured") View.GONE else View.VISIBLE
                        if (slot in testingSlots) return@forEach
                        when (serverInfo?.status ?: "unknown") {
                            "active" -> {
                                view.text = "AKTIF"
                                view.setTextColor(Color.rgb(35, 158, 105))
                            }
                            "quota_exhausted" -> {
                                view.text = "KUOTA HABIS"
                                view.setTextColor(Color.rgb(205, 125, 45))
                            }
                            "dead" -> {
                                view.text = "SERVER MATI"
                                view.setTextColor(Color.rgb(205, 65, 65))
                            }
                            "not_configured" -> {
                                view.text = "BELUM DIISI"
                                view.setTextColor(muted)
                            }
                            else -> {
                                view.text = "BELUM DIKETAHUI"
                                view.setTextColor(muted)
                            }
                        }
                    }
                } catch (_: Exception) {
                    statusViews.forEach { (slot, view) ->
                        if (slot !in testingSlots) {
                            view.text = "GAGAL MEMERIKSA"
                            view.setTextColor(Color.rgb(205, 125, 45))
                        }
                    }
                }
                if (isPageOpen()) handler.postDelayed(task, 60_000L)
            }
        }
    }

    fun show() {
        setPageOpen(true)
        handler.removeCallbacks(refreshRunnable)
        updateStatusBar(pastelBlue, true, page)
        root.removeAllViews()
        root.setBackgroundColor(page)

        val topBar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(18), dp(12), dp(18), dp(12))
            background = rounded(pastelBlue, 0, 0, 0, 18, 18)
        }
        val backButton = FrameLayout(context).apply {
            isClickable = true
            isFocusable = true
            contentDescription = "Kembali"
            setOnClickListener {
                setPageOpen(false)
                stop()
                onBack()
            }
            addView(DashboardVectorIcon(context, "back", ink),
                FrameLayout.LayoutParams(dp(25), dp(25), Gravity.CENTER))
        }
        topBar.addView(backButton, LinearLayout.LayoutParams(dp(42), dp(42)).apply {
            rightMargin = dp(10)
        })
        topBar.addView(label("Pengelola Server", 20f, ink, true),
            LinearLayout.LayoutParams(0, -2, 1f))
        root.addView(topBar, matchWrap())
        topBar.startAnimation(AnimationUtils.loadAnimation(context, R.anim.soft_enter))

        val scroll = ScrollView(context)
        val body = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(24))
        }
        body.addView(label("15 server LiveKit", 22f, ink, true).apply {
            setPadding(dp(2), dp(8), dp(2), dp(4))
        })
        body.addView(label(
            "Promagh mencoba server secara berkelompok: 01–03, 04–06, dan seterusnya. Jika satu kelompok gagal, tekan Coba lagi untuk melanjutkan ke kelompok berikutnya.",
            14f, muted, false
        ).apply { setPadding(dp(2), 0, dp(2), dp(14)) })
        body.addView(label(
            "Hijau: aktif · Oranye: kuota habis · Merah: server mati · Abu-abu: belum diketahui. Pemeriksaan otomatis setiap 1 menit.",
            13f, muted, false
        ).apply { setPadding(dp(2), 0, dp(2), dp(8)) })
        body.addView(button("Periksa status sekarang") { refreshNow() },
            LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) })

        val newStatusViews = linkedMapOf<Int, TextView>()
        val newUrlViews = linkedMapOf<Int, TextView>()
        val newTestViews = linkedMapOf<Int, TextView>()
        card(body) {
            val header = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(14), dp(11), dp(14), dp(9))
            }
            header.addView(label("SERVER", 10f, muted, true),
                LinearLayout.LayoutParams(0, -2, 1f))
            header.addView(label("STATUS", 10f, muted, true).apply {
                gravity = Gravity.END
                textAlignment = View.TEXT_ALIGNMENT_VIEW_END
            })
            addView(header, matchWrap())
            for (slot in 1..15) {
                val row = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(14), dp(10), dp(14), dp(10))
                    isClickable = true
                    isFocusable = true
                    setOnClickListener { showConfigDialog(slot) }
                }
                row.addView(label(slot.toString().padStart(2, '0'), 17f, blue, true).apply {
                    gravity = Gravity.CENTER
                }, LinearLayout.LayoutParams(dp(42), -2))
                val details = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                }
                details.addView(label("Server ${slot.toString().padStart(2, '0')}", 14f, ink, true))
                val url = label("Memuat alamat WSS…", 10f, muted, false).apply {
                    setPadding(0, 0, 0, 0)
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                }
                newUrlViews[slot] = url
                details.addView(url)
                row.addView(details, LinearLayout.LayoutParams(0, -2, 1f))
                val status = label("MEMERIKSA…", 10f, muted, true).apply {
                    gravity = Gravity.CENTER_VERTICAL or Gravity.END
                    textAlignment = View.TEXT_ALIGNMENT_VIEW_END
                    setPadding(dp(6), 0, 0, 0)
                }
                newStatusViews[slot] = status
                val test = label("Uji", 12f, Color.WHITE, true).apply {
                    gravity = Gravity.CENTER
                    setPadding(dp(16), dp(6), dp(16), dp(6))
                    background = rounded(blue, dp(10), dp(10), dp(10), dp(10), dp(10))
                    isClickable = true
                    isFocusable = true
                    contentDescription = "Uji koneksi Server ${slot.toString().padStart(2, '0')}"
                    visibility = View.GONE
                    setOnClickListener { testSlot(slot) }
                }
                newTestViews[slot] = test
                val actions = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.END
                }
                actions.addView(status, LinearLayout.LayoutParams(-2, -2))
                actions.addView(test, LinearLayout.LayoutParams(-2, -2).apply {
                    topMargin = dp(6)
                })
                row.addView(actions, LinearLayout.LayoutParams(-2, -2).apply {
                    marginStart = dp(8)
                })
                addView(row, matchWrap())
                if (slot < 15) {
                    addView(View(context).apply {
                        setBackgroundColor(Color.rgb(229, 238, 248))
                    }, LinearLayout.LayoutParams(-1, dp(1)).apply {
                        marginStart = dp(14)
                        marginEnd = dp(14)
                    })
                }
            }
        }
        statusViews = newStatusViews
        urlViews = newUrlViews
        testViews = newTestViews
        scroll.addView(body)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        scroll.startAnimation(AnimationUtils.loadAnimation(context, R.anim.soft_enter))
        refreshNow()
    }

    private fun testSlot(slot: Int) {
        if (!testingSlots.add(slot)) return
        statusViews[slot]?.apply {
            text = "MENGUJI…"
            setTextColor(muted)
        }
        scope.launch {
            try {
                val probe = RemoteServerProbe.probe(context, slot)
                toast(probe.message)
                // Ambil view terbaru: halaman bisa dibangun ulang selama uji berjalan.
                statusViews[slot]?.apply {
                    when (probe.outcome) {
                        RemoteServerProbe.Outcome.ACTIVE -> {
                            text = "AKTIF"
                            setTextColor(Color.rgb(35, 158, 105))
                        }
                        RemoteServerProbe.Outcome.QUOTA_EXHAUSTED -> {
                            text = "KUOTA HABIS"
                            setTextColor(Color.rgb(205, 125, 45))
                        }
                        RemoteServerProbe.Outcome.FAILED -> {
                            text = "UJI GAGAL"
                            setTextColor(Color.rgb(205, 65, 65))
                        }
                    }
                }
            } finally {
                testingSlots.remove(slot)
            }
        }
    }

    fun refreshNow() {
        refreshRunnable.run()
    }

    fun stop() {
        handler.removeCallbacks(refreshRunnable)
    }

    fun clear() {
        handler.removeCallbacksAndMessages(null)
        statusViews = emptyMap()
        urlViews = emptyMap()
        testViews = emptyMap()
    }

    private fun showConfigDialog(slot: Int) {
        val form = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(8), dp(22), dp(4))
        }
        fun field(hintText: String, password: Boolean = false): EditText =
            EditText(context).apply {
                hint = hintText
                isSingleLine = true
                textSize = 14f
                setTextColor(ink)
                setHintTextColor(muted)
                setPadding(dp(12), dp(10), dp(if (password) 64 else 12), dp(10))
                background = rounded(Color.WHITE, dp(12), dp(12), dp(12), dp(12), dp(12))
                if (password) {
                    inputType = android.text.InputType.TYPE_CLASS_TEXT or
                        android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
                }
            }

        val urlInput = field("URL LiveKit (wss://...)")
        val keyInput = field("LiveKit API Key")
        val secretInput = field("LiveKit API Secret", password = true)
        var secretVisible = false
        val secretToggle = TextView(context).apply {
            text = "LIHAT"
            textSize = 10f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setTextColor(ink)
            gravity = Gravity.CENTER
            setPadding(dp(8), 0, dp(8), 0)
            setOnClickListener {
                secretVisible = !secretVisible
                secretInput.transformationMethod = if (secretVisible) {
                    android.text.method.HideReturnsTransformationMethod.getInstance()
                } else {
                    android.text.method.PasswordTransformationMethod.getInstance()
                }
                text = if (secretVisible) "TUTUP" else "LIHAT"
                secretInput.setSelection(secretInput.text?.length ?: 0)
            }
        }
        val secretContainer = FrameLayout(context).apply {
            background = rounded(Color.WHITE, dp(12), dp(12), dp(12), dp(12), dp(12))
            addView(secretInput, FrameLayout.LayoutParams(-1, -1))
            addView(secretToggle,
                FrameLayout.LayoutParams(dp(58), -1, Gravity.END or Gravity.CENTER_VERTICAL))
        }
        form.addView(label(
            "Masukkan URL WSS, API Key, dan API Secret dari project LiveKit yang sama. Nilai tersimpan tidak ditampilkan kembali demi keamanan. Setelah disimpan, server ini langsung diuji koneksinya. Menyimpan akan mengganti hanya Server ${slot.toString().padStart(2, '0')}; server lain tetap aman.",
            13f, muted, false
        ).apply { setPadding(0, 0, 0, dp(12)) })
        form.addView(urlInput, LinearLayout.LayoutParams(-1, dp(50)).apply { bottomMargin = dp(9) })
        form.addView(keyInput, LinearLayout.LayoutParams(-1, dp(50)).apply { bottomMargin = dp(9) })
        form.addView(secretContainer, LinearLayout.LayoutParams(-1, dp(50)))
        lateinit var dialog: AlertDialog
        lateinit var testButton: View
        // Menguji konfigurasi yang sudah tersimpan, bukan isian di form.
        testButton = button("Uji koneksi") {
            testButton.isEnabled = false
            testButton.alpha = 0.5f
            val saveButton = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
            saveButton.isEnabled = false
            toast("Menguji koneksi Server ${slot.toString().padStart(2, '0')}…")
            scope.launch {
                val probe = RemoteServerProbe.probe(context, slot)
                toast(probe.message)
                testButton.isEnabled = true
                testButton.alpha = 1f
                saveButton.isEnabled = true
                if (probe.outcome != RemoteServerProbe.Outcome.FAILED) refreshNow()
            }
        }
        form.addView(testButton, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })

        dialog = AlertDialog.Builder(context)
            .setTitle("Konfigurasi Server ${slot.toString().padStart(2, '0')}")
            .setView(form)
            .setNeutralButton("Reset penanda kuota", null)
            .setNegativeButton("Batal", null)
            .setPositiveButton("Simpan", null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
                val resetButton = dialog.getButton(AlertDialog.BUTTON_NEUTRAL)
                resetButton.isEnabled = false
                resetButton.text = "Mereset…"
                scope.launch {
                    try {
                        RemoteTokenClient.resetServerStatus(slot)
                        toast("Penanda kuota Server ${slot.toString().padStart(2, '0')} direset. Server akan diuji kembali saat koneksi berikutnya.")
                        dialog.dismiss()
                        refreshNow()
                    } catch (error: Exception) {
                        resetButton.isEnabled = true
                        resetButton.text = "Reset penanda kuota"
                        toast(error.localizedMessage ?: "Gagal mereset status server.")
                    }
                }
            }
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val urlValue = urlInput.text.toString().trim()
                val keyValue = keyInput.text.toString().trim()
                val secretValue = secretInput.text.toString()
                if (urlValue.isBlank() || keyValue.isBlank() || secretValue.isBlank()) {
                    toast("Lengkapi URL, API Key, dan API Secret.")
                    return@setOnClickListener
                }
                val saveButton = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                saveButton.isEnabled = false
                testButton.isEnabled = false
                saveButton.text = "Menyimpan…"
                scope.launch {
                    try {
                        RemoteTokenClient.saveServerConfig(urlValue, keyValue, secretValue, slot)
                        keyInput.text?.clear()
                        secretInput.text?.clear()
                        secretVisible = false
                        secretInput.transformationMethod =
                            android.text.method.PasswordTransformationMethod.getInstance()
                        secretToggle.text = "LIHAT"
                        toast("Konfigurasi Server ${slot.toString().padStart(2, '0')} tersimpan. Menguji koneksi…")
                        saveButton.text = "Menguji…"
                        val probe = RemoteServerProbe.probe(context, slot)
                        toast(probe.message)
                        dialog.dismiss()
                        refreshNow()
                    } catch (error: Exception) {
                        saveButton.isEnabled = true
                        testButton.isEnabled = true
                        saveButton.text = "Simpan"
                        toast(error.localizedMessage ?: "Gagal menyimpan konfigurasi server.")
                    }
                }
            }
        }
        dialog.show()
        styleDialog(dialog)
    }
}
