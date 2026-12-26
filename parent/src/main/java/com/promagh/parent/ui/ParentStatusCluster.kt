package com.promagh.parent.ui
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Merangkai indikator baterai dan konektivitas pada header perangkat terpilih.
 * Pembuatan ikon dan teks tetap dipasok oleh tema Parent.
 */
internal fun buildParentStatusCluster(
    context: Context,
    battery: String,
    charging: Boolean,
    online: Boolean,
    network: String,
    wifi: String,
    operator: String,
    networkWidthInsetDp: Int = 190,
    minNetworkWidthDp: Int = 72,
    dp: (Int) -> Int,
    rounded: (Int, Int) -> GradientDrawable,
    icon: (String) -> ImageView,
    label: (String, Float, Int, Boolean) -> TextView,
    networkStatus: (Boolean, String, String, String) -> Pair<String, String>
): LinearLayout {
    val green = Color.rgb(43, 145, 83)
    val cluster = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(8), dp(4), dp(8), dp(4))
        background = rounded(Color.rgb(232, 247, 237), 11)
            .also { it.setStroke(dp(1), Color.rgb(211, 235, 219)) }
    }
    cluster.addView(icon("battery"), LinearLayout.LayoutParams(dp(15), dp(15)))
    cluster.addView(label(battery, 10f, green, true).apply { setPadding(dp(3), 0, 0, 0) })
    if (charging) {
        cluster.addView(icon("bolt"), LinearLayout.LayoutParams(dp(12), dp(15)).apply {
            marginStart = dp(2)
        })
    }
    cluster.addView(View(context).apply {
        setBackgroundColor(Color.rgb(190, 220, 199))
    }, LinearLayout.LayoutParams(dp(1), dp(14)).apply {
        marginStart = dp(7)
        marginEnd = dp(7)
    })
    val net = networkStatus(online, network, wifi, operator)
    cluster.addView(icon(net.first), LinearLayout.LayoutParams(dp(16), dp(16)))
    val maxWidth = (context.resources.displayMetrics.widthPixels - dp(networkWidthInsetDp))
        .coerceAtLeast(dp(minNetworkWidthDp))
    cluster.addView(label(net.second, 10f, green, true).apply {
        setPadding(dp(3), 0, 0, 0)
        maxLines = 1
        ellipsize = android.text.TextUtils.TruncateAt.END
        this.maxWidth = maxWidth
    })
    return cluster
}
