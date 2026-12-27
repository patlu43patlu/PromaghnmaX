package com.promagh.parent.ui

import com.promagh.parent.RemoteCameraSearchView
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Owns the dedicated waiting/error page shown before Parent receives camera frames.
 * Live video layout and connection lifecycle remain managed by MainActivity.
 */
internal class RemoteCameraSearchPage(
    private val context: Context,
    private val blue: Int,
    private val dp: (Int) -> Int,
    private val rounded: (Int, Int) -> GradientDrawable,
    private val button: (String, () -> Unit) -> Button,
    private val buttonLabel: () -> String,
    private val updateStatusBar: (Int, Boolean) -> Unit,
    private val onRetry: () -> Unit,
    private val onVisibilityChanged: (Boolean) -> Unit
) {
    private var page: LinearLayout? = null
    private var illustration: RemoteCameraSearchView? = null
    private var title: TextView? = null
    private var messageView: TextView? = null
    private var retryButton: Button? = null

    val retryAvailable: Boolean
        get() = retryButton != null

    fun show(container: FrameLayout, message: String, failed: Boolean) {
        var searchPage = page
        if (searchPage == null) {
            searchPage = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(28), dp(24), dp(28), dp(24))
                setBackgroundColor(Color.BLACK)
            }
            val searchIllustration = RemoteCameraSearchView(context, blue)
            illustration = searchIllustration
            searchPage.addView(searchIllustration, LinearLayout.LayoutParams(dp(252), dp(252)).apply {
                gravity = Gravity.CENTER
                bottomMargin = dp(26)
            })
            val heading = TextView(context).apply {
                textSize = 21f
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
            }
            title = heading
            searchPage.addView(heading, LinearLayout.LayoutParams(-1, -2))
            val detail = TextView(context).apply {
                textSize = 14f
                gravity = Gravity.CENTER
                setLineSpacing(dp(3).toFloat(), 1f)
                setTextColor(Color.rgb(190, 202, 218))
                setPadding(0, dp(10), 0, dp(18))
            }
            messageView = detail
            searchPage.addView(detail, LinearLayout.LayoutParams(-1, -2))
            page = searchPage
        }
        title?.text = if (failed) "Kamera belum terhubung" else "Mencari perangkat"
        messageView?.text = message
        if (failed) {
            illustration?.stopSearch()
            if (retryButton == null) {
                val retry = button(buttonLabel(), onRetry).apply {
                    setTextColor(Color.WHITE)
                    background = rounded(blue, 14)
                }
                searchPage?.addView(retry, LinearLayout.LayoutParams(-1, dp(50)).apply {
                    leftMargin = dp(28)
                    rightMargin = dp(28)
                })
                retryButton = retry
            } else {
                retryButton?.text = buttonLabel()
            }
        } else {
            retryButton?.let { retry ->
                (retry.parent as? android.view.ViewGroup)?.removeView(retry)
            }
            retryButton = null
            illustration?.startSearch()
        }
        container.removeAllViews()
        container.addView(searchPage, FrameLayout.LayoutParams(-1, -1))
        onVisibilityChanged(true)
        updateStatusBar(Color.BLACK, false)
    }

    fun onLivePageShown() {
        illustration?.stopSearch()
        onVisibilityChanged(false)
    }

    fun clear(container: FrameLayout?) {
        illustration?.stopSearch()
        container?.removeAllViews()
        page = null
        illustration = null
        title = null
        messageView = null
        retryButton = null
        onVisibilityChanged(false)
    }
}
