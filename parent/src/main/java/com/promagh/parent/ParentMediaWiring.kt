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

internal fun MainActivity.createRemoteMediaConnectionController(): RemoteMediaConnectionController =
    RemoteMediaConnectionController(
        context = this,
        db = db,
        scope = remoteScope,
        isPageOpen = { remoteMediaPageOpen },
        getConnectJob = { remoteMediaConnectJob },
        setConnectJob = { remoteMediaConnectJob = it },
        stopSearchAnimation = { remoteMediaSearchAnimation?.stopSearch() },
        getRoom = { remoteMediaRoom },
        setRoom = { remoteMediaRoom = it },
        cancelGalleryEventJob = { remoteGalleryEventJob?.cancel() },
        setGalleryEventJob = { remoteGalleryEventJob = it },
        childName = { selectedChildName },
        renderSearchPage = ::renderRemoteMediaSearchPage,
        disconnectBarrier = { remoteMediaDisconnectBarrier },
        setDisconnectBarrier = { remoteMediaDisconnectBarrier = it },
        preferredServerSlot = ::preferredServerSlot,
        receiveGalleryFile = { receiveRemoteGalleryFile(it) },
        handleGalleryResponse = { remoteGalleryResponseController.handle(it) },
        recordDiagnostic = { event, detail -> recordRemoteMediaDiagnostic(event, detail) },
        updateSearchMessage = ::updateRemoteMediaSearchMessage,
        setPendingCode = { pendingRemoteMediaCode = it },
        showOptions = ::showRemoteMediaOptions,
        watchStatus = ::watchRemoteMediaStatus,
        closeSession = { sendDisconnect -> closeRemoteMediaSession(sendDisconnect) }
    )

internal fun MainActivity.createRemoteMediaPickerLauncher(): RemoteMediaPickerLauncher =
    RemoteMediaPickerLauncher(
        activity = this,
        requestCode = remoteMediaPickerRequest,
        pendingCode = { pendingRemoteMediaCode },
        setPendingMode = { pendingRemoteMediaMode = it },
        setPendingExtensions = { pendingRemoteMediaAllowedExtensions = it },
        toast = { toast(it) }
    )

internal fun MainActivity.createRemoteMediaUploadManager(): RemoteMediaUploadManager =
    RemoteMediaUploadManager(
        activity = this,
        scope = remoteScope,
        pendingCode = { pendingRemoteMediaCode },
        room = { remoteMediaRoom },
        setPendingKind = { pendingRemoteMediaKind = it },
        setSendStartedAt = { pendingRemoteMediaSendStartedAt = it },
        setStatus = { message, color ->
            remoteMediaStatusText?.setTextColor(color)
            remoteMediaStatusText?.text = message
        },
        recordDiagnostic = { event, detail -> recordRemoteMediaDiagnostic(event, detail) },
        startAnimation = { startRemoteMediaTransferAnimation(it) },
        stopAnimation = { stopRemoteMediaTransferAnimation() },
        toast = { toast(it) }
    )

internal fun MainActivity.createRemoteMediaSessionCloser(): RemoteMediaSessionCloser =
    RemoteMediaSessionCloser(
        db = db,
        scope = remoteScope,
        cancelConnect = {
            remoteMediaConnectJob?.cancel()
            remoteMediaConnectJob = null
        },
        stopSearch = {
            remoteMediaSearchAnimation?.stopSearch()
            remoteMediaSearchAnimation = null
            remoteMediaSearchStatus = null
        },
        clearGallery = {
            remoteGalleryRequestJob?.cancel()
            remoteGalleryRequestJob = null
            remoteGalleryRevealJob?.cancel()
            remoteGalleryRevealJob = null
            remoteGalleryPendingListRequestId = null
            remoteGalleryActiveRequestIds.clear()
            remoteGalleryLoading = false
            remoteGalleryPrepending = false
            remoteGalleryHasMore = false
            remoteGalleryError = null
            remoteGalleryItems.clear()
            remoteGalleryPageOpen = false
            remoteGalleryGridView = null
            remoteGalleryGridAdapter = null
            remoteGalleryBitmapCache.evictAll()
            remoteGallerySwipeRefresh = null
            remoteGalleryEventJob?.cancel()
            remoteGalleryEventJob = null
        },
        disconnectRoom = {
            val room = remoteMediaRoom
            remoteMediaRoom = null
            try { room?.disconnect() } catch (_: Exception) { }
            try { room?.release() } catch (_: Exception) { }
        },
        pendingCode = { pendingRemoteMediaCode },
        clearPendingCode = { pendingRemoteMediaCode = null },
        setDisconnectBarrier = { remoteMediaDisconnectBarrier = it }
    )

internal fun MainActivity.createRemoteMediaStatusPresenter(): RemoteMediaStatusPresenter =
    RemoteMediaStatusPresenter(
        onDiagnostic = { event, message -> recordRemoteMediaDiagnostic(event, message) },
        stopTransfer = { stopRemoteMediaTransferAnimation() },
        setStatus = { color, text ->
            if (color != null) remoteMediaStatusText?.setTextColor(color)
            remoteMediaStatusText?.text = text
        },
        setVisualizerActive = { active ->
            remoteMediaVisualizer?.visibility = if (active) View.VISIBLE else View.GONE
            if (active) remoteMediaVisualizer?.startAnimating()
            else remoteMediaVisualizer?.stopAnimating()
        }
    )

internal fun MainActivity.showRemoteMediaOptions() {
    val views = buildRemoteMediaOptionsPage(
        context = this,
        root = root,
        isPageOpen = remoteMediaPageOpen,
        blue = blue,
        ink = ink,
        muted = muted,
        dp = ::dp,
        rounded = { color, radius -> rounded(color, radius) },
        labelFactory = { value, size, color, bold -> label(value, size, color, bold) },
        applyPressFeedback = { view -> applyPressFeedback(view) },
        updateStatusBar = { updateStatusBar(page, darkIcons = true) },
        onLeavePage = {
            remoteMediaPageOpen = false
            stopRemoteMediaStatusWatch()
            closeRemoteMediaSession()
            showDashboard()
        },
        onLaunchPicker = { mode, mime, allowedMimeTypes, allowedExtensions ->
            launchRemoteMediaPicker(mode, mime, allowedMimeTypes, allowedExtensions)
        },
        onOpenGallery = { openRemoteGalleryPage("image") },
        onShowDiagnostics = { showRemoteMediaDiagnosticsDialog() }
    ) ?: return
    remoteMediaVisualizer = views.visualizer
    remoteMediaStatusText = views.statusText
}

internal fun MainActivity.renderRemoteMediaSearchPage(searching: Boolean, message: String) {
    if (!remoteMediaPageOpen) return
    val views = buildRemoteMediaSearchPage(
        context = this,
        root = root,
        searching = searching,
        message = message,
        selectedChildName = selectedChildName,
        dp = ::dp,
        rounded = { color, radius -> rounded(color, radius) },
        label = { value, size, color, bold -> label(value, size, color, bold) },
        pageColor = page,
        blue = blue,
        ink = ink,
        muted = muted,
        updateStatusBar = { updateStatusBar(page, darkIcons = true) },
        stopPreviousSearch = { remoteMediaSearchAnimation?.stopSearch() },
        onRetry = {
            val code = pendingRemoteMediaCode
            if (code != null && !remoteMediaConnectJob?.isActive.orFalse()) {
                remoteMediaConnectionController.start(code)
            }
        }
    )
    remoteMediaSearchAnimation = views.animation
    remoteMediaSearchStatus = views.status
}
