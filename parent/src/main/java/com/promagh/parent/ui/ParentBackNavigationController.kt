package com.promagh.parent.ui

/** Routes Android Back presses to the active Parent page/session. */
internal class ParentBackNavigationController(
    private val connectionGateVisible: () -> Boolean,
    private val galleryOpen: () -> Boolean,
    private val confirmGalleryExit: (() -> Unit) -> Unit,
    private val closeGallery: () -> Unit,
    private val mediaPageOpen: () -> Boolean,
    private val closeMediaPage: () -> Unit,
    private val remotePageOpen: () -> Boolean,
    private val activeFeature: () -> String,
    private val cameraSearchVisible: () -> Boolean,
    private val confirmAudioExit: (() -> Unit) -> Unit,
    private val confirmCameraExit: (() -> Unit) -> Unit,
    private val confirmScreenExit: () -> Unit,
    private val closeRemoteRoom: () -> Unit,
    private val returnToDashboard: () -> Unit,
    private val serverManagerOpen: () -> Boolean,
    private val closeServerManager: () -> Unit,
    private val selectedTab: () -> Int,
    private val returnToPreviousDashboard: () -> Unit,
    private val confirmAppExit: (() -> Unit) -> Unit,
    private val finish: () -> Unit,
    private val notificationReaderOpen: () -> Boolean = { false },
    private val closeNotificationReader: () -> Unit = {}
) {
    fun handle(): Boolean {
        if (connectionGateVisible()) return true
        if (notificationReaderOpen()) {
            closeNotificationReader()
            return true
        }
        if (galleryOpen()) {
            confirmGalleryExit(closeGallery)
            return true
        }
        if (mediaPageOpen()) {
            closeMediaPage()
            return true
        }
        if (remotePageOpen() && activeFeature() == "audio") {
            confirmAudioExit {
                closeRemoteRoom()
                returnToDashboard()
            }
            return true
        }
        if (remotePageOpen() && activeFeature() == "screen") {
            confirmScreenExit()
            return true
        }
        if (remotePageOpen() && activeFeature() == "camera" && cameraSearchVisible()) {
            closeRemoteRoom()
            returnToDashboard()
            return true
        }
        if (remotePageOpen() && activeFeature() == "camera") {
            confirmCameraExit {
                closeRemoteRoom()
                returnToDashboard()
            }
            return true
        }
        if (serverManagerOpen()) {
            closeServerManager()
            return true
        }
        if (selectedTab() != 0) {
            returnToPreviousDashboard()
            return true
        }
        if (selectedTab() == 0) {
            confirmAppExit(finish)
            return true
        }
        return false
    }
}
