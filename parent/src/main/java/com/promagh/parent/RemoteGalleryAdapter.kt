package com.promagh.parent

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.util.Base64
import android.util.LruCache
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.AbsListView
import android.widget.BaseAdapter
import android.widget.FrameLayout
import android.widget.ImageView
import android.graphics.drawable.Drawable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class RemoteGalleryItem(
    val id: String,
    val name: String,
    val mime: String,
    val size: Long,
    val date: Long,
    val modified: Long,
    val thumb: String,
    val kind: String,
    val requestId: String
)

class RemoteGalleryGridAdapter(
    private val context: Context,
    private val items: List<RemoteGalleryItem>,
    private val bitmapCache: LruCache<String, Bitmap>,
    private val scope: CoroutineScope,
    private val isPageOpen: () -> Boolean,
    private val dp: (Int) -> Int,
    private val rounded: (Int, Int) -> Drawable
) : BaseAdapter() {
    override fun getCount(): Int = items.size

    override fun getItem(position: Int): RemoteGalleryItem = items[position]

    override fun getItemId(position: Int): Long = getItem(position).let { item ->
        (item.id + ":" + item.modified + ":" + item.kind).hashCode().toLong()
    }

    override fun hasStableIds(): Boolean = true

    override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
        val item = getItem(position)
        val cacheKey = "${item.kind}:${item.id}:${item.modified}"
        val cell = (convertView as? FrameLayout) ?: FrameLayout(context).apply {
            setBackgroundColor(Color.rgb(232, 236, 242))
            isClickable = false
            isFocusable = false
            addView(ImageView(context).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                setBackgroundColor(Color.rgb(232, 236, 242))
            }, FrameLayout.LayoutParams(-1, -1))
            addView(FrameLayout(context).apply {
                background = rounded(Color.argb(150, 0, 0, 0), 50)
                addView(DashboardVectorIcon(context, "play", Color.WHITE),
                    FrameLayout.LayoutParams(dp(17), dp(17), Gravity.CENTER))
                visibility = View.GONE
            }, FrameLayout.LayoutParams(dp(32), dp(32), Gravity.CENTER))
        }
        val cellSize = ((context.resources.displayMetrics.widthPixels - dp(48)) / 4).coerceAtLeast(dp(48))
        cell.layoutParams = AbsListView.LayoutParams(-1, cellSize)
        cell.tag = cacheKey
        val image = cell.getChildAt(0) as ImageView
        image.tag = cacheKey
        cell.getChildAt(1).visibility = if (item.kind == "video") View.VISIBLE else View.GONE
        image.setImageDrawable(null)

        val cachedBitmap = bitmapCache.get(cacheKey)
        if (cachedBitmap != null) {
            image.setImageBitmap(cachedBitmap)
        } else if (item.thumb.isNotBlank()) {
            val encodedThumb = item.thumb
            scope.launch(Dispatchers.IO) {
                val bitmap = try {
                    val bytes = Base64.decode(encodedThumb, Base64.DEFAULT)
                    if (bytes.isNotEmpty()) BitmapFactory.decodeByteArray(bytes, 0, bytes.size) else null
                } catch (_: Exception) { null }
                if (bitmap != null) {
                    bitmapCache.put(cacheKey, bitmap)
                    withContext(Dispatchers.Main) {
                        if (image.tag == cacheKey && cell.tag == cacheKey && isPageOpen()) {
                            image.setImageBitmap(bitmap)
                        }
                    }
                }
            }
        }
        return cell
    }
}
