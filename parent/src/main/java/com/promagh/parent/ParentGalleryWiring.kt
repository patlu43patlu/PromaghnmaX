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

internal fun MainActivity.createRemoteGalleryCacheManager(): RemoteGalleryCacheManager =
    RemoteGalleryCacheManager(
        filesDir = filesDir,
        evictBitmapCache = { remoteGalleryBitmapCache.evictAll() },
        onResult = { message ->
            Toast.makeText(this, message, Toast.LENGTH_LONG).show()
        }
    )

internal fun MainActivity.createRemoteGalleryPageController(): RemoteGalleryPageController =
    RemoteGalleryPageController(
        hasConnection = { remoteMediaRoom != null },
        resetReveal = { remoteGalleryRevealJob?.cancel() },
        clearActiveRequests = {
            remoteGalleryActiveRequestIds.clear()
            remoteGalleryPendingListRequestId = null
        },
        setPageOpen = { remoteGalleryPageOpen = it },
        setEntrancePending = { remoteGalleryEntrancePending = it },
        setKind = { remoteGalleryKind = it },
        resetState = {
            remoteGallerySort = "newest"
            remoteGalleryOffset = 0
            remoteGalleryRestoreTarget = getSharedPreferences("promagh_gallery", Context.MODE_PRIVATE)
                .getInt("visible_${it}_newest", 20).coerceAtLeast(20)
            remoteGalleryItems.clear()
            remoteGalleryHasMore = false
            remoteGalleryError = null
            remoteGalleryLoading = false
            remoteGalleryPrepending = false
        },
        render = { renderRemoteGalleryPage() },
        requestFirstPage = { requestRemoteGalleryPage(true) },
        toast = { toast(it) }
    )

internal fun MainActivity.createRemoteGalleryHeaderRenderer(): RemoteGalleryHeader =
    RemoteGalleryHeader(
        context = this,
        dp = ::dp,
        rounded = { color, radius -> rounded(color, radius) },
        label = { value, size, color, bold -> label(value, size, color, bold) },
        childAvatar = { code, size -> childAvatar(code, size) },
        ink = ink,
        blue = blue,
        muted = muted
    )

internal fun MainActivity.createRemoteGalleryGridRenderer(): RemoteGalleryGridRenderer =
    RemoteGalleryGridRenderer(
        context = this,
        dp = ::dp,
        rounded = { color, radius -> rounded(color, radius) }
    )

internal fun MainActivity.createRemoteGalleryStatusRenderer(): RemoteGalleryStatusRenderer =
    RemoteGalleryStatusRenderer(
        context = this,
        muted = muted,
        dp = ::dp,
        label = { value, size, color -> label(value, size, color) },
        button = { value, action -> button(value, action) }
    )

internal fun MainActivity.createRemoteGalleryPageRenderer(): RemoteGalleryPageRenderer =
    RemoteGalleryPageRenderer(
        activity = this,
        root = root,
        pageColor = page,
        blue = blue,
        muted = muted,
        dp = ::dp,
        updateStatusBar = { color, darkIcons -> updateStatusBar(color, darkIcons) },
        headerRenderer = remoteGalleryHeaderRenderer,
        statusRenderer = remoteGalleryStatusRenderer,
        gridRenderer = remoteGalleryGridRenderer,
        label = { value, size, color -> label(value, size, color) }
    )

internal fun MainActivity.createRemoteGalleryResponseController(): RemoteGalleryResponseController =
    RemoteGalleryResponseController(
        context = this,
        scope = remoteScope,
        getRoom = { remoteMediaRoom },
        pageOpen = { remoteGalleryPageOpen },
        currentKind = { remoteGalleryKind },
        activeRequest = { remoteGalleryActiveRequestIds.contains(it) },
        pendingListRequest = { remoteGalleryPendingListRequestId },
        setPendingListRequest = { remoteGalleryPendingListRequestId = it },
        requestJob = { remoteGalleryRequestJob },
        setLoading = { remoteGalleryLoading = it },
        setPrepending = { remoteGalleryPrepending = it },
        isPrepending = { remoteGalleryPrepending },
        setError = { remoteGalleryError = it },
        stopRefreshing = { remoteGallerySwipeRefresh?.isRefreshing = false },
        getItems = { remoteGalleryItems },
        loadCachedThumb = { remoteGalleryThumbnailCache.load(it) },
        getOffset = { remoteGalleryOffset },
        setOffset = { remoteGalleryOffset = it },
        setHasMore = { remoteGalleryHasMore = it },
        setRestoreTarget = { remoteGalleryRestoreTarget = it },
        getRestoreTarget = { remoteGalleryRestoreTarget },
        getSort = { remoteGallerySort },
        getRevealJob = { remoteGalleryRevealJob },
        setRevealJob = { remoteGalleryRevealJob = it },
        refreshAdapterSafely = { remoteGalleryGridAdapter?.notifyDataSetChanged() },
        renderPage = ::renderRemoteGalleryPage,
        requestPage = { requestRemoteGalleryPage(it) },
        updateThumbnail = { id, modified, requestId, thumb ->
            remoteGalleryThumbnailUpdater.update(id, modified, requestId, thumb)
        },
        diagnostic = ::recordRemoteMediaDiagnostic,
        showToast = ::toast
    )

internal fun MainActivity.createRemoteGalleryThumbnailUpdater(): RemoteGalleryThumbnailUpdater =
    RemoteGalleryThumbnailUpdater(
        scope = remoteScope,
        getItems = { remoteGalleryItems },
        getKind = { remoteGalleryKind },
        getGrid = { remoteGalleryGridView },
        isPageOpen = { remoteGalleryPageOpen },
        cacheBitmap = { key, bitmap -> remoteGalleryBitmapCache.put(key, bitmap) },
        saveCachedThumb = { item, encoded -> remoteGalleryThumbnailCache.save(item, encoded) }
    )

internal fun MainActivity.createRemoteGalleryRequestController(): RemoteGalleryRequestController =
    RemoteGalleryRequestController(
        scope = remoteScope,
        getRoom = { remoteMediaRoom },
        isPageOpen = { remoteGalleryPageOpen },
        getKind = { remoteGalleryKind },
        getSort = { remoteGallerySort },
        getOffset = { remoteGalleryOffset },
        setOffset = { remoteGalleryOffset = it },
        setPrepending = { remoteGalleryPrepending = it },
        setLoading = { remoteGalleryLoading = it },
        isLoading = { remoteGalleryLoading },
        activeRequestCount = { remoteGalleryActiveRequestIds.size },
        setError = { remoteGalleryError = it },
        getSwipeRefresh = { remoteGallerySwipeRefresh },
        getRequestJob = { remoteGalleryRequestJob },
        setRequestJob = { remoteGalleryRequestJob = it },
        getPendingRequestId = { remoteGalleryPendingListRequestId },
        setPendingRequestId = { remoteGalleryPendingListRequestId = it },
        addActiveRequestId = { remoteGalleryActiveRequestIds.add(it) },
        recordDiagnostic = ::recordRemoteMediaDiagnostic,
        renderPage = ::renderRemoteGalleryPage
    )

internal fun MainActivity.createRemoteGalleryExitDialog(): RemoteGalleryExitDialog =
    RemoteGalleryExitDialog(
        context = this,
        dp = ::dp,
        rounded = { color, radius -> rounded(color, radius) },
        icon = { DashboardVectorIcon(this, "info", blue) },
        blue = blue
    )

internal fun MainActivity.renderRemoteGalleryPage() {
    if (!remoteGalleryPageOpen || !remoteMediaPageOpen) return
    remoteGalleryPageRenderer.render(
        selectedChildCode = selectedChildCode,
        selectedChildName = selectedChildName,
        selectedKind = remoteGalleryKind,
        selectedSort = remoteGallerySort,
        items = remoteGalleryItems,
        loading = remoteGalleryLoading,
        error = remoteGalleryError,
        hasMore = remoteGalleryHasMore,
        prepending = remoteGalleryPrepending,
        pageOpen = remoteGalleryPageOpen,
        entrancePending = remoteGalleryEntrancePending,
        bitmapCache = remoteGalleryBitmapCache,
        scope = remoteScope,
        onSetEntrancePending = { remoteGalleryEntrancePending = it },
        onSetSwipeRefresh = { remoteGallerySwipeRefresh = it },
        onSetGrid = { grid, adapter ->
            remoteGalleryGridView = grid
            remoteGalleryGridAdapter = adapter
        },
        onTabSelected = { kind, sort ->
            if (remoteGalleryKind == kind && remoteGallerySort == sort) return@render
            remoteGalleryRevealJob?.cancel()
            remoteGalleryRequestJob?.cancel()
            remoteGalleryPendingListRequestId = null
            remoteGalleryActiveRequestIds.clear()
            remoteGalleryKind = kind
            remoteGallerySort = sort
            remoteGalleryOffset = 0
            remoteGalleryRestoreTarget = getSharedPreferences("promagh_gallery", Context.MODE_PRIVATE)
                .getInt("visible_${kind}_${sort}", 20).coerceAtLeast(20)
            remoteGalleryItems.clear()
            remoteGalleryHasMore = false
            remoteGalleryError = null
            remoteGalleryLoading = false
            remoteGalleryPrepending = false
            remoteGalleryBitmapCache.evictAll()
            renderRemoteGalleryPage()
            requestRemoteGalleryPage(true)
        },
        onRetryError = {
            remoteGalleryError = null
            val continueRestore = remoteGalleryItems.size < remoteGalleryRestoreTarget
            requestRemoteGalleryPage(
                reset = remoteGalleryItems.isEmpty(),
                prepend = remoteGalleryItems.isNotEmpty() && !continueRestore
            )
        },
        onRefresh = {
            if (!remoteGalleryLoading && !remoteGalleryPrepending && remoteGalleryHasMore) {
                requestRemoteGalleryPage(false, prepend = true)
                true
            } else false
        },
        onItemClick = ::showRemoteGalleryItem
    )
}
