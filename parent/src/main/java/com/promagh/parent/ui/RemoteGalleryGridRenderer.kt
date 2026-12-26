package com.promagh.parent.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.Drawable
import android.util.LruCache
import android.view.View
import android.widget.GridView
import com.promagh.parent.RemoteGalleryGridAdapter
import com.promagh.parent.RemoteGalleryItem
import kotlinx.coroutines.CoroutineScope

/** Constructs the four-column gallery grid while leaving paging and viewport state in MainActivity. */
internal class RemoteGalleryGridRenderer(
    private val context: Context,
    private val dp: (Int) -> Int,
    private val rounded: (Int, Int) -> Drawable
) {
    data class Views(val grid: GridView, val adapter: RemoteGalleryGridAdapter)

    fun create(
        items: List<RemoteGalleryItem>,
        bitmapCache: LruCache<String, Bitmap>,
        scope: CoroutineScope,
        cellSize: Int,
        isPageOpen: () -> Boolean,
        onItemClick: (RemoteGalleryItem) -> Unit
    ): Views {
        val adapter = RemoteGalleryGridAdapter(
            context = context,
            items = items,
            bitmapCache = bitmapCache,
            scope = scope,
            isPageOpen = isPageOpen,
            dp = dp,
            rounded = rounded
        )
        val grid = GridView(context).apply {
            numColumns = 4
            columnWidth = cellSize
            stretchMode = GridView.STRETCH_COLUMN_WIDTH
            horizontalSpacing = dp(3)
            verticalSpacing = dp(3)
            setPadding(0, 0, 0, dp(12))
            clipToPadding = false
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_ALWAYS
            setFriction(0.012f)
            this.adapter = adapter
            setOnItemClickListener { _, _, position, _ ->
                items.getOrNull(position)?.let(onItemClick)
            }
        }
        return Views(grid, adapter)
    }
}
