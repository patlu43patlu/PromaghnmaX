package com.promagh.parent.ui

import com.promagh.parent.DashboardVectorIcon
import com.promagh.parent.MainActivity
import com.promagh.parent.AgoraScreenMirrorViewerActivity
import android.content.Intent
import com.promagh.parent.R
import com.promagh.parent.livekit.RemoteServerProbe
import com.promagh.parent.livekit.RemoteTokenClient
import com.promagh.parent.livekit.AgoraLiveCameraServerClient
import com.promagh.parent.livekit.AgoraScreenMirrorServerClient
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
    private var selectedTab = "livekit"
    private var agoraStatusViews: Map<Int, TextView> = emptyMap()
    private var agoraAppIdViews: Map<Int, TextView> = emptyMap()
    private var screenMirrorStatusViews: Map<Int, TextView> = emptyMap()
    private var screenMirrorAppIdViews: Map<Int, TextView> = emptyMap()
    private var configuredScreenMirrorSlots: Set<Int> = emptySet()
    private val screenMirrorRefreshRunnable = object : Runnable {
        override fun run() {
            if (!isPageOpen() || selectedTab != "screen_mirror") return
            val task = this
            scope.launch {
                try {
                    val statuses = AgoraScreenMirrorServerClient.getStatuses().associateBy { it.slot }
                    configuredScreenMirrorSlots = statuses.values
                        .filter { it.configured && it.status == "ready" }
                        .map { it.slot }.toSet()
                    screenMirrorStatusViews.forEach { (slot, view) ->
                        val item = statuses[slot]
                        screenMirrorAppIdViews[slot]?.text =
                            item?.appId?.let { "App ID: ${it.take(8)}…" } ?: "Belum ada App ID"
                        when (item?.status ?: "unknown") {
                            "ready" -> pill(view, "Siap", iosGreen, pillGreenBg)
                            "invalid_credentials" -> pill(view, "Kredensial tidak valid", iosRed, pillRedBg)
                            "not_configured" -> pill(view, "Belum diisi", iosSecondaryLabel, pillGrayBg)
                            else -> pill(view, "Belum diketahui", iosSecondaryLabel, pillGrayBg)
                        }
                    }
                } catch (_: Exception) {
                    screenMirrorStatusViews.values.forEach { pill(it, "Gagal memeriksa", iosOrange, pillOrangeBg) }
                }
                if (isPageOpen() && selectedTab == "screen_mirror") handler.postDelayed(task, 60_000L)
            }
        }
    }
    private val agoraRefreshRunnable = object : Runnable {
        override fun run() {
            if (!isPageOpen() || selectedTab != "agora") return
            val task = this
            scope.launch {
                try {
                    val statuses = AgoraLiveCameraServerClient.getStatuses().associateBy { it.slot }
                    agoraStatusViews.forEach { (slot, view) ->
                        val item = statuses[slot]
                        agoraAppIdViews[slot]?.text = item?.appId?.let { "App ID: ${it.take(8)}…" } ?: "Belum ada App ID"
                        when (item?.status ?: "unknown") {
                            "active" -> pill(view, "Aktif", iosGreen, pillGreenBg)
                            "ready" -> pill(view, "Siap, belum diuji", iosOrange, pillOrangeBg)
                            "quota_exhausted" -> pill(view, "Kuota habis", iosOrange, pillOrangeBg)
                            "invalid_credentials" -> pill(view, "Kredensial tidak valid", iosRed, pillRedBg)
                            "not_configured" -> pill(view, "Belum diisi", iosSecondaryLabel, pillGrayBg)
                            else -> pill(view, "Belum diketahui", iosSecondaryLabel, pillGrayBg)
                        }
                    }
                } catch (_: Exception) {
                    agoraStatusViews.values.forEach { pill(it, "Gagal memeriksa", iosOrange, pillOrangeBg) }
                }
                if (isPageOpen() && selectedTab == "agora") handler.postDelayed(task, 60_000L)
            }
        }
    }

    private fun pill(view: TextView, text: String, fg: Int, bg: Int) {
        view.text = text
        view.setTextColor(fg)
        view.background = rounded(bg, dp(8), dp(8), dp(8), dp(8), dp(8))
    }

    private val refreshRunnable = object : Runnable {
        override fun run() {
            if (!isPageOpen() || selectedTab != "livekit") return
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
                if (isPageOpen() && selectedTab == "livekit") handler.postDelayed(task, 60_000L)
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

    private fun tabSelector(): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        background = rounded(Color.rgb(229, 229, 234), dp(10), dp(10), dp(10), dp(10), dp(10))
        setPadding(dp(3), dp(3), dp(3), dp(3))
        fun tab(title: String, key: String): TextView = TextView(context).apply {
            text = title
            textSize = 14f
            gravity = Gravity.CENTER
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(if (selectedTab == key) iosTextLabel else iosSecondaryLabel)
            background = if (selectedTab == key) rounded(Color.WHITE, dp(8), dp(8), dp(8), dp(8), dp(8)) else null
            setPadding(dp(8), dp(10), dp(8), dp(10))
            setOnClickListener {
                if (selectedTab != key) {
                    selectedTab = key
                    show()
                }
            }
        }
        addView(tab("Server LiveKit", "livekit"), LinearLayout.LayoutParams(0, dp(40), 1f))
        addView(tab("Live Camera", "agora"), LinearLayout.LayoutParams(0, dp(40), 1f))
        addView(tab("Cermin Agora", "screen_mirror"), LinearLayout.LayoutParams(0, dp(40), 1f))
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
        handler.removeCallbacks(agoraRefreshRunnable)
        handler.removeCallbacks(screenMirrorRefreshRunnable)
        if (selectedTab == "screen_mirror") { showScreenMirror(); return }
        if (selectedTab == "agora") {
            showAgora()
            return
        }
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

        // Static header: title, action button and explanatory text never scroll.
        val header = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), 0)
        }
        header.addView(iosText("Pengelola Server", 30f, iosTextLabel, true).apply {
            setPadding(dp(2), 0, dp(2), dp(10))
        })
        header.addView(tabSelector(), LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(14) })
        header.addView(iosText("15 server LiveKit", 15f, iosSecondaryLabel).apply {
            setPadding(dp(2), 0, dp(2), dp(16))
        })
        header.addView(iosFilledButton("Periksa status sekarang") { refreshNow() },
            LinearLayout.LayoutParams(-1, dp(50)).apply { bottomMargin = dp(12) })
        header.addView(iosText(
            "Promagh mencoba server secara berkelompok: 01–03, 04–06, dan seterusnya. Jika satu kelompok gagal, tekan Coba lagi untuk melanjutkan ke kelompok berikutnya.",
            13f, iosSecondaryLabel
        ).apply { setPadding(dp(2), 0, dp(2), dp(8)) })
        header.addView(iosText(
            "Hijau: aktif · Oranye: kuota habis · Merah: server mati · Abu-abu: belum diketahui. Pemeriksaan otomatis setiap 1 menit.",
            12f, iosSecondaryLabel
        ).apply { setPadding(dp(2), 0, dp(2), dp(14)) })
        header.addView(iosText("Server", 12f, iosSecondaryLabel, bold = true, tracked = true).apply {
            setPadding(dp(16), 0, dp(2), dp(6))
        })
        root.addView(header, matchWrap())

        // Fixed-frame card that fills the rest of the screen; only the row list inside
        // it scrolls, so the card itself — and everything above it — stays in place.
        val cardArea = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), 0, dp(16), dp(14))
        }
        val cardBox = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(iosCard, dp(10), dp(10), dp(10), dp(10), dp(10))
            clipToOutline = true
        }
        val rowsScroll = ScrollView(context).apply {
            isVerticalScrollBarEnabled = false
        }
        val rowsColumn = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }

        val newStatusViews = linkedMapOf<Int, TextView>()
        val newUrlViews = linkedMapOf<Int, TextView>()
        val newTestViews = linkedMapOf<Int, TextView>()
        rowsColumn.apply {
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

        rowsScroll.addView(rowsColumn)
        cardBox.addView(rowsScroll, LinearLayout.LayoutParams(-1, -1))
        cardArea.addView(cardBox, LinearLayout.LayoutParams(-1, -1))
        root.addView(cardArea, LinearLayout.LayoutParams(-1, 0, 1f))
        cardArea.startAnimation(AnimationUtils.loadAnimation(context, R.anim.soft_enter))
        refreshNow()
    }

    private fun showAgora() {
        setPageOpen(true)
        handler.removeCallbacks(refreshRunnable)
        handler.removeCallbacks(agoraRefreshRunnable)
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
            addView(iosText("Kembali", 17f, iosBlue).apply { setPadding(dp(2), 0, 0, 0) })
        }
        navBar.addView(backButton)
        root.addView(navBar, matchWrap())

        val header = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), 0)
        }
        header.addView(iosText("Pengelola Server", 30f, iosTextLabel, true).apply {
            setPadding(dp(2), 0, dp(2), dp(10))
        })
        header.addView(tabSelector(), LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(14) })
        header.addView(iosText("15 slot Agora Live Camera", 15f, iosSecondaryLabel).apply {
            setPadding(dp(2), 0, dp(2), dp(8))
        })
        header.addView(iosFilledButton("Periksa status sekarang") { refreshAgoraNow() },
            LinearLayout.LayoutParams(-1, dp(50)).apply { bottomMargin = dp(10) })
        header.addView(iosText(
            "App ID dan App Certificate disimpan terenkripsi di Worker. App Certificate tidak dikirim ke Promagh maupun nmaX.",
            13f, iosSecondaryLabel
        ).apply { setPadding(dp(2), 0, dp(2), dp(8)) })
        header.addView(iosText(
            "Status Aktif hanya dicatat setelah perangkat berhasil bergabung ke RTC. Slot yang belum pernah diuji tetap berstatus Siap.",
            12f, iosSecondaryLabel
        ).apply { setPadding(dp(2), 0, dp(2), dp(14)) })
        root.addView(header, matchWrap())

        val cardArea = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), 0, dp(16), dp(14))
        }
        val cardBox = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(iosCard, dp(10), dp(10), dp(10), dp(10), dp(10))
            clipToOutline = true
        }
        val rowsScroll = ScrollView(context).apply { isVerticalScrollBarEnabled = false }
        val rowsColumn = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        val statuses = linkedMapOf<Int, TextView>()
        val appIds = linkedMapOf<Int, TextView>()
        rowsColumn.apply {
            for (slot in 1..15) {
                val row = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(14), dp(11), dp(14), dp(11))
                    isClickable = true
                    isFocusable = true
                    setOnClickListener { showAgoraConfigDialog(slot) }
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
                titleRow.addView(iosText("Agora ${slot.toString().padStart(2, '0')}", 15f, iosTextLabel, true))
                val status = TextView(context).apply {
                    textSize = 10f
                    typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                    setPadding(dp(7), dp(2), dp(7), dp(2))
                    gravity = Gravity.CENTER
                }
                pill(status, "Memeriksa…", iosSecondaryLabel, pillGrayBg)
                statuses[slot] = status
                titleRow.addView(status, LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(6) })
                details.addView(titleRow)
                val appId = iosText("Memuat App ID…", 12f, iosSecondaryLabel)
                appIds[slot] = appId
                details.addView(appId)
                row.addView(details, LinearLayout.LayoutParams(0, -2, 1f))
                row.addView(DashboardVectorIcon(context, "chevron", Color.rgb(199, 199, 204)),
                    LinearLayout.LayoutParams(dp(16), dp(16)).apply { marginStart = dp(8) })
                addView(row, matchWrap())
                if (slot < 15) insetSeparator(this, 14 + 34 + 12)
            }
        }
        agoraStatusViews = statuses
        agoraAppIdViews = appIds
        rowsScroll.addView(rowsColumn)
        cardBox.addView(rowsScroll, LinearLayout.LayoutParams(-1, -1))
        cardArea.addView(cardBox, LinearLayout.LayoutParams(-1, -1))
        root.addView(cardArea, LinearLayout.LayoutParams(-1, 0, 1f))
        refreshAgoraNow()
    }

    private fun refreshAgoraNow() {
        agoraRefreshRunnable.run()
    }

    private fun showScreenMirror() {
        setPageOpen(true)
        handler.removeCallbacks(refreshRunnable)
        handler.removeCallbacks(agoraRefreshRunnable)
        handler.removeCallbacks(screenMirrorRefreshRunnable)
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
            setOnClickListener { setPageOpen(false); stop(); onBack() }
            addView(DashboardVectorIcon(context, "back", iosBlue), LinearLayout.LayoutParams(dp(20), dp(20)))
            addView(iosText("Kembali", 17f, iosBlue).apply { setPadding(dp(2), 0, 0, 0) })
        }
        navBar.addView(backButton)
        root.addView(navBar, matchWrap())

        val header = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), 0)
        }
        header.addView(iosText("Pengelola Server", 30f, iosTextLabel, true).apply {
            setPadding(dp(2), 0, dp(2), dp(10))
        })
        header.addView(tabSelector(), LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(12) })
        header.addView(iosText("15 slot khusus Agora Screen Mirror", 15f, iosSecondaryLabel).apply {
            setPadding(dp(2), 0, dp(2), dp(8))
        })
        header.addView(iosText(
            "Kredensial Cermin Agora disimpan terenkripsi di Worker dan terpisah dari slot Live Camera. App Certificate tidak dikirim ke perangkat.",
            13f, iosSecondaryLabel
        ).apply { setPadding(dp(2), 0, dp(2), dp(10)) })
        header.addView(iosFilledButton("Buka Cermin Agora") {
            launchScreenMirror(0)
        }, LinearLayout.LayoutParams(-1, dp(48)).apply { bottomMargin = dp(12) })
        root.addView(header, matchWrap())

        val area = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), 0, dp(16), dp(14))
        }
        val cardBox = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(iosCard, dp(10), dp(10), dp(10), dp(10), dp(10))
            clipToOutline = true
        }
        val scroll = ScrollView(context).apply { isVerticalScrollBarEnabled = false }
        val rows = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        val statuses = linkedMapOf<Int, TextView>()
        val appIds = linkedMapOf<Int, TextView>()
        for (slot in 1..15) {
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(14), dp(11), dp(14), dp(11))
                isClickable = true
                isFocusable = true
                setOnClickListener { showScreenMirrorConfigDialog(slot) }
            }
            row.addView(FrameLayout(context).apply {
                background = rounded(Color.rgb(228, 240, 255), dp(9), dp(9), dp(9), dp(9), dp(9))
                addView(iosText(slot.toString().padStart(2, '0'), 13f, iosBlue, true).apply { gravity = Gravity.CENTER },
                    FrameLayout.LayoutParams(-1, -1, Gravity.CENTER))
            }, LinearLayout.LayoutParams(dp(34), dp(34)).apply { marginEnd = dp(12) })
            val details = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
            val titleRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            titleRow.addView(iosText("Cermin Agora ${slot.toString().padStart(2, '0')}", 15f, iosTextLabel, true))
            val status = TextView(context).apply { textSize = 10f; gravity = Gravity.CENTER; setPadding(dp(7), dp(2), dp(7), dp(2)) }
            pill(status, "Memeriksa…", iosSecondaryLabel, pillGrayBg)
            statuses[slot] = status
            titleRow.addView(status, LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(6) })
            details.addView(titleRow)
            val appId = iosText("Memuat App ID…", 12f, iosSecondaryLabel)
            appIds[slot] = appId
            details.addView(appId)
            row.addView(details, LinearLayout.LayoutParams(0, -2, 1f))
            row.addView(DashboardVectorIcon(context, "chevron", Color.rgb(199, 199, 204)),
                LinearLayout.LayoutParams(dp(16), dp(16)).apply { marginStart = dp(8) })
            rows.addView(row, matchWrap())
            if (slot < 15) insetSeparator(rows, 14 + 34 + 12)
        }
        screenMirrorStatusViews = statuses
        screenMirrorAppIdViews = appIds
        scroll.addView(rows)
        cardBox.addView(scroll, LinearLayout.LayoutParams(-1, -1))
        area.addView(cardBox, LinearLayout.LayoutParams(-1, -1))
        root.addView(area, LinearLayout.LayoutParams(-1, 0, 1f))
        refreshScreenMirrorNow()
    }

    private fun refreshScreenMirrorNow() {
        screenMirrorRefreshRunnable.run()
    }

    private fun launchScreenMirror(slot: Int) {
        val host = context as? MainActivity
        if (host == null) {
            toast("Halaman Cermin Agora hanya dapat dibuka dari Promagh.")
            return
        }
        if (slot > 0 && slot !in configuredScreenMirrorSlots) {
            toast("Slot Cermin Agora $slot belum memiliki konfigurasi yang valid.")
            return
        }
        if (slot == 0 && configuredScreenMirrorSlots.isEmpty()) {
            toast("Belum ada slot Cermin Agora dengan konfigurasi yang valid.")
            return
        }
        val code = host.selectedChildCode
        if (code.isNullOrBlank()) {
            toast("Pilih perangkat nmaX yang terhubung terlebih dahulu.")
            return
        }
        if (host.remotePageOpen || host.remoteMediaPageOpen) {
            toast("Tutup sesi remote yang sedang aktif terlebih dahulu.")
            return
        }
        context.startActivity(Intent(context, AgoraScreenMirrorViewerActivity::class.java).apply {
            putExtra(AgoraScreenMirrorViewerActivity.EXTRA_PAIRING_CODE, code)
            putExtra(AgoraScreenMirrorViewerActivity.EXTRA_SERVER_SLOT, slot)
        })
    }

    private fun showScreenMirrorConfigDialog(slot: Int) {
        val slotLabel = slot.toString().padStart(2, '0')
        lateinit var dialog: AlertDialog
        val form = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(22), dp(18), dp(22), dp(20)) }
        form.addView(iosText("Cermin Agora Server $slotLabel", 19f, iosTextLabel, true).apply { setPadding(0, 0, 0, dp(8)) })
        form.addView(iosText(
            "Masukkan App ID dan App Certificate. Slot ini khusus Screen Mirror dan tidak berbagi konfigurasi dengan Live Camera.",
            13f, iosSecondaryLabel
        ).apply { setPadding(0, 0, 0, dp(14)) })
        val fieldBg = Color.rgb(242, 242, 247)
        fun field(hintText: String, secret: Boolean = false) = EditText(context).apply {
            hint = hintText; isSingleLine = true; textSize = 14f
            setTextColor(iosTextLabel); setHintTextColor(iosSecondaryLabel)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = rounded(fieldBg, dp(10), dp(10), dp(10), dp(10), dp(10))
            if (secret) inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        val appId = field("Agora App ID")
        val certificate = field("Agora App Certificate", true)
        form.addView(appId, LinearLayout.LayoutParams(-1, dp(50)).apply { bottomMargin = dp(9) })
        form.addView(certificate, LinearLayout.LayoutParams(-1, dp(50)))
        form.addView(iosFilledButton("Mulai dengan slot $slotLabel") {
            dialog.dismiss()
            launchScreenMirror(slot)
        }, LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(10) })
        val save = iosFilledButton("Simpan konfigurasi") {
            val id = appId.text.toString().trim()
            val cert = certificate.text.toString().trim()
            if (id.isBlank() || cert.isBlank()) toast("Lengkapi App ID dan App Certificate.")
            else scope.launch {
                try {
                    AgoraScreenMirrorServerClient.saveConfig(slot, id, cert)
                    toast("Slot Cermin Agora $slotLabel tersimpan terenkripsi.")
                    dialog.dismiss()
                    refreshScreenMirrorNow()
                } catch (error: Exception) { toast(error.localizedMessage ?: "Gagal menyimpan slot Cermin Agora.") }
            }
        }
        form.addView(save, LinearLayout.LayoutParams(-1, dp(50)).apply { topMargin = dp(10) })
        form.addView(TextView(context).apply {
            text = "Hapus slot ini"; textSize = 14f; gravity = Gravity.CENTER
            setTextColor(iosRed); setPadding(0, dp(12), 0, dp(4))
            setOnClickListener {
                AlertDialog.Builder(context).setTitle("Hapus Cermin Agora $slotLabel?")
                    .setMessage("Konfigurasi terenkripsi slot ini akan dihapus.")
                    .setNegativeButton("Batal", null)
                    .setPositiveButton("Hapus") { _, _ ->
                        scope.launch {
                            try {
                                AgoraScreenMirrorServerClient.deleteConfig(slot)
                                toast("Slot Cermin Agora $slotLabel dihapus.")
                                dialog.dismiss()
                                refreshScreenMirrorNow()
                            } catch (error: Exception) { toast(error.localizedMessage ?: "Gagal menghapus slot.") }
                        }
                    }.show()
            }
        }, LinearLayout.LayoutParams(-1, dp(42)).apply { topMargin = dp(4) })
        dialog = AlertDialog.Builder(context).setView(form).create()
        dialog.show()
        styleIosDialog(dialog)
    }

    private fun showAgoraConfigDialog(slot: Int) {
        val slotLabel = slot.toString().padStart(2, '0')
        lateinit var dialog: AlertDialog
        val form = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(18), dp(22), dp(20))
        }
        val titleRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        titleRow.addView(iosText("Agora Server $slotLabel", 19f, iosTextLabel, true),
            LinearLayout.LayoutParams(0, -2, 1f))
        titleRow.addView(FrameLayout(context).apply {
            isClickable = true
            isFocusable = true
            contentDescription = "Tutup"
            background = rounded(Color.rgb(242, 242, 247), dp(14), dp(14), dp(14), dp(14), dp(14))
            setOnClickListener { dialog.dismiss() }
            addView(DashboardVectorIcon(context, "close", iosSecondaryLabel),
                FrameLayout.LayoutParams(dp(14), dp(14), Gravity.CENTER))
        }, LinearLayout.LayoutParams(dp(28), dp(28)))
        form.addView(titleRow.apply { setPadding(0, 0, 0, dp(4)) })
        form.addView(iosText(
            "Masukkan App ID dan App Certificate dari project Agora. Certificate hanya dikirim ke Worker dan tidak disimpan di perangkat.",
            13f, iosSecondaryLabel
        ).apply { setPadding(0, 0, 0, dp(14)) })

        val fieldBg = Color.rgb(242, 242, 247)
        fun field(hintText: String, secret: Boolean = false): EditText =
            EditText(context).apply {
                hint = hintText
                isSingleLine = true
                textSize = 14f
                setTextColor(iosTextLabel)
                setHintTextColor(iosSecondaryLabel)
                setPadding(dp(12), dp(10), dp(12), dp(10))
                background = rounded(fieldBg, dp(10), dp(10), dp(10), dp(10), dp(10))
                if (secret) inputType = android.text.InputType.TYPE_CLASS_TEXT or
                    android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
            }
        val appIdInput = field("Agora App ID")
        val certInput = field("Agora App Certificate", true)
        form.addView(appIdInput, LinearLayout.LayoutParams(-1, dp(50)).apply { bottomMargin = dp(9) })
        form.addView(certInput, LinearLayout.LayoutParams(-1, dp(50)))
        var saveButton: TextView? = null
        val save = iosFilledButton("Simpan konfigurasi") {
            val appId = appIdInput.text.toString().trim()
            val certificate = certInput.text.toString().trim()
            if (appId.isBlank() || certificate.isBlank()) {
                toast("Lengkapi App ID dan App Certificate.")
            } else {
                saveButton?.isEnabled = false
                saveButton?.text = "Menyimpan…"
                scope.launch {
                    try {
                        AgoraLiveCameraServerClient.saveConfig(slot, appId, certificate)
                        appIdInput.text?.clear()
                        certInput.text?.clear()
                        toast("Konfigurasi Agora Server $slotLabel tersimpan terenkripsi.")
                        dialog.dismiss()
                        refreshAgoraNow()
                    } catch (error: Exception) {
                        saveButton?.isEnabled = true
                        saveButton?.text = "Simpan konfigurasi"
                        toast(error.localizedMessage ?: "Gagal menyimpan konfigurasi Agora.")
                    }
                }
            }
        }
        saveButton = save as TextView
        form.addView(save, LinearLayout.LayoutParams(-1, dp(50)).apply { topMargin = dp(10) })
        val delete = TextView(context).apply {
            text = "Hapus slot ini"
            textSize = 14f
            gravity = Gravity.CENTER
            setTextColor(iosRed)
            setPadding(0, dp(12), 0, dp(4))
            setOnClickListener {
                AlertDialog.Builder(context)
                    .setTitle("Hapus Agora Server $slotLabel?")
                    .setMessage("App ID dan App Certificate terenkripsi pada slot ini akan dihapus dari Worker.")
                    .setNegativeButton("Batal", null)
                    .setPositiveButton("Hapus") { _, _ ->
                        scope.launch {
                            try {
                                AgoraLiveCameraServerClient.deleteConfig(slot)
                                toast("Agora Server $slotLabel dihapus.")
                                dialog.dismiss()
                                refreshAgoraNow()
                            } catch (error: Exception) {
                                toast(error.localizedMessage ?: "Gagal menghapus slot Agora.")
                            }
                        }
                    }.show()
            }
        }
        form.addView(delete, LinearLayout.LayoutParams(-1, dp(42)).apply { topMargin = dp(4) })
        dialog = AlertDialog.Builder(context).setView(form).create()
        dialog.show()
        styleIosDialog(dialog)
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
        when (selectedTab) { "agora" -> refreshAgoraNow(); "screen_mirror" -> refreshScreenMirrorNow(); else -> refreshRunnable.run() }
    }

    fun stop() {
        handler.removeCallbacks(refreshRunnable)
        handler.removeCallbacks(agoraRefreshRunnable)
        handler.removeCallbacks(screenMirrorRefreshRunnable)
    }

    fun clear() {
        handler.removeCallbacksAndMessages(null)
        statusViews = emptyMap()
        urlViews = emptyMap()
        testViews = emptyMap()
        agoraStatusViews = emptyMap()
        agoraAppIdViews = emptyMap()
        screenMirrorStatusViews = emptyMap()
        screenMirrorAppIdViews = emptyMap()
    }

    /** Dialog chrome styled to match this screen, instead of the app's shared dialog look. */
    private fun styleIosDialog(dialog: AlertDialog) {
        dialog.window?.setBackgroundDrawable(rounded(iosCard, dp(14), dp(14), dp(14), dp(14), dp(14)))
        dialog.window?.decorView?.startAnimation(AnimationUtils.loadAnimation(context, R.anim.soft_enter))
    }

    private fun showConfigDialog(slot: Int) {
        val slotLabel = slot.toString().padStart(2, '0')
        lateinit var dialog: AlertDialog

        val form = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(18), dp(22), dp(20))
        }

        // Title row with a close (X) control instead of a bottom "Batal" button.
        val titleRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        titleRow.addView(iosText("Server $slotLabel", 19f, iosTextLabel, true),
            LinearLayout.LayoutParams(0, -2, 1f))
        titleRow.addView(FrameLayout(context).apply {
            isClickable = true
            isFocusable = true
            contentDescription = "Tutup"
            background = rounded(Color.rgb(242, 242, 247), dp(14), dp(14), dp(14), dp(14), dp(14))
            setOnClickListener { dialog.dismiss() }
            addView(DashboardVectorIcon(context, "close", iosSecondaryLabel),
                FrameLayout.LayoutParams(dp(14), dp(14), Gravity.CENTER))
        }, LinearLayout.LayoutParams(dp(28), dp(28)))
        form.addView(titleRow.apply { setPadding(0, 0, 0, dp(4)) })

        form.addView(iosText(
            "Hanya Server $slotLabel yang berubah. Nilai lama tidak ditampilkan lagi demi keamanan.",
            13f, iosSecondaryLabel
        ).apply { setPadding(0, 0, 0, dp(14)) })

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
        form.addView(urlInput, LinearLayout.LayoutParams(-1, dp(50)).apply { bottomMargin = dp(9) })
        form.addView(keyInput, LinearLayout.LayoutParams(-1, dp(50)).apply { bottomMargin = dp(9) })
        form.addView(secretContainer, LinearLayout.LayoutParams(-1, dp(50)))

        // Simpan now sits where "Uji koneksi" used to, and still tests the connection
        // right after saving — it just does both in one step instead of two buttons.
        lateinit var saveButton: TextView
        saveButton = iosFilledButton("Simpan") {
            val urlValue = urlInput.text.toString().trim()
            val keyValue = keyInput.text.toString().trim()
            val secretValue = secretInput.text.toString()
            if (urlValue.isBlank() || keyValue.isBlank() || secretValue.isBlank()) {
                toast("Lengkapi URL, API Key, dan API Secret.")
            } else {
                saveButton.isEnabled = false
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
                        toast("Tersimpan. Menguji Server $slotLabel…")
                        saveButton.text = "Menguji…"
                        val probe = RemoteServerProbe.probe(context, slot)
                        toast(probe.message)
                        dialog.dismiss()
                        refreshNow()
                    } catch (error: Exception) {
                        saveButton.isEnabled = true
                        saveButton.text = "Simpan"
                        toast(error.localizedMessage ?: "Gagal menyimpan konfigurasi server.")
                    }
                }
            }
        } as TextView
        form.addView(saveButton, LinearLayout.LayoutParams(-1, dp(50)).apply { topMargin = dp(10) })

        dialog = AlertDialog.Builder(context).setView(form).create()
        dialog.show()
        styleIosDialog(dialog)
    }
}
