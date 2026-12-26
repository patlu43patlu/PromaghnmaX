package com.promagh.parent.livekit

/**
 * Coordinates teardown of a Parent remote session.
 *
 * Cleanup order is intentionally explicit: stop commands and jobs first,
 * detach tracks before releasing the room/renderer, then clear page state.
 */
internal class RemoteSessionCleanupController(
    private val setScreenAwake: (Boolean) -> Unit,
    private val dispatchStopCommand: (String, String) -> Unit,
    private val stopTaskGuard: () -> Unit,
    private val cancelConnectJob: () -> Unit,
    private val cancelStatsJob: () -> Unit,
    private val cancelEventJob: () -> Unit,
    private val recordCameraClosed: () -> Unit,
    private val unregisterNetworkMonitor: () -> Unit,
    private val stopFrameWatchdog: () -> Unit,
    private val cancelCameraSearchTimeout: () -> Unit,
    private val resetFrameSamples: () -> Unit,
    private val removeResolutionListener: () -> Unit,
    private val detachVideoTrack: () -> Unit,
    private val clearVideoState: () -> Unit,
    private val resetScreenState: () -> Unit,
    private val resetAudioTracks: () -> Unit,
    private val clearAudioButton: () -> Unit,
    private val releaseStandaloneAudio: () -> Unit,
    private val stopAudioSearch: () -> Unit,
    private val releaseAudioRecorder: () -> Unit,
    private val releaseRoom: () -> Unit,
    private val releaseRenderer: () -> Unit,
    private val clearSessionViews: () -> Unit,
    private val clearSessionState: () -> Unit,
    private val clearCameraSearchPage: () -> Unit,
    private val clearCameraContainer: () -> Unit
) {
    fun close(
        feature: String,
        sessionCode: String?,
        keepTaskGuard: Boolean,
        sendStopCommand: Boolean
    ) {
        setScreenAwake(false)
        if (sendStopCommand && sessionCode != null) {
            dispatchStopCommand(feature, sessionCode)
        }
        if (!keepTaskGuard) stopTaskGuard()

        cancelConnectJob()
        cancelStatsJob()
        cancelEventJob()
        if (feature == "camera") recordCameraClosed()
        unregisterNetworkMonitor()
        stopFrameWatchdog()
        cancelCameraSearchTimeout()
        resetFrameSamples()
        removeResolutionListener()
        detachVideoTrack()
        clearVideoState()
        resetScreenState()
        resetAudioTracks()
        clearAudioButton()
        releaseStandaloneAudio()
        stopAudioSearch()
        releaseAudioRecorder()
        releaseRoom()
        releaseRenderer()
        clearSessionViews()
        clearSessionState()
        clearCameraSearchPage()
        clearCameraContainer()
    }
}
