package com.promagh.parent

import android.content.Context
import com.google.firebase.firestore.FirebaseFirestore
import io.livekit.android.room.Room
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

/** Processes Child responses for Remote Gallery and coordinates UI updates via callbacks. */
internal class RemoteGalleryResponseController(
    private val context: Context,
    private val scope: CoroutineScope,
    private val getRoom: () -> Room?,
    private val pageOpen: () -> Boolean,
    private val currentKind: () -> String,
    private val activeRequest: (String) -> Boolean,
    private val pendingListRequest: () -> String?,
    private val setPendingListRequest: (String?) -> Unit,
    private val requestJob: () -> Job?,
    private val setLoading: (Boolean) -> Unit,
    private val setPrepending: (Boolean) -> Unit,
    private val isPrepending: () -> Boolean,
    private val setError: (String?) -> Unit,
    private val stopRefreshing: () -> Unit,
    private val getItems: () -> MutableList<RemoteGalleryItem>,
    private val loadCachedThumb: (RemoteGalleryItem) -> String,
    private val getOffset: () -> Int,
    private val setOffset: (Int) -> Unit,
    private val setHasMore: (Boolean) -> Unit,
    private val setRestoreTarget: (Int) -> Unit,
    private val getRestoreTarget: () -> Int,
    private val getSort: () -> String,
    private val getRevealJob: () -> Job?,
    private val setRevealJob: (Job?) -> Unit,
    private val refreshAdapterSafely: () -> Unit,
    private val renderPage: () -> Unit,
    private val requestPage: (Boolean) -> Unit,
    private val updateThumbnail: (String, Long, String, String) -> Unit,
    private val diagnostic: (String, String) -> Unit,
    private val showToast: (String) -> Unit
) {
    fun handle(data: ByteArray) {
        val response = try {
            JSONObject(data.toString(Charsets.UTF_8))
        } catch (error: Exception) {
            diagnostic("GALLERY_RESPONSE_INVALID_JSON", "bytes=${data.size}; type=${error.javaClass.simpleName}; message=${error.localizedMessage}")
            return
        }
        val action = response.optString("action")
        val responseKind = response.optString("kind")
        val requestId = response.optString("requestId")
        diagnostic(
            "GALLERY_RESPONSE_RECEIVED",
            "action=$action; kind=$responseKind; requestId=$requestId; bytes=${data.size}; pageOpen=${pageOpen()}; currentKind=${currentKind()}"
        )
        if (!pageOpen() || responseKind != currentKind()) return
        if (requestId.isBlank() || !activeRequest(requestId)) return

        when (action) {
            "list_error" -> {
                if (requestId != pendingListRequest()) return
                requestJob()?.cancel()
                setPendingListRequest(null)
                setLoading(false)
                setPrepending(false)
                stopRefreshing()
                setError(response.optString("message").ifBlank { "nmaX gagal membaca galeri." })
                renderPage()
            }
            "list_result" -> handleListResult(response, responseKind, requestId)
            "thumb_update" -> updateThumbnail(
                response.optString("id"),
                response.optLong("modified", -1L),
                requestId,
                response.optString("thumb")
            )
            else -> diagnostic(
                "GALLERY_RESPONSE_UNKNOWN_ACTION",
                "action=$action; kind=$responseKind; requestId=$requestId"
            )
        }
    }

    private fun handleListResult(response: JSONObject, responseKind: String, requestId: String) {
        if (requestId != pendingListRequest()) return
        requestJob()?.cancel()
        setPendingListRequest(null)
        setLoading(false)
        setError(null)
        val array = response.optJSONArray("items") ?: JSONArray()
        val missing = JSONArray()
        val incoming = mutableListOf<RemoteGalleryItem>()
        for (i in 0 until array.length()) {
            val raw = array.optJSONObject(i) ?: continue
            val item = RemoteGalleryItem(
                raw.optString("id"), raw.optString("name"), raw.optString("mime"),
                raw.optLong("size"), raw.optLong("date"), raw.optLong("modified"),
                "", currentKind(), requestId
            )
            val cached = loadCachedThumb(item)
            incoming.add(item.copy(thumb = cached))
            if (cached.isBlank()) {
                missing.put(JSONObject().put("id", item.id).put("modified", item.modified))
            }
        }

        fun requestMissingThumbnails() {
            if (missing.length() == 0) return
            val activeRoom = getRoom() ?: return
            scope.launch {
                val thumbRequest = JSONObject()
                    .put("action", "thumbs")
                    .put("kind", currentKind())
                    .put("requestId", requestId)
                    .put("items", missing)
                    .toString().toByteArray(Charsets.UTF_8)
                try {
                    activeRoom.localParticipant.publishData(
                        thumbRequest, topic = "promagh-gallery-control"
                    ).getOrThrow()
                } catch (error: Throwable) {
                    if (error is CancellationException) throw error
                    diagnostic(
                        "GALLERY_THUMB_REQUEST_PUBLISH_FAILED",
                        "requestId=$requestId; type=${error.javaClass.simpleName}; message=${error.localizedMessage}"
                    )
                }
            }
        }

        setOffset(response.optInt("nextOffset", getOffset()))
        val hasMore = response.optBoolean("hasMore")
        setHasMore(hasMore)
        if (isPrepending()) {
            getRevealJob()?.cancel()
            setRevealJob(scope.launch {
                if (!pageOpen() || currentKind() != responseKind) return@launch
                incoming.asReversed().forEachIndexed { index, item ->
                    if (!pageOpen() || currentKind() != responseKind) return@launch
                    val items = getItems()
                    if (items.none { it.id == item.id && it.kind == item.kind }) {
                        items.add(0, item)
                        refreshAdapterSafely()
                    }
                    if (index < incoming.lastIndex) delay(200L)
                }
                setPrepending(false)
                stopRefreshing()
                persistVisibleCount(getItems().size)
                requestMissingThumbnails()
                refreshAdapterSafely()
            })
        } else {
            val items = getItems()
            val previousCount = items.size
            val nextPageItems = incoming.filter { item ->
                items.none { it.id == item.id && it.kind == item.kind }
            }
            if (nextPageItems.isNotEmpty()) items.addAll(nextPageItems)
            val restoredCount = items.size
            renderPage()
            requestMissingThumbnails()
            if (restoredCount > previousCount &&
                restoredCount < getRestoreTarget() &&
                hasMore && pageOpen() && currentKind() == responseKind
            ) {
                requestPage(false)
            } else if (restoredCount >= getRestoreTarget() || !hasMore) {
                setRestoreTarget(restoredCount)
                persistVisibleCount(restoredCount)
            }
        }

        val items = getItems()
        diagnostic(
            "GALLERY_LIST_RENDERED",
            "requestId=$requestId; received=${incoming.size}; visibleItems=${items.size}; hasMore=$hasMore; nextOffset=${response.optInt("nextOffset", getOffset())}; prepend=${isPrepending()}"
        )
        if (incoming.isEmpty() && isPrepending()) {
            showToast("Tidak ada media yang lebih baru.")
        } else if (incoming.isEmpty() && items.isEmpty()) {
            showToast(
                if (currentKind() == "image") "Belum ada foto yang dapat diakses di nmaX."
                else "Belum ada video yang dapat diakses di nmaX."
            )
        }
    }

    private fun persistVisibleCount(count: Int) {
        context.getSharedPreferences("promagh_gallery", Context.MODE_PRIVATE)
            .edit()
            .putInt("visible_${currentKind()}_${getSort()}", count)
            .apply()
    }
}
