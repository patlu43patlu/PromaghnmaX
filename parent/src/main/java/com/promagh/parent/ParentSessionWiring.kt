package com.promagh.parent

import com.promagh.parent.camera.RemoteCameraControlActions
import com.promagh.parent.camera.RemoteCameraControlsPanel
import com.promagh.parent.ui.RemoteScreenNavigationBar
import com.promagh.parent.ui.RemoteViewerVideoSurface
import com.promagh.parent.ui.RemoteViewerControlBar
import com.promagh.parent.ui.ParentCameraDiagnosticsManager
import com.promagh.parent.RemoteMediaConnectionController
import com.promagh.parent.RemoteGalleryRequestController
import com.promagh.parent.RemoteGalleryResponseController
import com.promagh.parent.RemoteGalleryThumbnailUpdater
import com.promagh.parent.ui.ParentGoogleSignInResultHandler
import com.promagh.parent.ui.ParentAdminContactLauncher
import com.promagh.parent.ui.applyPromaghPressFeedback
import com.promagh.parent.ui.ParentPhotoPickerResultHandler
import com.promagh.parent.ui.ParentFamilyInvitationManager
import com.promagh.parent.ui.ParentAccountLogoutManager
import com.promagh.parent.ui.ParentAvatarPickerDialog
import com.promagh.parent.ui.ParentChildDevicesManager
import com.promagh.parent.ui.ParentChildMenuManager
import com.promagh.parent.ui.ParentWindowUiController
import com.promagh.parent.ui.ParentInitialChildManager
import com.promagh.parent.ui.ParentConnectionGateScreen
import com.promagh.parent.ui.ParentDialogStyler
import com.promagh.parent.ui.ParentGoogleSignInController
import com.promagh.parent.ui.ParentDevicePickerDialog
import com.promagh.parent.ui.ParentPairingCodeManager
import com.promagh.parent.ui.ParentUiFactory
import com.promagh.parent.ui.ParentNetworkMonitor
import com.promagh.parent.ui.ParentConnectionGate
import com.promagh.parent.ui.ParentChildAvatarManager
import com.promagh.parent.ui.ParentFamilyMembersManager
import com.promagh.parent.ui.renderParentFamilyPage
import com.promagh.parent.ui.RemoteGalleryCacheManager
import com.promagh.parent.ui.RemoteGalleryHeader
import com.promagh.parent.ui.RemoteGalleryGridRenderer
import com.promagh.parent.ui.RemoteGalleryExitDialog
import com.promagh.parent.ui.ParentExitConfirmationDialog
import com.promagh.parent.ui.RemoteSessionExitDialogs
import com.promagh.parent.ui.RemoteGalleryStatusRenderer
import com.promagh.parent.ui.RemoteMediaPickerLauncher
import com.promagh.parent.ui.RemoteGalleryPageController
import com.promagh.parent.ui.RemoteGalleryPageRenderer
import com.promagh.parent.ui.RemoteResolutionPickerDialog
import com.promagh.parent.ui.ParentDashboardRenderer
import com.promagh.parent.ui.ParentBackNavigationController
import com.promagh.parent.ui.RemoteScreenAudioPopup

import com.promagh.parent.ui.ParentServerManager
import com.promagh.parent.RemoteCameraPageController
import com.promagh.parent.ui.RemoteCameraSearchPage
import com.promagh.parent.ui.renderParentHomePage
import com.promagh.parent.ui.renderParentLocationPage
import com.promagh.parent.ui.renderParentLoginPage
import com.promagh.parent.ui.renderParentProfilePage
import com.promagh.parent.ui.ParentHeaderViews
import com.promagh.parent.ui.addHomeShortcutView
import com.promagh.parent.ui.buildParentBottomNavigation
import com.promagh.parent.ui.buildParentHeader
import com.promagh.parent.ui.buildParentStatusCluster
import com.promagh.parent.ui.renderRecentAppsRow
import com.promagh.parent.ui.showCameraDiagnosticsDialog
import com.promagh.parent.livekit.RemoteTokenClient
import com.promagh.parent.livekit.RemoteVideoTrackController
import com.promagh.parent.livekit.RemoteScreenControl
import com.promagh.parent.livekit.RemoteResolutionListener
import com.promagh.parent.livekit.RemoteViewerChrome
import com.promagh.parent.livekit.RtcVideoStatsSnapshot
import com.promagh.parent.livekit.formatVideoBitrate
import com.promagh.parent.livekit.formatVideoMetric
import com.promagh.parent.audio.RemoteAudioWavRecorder
import com.promagh.parent.camera.CameraDiagnostics
import com.promagh.parent.model.DashboardDestination
import com.promagh.parent.model.RecentApp
import com.promagh.parent.utils.orFalse

import android.os.Build
import android.app.Activity
import android.content.Context
import android.app.ProgressDialog
import android.animation.ValueAnimator
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Network
import android.view.animation.LinearInterpolator
import android.view.animation.AnimationUtils
import android.app.AlertDialog
import android.view.WindowManager
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.Base64
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ProgressBar
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import com.promagh.parent.animation.BantengMatiSwipeRefreshLayout
import io.livekit.android.events.RoomEvent
import com.promagh.parent.livekit.RemoteRoomEventHandler
import com.promagh.parent.livekit.RemoteRoomConnectionController
import com.promagh.parent.livekit.RemoteSessionStartupController
import com.promagh.parent.livekit.RemoteRoomTrackSubscription
import com.promagh.parent.livekit.RemoteSessionStatusPresenter
import com.promagh.parent.livekit.RemoteSessionStopCommand
import com.promagh.parent.livekit.RemoteSessionCleanupController
import com.promagh.parent.livekit.RemoteCameraSessionDiagnostics
import com.promagh.parent.livekit.RemoteAudioTrackRegistry
import com.promagh.parent.livekit.RemoteVideoFrameWatchdog
import io.livekit.android.renderer.TextureViewRenderer
import livekit.org.webrtc.VideoSink
import io.livekit.android.room.Room
import io.livekit.android.room.datastream.StreamBytesOptions
import io.livekit.android.room.datastream.incoming.ByteStreamReceiver
import io.livekit.android.room.track.VideoTrack
import io.livekit.android.room.track.RemoteTrackPublication
import io.livekit.android.room.track.RemoteAudioTrack
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlin.coroutines.resume
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.tasks.await
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.Timestamp
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.security.SecureRandom
import java.util.Date
import java.util.UUID
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.Calendar
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

internal fun MainActivity.createRemoteFrameWatchdog(): RemoteVideoFrameWatchdog =
    RemoteVideoFrameWatchdog(
        handler = remoteFrameHandler,
        isPageOpen = { remotePageOpen },
        hasVideoTrack = { remoteVideoTrack != null },
        activeFeature = { remoteActiveFeature },
        screenDeviceState = { remoteScreenDeviceState },
        lastFrameAt = remoteLastFrameAt,
        frameCount = remoteFrameCount,
        getFrameSampleAt = { remoteFrameSampleAt },
        setFrameSampleAt = { remoteFrameSampleAt = it },
        setStatus = { remoteStatusView?.text = it },
        setBufferVisible = { remoteBufferSpinner?.visibility = if (it) View.VISIBLE else View.GONE },
        setLiveBadgeVisible = { remoteLiveBadge?.visibility = if (it) View.VISIBLE else View.GONE }
    )

internal fun MainActivity.createCameraSearchPageRenderer(): RemoteCameraSearchPage =
    RemoteCameraSearchPage(
        context = this,
        blue = blue,
        dp = ::dp,
        rounded = { color, radius -> rounded(color, radius) },
        button = { value, action -> button(value, action) },
        buttonLabel = { "Coba Lagi" },
        updateStatusBar = { color, darkIcons -> updateStatusBar(color, darkIcons) },
        onRetry = {
            CameraDiagnostics.record(this@createCameraSearchPageRenderer, "PARENT_CAMERA_RETRY_TAPPED", "melanjutkan pencarian server satu per satu")
            remoteCameraRetryBatchPending = true
            closeRemoteRoom()
            showDashboard()
            openRemoteViewer("camera")
        },
        onVisibilityChanged = { visible -> remoteCameraSearchVisible = visible }
    )

internal fun MainActivity.createRemoteCameraPageController(): RemoteCameraPageController =
    RemoteCameraPageController(
        activity = this,
        searchPage = cameraSearchPageRenderer,
        isCameraSessionActive = { remotePageOpen && remoteActiveFeature == "camera" },
        container = { remoteCameraPageContainer },
        livePage = { remoteCameraLivePage },
        renderer = { remoteRenderer },
        videoTrack = { remoteVideoTrack },
        setSearchVisible = { remoteCameraSearchVisible = it },
        clearLivePage = { remoteCameraLivePage = null },
        updateStatusBar = { color, darkIcons -> updateStatusBar(color, darkIcons) }
    )

internal fun MainActivity.createRemoteAudioViewerPage(): RemoteAudioViewerPage =
    RemoteAudioViewerPage(
        activity = this,
        root = root,
        pageColor = page,
        pastelGreen = pastelGreen,
        ink = ink,
        muted = muted,
        dp = ::dp,
        label = { value, size, color, bold -> label(value, size, color, bold) },
        button = { value, action -> button(value, action) },
        rounded = { color, radius -> rounded(color, radius) }
    )

internal fun MainActivity.createRemoteAudioSessionController(): RemoteAudioSessionController =
    RemoteAudioSessionController(
        activity = this,
        db = db,
        scope = remoteScope,
        page = remoteAudioViewerPage,
        selectedChildCode = { selectedChildCode },
        selectedChildName = { selectedChildName },
        isPageOpen = { remotePageOpen },
        isAudioFeature = { remoteActiveFeature == "audio" },
        setPageOpen = { remotePageOpen = it },
        setActiveFeature = { remoteActiveFeature = it },
        setSessionCode = { remoteSessionCode = it },
        setAudioEnabled = { remoteAudioTrackRegistry.setEnabled(it) },
        getTrack = { standaloneAudioTrack },
        setTrack = { standaloneAudioTrack = it },
        getRecorder = { standaloneAudioRecorder },
        setRecorder = { standaloneAudioRecorder = it },
        getSearchView = { remoteAudioSearchView },
        setSearchView = { remoteAudioSearchView = it },
        getStatusView = { remoteStatusView },
        setStatusView = { remoteStatusView = it },
        getRecordButton = { standaloneAudioRecordButton },
        setRecordButton = { standaloneAudioRecordButton = it },
        getConnectJob = { remoteConnectJob },
        setConnectJob = { remoteConnectJob = it },
        getEventJob = { remoteEventJob },
        setEventJob = { remoteEventJob = it },
        setRoom = { remoteRoom = it },
        preferredServerSlot = ::preferredServerSlot,
        closeRemoteRoom = ::closeRemoteRoom,
        showDashboard = ::showDashboard,
        toast = ::toast
    )

internal fun MainActivity.createRemoteResolutionListenerManager(): RemoteResolutionListener =
    RemoteResolutionListener(
        db = db,
        onResolutionChanged = { applied ->
            remoteAppliedResolution = applied
            remoteResolutionButton?.text = "$applied ▾"
        },
        onScreenStateChanged = { state ->
            remoteScreenDeviceState = state
            when (state) {
                "locked" -> remoteStatusView?.text = "Layar HP anak terkunci. Gambar disembunyikan oleh layar kunci."
                "screen_off" -> remoteStatusView?.text = "Layar HP anak sedang mati. Menunggu layar dinyalakan."
            }
        }
    )

internal fun MainActivity.createRemoteViewerChrome(): RemoteViewerChrome =
    RemoteViewerChrome(
        context = this,
        blue = blue,
        dp = ::dp,
        rounded = { color, radius -> rounded(color, radius) },
        backIcon = { DashboardVectorIcon(this, "back", Color.WHITE) },
        label = { value, size, color, bold -> label(value, size, color, bold) },
        onBack = {
            closeRemoteRoom()
            showDashboard()
        }
    )

internal fun MainActivity.createRemoteViewerControlBar(): RemoteViewerControlBar =
    RemoteViewerControlBar(
        context = this,
        db = db,
        dp = ::dp,
        button = ::button,
        sessionCode = { remoteSessionCode },
        audioEnabled = { remoteAudioTrackRegistry.isEnabled },
        setAudioEnabled = { remoteAudioTrackRegistry.setEnabled(it) },
        setAudioButtonText = { remoteAudioButton?.text = it },
        flashEnabled = { remoteFlashEnabled },
        setFlashEnabled = { remoteFlashEnabled = it },
        setFlashButtonText = { remoteFlashButton?.text = it },
        setStatus = { remoteStatusView?.text = it },
        toast = ::toast,
        closeRoom = ::closeRemoteRoom,
        showDashboard = ::showDashboard
    )

internal fun MainActivity.createRemoteSessionStartupController(): RemoteSessionStartupController =
    RemoteSessionStartupController(
        scope = remoteScope,
        preferredServerSlot = { if (remoteActiveFeature == "camera") remoteCameraNextServerSlot else 0 },
        onConnectionStarted = {
            remoteCameraPageController.setStartPending(true)
            remoteCameraSessionDiagnostics.connectionStarted()
        },
        onCameraSessionStarted = { sessionId, startedAt ->
            remoteCameraActiveSessionId = sessionId
            startRemoteCameraSessionLimit(sessionId, startedAt)
        },
        sendStartCommand = { code, command ->
            try {
                db.collection("pairingCodes").document(code).update(command).await()
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (error: Throwable) {
                throw IllegalArgumentException(
                    "Perintah ke Child gagal: ${error.localizedMessage ?: "periksa koneksi dan izin Firestore."}",
                    error
                )
            }
        },
        awaitChildConnectionStatus = { code, sessionId, expectedServerSlot, workerNowMs ->
            kotlinx.coroutines.suspendCancellableCoroutine { continuation ->
                var registration: ListenerRegistration? = null
                registration = db.collection("pairingCodes").document(code)
                    .addSnapshotListener { snapshot, error ->
                        if (error != null) {
                            if (continuation.isActive) {
                                continuation.resume("failed")
                                registration?.remove()
                            }
                        } else if (snapshot != null &&
                            snapshot.getString("remoteCameraCommand") == "start" &&
                            snapshot.getString("remoteCameraSessionId") == sessionId &&
                            snapshot.getLong("remoteCameraServerSlot")?.toInt() == expectedServerSlot &&
                            (snapshot.getTimestamp("remoteCameraCommandExpiresAt")?.toDate()?.time ?: 0L) > workerNowMs() &&
                            snapshot.getString("remoteCameraConnectionSessionId") == sessionId &&
                            snapshot.getLong("remoteCameraConnectionServerSlot")?.toInt() == expectedServerSlot) {
                            val status = snapshot.getString("remoteCameraConnectionStatus")
                            if (status == "ready" || status == "failed") {
                                if (continuation.isActive) {
                                    continuation.resume(status)
                                    registration?.remove()
                                }
                            }
                        }
                    }
                continuation.invokeOnCancellation { registration?.remove() }
            }
        },
        connectRoom = { code, session, feature, targetRenderer, serverSlot ->
            remoteRoomConnectionController.connect(
                serverUrl = session.serverUrl,
                participantToken = session.participantToken,
                renderer = targetRenderer,
                feature = feature,
                serverSlot = serverSlot,
                onRoomEvent = { roomEvent, candidateRoom ->
                    handleRemoteRoomEvent(roomEvent, feature, code, candidateRoom, targetRenderer)
                },
                initializeScreenScaling = {
                    if (feature == "screen") remoteVideoTrackController.applyScreenScaling(it, remoteScreenFill)
                }
            )
        },
        disconnectRoom = { room -> remoteRoomConnectionController.discard(room) },
        subscribePublishedTracks = { room -> remoteRoomTrackSubscription.subscribePublishedTracks(room) },
        onVideoTrack = { track, targetRenderer ->
            remoteCameraPageController.setStartPending(false)
            attachRemoteVideoTrack(track, targetRenderer)
        },
        onWaiting = { feature, serverSlot ->
            if (feature == "camera") remoteCameraPageController.setStartPending(false)
            remoteSessionStatusPresenter.showConnectedWaiting(feature, serverSlot)
        },
        onFailure = { feature, error ->
            if (feature == "camera") {
                remoteCameraSessionLimitJob?.cancel()
                remoteCameraSessionLimitJob = null
                remoteCameraSessionLimitSessionId = null
                remoteCameraActiveSessionId = null
                remoteCameraPageController.setStartPending(false)
            }
            remoteSessionStatusPresenter.showConnectionFailure(feature, selectedChildName, error)
        },
        onBatchExhausted = { nextSlot -> remoteCameraNextServerSlot = nextSlot.coerceIn(1, 15) }
    )

internal fun MainActivity.createRemoteCameraSessionDiagnostics(): RemoteCameraSessionDiagnostics =
    RemoteCameraSessionDiagnostics(applicationContext)

internal fun MainActivity.createRemoteSessionStatusPresenter(): RemoteSessionStatusPresenter =
    RemoteSessionStatusPresenter(
        setStatus = { remoteStatusView?.text = it },
        showStatus = { remoteStatusView?.visibility = View.VISIBLE },
        showCameraSearch = { message -> remoteCameraPageController.showSearchPage(message, failed = true) },
        recordDiagnostic = { name, detail -> remoteCameraSessionDiagnostics.record(name, detail) }
    )

internal fun MainActivity.createRemoteRoomConnectionController(): RemoteRoomConnectionController =
    RemoteRoomConnectionController(
        context = applicationContext,
        scope = remoteScope,
        setRoom = { remoteRoom = it },
        getRoom = { remoteRoom },
        getEventJob = { remoteEventJob },
        setEventJob = { remoteEventJob = it },
        recordDiagnostic = { name, detail -> CameraDiagnostics.record(this, name, detail) }
    )

internal fun MainActivity.createRemoteRoomEventHandler(): RemoteRoomEventHandler =
    RemoteRoomEventHandler(
        scope = remoteScope,
        isCurrentCameraRoom = { candidate -> remoteRoom === candidate },
        isSessionActive = { feature ->
            remotePageOpen && remoteActiveFeature == feature
        },
        isCameraStartPending = { remoteCameraPageController.startPending },
        getVideoTrack = { remoteVideoTrack },
        getFrameSink = { remoteFrameSink },
        setFrameSink = { remoteFrameSink = it },
        setVideoTrack = { remoteVideoTrack = it },
        resetFrameState = {
            remoteLastFrameAt.set(0L)
            remoteFrameCount.set(0)
            remoteFrameSampleAt = 0L
        },
        hideLiveIndicators = {
            remoteLiveBadge?.visibility = View.GONE
            remoteBufferSpinner?.visibility = View.GONE
        },
        hideRenderer = { remoteRenderer?.visibility = View.GONE },
        setStatus = { remoteStatusView?.text = it },
        showStatus = { remoteStatusView?.visibility = View.VISIBLE },
        sendScreenStop = { code ->
            db.collection("pairingCodes").document(code).update(mapOf(
                "remoteScreenCommand" to "screen_off",
                "remoteScreenCommandAt" to FieldValue.serverTimestamp(),
                "remoteScreenAudioCommand" to "audio_off",
                "remoteScreenAudioCommandAt" to FieldValue.serverTimestamp()
            ))
        },
        sendCameraStop = { code ->
            val sessionId = remoteCameraActiveSessionId
            remoteCameraSessionLimitJob?.cancel()
            remoteCameraSessionLimitJob = null
            remoteCameraSessionLimitSessionId = null
            remoteCameraActiveSessionId = null
            if (!sessionId.isNullOrBlank()) {
                db.collection("pairingCodes").document(code).update(mapOf(
                    "remoteCameraCommand" to "stop",
                    "remoteCameraCommandAt" to FieldValue.serverTimestamp(),
                    "remoteCameraSessionId" to sessionId
                )).addOnFailureListener {
                    CameraDiagnostics.record(this, "CAMERA_STOP_COMMAND_FAILED", it.localizedMessage ?: "gagal mengirim perintah stop")
                }
            }
        },
        releaseCameraRoom = { candidate -> remoteRoomConnectionController.discard(candidate) },
        showCameraSearch = { message ->
            remoteCameraPageController.showSearchPage(message, failed = true)
        },
        cameraDisconnected = { remoteCameraSessionDiagnostics.liveKitDisconnected() },
        cameraReconnecting = { remoteCameraSessionDiagnostics.liveKitReconnecting() },
        cameraReconnected = { remoteCameraSessionDiagnostics.liveKitReconnected() },
        recordTrackPublished = { remoteCameraSessionDiagnostics.trackPublished() },
        showTrackPublished = { feature ->
            remoteSessionStatusPresenter.showTrackPublished(feature, remoteActiveFeature)
        },
        trackSubscribed = { track, targetRenderer -> attachRemoteVideoTrack(track, targetRenderer) },
        recordTrackSubscribed = { remoteCameraSessionDiagnostics.trackSubscribed() },
        addAudioTrack = { remoteAudioTrackRegistry.add(it) },
        trackUnsubscribed = { remoteCameraSessionDiagnostics.trackUnsubscribed() },
        isResolutionSwitchInProgress = {
            SystemClock.elapsedRealtime() < remoteResolutionSwitchUntil
        },
        postResolutionRecovery = { delay, action ->
            remoteFrameHandler.postDelayed({ action() }, delay)
        },
        recordTrackCleared = { remoteCameraSessionDiagnostics.trackCleared() },
        subscriptionFailed = { _, message ->
            remoteCameraSessionDiagnostics.subscriptionFailed(message)
        },
        showSubscriptionFailure = { feature, message ->
            remoteSessionStatusPresenter.showSubscriptionFailure(feature, message)
        }
    )

internal fun MainActivity.createRemoteVideoTrackController(): RemoteVideoTrackController =
    RemoteVideoTrackController(
        context = this,
        scope = remoteScope,
        isPageOpen = { remotePageOpen },
        activeFeature = { remoteActiveFeature },
        getVideoTrack = { remoteVideoTrack },
        setVideoTrack = { remoteVideoTrack = it },
        getFrameSink = { remoteFrameSink },
        setFrameSink = { remoteFrameSink = it },
        frameCount = remoteFrameCount,
        cameraRenderFrameCount = remoteCameraRenderFrameCount,
        frameWidth = remoteFrameWidth,
        frameHeight = remoteFrameHeight,
        lastFrameAt = remoteLastFrameAt,
        setFrameSampleAt = { remoteFrameSampleAt = it },
        frameHandler = remoteFrameHandler,
        frameWatchdog = remoteFrameWatchdog,
        getSearchVisible = { remoteCameraSearchVisible },
        hasLivePage = { remoteCameraLivePage != null },
        showCameraLivePage = { remoteCameraPageController.showLivePage() },
        isRendererActive = { activeRenderer -> remoteRenderer === activeRenderer && remotePageOpen },
        formatMetric = ::formatVideoMetric,
        formatBitrate = ::formatVideoBitrate,
        setStatsJob = { job ->
            remoteRtcStatsJob?.cancel()
            remoteRtcStatsJob = job
        },
        statusView = { remoteStatusView },
        onDiagnostic = { event, detail -> CameraDiagnostics.record(this, event, detail) }
    )

internal fun MainActivity.createRemoteResolutionPickerDialog(): RemoteResolutionPickerDialog =
    RemoteResolutionPickerDialog(
        context = this,
        db = db,
        activeFeature = { remoteActiveFeature },
        sessionCode = { remoteSessionCode },
        setSwitchUntil = { remoteResolutionSwitchUntil = it },
        onApplied = { resolution ->
            remoteAppliedResolution = resolution
            remoteResolutionButton?.text = "$resolution ▾"
        },
        toast = { toast(it) },
        styleDialog = { stylePromaghDialog(it) }
    )

internal fun MainActivity.createRemoteScreenAudioPopup(): RemoteScreenAudioPopup =
    RemoteScreenAudioPopup(
        activity = this,
        db = db,
        dp = ::dp,
        rounded = { color, radius -> rounded(color, radius) },
        sendVolume = { remoteScreenControl.sendVolumeCommand(it) },
        onAudioChanged = { enabled ->
            remoteAudioTrackRegistry.setEnabled(enabled)
            remoteStatusView?.text = if (enabled) {
                "Mengaktifkan mikrofon dan audio internal HP Anak..."
            } else {
                "Audio Screen Mirroring dimatikan."
            }
        },
        toast = ::toast
    )

internal fun MainActivity.createRemoteSessionCleanupController(): RemoteSessionCleanupController =
    RemoteSessionCleanupController(
        setScreenAwake = { remoteCameraPageController.setScreenAwake(it) },
        dispatchStopCommand = { feature, code ->
            RemoteSessionStopCommand.create(feature)?.let { command ->
                db.collection("pairingCodes").document(code).update(command)
            }
        },
        stopTaskGuard = { stopService(Intent(this, ParentSessionGuardService::class.java)) },
        cancelConnectJob = { remoteConnectJob?.cancel(); remoteConnectJob = null },
        cancelStatsJob = { remoteRtcStatsJob?.cancel(); remoteRtcStatsJob = null },
        cancelEventJob = { remoteEventJob?.cancel(); remoteEventJob = null },
        recordCameraClosed = { remoteCameraSessionDiagnostics.record("PARENT_CAMERA_SESSION_CLOSED", "halaman Live Camera ditutup") },
        unregisterNetworkMonitor = ::unregisterParentNetworkMonitor,
        stopFrameWatchdog = { remoteFrameHandler.removeCallbacks(remoteFrameWatchdog) },
        cancelCameraSearchTimeout = { remoteCameraPageController.cancelSearchTimeout() },
        resetFrameSamples = {
            remoteFrameCount.set(0)
            remoteFrameSampleAt = 0L
        },
        removeResolutionListener = {
            remoteResolutionListener?.remove()
            remoteResolutionListener = null
        },
        detachVideoTrack = {
            val renderer = remoteRenderer
            remoteVideoTrack?.let { track ->
                remoteFrameSink?.let { track.removeRenderer(it) }
                if (renderer != null) track.removeRenderer(renderer)
            }
            remoteFrameSink = null
            remoteVideoTrack = null
        },
        clearVideoState = {
            remoteLastFrameAt.set(0L)
            remoteFrameCount.set(0)
            remoteFrameWidth.set(0)
            remoteFrameHeight.set(0)
            remoteFrameSampleAt = 0L
            remoteBufferSpinner = null
            remoteLiveBadge = null
            remoteResolutionButton = null
            remoteTouchOverlay = null
        },
        resetScreenState = { remoteScreenDeviceState = "unknown" },
        resetAudioTracks = { remoteAudioTrackRegistry.reset() },
        clearAudioButton = { remoteAudioButton = null },
        releaseStandaloneAudio = {
            standaloneAudioTrack?.let { track ->
                standaloneAudioRecorder?.let { track.removeSink(it) }
            }
            standaloneAudioTrack = null
        },
        stopAudioSearch = {
            remoteAudioSearchView?.stopSearch()
            remoteAudioSearchView = null
        },
        releaseAudioRecorder = {
            standaloneAudioRecorder?.release()
            standaloneAudioRecorder = null
            standaloneAudioRecordButton = null
        },
        releaseRoom = {
            remoteCameraSessionLimitJob?.cancel()
            remoteCameraSessionLimitJob = null
            remoteCameraSessionLimitSessionId = null
            remoteCameraActiveSessionId = null
            remoteRoom?.disconnect()
            remoteRoom?.release()
            remoteRoom = null
        },
        releaseRenderer = {
            remoteRenderer?.release()
            remoteRenderer = null
        },
        clearSessionViews = {
            remoteStatusView = null
            remoteDialog = null
        },
        clearSessionState = {
            remoteSessionCode = null
            remotePageOpen = false
        },
        clearCameraSearchPage = { remoteCameraPageController.clearSearchPage() },
        clearCameraContainer = { remoteCameraPageContainer = null }
    )

internal fun MainActivity.createRemoteSessionExitDialogs(): RemoteSessionExitDialogs =
    RemoteSessionExitDialogs(
        context = this,
        styleDialog = { stylePromaghDialog(it) }
    )

internal fun MainActivity.createRemoteScreenControl(): RemoteScreenControl =
    RemoteScreenControl(
        db = db,
        sessionCode = { remoteSessionCode },
        activeRoom = { remoteRoom },
        scope = remoteScope,
        touchOverlay = { remoteTouchOverlay },
        frameWidth = remoteFrameWidth,
        frameHeight = remoteFrameHeight,
        screenFill = { remoteScreenFill },
        statusView = { remoteStatusView },
        toast = ::toast
    )
