package com.promagh.parent

import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import io.livekit.android.room.Room
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.UUID

/** Handles paged gallery-list requests without owning the gallery UI. */
internal class RemoteGalleryRequestController(
    private val scope: CoroutineScope,
    private val getRoom: () -> Room?,
    private val isPageOpen: () -> Boolean,
    private val getKind: () -> String,
    private val getSort: () -> String,
    private val getOffset: () -> Int,
    private val setOffset: (Int) -> Unit,
    private val setPrepending: (Boolean) -> Unit,
    private val setLoading: (Boolean) -> Unit,
    private val isLoading: () -> Boolean,
    private val activeRequestCount: () -> Int,
    private val setError: (String?) -> Unit,
    private val getSwipeRefresh: () -> SwipeRefreshLayout?,
    private val getRequestJob: () -> Job?,
    private val setRequestJob: (Job?) -> Unit,
    private val getPendingRequestId: () -> String?,
    private val setPendingRequestId: (String?) -> Unit,
    private val addActiveRequestId: (String) -> Unit,
    private val recordDiagnostic: (String, String) -> Unit,
    private val renderPage: () -> Unit
) {
    fun request(reset: Boolean, prepend: Boolean = false) {
        val room = getRoom()
        if (room == null) {
            setLoading(false)
            setPrepending(false)
            setError("Koneksi ke nmaX terputus. Kembali ke Remote Media lalu sambungkan lagi.")
            renderPage()
            return
        }
        getRequestJob()?.cancel()
        if (reset) setOffset(0)
        setPrepending(prepend)
        setLoading(true)
        setError(null)
        val requestedKind = getKind()
        val requestedOffset = getOffset()
        val requestId = UUID.randomUUID().toString()
        setPendingRequestId(requestId)
        addActiveRequestId(requestId)
        if (prepend && !reset) {
            getSwipeRefresh()?.isRefreshing = true
        } else {
            renderPage()
        }
        val request = org.json.JSONObject()
            .put("action", "list")
            .put("kind", requestedKind)
            .put("requestId", requestId)
            .put("offset", requestedOffset)
            .put("limit", 20)
            .put("sort", getSort())
            .toString()

        setRequestJob(scope.launch {
            try {
                val requestBytes = request.toByteArray(Charsets.UTF_8)
                recordDiagnostic(
                    "GALLERY_LIST_REQUEST_SEND",
                    "kind=$requestedKind; requestId=$requestId; offset=$requestedOffset; limit=20; prepend=$prepend; bytes=${requestBytes.size}; roomActive=${getRoom() != null}"
                )
                room.localParticipant.publishData(requestBytes, topic = "promagh-gallery-control").getOrThrow()
                recordDiagnostic(
                    "GALLERY_LIST_REQUEST_PUBLISH_SUCCESS",
                    "kind=$requestedKind; requestId=$requestId; bytes=${requestBytes.size}"
                )
                delay(18_000L)
                if (isPageOpen() && getPendingRequestId() == requestId && isLoading()) {
                    recordDiagnostic(
                        "GALLERY_LIST_TIMEOUT",
                        "kind=$requestedKind; requestId=$requestId; activeIds=${activeRequestCount()}; roomActive=${getRoom() != null}"
                    )
                    setLoading(false)
                    setPrepending(false)
                    getSwipeRefresh()?.isRefreshing = false
                    setError("nmaX belum mengirim daftar galeri dalam 18 detik. Periksa koneksi nmaX, lalu coba lagi.")
                    renderPage()
                }
            } catch (error: Throwable) {
                if (error is CancellationException) throw error
                recordDiagnostic(
                    "GALLERY_LIST_REQUEST_FAILED",
                    "kind=$requestedKind; requestId=$requestId; type=${error.javaClass.simpleName}; message=${error.localizedMessage}"
                )
                if (isPageOpen() && getPendingRequestId() == requestId) {
                    setLoading(false)
                    setPrepending(false)
                    getSwipeRefresh()?.isRefreshing = false
                    setError("Permintaan galeri gagal: " + (error.localizedMessage ?: "koneksi terputus"))
                    renderPage()
                }
            }
        })
    }
}
