package com.promagh.parent.ui

import com.promagh.parent.DashboardVectorIcon
import com.promagh.parent.R
import com.promagh.parent.livekit.RemoteServerProbe
import com.promagh.parent.livekit.RemoteTokenClient
import android.app.Activity
import android.app.AlertDialog
import android.graphics.Color
import android.graphics.Typeface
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
 *
 * Visual language on this screen follows iOS (grouped table view, large title,
 * tinted status pills) rather than the app's shared HyperOS-style primitives.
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
    // iOS system palette (San Francisco-style semantic colors), scoped to this screen only.
    private val iosGroupedBg = Color.rgb(242, 242, 247)      // systemGroupedBackground
    private val iosCard = Color.WHITE                        // secondarySystemGroupedBackground
    private val iosBlue = Color.rgb(0, 122, 255)              // systemBlue
    private val iosGreen = Color.rgb(52, 199, 89)             // systemGreen
    private val iosOrange = Color.rgb(255, 149, 0)            // systemOrange
    private val iosRed = Color.rgb(255, 59, 48)               // systemRed
    private val iosTextLabel = Color.rgb(28, 28, 30)          // label
    private val iosSecondaryLabel = Color.rgb(99, 99, 102)    // secondaryLabel
    private val iosSeparator = Color.rgb(198, 198, 200)       // separator

    private val pillGreenBg = Color.rgb(222, 246, 230)
    private val pillOrangeBg = Color.rgb(255, 238, 214)
    private val pillRedBg = Color.rgb(255, 227, 225)
    private val pillGrayBg = Color.rgb(229, 229, 234)

    private val handler = Handler(Looper.getMainLooper())
    private var statusViews: Map<Int, TextView> = emptyMap()
    private var urlViews: Map<Int, TextView> = emptyMap()
    private var testViews: Map<Int, TextView> = emptyMap()
    private val testingSlots = mutableSetOf<Int>()

    private fun pill(view: TextView, text: String, fg: Int, bg: Int) {
        view.text = text
        view.setTextColor(fg)
        view.background = rounded(bg, dp(8), dp(8), dp(8), dp(8), dp(8))
    }

    private val refreshRunnable = object : Runnable {
        override fun run() {
            if (!isPageOpen()) return
            val task = this
            statusViews.forEach { (slot, view) ->
                if (slot !in testingSlots) pill(view, "Memeriksa…", iosSecondaryLabel, pillGrayBg)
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
                            "active" -> pill(view, "Aktif", iosGreen, pillGreenBg)
                            "quota_exhausted" -> pill(view, "Kuota habis", iosOrange, pillOrangeBg)
                            "dead" -> pill(view, "Server mati", iosRed, pillRedBg)
                            "not_configured" -> pill(view, "Belum diisi", iosSecondaryLabel, pillGrayBg)
                            else -> pill(view, "Belum diketahui", iosSecondaryLabel, pillGrayBg)
                        }
                    }
                } catch (_: Exception) {
                    statusViews.forEach { (slot, view) ->
                        if (slot !in testingSlots) pill(view, "Gagal memeriksa", iosOrange, pillOrangeBg)
                    }
                }
                if (isPageOpen()) handler.postDelayed(task, 60_000L)
            }
        }
    }

    private fun iosText(value: String, size: Float, color: Int, bold: Boolean = false, tracked: Boolean = false): TextView =
        TextView(context).apply {
            text = if (tracked) value.uppercase() else value
            textSize = size
            setTextColor(color)
            typeface = if (bold) Typeface.create("sans-serif-medium", Typeface.BOLD) else Typeface.SANS_SERIF
            if (tracked) letterSpacing = 0.04f
            setPadding(0, dp(2), 0, dp(2))
        }

    private fun iosFilledButton(text: String, action: () -> Unit): View =
        TextView(context).apply {
            this.text = text
            textSize = 16f
            setTextColor(Color.WHITE)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            gravity = Gravity.CENTER
            background = rounded(iosBlue, dp(13), dp(13), dp(13), dp(13), dp(13))
            isClickable = true
            isFocusable = true
            setOnClickListener { action() }
        }

    private fun iosCapsuleButton(text: String, action: () -> Unit): TextView =
        TextView(context).apply {
            this.text = text
            textSize = 12f
            setTextColor(Color.WHITE)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(dp(14), dp(5), dp(14), dp(5))
            background = rounded(iosBlue, dp(999), dp(999), dp(999), dp(999), dp(999))
            isClickable = true
            isFocusable = true
            setOnClickListener { action() }
        }

    /** A flat, borderless, white "grouped" card — rows are added by [content]. */
    private fun groupedCard(parent: LinearLayout, content: LinearLayout.() -> Unit) {
        val box = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(iosCard, dp(10), dp(10), dp(10), dp(10), dp(10))
            content()
        }
        parent.addView(box, LinearLayout.LayoutParams(-1, -2).apply {
            setMargins(0, dp(6), 0, dp(6))
        })
    }

    private fun insetSeparator(parent: LinearLayout, insetStart: Int) {
        parent.addView(View(context).apply {
            setBackgroundColor(iosSeparator)
        }, LinearLayout.LayoutParams(-1, 1).apply {
            marginStart = dp(insetStart)
        })
    }

    fun show() {
        setPageOpen(true)
        handler.removeCallbacks(refreshRunnable)
        // Nav bar and status bar share the page's own background, so the top of the
        // screen reads as one continuous surface instead of a bar sitting on top of it.
        updateStatusBar(iosGroupedBg, true, iosGroupedBg)
        root.removeAllViews()
        root.setBackgroundColor(iosGroupedBg)

        val navBar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), dp(10), dp(18), dp(10))
            setBackgroundColor(iosGroupedBg)
        }
        val backButton = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            isClickable = true
            isFocusable = true
            contentDescription = "Kembali"
            setPadding(dp(6), dp(6), dp(10), dp(6))
            setOnClickListener {
                setPageOpen(false)
                stop()
                onBack()
            }
            addView(DashboardVectorIcon(context, "back", iosBlue), LinearLayout.LayoutParams(dp(20), dp(20)))
            addView(iosText("Kembali", 17f, iosBlue).apply {
                setPadding(dp(2), 0, 0, 0)
            })
        }
        navBar.addView(backButton)
        root.addView(navBar, matchWrap())
        navBar.startAnimation(AnimationUtils.loadAnimation(context, R.anim.soft_enter))

        val scroll = ScrollView(context)
        val body = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(28))
        }

        // Large title, iOS-style.
        body.addView(iosText("Pengelola Server", 30f, iosTextLabel, true).apply {
            setPadding(dp(2), 0, dp(2), dp(4))
        })
        body.addView(iosText("15 server LiveKit", 15f, iosSecondaryLabel).apply {
            setPadding(dp(2), 0, dp(2), dp(16))
        })
        body.addView(iosFilledButton("Periksa status sekarang") { refreshNow() },
            LinearLayout.LayoutParams(-1, dp(50)).apply { bottomMargin = dp(12) })
        body.addView(iosText(
            "Promagh mencoba server secara berkelompok: 01–03, 04–06, dan seterusnya. Jika satu kelompok gagal, tekan Coba lagi untuk melanjutkan ke kelompok berikutnya.",
            13f, iosSecondaryLabel
        ).apply { setPadding(dp(2), 0, dp(2), dp(8)) })
        body.addView(iosText(
            "Hijau: aktif · Oranye: kuota habis · Merah: server mati · Abu-abu: belum diketahui. Pemeriksaan otomatis setiap 1 menit.",
            12f, iosSecondaryLabel
        ).apply { setPadding(dp(2), 0, dp(2), dp(16)) })

        body.addView(iosText("Server", 12f, iosSecondaryLabel, bold = true, tracked = true).apply {
            setPadding(dp(16), 0, dp(2), dp(6))
        })

        val newStatusViews = linkedMapOf<Int, TextView>()
        val newUrlViews = linkedMapOf<Int, TextView>()
        val newTestViews = linkedMapOf<Int, TextView>()
        groupedCard(body) {
            for (slot in 1..15) {
                val row = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(14), dp(11), dp(14), dp(11))
                    isClickable = true
                    isFocusable = true
                    setOnClickListener { showConfigDialog(slot) }
                }
                val badge = FrameLayout(context).apply {
                    background = rounded(Color.rgb(228, 240, 255), dp(9), dp(9), dp(9), dp(9), dp(9))
                    addView(iosText(slot.toString().padStart(2, '0'), 13f, iosBlue, true).apply {
                        gravity = Gravity.CENTER
                    }, FrameLayout.LayoutParams(-1, -1, Gravity.CENTER))
                }
                row.addView(badge, LinearLayout.LayoutParams(dp(34), dp(34)).apply { marginEnd = dp(12) })

                val details = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
                val titleRow = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                titleRow.addView(iosText("Server ${slot.toString().padStart(2, '0')}", 15f, iosTextLabel, true))
                val status = TextView(context).apply {
                    textSize = 10f
                    typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                    setPadding(dp(7), dp(2), dp(7), dp(2))
                    gravity = Gravity.CENTER
                }
                pill(status, "Memeriksa…", iosSecondaryLabel, pillGrayBg)
                newStatusViews[slot] = status
                titleRow.addView(status, LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(6) })
                details.addView(titleRow)
                val url = iosText("Memuat alamat WSS…", 12f, iosSecondaryLabel).apply {
                    setPadding(0, dp(2), 0, 0)
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                }
                newUrlViews[slot] = url
                details.addView(url)
                row.addView(details, LinearLayout.LayoutParams(0, -2, 1f))

                val test = iosCapsuleButton("Uji") { testSlot(slot) }.apply {
                    contentDescription = "Uji koneksi Server ${slot.toString().padStart(2, '0')}"
                    visibility = View.GONE
                }
                newTestViews[slot] = test
                row.addView(test, LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(10) })
                row.addView(DashboardVectorIcon(context, "chevron", Color.rgb(199, 199, 204)),
                    LinearLayout.LayoutParams(dp(16), dp(16)).apply { marginStart = dp(8) })

                addView(row, matchWrap())
                if (slot < 15) insetSeparator(this, 14 + 34 + 12)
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
        statusViews[slot]?.let { pill(it, "Menguji…", iosSecondaryLabel, pillGrayBg) }
        scope.launch {
            try {
                val probe = RemoteServerProbe.probe(context, slot)
                toast(probe.message)
                // Ambil view terbaru: halaman bisa dibangun ulang selama uji berjalan.
                statusViews[slot]?.let { view ->
                    when (probe.outcome) {
                        RemoteServerProbe.Outcome.ACTIVE -> pill(view, "Aktif", iosGreen, pillGreenBg)
                        RemoteServerProbe.Outcome.QUOTA_EXHAUSTED -> pill(view, "Kuota habis", iosOrange, pillOrangeBg)
                        RemoteServerProbe.Outcome.FAILED -> pill(view, "Uji gagal", iosRed, pillRedBg)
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
        val fieldBg = Color.rgb(242, 242, 247)
        fun field(hintText: String, password: Boolean = false): EditText =
            EditText(context).apply {
                hint = hintText
                isSingleLine = true
                textSize = 14f
                setTextColor(iosTextLabel)
                setHintTextColor(iosSecondaryLabel)
                setPadding(dp(12), dp(10), dp(if (password) 64 else 12), dp(10))
                background = rounded(fieldBg, dp(10), dp(10), dp(10), dp(10), dp(10))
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
            text = "Lihat"
            textSize = 12f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(iosBlue)
            gravity = Gravity.CENTER
            setPadding(dp(8), 0, dp(8), 0)
            setOnClickListener {
                secretVisible = !secretVisible
                secretInput.transformationMethod = if (secretVisible) {
                    android.text.method.HideReturnsTransformationMethod.getInstance()
                } else {
                    android.text.method.PasswordTransformationMethod.getInstance()
                }
                text = if (secretVisible) "Tutup" else "Lihat"
                secretInput.setSelection(secretInput.text?.length ?: 0)
            }
        }
        val secretContainer = FrameLayout(context).apply {
            background = rounded(fieldBg, dp(10), dp(10), dp(10), dp(10), dp(10))
            addView(secretInput, FrameLayout.LayoutParams(-1, -1))
            addView(secretToggle,
                FrameLayout.LayoutParams(dp(58), -1, Gravity.END or Gravity.CENTER_VERTICAL))
        }
        form.addView(iosText(
            "Masukkan URL WSS, API Key, dan API Secret dari project LiveKit yang sama. Nilai tersimpan tidak ditampilkan kembali demi keamanan. Setelah disimpan, server ini langsung diuji koneksinya. Menyimpan akan mengganti hanya Server ${slot.toString().padStart(2, '0')}; server lain tetap aman.",
            13f, iosSecondaryLabel
        ).apply { setPadding(0, 0, 0, dp(12)) })
        form.addView(urlInput, LinearLayout.LayoutParams(-1, dp(50)).apply { bottomMargin = dp(9) })
        form.addView(keyInput, LinearLayout.LayoutParams(-1, dp(50)).apply { bottomMargin = dp(9) })
        form.addView(secretContainer, LinearLayout.LayoutParams(-1, dp(50)))
        lateinit var dialog: AlertDialog
        lateinit var testButton: View
        // Menguji konfigurasi yang sudah tersimpan, bukan isian di form.
        testButton = iosFilledButton("Uji koneksi") {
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
        form.addView(testButton, LinearLayout.LayoutParams(-1, dp(46)).apply { topMargin = dp(10) })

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
                        secretToggle.text = "Lihat"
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
