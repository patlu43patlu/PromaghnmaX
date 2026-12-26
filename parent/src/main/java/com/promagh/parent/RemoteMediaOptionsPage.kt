package com.promagh.parent

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

internal data class RemoteMediaOptionsPageViews(val visualizer: RemoteMediaVisualizerView, val statusText: TextView)

internal fun buildRemoteMediaOptionsPage(
    context: Context, root: LinearLayout, isPageOpen: Boolean,
    blue: Int, ink: Int, muted: Int, dp: (Int) -> Int,
    rounded: (Int, Int) -> Drawable,
    labelFactory: (String, Float, Int, Boolean) -> TextView,
    applyPressFeedback: (View) -> Unit, updateStatusBar: () -> Unit,
    onLeavePage: () -> Unit,
    onLaunchPicker: (String, String, Array<String>?, Set<String>?) -> Unit,
    onOpenGallery: () -> Unit, onShowDiagnostics: () -> Unit
): RemoteMediaOptionsPageViews? {
        if (!isPageOpen) return null
        updateStatusBar()
        root.removeAllViews()

        fun leaveRemoteMediaPage() = onLeavePage()
        fun label(value: String, size: Float, color: Int, bold: Boolean = false): TextView = labelFactory(value, size, color, bold)

        val panel = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(18), dp(20), dp(24))
        }
        val entranceViews = mutableListOf<View>()

        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val back = FrameLayout(context).apply {
            background = rounded(Color.WHITE, 14).also {
                (it as? GradientDrawable)?.setStroke(dp(1), Color.rgb(225, 235, 247))
            }
            isClickable = true
            isFocusable = true
            contentDescription = "Kembali"
            setOnClickListener { leaveRemoteMediaPage() }
            addView(DashboardVectorIcon(context, "back", ink),
                FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER))
        }
        header.addView(back, LinearLayout.LayoutParams(dp(44), dp(44)).apply {
            rightMargin = dp(12)
        })
        val heading = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(label("Remote Media", 23f, ink, true).apply {
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            })
        }
        header.addView(heading, LinearLayout.LayoutParams(0, -2, 1f))
        panel.addView(header, LinearLayout.LayoutParams(-1, -2).apply {
            bottomMargin = dp(18)
        })
        entranceViews.add(header)

        val statusCard = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = rounded(Color.WHITE, 15).also {
                (it as? GradientDrawable)?.setStroke(dp(1), Color.rgb(229, 238, 248))
            }
            setPadding(dp(14), dp(10), dp(14), dp(10))
        }
        val visualizer = RemoteMediaVisualizerView(context, blue).apply {
            visibility = View.GONE
        }
        statusCard.addView(visualizer, LinearLayout.LayoutParams(dp(54), dp(32)))
        val statusText = label("Menunggu media dikirim…", 12f, muted).apply {
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        }
        statusCard.addView(statusText, LinearLayout.LayoutParams(0, -2, 1f).apply {
            leftMargin = dp(8)
        })
        panel.addView(statusCard, LinearLayout.LayoutParams(-1, -2).apply {
            bottomMargin = dp(18)
        })
        entranceViews.add(statusCard)

        fun option(
            icon: String, title: String, subtitle: String, tileColor: Int, iconColor: Int,
            action: () -> Unit
        ): LinearLayout = createRemoteMediaOptionTile(
            context = context, dp = dp, rounded = rounded,
            label = { value, size, color, bold -> label(value, size, color, bold) },
            applyPressFeedback = applyPressFeedback, icon = icon, title = title,
            subtitle = subtitle, tileColor = tileColor, iconColor = iconColor,
            ink = ink, muted = muted, action = action
        )

        fun addOptionRow(left: View, right: View) {
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.TOP
            }
            row.addView(left, LinearLayout.LayoutParams(0, dp(172), 1f).apply {
                rightMargin = dp(7)
            })
            row.addView(right, LinearLayout.LayoutParams(0, dp(172), 1f).apply {
                leftMargin = dp(7)
            })
            panel.addView(row, LinearLayout.LayoutParams(-1, -2).apply {
                bottomMargin = dp(14)
            })
            entranceViews.add(left)
            entranceViews.add(right)
        }

        addOptionRow(
            option("music", "Kirim Audio MP3", "Kirim musik ke perangkat anak", Color.rgb(252, 235, 236), Color.rgb(195, 76, 85)) {
                onLaunchPicker("play", "audio/mpeg", null, null)
            },
            option("media", "Kirim Foto & Video", "Kirim foto atau video ke perangkat anak", Color.rgb(234, 243, 255), Color.rgb(57, 118, 193)) {
                onLaunchPicker(
                    "play",
                    "*/*",
                    arrayOf("image/jpeg", "image/png", "image/webp", "video/mp4", "video/3gpp", "video/webm"),
                    setOf("jpg", "jpeg", "png", "webp", "mp4", "3gp", "webm")
                )
            }
        )
        addOptionRow(
            option("folder", "Kirim File", "Kirim dokumen dan file lainnya", Color.rgb(234, 248, 239), Color.rgb(57, 132, 90)) {
                onLaunchPicker("save", "*/*", null, null)
            },
            option("gallery", "Galeri Anak", "Lihat foto dan video di perangkat anak", Color.rgb(245, 240, 255), Color.rgb(145, 116, 190)) {
                onOpenGallery()
            }
        )

        val diagnosticsLink = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(10), dp(10), dp(10), dp(8))
            isClickable = true
            isFocusable = true
            contentDescription = "Buka diagnostik Remote Media"
            addView(android.widget.ImageView(context).apply {
                setImageResource(R.drawable.ic_remote_diagnostics)
                imageTintList = android.content.res.ColorStateList.valueOf(muted)
                contentDescription = "Diagnostik"
            }, LinearLayout.LayoutParams(dp(15), dp(15)).apply { rightMargin = dp(6) })
            addView(label("Diagnostik", 11f, muted, true))
            setOnClickListener { onShowDiagnostics() }
        }
        panel.addView(diagnosticsLink, LinearLayout.LayoutParams(-1, dp(42)).apply {
            topMargin = dp(1)
        })
        entranceViews.add(diagnosticsLink)

        val contentScroll = ScrollView(context).apply {
            isFillViewport = true
            addView(panel)
        }
        root.addView(contentScroll, LinearLayout.LayoutParams(-1, -1))
        // Reveal the page in a calm sequence instead of animating the whole
        // scroll container at once. Fixed card sizes prevent text wrapping from
        // changing the animation's vertical rhythm.
        entranceViews.forEachIndexed { index, view ->
            view.animate().cancel()
            view.alpha = 0f
            view.translationY = dp(12).toFloat()
            view.animate()
                .alpha(1f)
                .translationY(0f)
                .setStartDelay(index * 65L)
                .setDuration(260L)
                .setInterpolator(android.view.animation.DecelerateInterpolator())
                .start()
        }
        return RemoteMediaOptionsPageViews(visualizer, statusText)
    }
