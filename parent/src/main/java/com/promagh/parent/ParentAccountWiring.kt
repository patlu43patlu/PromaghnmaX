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

internal fun MainActivity.createServerManager(): ParentServerManager =
    ParentServerManager(
        context = this,
        root = root,
        scope = remoteScope,
        isPageOpen = { serverManagerPageOpen },
        setPageOpen = { serverManagerPageOpen = it },
        page = page,
        pastelBlue = pastelBlue,
        ink = ink,
        muted = muted,
        blue = blue,
        dp = ::dp,
        rounded = { color, radius, tl, tr, br, bl -> rounded(color, radius, tl, tr, br, bl) },
        label = { value, size, color, bold -> label(value, size, color, bold) },
        button = { value, action -> button(value, action) },
        card = { parent, content -> card(parent, content) },
        matchWrap = ::matchWrap,
        updateStatusBar = { color, darkIcons, navigationColor ->
            updateStatusBar(color, darkIcons, navigationColor)
        },
        styleDialog = ::stylePromaghDialog,
        toast = ::toast,
        onBack = {
            selectedTab = 3
            dashboardEntrancePending = true
            showDashboard()
        }
    )

internal fun MainActivity.createParentGoogleSignInResultHandler(): ParentGoogleSignInResultHandler =
    ParentGoogleSignInResultHandler(
        auth = auth,
        setBusy = { setGoogleSignInBusy(it) },
        showError = { showGoogleSignInError(it) },
        onSignedIn = {
            selectedTab = 0
            dashboardHistory.clear()
            dashboardEntrancePending = true
            handleFamilyInviteAfterLogin {
                loadInitialChild { showDashboard() }
            }
        }
    )

internal fun MainActivity.createParentPhotoPickerResultHandler(): ParentPhotoPickerResultHandler =
    ParentPhotoPickerResultHandler(
        activity = this,
        pendingCode = { pendingPhotoCode },
        clearPendingCode = { pendingPhotoCode = null },
        onPhotoUpdated = { showDashboard() },
        showToast = { message -> toast(message) }
    )

internal fun MainActivity.createParentDashboardRenderer(): ParentDashboardRenderer =
    ParentDashboardRenderer(
        activity = this,
        root = root,
        selectedTab = { selectedTab },
        page = page,
        dp = ::dp,
        header = { header() },
        homePage = { homePage(it) },
        locationPage = { locationPage(it) },
        familyPage = { familyPage(it) },
        profilePage = { profilePage(it) },
        bottomNavigation = { bottomNavigation() },
        refreshSelectedChildStatus = { refreshSelectedChildStatus() },
        updateStatusBar = { color, darkIcons, navigationColor ->
            updateStatusBar(color, darkIcons, navigationColor)
        },
        isEntrancePending = { dashboardEntrancePending },
        setEntrancePending = { dashboardEntrancePending = it },
        isServerManagerOpen = { serverManagerPageOpen },
        showServerManager = { serverManagerPage() },
        closeRemoteMediaIfNeeded = {
            if (remoteMediaPageOpen || remoteMediaRoom != null || remoteMediaConnectJob?.isActive == true) {
                remoteMediaPageOpen = false
                remoteMediaTransferAnimator.clear()
                remoteGalleryRequestJob?.cancel()
                stopRemoteMediaStatusWatch()
                closeRemoteMediaSession()
            }
        }
    )

internal fun MainActivity.createParentChildStatusListener(): ParentChildStatusListener =
    ParentChildStatusListener(
        db = db,
        currentUid = { auth.currentUser?.uid.orEmpty() },
        ownerUid = { familyOwnerUid },
        currentChildName = { selectedChildName },
        recoverLockedChild = { code, refresh -> recoverFromLockedChildAccess(code, refresh) },
        toast = ::toast,
        onMissingDocument = {
            selectedChildOnline = false
            selectedChildNetwork = "Offline"
            selectedChildWifiName = ""
            renderHeaderStatus()
        },
        onChildStatus = { name, battery, charging, network, operator, wifi, apps, online ->
            selectedChildName = name
            selectedChildBattery = battery
            selectedChildCharging = charging
            selectedChildNetwork = network
            selectedChildOperator = operator
            selectedChildWifiName = wifi
            selectedChildRecentApps = apps
            selectedChildOnline = online
            renderRecentApps()
            renderHeaderStatus()
        }
    )

internal fun MainActivity.createParentCameraDiagnosticsManager(): ParentCameraDiagnosticsManager =
    ParentCameraDiagnosticsManager(
        activity = this,
        dp = ::dp,
        rounded = { color, radius -> rounded(color, radius) },
        styleDialog = ::stylePromaghDialog,
        toast = ::toast
    )

internal fun MainActivity.createParentExitConfirmationDialog(): ParentExitConfirmationDialog =
    ParentExitConfirmationDialog(
        context = this,
        dp = ::dp,
        rounded = { color, radius -> rounded(color, radius) },
        icon = { DashboardVectorIcon(this, "logout", blue) },
        blue = blue
    )

internal fun MainActivity.createParentBackNavigationController(): ParentBackNavigationController =
    ParentBackNavigationController(
        connectionGateVisible = { parentConnectionGate.isScreenVisible },
        galleryOpen = { remoteGalleryPageOpen },
        confirmGalleryExit = { onConfirm -> remoteGalleryExitDialog.show(onConfirm) },
        closeGallery = {
            remoteGalleryRevealJob?.cancel()
            remoteGalleryRevealJob = null
            remoteGalleryRequestJob?.cancel()
            remoteGalleryPendingListRequestId = null
            remoteGalleryActiveRequestIds.clear()
            remoteGalleryLoading = false
            remoteGalleryPrepending = false
            remoteGallerySwipeRefresh?.isRefreshing = false
            remoteGalleryPageOpen = false
            remoteGalleryGridView = null
            remoteGalleryGridAdapter = null
            remoteGalleryBitmapCache.evictAll()
            remoteGallerySwipeRefresh = null
            showRemoteMediaOptions()
        },
        mediaPageOpen = { remoteMediaPageOpen },
        closeMediaPage = {
            remoteMediaPageOpen = false
            remoteMediaTransferAnimator.clear()
            stopRemoteMediaStatusWatch()
            closeRemoteMediaSession()
            dashboardEntrancePending = true
            showDashboard()
        },
        remotePageOpen = { remotePageOpen },
        activeFeature = { remoteActiveFeature },
        cameraSearchVisible = { remoteCameraSearchVisible },
        confirmAudioExit = { onConfirm -> remoteSessionExitDialogs.confirmAudio(onConfirm) },
        confirmCameraExit = { onConfirm -> remoteSessionExitDialogs.confirmCamera(onConfirm) },
        confirmScreenExit = { confirmCloseRemoteRoom() },
        closeRemoteRoom = { closeRemoteRoom() },
        returnToDashboard = {
            dashboardEntrancePending = true
            showDashboard()
        },
        serverManagerOpen = { serverManagerPageOpen },
        closeServerManager = {
            serverManagerPageOpen = false
            selectedTab = 3
            dashboardEntrancePending = true
            showDashboard()
        },
        selectedTab = { selectedTab },
        returnToPreviousDashboard = { returnToPreviousDashboard() },
        confirmAppExit = { onConfirm -> parentExitConfirmationDialog.show(onConfirm) },
        finish = { finish() },
        notificationReaderOpen = { notificationReaderPageOpen },
        closeNotificationReader = { parentNotificationReaderPage.close() }
    )

internal fun MainActivity.createParentUiFactory(): ParentUiFactory =
    ParentUiFactory(
        context = this,
        dp = ::dp,
        rounded = { color, radius, tl, tr, br, bl -> rounded(color, radius, tl, tr, br, bl) },
        applyPressFeedback = ::applyPressFeedback,
        blue = blue,
        pastelBlue = pastelBlue,
        ink = ink,
        muted = muted
    )

internal fun MainActivity.createParentConnectionGateScreen(): ParentConnectionGateScreen =
    ParentConnectionGateScreen(
        activity = this,
        root = root,
        page = page,
        blue = blue,
        muted = muted,
        ink = ink,
        dp = ::dp,
        rounded = { color, radius -> rounded(color, radius) },
        label = { value, size, color, bold -> label(value, size, color, bold) },
        matchWrap = ::matchWrap,
        button = { value, action -> button(value, action) },
        updateStatusBar = { color, darkIcons, navigationColor -> updateStatusBar(color, darkIcons, navigationColor) },
        onRetry = ::runConnectionCheck
    )

internal fun MainActivity.createParentInitialChildManager(): ParentInitialChildManager =
    ParentInitialChildManager(
        activity = this,
        db = db,
        selectionPrefs = selectionPrefs,
        ownerUid = { familyOwnerUid ?: auth.currentUser?.uid.orEmpty() },
        currentUserUid = { auth.currentUser?.uid.orEmpty() },
        selectedChildCode = { selectedChildCode },
        onRestoreSelection = { code, name ->
            selectedChildCode = code
            selectedChildName = name
            listenSelectedChildUnreadNotifications()
        },
        onSaveSelectedChild = { code, name -> saveSelectedChild(code, name) },
        onClearSelectedChild = { code -> clearSelectedChild(code) },
        onShowDashboard = { showDashboard() },
        onSelectionReady = { dashboardSelectionReady = it }
    )

internal fun MainActivity.createParentDialogStyler(): ParentDialogStyler =
    ParentDialogStyler(
        activity = this,
        dp = ::dp,
        rounded = { color, radius -> rounded(color, radius) },
        ink = ink
    )

internal fun MainActivity.createParentGoogleSignInController(): ParentGoogleSignInController =
    ParentGoogleSignInController(
        activity = this,
        webClientId = getString(R.string.default_web_client_id),
        requestCode = signInRequest
    )

internal fun MainActivity.createParentDevicePickerDialog(): ParentDevicePickerDialog =
    ParentDevicePickerDialog(
        activity = this,
        root = root,
        db = db,
        ownerUid = { familyOwnerUid ?: auth.currentUser?.uid.orEmpty() },
        isOwner = { (familyOwnerUid ?: auth.currentUser?.uid.orEmpty()) == auth.currentUser?.uid },
        selectedChildCode = { selectedChildCode },
        selectedChildName = { selectedChildName },
        dp = ::dp,
        rounded = { color, radius, tl, tr, br, bl -> rounded(color, radius, tl, tr, br, bl) },
        label = { value, size, color, bold -> label(value, size, color, bold) },
        childAvatar = { code, size -> childAvatar(code, size) },
        buildStatusCluster = { battery, charging, online, network, wifi, operator, inset, minWidth ->
            buildStatusCluster(battery, charging, online, network, wifi, operator, inset, minWidth)
        },
        statusVectorIcon = { kind -> statusVectorIcon(kind) },
        networkStatus = { online, network, wifi, operator -> parentNetworkStatus(online, network, wifi, operator) },
        onPlaceholderToast = { placeholderToast(it) },
        onNavigate = { tab, section -> navigateToDashboard(tab, section) },
        onSaveSelectedChild = { code, name -> saveSelectedChild(code, name) },
        onWatchSelectedChildAvatar = { code -> watchSelectedChildAvatar(code) },
        onShowDashboard = { showDashboard() }
    )

internal fun MainActivity.createParentPairingCodeManager(): ParentPairingCodeManager =
    ParentPairingCodeManager(
        db = db,
        currentOwnerUid = { auth.currentUser?.uid },
        onToast = { toast(it) },
        onShowLogin = { showLogin() }
    )

internal fun MainActivity.createParentNetworkMonitor(): ParentNetworkMonitor =
    ParentNetworkMonitor(
        activity = this,
        isCameraSessionActive = { remotePageOpen && remoteActiveFeature == "camera" },
        describeNetwork = { capabilities -> describeParentNetwork(capabilities) }
    )

internal fun MainActivity.createParentConnectionGate(): ParentConnectionGate =
    ParentConnectionGate(
        activity = this,
        onShowConnectionScreen = { checking -> showConnectionScreen(checking) },
        onConnectionReady = { showCurrentState() }
    )

internal fun MainActivity.createParentChildAvatarManager(): ParentChildAvatarManager =
    ParentChildAvatarManager(
        context = this,
        dp = ::dp,
        rounded = { color, radius -> rounded(color, radius) }
    )

internal fun MainActivity.createParentFamilyMembersManager(): ParentFamilyMembersManager =
    ParentFamilyMembersManager(
        activity = this,
        db = db,
        muted = muted,
        label = { value, size, color -> label(value, size, color) },
        menuRow = { icon, title, action -> menuRow(icon, title, action) },
        onToast = { toast(it) },
        onStyleDialog = { stylePromaghDialog(it) },
        onShowDashboard = { showDashboard() },
        onSetFamilySection = { familySection = it }
    )

internal fun MainActivity.createParentChildMenuManager(): ParentChildMenuManager =
    ParentChildMenuManager(
        activity = this,
        db = db,
        photoPickerRequest = photoPickerRequest,
        onToast = { toast(it) },
        onStyleDialog = { stylePromaghDialog(it) },
        onShowDashboard = { showDashboard() },
        onSaveSelectedChild = { code, name -> saveSelectedChild(code, name) },
        onWatchSelectedChildAvatar = { code -> watchSelectedChildAvatar(code) },
        onShowAvatarPicker = { code, name -> showAvatarPicker(code, name) },
        onSetPendingPhotoCode = { pendingPhotoCode = it },
        onClearSelectedChild = { code -> clearSelectedChild(code) },
        onLoadInitialChild = { done -> loadInitialChild(done) }
    )

internal fun MainActivity.createParentChildDevicesManager(): ParentChildDevicesManager =
    ParentChildDevicesManager(
        activity = this,
        db = db,
        dp = { dp(it) },
        rounded = { color, radius -> rounded(color, radius) },
        label = { text, size, color, bold -> label(text, size, color, bold) },
        childAvatar = { code, size -> childAvatar(code, size) },
        statusIcon = { DashboardVectorIcon(this, "check", Color.rgb(47, 151, 100)) },
        overflowIcon = { DashboardVectorIcon(this, "more", muted) },
        muted = muted,
        ink = ink,
        onToast = { toast(it) },
        onShowChildMenu = { code, name, locked -> showChildMenu(code, name, locked) }
    )

internal fun MainActivity.createParentAvatarPickerDialog(): ParentAvatarPickerDialog =
    ParentAvatarPickerDialog(
        activity = this,
        db = db,
        onEnsureLocalAssets = { ensureLocalAssets() },
        dp = { dp(it) },
        rounded = { color, radius -> rounded(color, radius) },
        label = { text, size, color, bold -> label(text, size, color, bold) },
        ink = ink,
        blue = blue,
        avatarIcon = { color -> DashboardVectorIcon(this, "check", color) },
        onSaveSelectedChild = { code, name -> saveSelectedChild(code, name) },
        onToast = { toast(it) },
        onShowDashboard = { showDashboard() },
        onStyleDialog = { stylePromaghDialog(it) }
    )

internal fun MainActivity.createFamilyInvitationManager(): ParentFamilyInvitationManager =
    ParentFamilyInvitationManager(
        activity = this,
        auth = auth,
        db = db,
        onOwnerUidChanged = { familyOwnerUid = it },
        onToast = { toast(it) },
        onStyleDialog = { stylePromaghDialog(it) },
        onShowDashboard = { showDashboard() }
    )

internal fun MainActivity.createParentAccountLogoutManager(): ParentAccountLogoutManager =
    ParentAccountLogoutManager(
        activity = this,
        auth = auth,
        db = db,
        scope = remoteScope,
        captureSession = {
            ParentAccountLogoutManager.Session(
                mediaCode = pendingRemoteMediaCode,
                roomCode = remoteSessionCode,
                roomFeature = remoteActiveFeature
            )
        },
        prepareLocalLogout = {
            remoteMediaPageOpen = false
            remoteMediaTransferAnimator.clear()
            stopRemoteMediaStatusWatch()
            closeRemoteMediaSession(sendDisconnect = false)
            closeRemoteRoom(sendStopCommand = false)
            stopService(Intent(this, ParentSessionGuardService::class.java))
        },
        clearLocalState = {
            clearPairingCodeListener()
            clearSelectedChild()
            selectedChildStatusListener?.remove()
            selectedChildStatusListener = null
            selectionPrefs.edit().clear().commit()
            familyOwnerUid = null
            parentPairingCodeManager.clearActiveCode()
            dashboardSelectionReady = false
            lockedChildFallbackInProgress = false
            serverManagerPageOpen = false
            serverManager.clear()
            selectedTab = 0
            familySection = "members"
            dashboardHistory.clear()
        },
        onLoggedOut = {
            if (!isFinishing && !isDestroyed) {
                showLogin()
                toast("Berhasil keluar dari akun Promagh.")
            }
        },
        styleDialog = { stylePromaghDialog(it) }
    )

internal fun MainActivity.createParentAdminContactLauncher(): ParentAdminContactLauncher =
    ParentAdminContactLauncher(this) { message -> toast(message) }
