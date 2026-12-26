package com.promagh.parent.ui

import android.app.Activity
import android.graphics.Bitmap
import android.view.Gravity
import android.view.View
import android.view.animation.AnimationUtils
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import com.promagh.parent.R
import com.promagh.parent.RemoteGalleryGridAdapter
import com.promagh.parent.RemoteGalleryItem
import kotlinx.coroutines.CoroutineScope

/** Renders the remote gallery screen while paging and gallery state remain owned by its caller. */
internal class RemoteGalleryPageRenderer(
    private val activity: Activity,
    private val root: LinearLayout,
    private val pageColor: Int,
    private val blue: Int,
    private val muted: Int,
    private val dp: (Int) -> Int,
    private val updateStatusBar: (Int, Boolean) -> Unit,
    private val headerRenderer: RemoteGalleryHeader,
    private val statusRenderer: RemoteGalleryStatusRenderer,
    private val gridRenderer: RemoteGalleryGridRenderer,
    private val label: (String, Float, Int) -> View
) {
    fun render(
        selectedChildCode: String?,
        selectedChildName: String,
        selectedKind: String,
        selectedSort: String,
        items: List<RemoteGalleryItem>,
        loading: Boolean,
        error: String?,
        hasMore: Boolean,
        prepending: Boolean,
        pageOpen: Boolean,
        entrancePending: Boolean,
        bitmapCache: android.util.LruCache<String, Bitmap>,
        scope: CoroutineScope,
        onSetEntrancePending: (Boolean) -> Unit,
        onSetSwipeRefresh: (SwipeRefreshLayout?) -> Unit,
        onSetGrid: (android.widget.GridView?, RemoteGalleryGridAdapter?) -> Unit,
        onTabSelected: (String, String) -> Unit,
        onRetryError: () -> Unit,
        onRefresh: () -> Boolean,
        onItemClick: (RemoteGalleryItem) -> Unit
    ) {
        val oldGrid = root.findViewWithTag<android.widget.GridView>("remote_gallery_grid")
        val anchorPosition = oldGrid?.firstVisiblePosition ?: 0
        val anchorTop = oldGrid?.getChildAt(0)?.top ?: 0
        val anchorItemId = items.getOrNull(anchorPosition)?.id

        updateStatusBar(pageColor, true)
        root.removeAllViews()
        root.setBackgroundColor(pageColor)
        val panel = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(pageColor)
            setPadding(dp(16), dp(10), dp(16), dp(8))
        }
        val header = headerRenderer.create(
            childCode = selectedChildCode,
            childName = selectedChildName,
            selectedKind = selectedKind,
            selectedSort = selectedSort,
            onTabSelected = onTabSelected
        )
        panel.addView(header.header, LinearLayout.LayoutParams(-1, -2))
        panel.addView(header.tabs)
        panel.addView(statusRenderer.count(
            itemCount = items.size,
            loading = loading,
            isEmpty = items.isEmpty(),
            kind = selectedKind
        ))
        error?.let { message -> panel.addView(statusRenderer.error(message, onRetryError)) }

        val swipe = SwipeRefreshLayout(activity).apply {
            setColorSchemeColors(blue)
            isEnabled = hasMore && !loading && !prepending
            setOnRefreshListener {
                if (!onRefresh()) isRefreshing = false
            }
        }
        onSetSwipeRefresh(swipe)

        if (items.isEmpty()) {
            val emptyContent: View = if (loading) {
                ProgressBar(activity).apply { isIndeterminate = true }
            } else {
                label("Belum ada foto atau video yang dapat diakses di penyimpanan nmaX.", 13f, muted)
            }
            swipe.addView(FrameLayout(activity).apply {
                addView(emptyContent, FrameLayout.LayoutParams(
                    if (loading) dp(40) else -1,
                    if (loading) dp(40) else -2,
                    Gravity.CENTER
                ))
            })
            onSetGrid(null, null)
        } else {
            val cellSize = ((activity.resources.displayMetrics.widthPixels - dp(48)) / 4).coerceAtLeast(dp(48))
            val views = gridRenderer.create(
                items = items,
                bitmapCache = bitmapCache,
                scope = scope,
                cellSize = cellSize,
                isPageOpen = { pageOpen },
                onItemClick = onItemClick
            )
            val grid = views.grid.apply { tag = "remote_gallery_grid" }
            onSetGrid(grid, views.adapter)
            swipe.addView(grid, FrameLayout.LayoutParams(-1, -1))
            grid.post {
                if (pageOpen && grid.parent != null && anchorItemId != null) {
                    val newPosition = items.indexOfFirst { it.id == anchorItemId }
                    if (newPosition >= 0) grid.setSelectionFromTop(newPosition, anchorTop)
                    else if (anchorPosition > 0) grid.setSelectionFromTop(anchorPosition, anchorTop)
                }
            }
        }

        panel.addView(swipe, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(panel, LinearLayout.LayoutParams(-1, -1))
        if (entrancePending) {
            onSetEntrancePending(false)
            panel.startAnimation(AnimationUtils.loadAnimation(activity, R.anim.soft_enter))
        }
        swipe.isRefreshing = prepending
    }
}
