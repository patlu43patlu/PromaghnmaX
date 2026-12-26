package com.promagh.parent.ui

/** Coordinates opening a remote gallery page without owning the page's state. */
internal class RemoteGalleryPageController(
    private val hasConnection: () -> Boolean,
    private val resetReveal: () -> Unit,
    private val clearActiveRequests: () -> Unit,
    private val setPageOpen: (Boolean) -> Unit,
    private val setEntrancePending: (Boolean) -> Unit,
    private val setKind: (String) -> Unit,
    private val resetState: (String) -> Unit,
    private val render: () -> Unit,
    private val requestFirstPage: () -> Unit,
    private val toast: (String) -> Unit
) {
    fun open(kind: String) {
        if (!hasConnection()) {
            toast("Jalur Remote Media belum siap.")
            return
        }
        resetReveal()
        setPageOpen(true)
        setEntrancePending(true)
        clearActiveRequests()
        setKind(kind)
        resetState(kind)
        render()
        requestFirstPage()
    }
}
