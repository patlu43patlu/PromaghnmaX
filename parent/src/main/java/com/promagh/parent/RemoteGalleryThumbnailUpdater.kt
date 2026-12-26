package com.promagh.parent

import android.graphics.BitmapFactory
import android.util.Base64
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.GridView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Applies a single thumbnail update without rebinding the whole gallery grid. */
internal class RemoteGalleryThumbnailUpdater(
    private val scope: CoroutineScope,
    private val getItems: () -> MutableList<RemoteGalleryItem>,
    private val getKind: () -> String,
    private val getGrid: () -> GridView?,
    private val isPageOpen: () -> Boolean,
    private val cacheBitmap: (String, android.graphics.Bitmap) -> Unit,
    private val saveCachedThumb: (RemoteGalleryItem, String) -> Unit
) {
    fun update(id: String, modified: Long, requestId: String, encodedThumb: String) {
        val items = getItems()
        val index = items.indexOfFirst {
            it.id == id && it.kind == getKind() &&
                it.requestId == requestId && it.modified == modified
        }
        if (index < 0 || encodedThumb.isBlank()) return
        val old = items[index]
        items[index] = old.copy(thumb = encodedThumb)
        saveCachedThumb(old, encodedThumb)

        scope.launch(Dispatchers.IO) {
            val bitmap = try {
                val bytes = Base64.decode(encodedThumb, Base64.DEFAULT)
                if (bytes.isNotEmpty()) BitmapFactory.decodeByteArray(bytes, 0, bytes.size) else null
            } catch (_: Exception) {
                null
            }
            if (bitmap != null) {
                withContext(Dispatchers.Main) {
                    val cacheKey = "${old.kind}:${old.id}:${old.modified}"
                    cacheBitmap(cacheKey, bitmap)
                    val grid = getGrid()
                    if (grid != null && isPageOpen()) {
                        for (childIndex in 0 until grid.childCount) {
                            val cell = grid.getChildAt(childIndex) as? FrameLayout ?: continue
                            if (cell.tag == cacheKey) {
                                (cell.getChildAt(0) as? ImageView)?.setImageBitmap(bitmap)
                                break
                            }
                        }
                    }
                }
            }
        }
    }
}
