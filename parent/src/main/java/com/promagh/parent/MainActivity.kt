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
import com.promagh.parent.ui.ParentNotificationReaderPage
import com.promagh.parent.ui.ParentRequiredPermissionsPage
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
import com.google.firebase.firestore.Query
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

class MainActivity : Activity() {
    internal val auth by lazy { FirebaseAuth.getInstance() }
    internal val db by lazy { FirebaseFirestore.getInstance() }
    internal val remoteScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    internal var remoteRoom: Room? = null
    internal var remoteConnectJob: Job? = null
    internal var remoteEventJob: Job? = null
    internal var remoteRtcStatsJob: Job? = null
    internal var remoteCameraSessionLimitJob: Job? = null
    internal var remoteCameraSessionLimitSessionId: String? = null
    internal var remoteCameraActiveSessionId: String? = null
    internal var cameraControlsPanel: RemoteCameraControlsPanel? = null
    internal var remoteRenderer: TextureViewRenderer? = null
    internal var remoteFrameSink: VideoSink? = null
    internal var remoteBufferSpinner: ProgressBar? = null
    internal var remoteLiveBadge: TextView? = null
    internal var remoteResolutionButton: TextView? = null
    internal var remoteTouchOverlay: View? = null
    internal var remoteResolutionListener: ListenerRegistration? = null
    internal var remoteAppliedResolution = "540p"
    internal var remoteScreenFill = false
    internal var remoteScreenDeviceState = "unknown"
    internal val remoteLastFrameAt = AtomicLong(0L)
    internal val remoteFrameCount = AtomicInteger(0)
    internal val remoteCameraRenderFrameCount = AtomicInteger(0)
    internal val remoteFrameWidth = AtomicInteger(0)
    internal val remoteFrameHeight = AtomicInteger(0)
    internal var remoteFrameSampleAt = 0L
    internal val remoteFrameHandler = Handler(Looper.getMainLooper())
    internal val remoteFrameWatchdog: RemoteVideoFrameWatchdog by lazy { createRemoteFrameWatchdog() }
    internal var remoteVideoTrack: VideoTrack? = null
    internal var remoteResolutionSwitchUntil = 0L
    internal val remoteAudioTrackRegistry by lazy { RemoteAudioTrackRegistry() }
    internal var remoteFlashEnabled = false
    internal var remoteStatusView: TextView? = null
    internal var remoteDialog: AlertDialog? = null
    internal var remotePageOpen = false
    internal var remoteActiveFeature = "camera"
    internal var remoteSessionCode: String? = null
    internal var remoteCameraNextServerSlot: Int = 1
    internal var remoteCameraRetryBatchPending: Boolean = false
    internal var remoteAudioButton: Button? = null
    internal var remoteFlashButton: Button? = null
    internal var remoteMediaPageOpen = false
    internal var remoteMediaSearchAnimation: RemoteMediaSearchView? = null
    internal var remoteMediaSearchStatus: TextView? = null
    internal var remoteMediaRoom: Room? = null
    internal var remoteMediaConnectJob: Job? = null
    // A new connect must wait until the previous disconnect write is committed.
    internal var remoteMediaDisconnectBarrier: kotlinx.coroutines.CompletableDeferred<Unit>? = null
    internal var pendingRemoteMediaCode: String? = null
    internal var pendingRemoteMediaMode = "play"
    internal var pendingRemoteMediaAllowedExtensions: Set<String>? = null
    internal val remoteMediaPickerRequest = 6201
    internal val remoteMediaStatusWatcher by lazy { RemoteMediaStatusWatcher(db) }
    internal var remoteMediaStatusListener: ListenerRegistration? = null
    internal var remoteMediaStatusText: TextView? = null
    internal var remoteMediaVisualizer: RemoteMediaVisualizerView? = null
    internal val remoteMediaTransferAnimator by lazy {
        RemoteMediaTransferAnimator { remoteMediaStatusText }
    }
    internal var pendingRemoteMediaKind: String? = null
    internal var pendingRemoteMediaSendStartedAt = 0L
    internal var remoteGalleryPendingListRequestId: String? = null
    internal val remoteGalleryActiveRequestIds = mutableSetOf<String>()
    internal val remoteGalleryThumbnailCache by lazy { RemoteGalleryThumbnailCache(filesDir) }
    internal val remoteGalleryItems = mutableListOf<RemoteGalleryItem>()
    internal var remoteGalleryKind = "image"
    internal var remoteGallerySort = "oldest"
    internal var remoteGalleryOffset = 0
    internal var remoteGalleryRestoreTarget = 20
    internal var remoteGalleryHasMore = false
    internal var remoteGalleryEventJob: Job? = null
    internal var remoteGalleryPageOpen = false
    internal var remoteGalleryEntrancePending = false
    internal var remoteGalleryLoading = false
    internal var remoteGalleryError: String? = null
    internal var remoteGalleryRequestJob: Job? = null
    internal var remoteGalleryPrepending = false
    internal var remoteGalleryRevealJob: Job? = null
    internal var remoteGalleryGridView: android.widget.GridView? = null
    internal var remoteGalleryGridAdapter: RemoteGalleryGridAdapter? = null
    internal var remoteGallerySwipeRefresh: SwipeRefreshLayout? = null
    internal val remoteGalleryBitmapCache = object : android.util.LruCache<String, android.graphics.Bitmap>(8 * 1024 * 1024) {
        override fun sizeOf(key: String, value: android.graphics.Bitmap): Int = value.byteCount
    }

    internal val remoteGalleryCacheManager: RemoteGalleryCacheManager by lazy { createRemoteGalleryCacheManager() }

    internal var standaloneAudioTrack: RemoteAudioTrack? = null
    internal var remoteAudioSearchView: RemoteAudioSearchView? = null
    internal var standaloneAudioRecorder: RemoteAudioWavRecorder? = null
    internal var standaloneAudioRecordButton: Button? = null
    internal lateinit var root: LinearLayout
    internal var remoteCameraPageContainer: FrameLayout? = null
    internal var remoteCameraLivePage: LinearLayout? = null
    internal var remoteCameraSearchVisible = false
    internal val cameraSearchPageRenderer: RemoteCameraSearchPage by lazy { createCameraSearchPageRenderer() }
    internal val remoteCameraPageController: RemoteCameraPageController by lazy { createRemoteCameraPageController() }

    // Original app-start connectivity animation; keep its behavior unchanged.

    internal var familyOwnerUid: String? = null
    internal val dashboardHistory = mutableListOf<DashboardDestination>()
    internal var familySection = "members"
    internal var selectedChildCode: String? = null
    // Prevent lifecycle refresh from selecting the first child before startup restoration completes.
    internal var dashboardSelectionReady = false
    internal var selectedChildName: String = "Nama anak"
    internal var parentUnreadNotificationCount: Int = 0
    internal var notificationBadgeView: TextView? = null
    internal var notificationReaderPageOpen: Boolean = false
    internal var requiredPermissionsPageOpen: Boolean = false
    internal val parentRequiredPermissionsPage by lazy {
        ParentRequiredPermissionsPage(activity = this, db = db, root = root,
            selectedCode = { selectedChildCode }, selectedName = { selectedChildName },
            dp = ::dp, ink = ink, muted = muted,
            onClose = {
                requiredPermissionsPageOpen = false
                updateStatusBar(page, darkIcons = true, navigationColor = page)
                dashboardEntrancePending = true
                showDashboard()
            })
    }
    internal fun openRequiredPermissionsPage() {
        if (selectedChildCode.isNullOrBlank()) {
            toast("Pilih perangkat nmaX terlebih dahulu.")
            return
        }
        if (remotePageOpen || remoteMediaPageOpen) {
            toast("Tutup halaman sesi aktif sebelum membuka pemeriksaan izin.")
            return
        }
        requiredPermissionsPageOpen = true
        updateStatusBar(Color.rgb(220, 247, 220), darkIcons = true, navigationColor = Color.rgb(220, 247, 220))
        parentRequiredPermissionsPage.show()
    }
    internal var notificationUnreadListener: ListenerRegistration? = null
    internal var notificationSettingsListener: ListenerRegistration? = null
    internal var cachedNotificationDocs: List<com.google.firebase.firestore.DocumentSnapshot> = emptyList()
    internal var cachedNotificationSettingsReady: Boolean = false
    internal var cachedNotificationSettingsError: String? = null
    internal var cachedNotificationAllAppsEnabled: Boolean = false
    internal var cachedNotificationEnabledByPackage: Map<String, Boolean> = emptyMap()
    internal var cachedNotificationError: String? = null
    internal val parentNotificationReaderPage by lazy {
        ParentNotificationReaderPage(
            activity = this,
            db = db,
            root = root,
            selectedCode = { selectedChildCode },
            sharedState = {
                ParentNotificationReaderPage.SharedState(
                    records = cachedNotificationDocs,
                    settingsReady = cachedNotificationSettingsReady,
                    settingsError = cachedNotificationSettingsError,
                    allAppsEnabled = cachedNotificationAllAppsEnabled,
                    enabledByPackage = cachedNotificationEnabledByPackage,
                    notificationsError = cachedNotificationError
                )
            },
            ink = ink, muted = muted, blue = blue,
            dp = ::dp, rounded = { color, radius -> rounded(color, radius) },
            label = { value, size, color, bold -> label(value, size, color, bold) },
            onClose = { notificationReaderPageOpen = false; dashboardEntrancePending = true; showDashboard() }
        )
    }

    internal fun openParentNotificationReader() {
        if (selectedChildCode.isNullOrBlank()) {
            toast("Pilih perangkat nmaX terlebih dahulu.")
            return
        }
        if (remotePageOpen || remoteMediaPageOpen) {
            toast("Tutup halaman sesi aktif sebelum membuka Pembaca Notifikasi.")
            return
        }
        notificationReaderPageOpen = true
        parentNotificationReaderPage.show()
    }

    internal fun listenSelectedChildUnreadNotifications() {
        notificationUnreadListener?.remove()
        notificationUnreadListener = null
        notificationSettingsListener?.remove()
        notificationSettingsListener = null
        parentUnreadNotificationCount = 0
        cachedNotificationDocs = emptyList()
        cachedNotificationSettingsReady = false
        cachedNotificationSettingsError = null
        cachedNotificationAllAppsEnabled = false
        cachedNotificationEnabledByPackage = emptyMap()
        cachedNotificationError = null
        val code = selectedChildCode ?: return
        val pairing = db.collection("pairingCodes").document(code)

        fun refreshUnreadBadge() {
            if (notificationReaderPageOpen) {
                runOnUiThread { parentNotificationReaderPage.onSharedStateUpdated() }
            }
            if (!cachedNotificationSettingsReady) return
            val selectedPackages = cachedNotificationEnabledByPackage.filterValues { it }.keys
            val next = cachedNotificationDocs.count { doc ->
                doc.getBoolean("read") == false &&
                    (cachedNotificationAllAppsEnabled || doc.getString("packageName") in selectedPackages)
            }
            if (parentUnreadNotificationCount == next) return
            parentUnreadNotificationCount = next
            runOnUiThread {
                notificationBadgeView?.let { com.promagh.parent.ui.updateNotificationBadge(next, it) }
            }
        }

        // Single shared listener for notification app settings (badge + reader page).
        notificationSettingsListener = pairing.collection("notificationAppSettings")
            .addSnapshotListener { snapshot, error ->
                if (error != null || snapshot == null) {
                    cachedNotificationSettingsReady = false
                    cachedNotificationSettingsError =
                        "Pengaturan belum dapat dimuat. Periksa koneksi dan aturan Firebase."
                    parentUnreadNotificationCount = 0
                    runOnUiThread {
                        notificationBadgeView?.let { com.promagh.parent.ui.updateNotificationBadge(0, it) }
                        if (notificationReaderPageOpen) parentNotificationReaderPage.onSharedStateUpdated()
                    }
                    return@addSnapshotListener
                }
                val enabledMap = mutableMapOf<String, Boolean>()
                snapshot.documents.forEach { doc ->
                    if (doc.id != "_all_apps") {
                        enabledMap[doc.id] = doc.getBoolean("enabled") == true
                    }
                }
                cachedNotificationSettingsError = null
                cachedNotificationEnabledByPackage = enabledMap
                cachedNotificationAllAppsEnabled = snapshot.documents
                    .firstOrNull { it.id == "_all_apps" }?.getBoolean("enabled") == true
                cachedNotificationSettingsReady = true
                refreshUnreadBadge()
            }

        // Single shared listener for the 100 newest notifications (badge + reader page).
        notificationUnreadListener = pairing.collection("notifications")
            .orderBy("postedAt", Query.Direction.DESCENDING)
            .limit(100)
            .addSnapshotListener { snapshot, error ->
                if (error != null || snapshot == null) {
                    cachedNotificationDocs = emptyList()
                    cachedNotificationError =
                        "Notifikasi belum dapat dimuat. Periksa koneksi dan aturan Firebase."
                    refreshUnreadBadge()
                    return@addSnapshotListener
                }
                cachedNotificationError = null
                cachedNotificationDocs = snapshot.documents
                refreshUnreadBadge()
            }
    }
    internal val selectionPrefs by lazy { getSharedPreferences("parent_selection", MODE_PRIVATE) }
    internal var serverManagerPageOpen = false
    internal val serverManager: ParentServerManager by lazy { createServerManager() }

    // 0 means automatic server selection with failover across configured slots.
    internal fun preferredServerSlot(): Int = 0

    internal fun serverManagerPage() {
        serverManager.show()
    }

    internal fun saveSelectedChild(code: String, name: String) {
        selectedChildCode = code
        selectedChildName = name
        listenSelectedChildUnreadNotifications()
        selectionPrefs.edit()
            .putString("owner_uid", familyOwnerUid ?: auth.currentUser?.uid.orEmpty())
            .putString("child_code", code)
            .putString("child_name", name)
            .commit()
    }

    internal fun clearSelectedChild(code: String? = null) {
        if (code != null && selectedChildCode != code) return
        selectionPrefs.edit().remove("child_code").remove("child_name").commit()
        selectedChildCode = null
        selectedChildName = "Nama anak"
        notificationUnreadListener?.remove()
        notificationUnreadListener = null
        notificationSettingsListener?.remove()
        notificationSettingsListener = null
        parentUnreadNotificationCount = 0
        notificationBadgeView?.let { com.promagh.parent.ui.updateNotificationBadge(0, it) }
        selectedChildStatusListener?.remove()
        selectedChildStatusListener = null
        parentInitialChildManager.release()
        selectedChildBattery = "--%"
        selectedChildCharging = false
        selectedChildNetwork = "Offline"
        selectedChildOperator = ""
        selectedChildWifiName = ""
        selectedChildOnline = false
        selectedChildRecentApps = emptyList()
    }
    internal var selectedChildBattery: String = "--%"
    internal var selectedChildNetwork: String = "Offline"
    internal var selectedChildOperator: String = ""
    internal var selectedChildWifiName: String = ""
    internal var selectedChildStatusListener: ListenerRegistration? = null
    internal var selectedChildCharging: Boolean = false
    internal var selectedChildOnline: Boolean = false
    internal var lockedChildFallbackInProgress: Boolean = false
    internal var selectedChildRecentApps: List<RecentApp> = emptyList()
    internal var recentAppsRow: LinearLayout? = null
    internal var headerStatusView: LinearLayout? = null
    internal var selectedTab = 0
    internal var dashboardEntrancePending = true

    // Push only on deliberate navigation; showDashboard() is also used for data refreshes.
    internal fun navigateToDashboard(tab: Int, section: String = familySection) {
        val current = DashboardDestination(selectedTab, familySection)
        val next = DashboardDestination(tab, section)
        if (current != next) dashboardHistory.add(current)
        selectedTab = tab
        familySection = section
        dashboardEntrancePending = true
        showDashboard()
    }

    internal fun returnToPreviousDashboard() {
        val previous = if (dashboardHistory.isNotEmpty()) dashboardHistory.removeAt(dashboardHistory.lastIndex)
            else DashboardDestination(0, "members")
        selectedTab = previous.tab
        familySection = previous.familySection
        dashboardEntrancePending = true
        showDashboard()
    }
    internal val signInRequest = 4102
    internal val photoPickerRequest = 4103
    internal var pendingPhotoCode: String? = null
    // Shared soft HyperOS palette for Promagh's light surfaces.
    internal val blue = Color.rgb(57, 118, 193)
    internal val pastelBlue = Color.rgb(234, 243, 255)
    internal val pastelGreen = Color.rgb(234, 248, 239)
    internal val pastelRed = Color.rgb(252, 235, 236)
    internal val ink = Color.rgb(37, 62, 91)
    internal val muted = Color.rgb(111, 130, 151)
    internal val page = Color.rgb(245, 248, 253)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        updateStatusBar(page, darkIcons = true, navigationColor = page)
        root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(page) }
        setContentView(root)
        parentConnectionGate.start()
    }

    internal fun registerParentNetworkMonitor() = parentNetworkMonitor.register()

    internal fun unregisterParentNetworkMonitor() = parentNetworkMonitor.unregister()

    internal fun runConnectionCheck() = parentConnectionGate.runConnectionCheck()

    internal fun showConnectionScreen(checking: Boolean) = parentConnectionGateScreen.show(checking)

    internal val parentGoogleSignInResultHandler: ParentGoogleSignInResultHandler by lazy { createParentGoogleSignInResultHandler() }

    internal val parentPhotoPickerResultHandler: ParentPhotoPickerResultHandler by lazy { createParentPhotoPickerResultHandler() }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == remoteMediaPickerRequest) {
            val allowedExtensions = pendingRemoteMediaAllowedExtensions
            pendingRemoteMediaAllowedExtensions = null
            if (resultCode == RESULT_OK && data?.data != null) {
                uploadRemoteMedia(data.data!!, pendingRemoteMediaCode, pendingRemoteMediaMode, allowedExtensions)
            }
            return
        }
        if (parentPhotoPickerResultHandler.handle(requestCode, resultCode, data, photoPickerRequest)) return
        if (parentGoogleSignInResultHandler.handle(requestCode, resultCode, data, signInRequest)) return
    }

    internal fun showCurrentState() {
        dashboardSelectionReady = false
        if (auth.currentUser != null) resolveFamilyMembership { loadInitialChild { showDashboard() } } else showLogin()
    }

    override fun onResume() {
        super.onResume()
        remoteCameraPageController.setScreenAwake(remotePageOpen && remoteActiveFeature == "camera" && !remoteCameraSearchVisible)
        if (auth.currentUser != null && dashboardSelectionReady && selectedTab == 0) refreshSelectedChildStatus()
    }

    override fun onPause() {
        remoteCameraPageController.setScreenAwake(false)
        super.onPause()
    }

    override fun onStop() {
        val code = selectedChildCode
        if (auth.currentUser != null && !code.isNullOrBlank()) {
            selectionPrefs.edit()
                .putString("owner_uid", familyOwnerUid ?: auth.currentUser?.uid.orEmpty())
                .putString("child_code", code)
                .putString("child_name", selectedChildName)
                .commit()
        }
        super.onStop()
    }

    internal fun loadInitialChild(done: () -> Unit) = parentInitialChildManager.load(done)

    internal fun watchSelectedChildAvatar(code: String) = parentInitialChildManager.watchAvatar(code)

    internal fun updateStatusBar(color: Int, darkIcons: Boolean, navigationColor: Int = color) =
        parentWindowUiController.updateStatusBar(color, darkIcons, navigationColor)

    internal fun setGoogleSignInBusy(busy: Boolean) = parentGoogleSignInController.setBusy(busy)

    internal fun showGoogleSignInError(message: String) = parentGoogleSignInController.showError(message)

    internal fun startGoogleSignIn() = parentGoogleSignInController.start()

    internal fun showLogin() {
        // A fresh login screen must always accept a new attempt, including after logout.
        parentGoogleSignInController.reset()
        val views = renderParentLoginPage(
            context = this,
            root = root,
            page = page,
            ink = ink,
            muted = muted,
            dp = ::dp,
            rounded = { color, radius -> rounded(color, radius) },
            label = { value, size, color, bold -> label(value, size, color, bold) },
            matchWrap = ::matchWrap,
            updateStatusBar = { color, darkIcons -> updateStatusBar(color, darkIcons) },
            onSignIn = { startGoogleSignIn() }
        )
        parentGoogleSignInController.bind(views.signInButton, views.signInLabel, views.errorLabel)
    }

    internal val parentDashboardRenderer: ParentDashboardRenderer by lazy { createParentDashboardRenderer() }

    internal fun showDashboard() = parentDashboardRenderer.show()

    internal fun header(): View {
        val views = buildParentHeader(
            context = this,
            selectedChildCode = selectedChildCode,
            selectedChildName = selectedChildName,
            dp = ::dp,
            rounded = { color, radius, tl, tr, br, bl -> rounded(color, radius, tl, tr, br, bl) },
            label = { value, size, color, bold -> label(value, size, color, bold) },
            childAvatar = { code, size -> childAvatar(code, size) },
            onPickDevice = { showDevicePicker() },
            onNotifications = { openParentNotificationReader() },
            onAddDevice = { navigateToDashboard(4, "devices") },
            notificationCount = parentUnreadNotificationCount
        )
        headerStatusView = views.statusRow
        notificationBadgeView = views.notificationBadge
        renderHeaderStatus()
        return views.bar
    }

    internal fun statusVectorIcon(kind: String): ImageView = parentWindowUiController.statusVectorIcon(kind)

    internal fun buildStatusCluster(battery: String, charging: Boolean, online: Boolean, network: String, wifi: String, operator: String, networkWidthInsetDp: Int = 190, minNetworkWidthDp: Int = 72) =
        buildParentStatusCluster(this, battery, charging, online, network, wifi, operator, networkWidthInsetDp, minNetworkWidthDp,
            { value -> dp(value) }, { color, radius -> rounded(color, radius) }, { kind -> statusVectorIcon(kind) },
            { value, size, color, bold -> label(value, size, color, bold) },
            { isOnline, type, wifiName, carrier -> parentNetworkStatus(isOnline, type, wifiName, carrier) })

    internal fun renderHeaderStatus() {
        val row=headerStatusView ?: return
        row.removeAllViews()
        row.addView(buildStatusCluster(selectedChildBattery,selectedChildCharging,selectedChildOnline,selectedChildNetwork,selectedChildWifiName,selectedChildOperator),LinearLayout.LayoutParams(-2,-2))
    }

    internal fun recoverFromLockedChildAccess(code: String, refresh: SwipeRefreshLayout? = null) {
        if (lockedChildFallbackInProgress) {
            refresh?.isRefreshing = false
            return
        }
        lockedChildFallbackInProgress = true
        selectedChildStatusListener?.remove()
        selectedChildStatusListener = null
        clearSelectedChild(code)
        loadInitialChild {
            lockedChildFallbackInProgress = false
            refresh?.isRefreshing = false
            showDashboard()
        }
    }

    internal val parentChildStatusListener: ParentChildStatusListener by lazy { createParentChildStatusListener() }

    internal fun listenSelectedChildStatus(code: String, refresh: SwipeRefreshLayout? = null) {
        if (selectedChildCode == code) listenSelectedChildUnreadNotifications()
        selectedChildStatusListener?.remove()
        selectedChildStatusListener = parentChildStatusListener.listen(code, refresh)
    }

    internal fun ensureLocalAssets() = parentChildAvatarManager.ensureLocalAssets()

    internal fun childAvatar(code: String?, sizeDp: Int): View =
        parentChildAvatarManager.childAvatar(code, sizeDp)

    internal fun showDevicePicker() = parentDevicePickerDialog.show()

    internal fun renderRecentApps() {
        val row = recentAppsRow ?: return
        renderRecentAppsRow(
            context = this,
            row = row,
            apps = selectedChildRecentApps,
            blue = blue,
            muted = muted,
            ink = ink,
            dp = { value -> dp(value) },
            rounded = { color, radius -> rounded(color, radius) },
            label = { value, size, color, bold -> label(value, size, color, bold) }
        )
    }

    // Shared Vector Drawable resources keep reusable Promagh icons sharp at every screen density.
    // Keep this adapter so existing screens retain their current sizing and tint.

    internal fun addHomeShortcut(
        parent: LinearLayout,
        title: String,
        subtitle: String,
        icon: String,
        tileColor: Int,
        iconColor: Int,
        action: () -> Unit
    ) {
        addHomeShortcutView(
            context = this,
            parent = parent,
            title = title,
            subtitle = subtitle,
            icon = icon,
            tileColor = tileColor,
            iconColor = iconColor,
            ink = ink,
            muted = muted,
            dp = { value -> dp(value) },
            rounded = { color, radius -> rounded(color, radius) },
            label = { value, size, color, bold -> label(value, size, color, bold) },
            applyPressFeedback = { view -> applyPressFeedback(view) },
            action = action
        )
    }

    internal fun openRemoteMediaPage() {
        val code = selectedChildCode
        if (code.isNullOrBlank()) {
            toast("Belum ada perangkat nmaX yang terhubung.")
            return
        }
        if (remotePageOpen) {
            toast("Tutup sesi remote yang sedang terbuka terlebih dahulu.")
            return
        }
        stopRemoteMediaStatusWatch()
        remoteMediaPageOpen = true
        pendingRemoteMediaCode = code
        remoteMediaConnectionController.start(code)
    }

    internal fun updateRemoteMediaSearchMessage(message: String) {
        val status = remoteMediaSearchStatus ?: return
        if (status.text?.toString() == message) return
        status.animate().cancel()
        status.animate().alpha(0f).setDuration(130L)
            .withEndAction {
                status.text = message
                status.animate().alpha(1f).setDuration(230L)
                    .setInterpolator(android.view.animation.DecelerateInterpolator())
                    .start()
            }.start()
    }

    internal val remoteMediaConnectionController: RemoteMediaConnectionController by lazy { createRemoteMediaConnectionController() }

    internal val remoteGalleryPageController: RemoteGalleryPageController by lazy { createRemoteGalleryPageController() }

    internal fun openRemoteGalleryPage(kind: String) = remoteGalleryPageController.open(kind)

    internal val remoteGalleryHeaderRenderer: RemoteGalleryHeader by lazy { createRemoteGalleryHeaderRenderer() }

    internal val remoteGalleryGridRenderer: RemoteGalleryGridRenderer by lazy { createRemoteGalleryGridRenderer() }

    internal val remoteGalleryStatusRenderer: RemoteGalleryStatusRenderer by lazy { createRemoteGalleryStatusRenderer() }

    internal val remoteGalleryPageRenderer: RemoteGalleryPageRenderer by lazy { createRemoteGalleryPageRenderer() }

    internal val remoteGalleryResponseController: RemoteGalleryResponseController by lazy { createRemoteGalleryResponseController() }

    internal val remoteGalleryThumbnailUpdater: RemoteGalleryThumbnailUpdater by lazy { createRemoteGalleryThumbnailUpdater() }

    internal val remoteGalleryRequestController: RemoteGalleryRequestController by lazy { createRemoteGalleryRequestController() }

    internal fun requestRemoteGalleryPage(reset: Boolean, prepend: Boolean = false) =
        remoteGalleryRequestController.request(reset, prepend)

    internal fun showRemoteGalleryItem(item: RemoteGalleryItem) {
        showRemoteGalleryItemPreview(
            context = this,
            item = item,
            dp = ::dp,
            rounded = { color, radius -> rounded(color, radius) },
            ink = ink,
            muted = muted,
            onDownload = { requestRemoteGalleryDownload(item) },
            styleDialog = { dialog -> stylePromaghDialog(dialog) }
        )
    }

    internal fun requestRemoteGalleryDownload(item: RemoteGalleryItem) {
        val room = remoteMediaRoom ?: return
        val request = org.json.JSONObject().put("action","download").put("kind",item.kind).put("id",item.id).toString()
        remoteScope.launch {
            try {
                val requestBytes=request.toByteArray(Charsets.UTF_8)
                recordRemoteMediaDiagnostic("GALLERY_DOWNLOAD_REQUEST_SEND", "kind=${item.kind}; id=${item.id}; bytes=${requestBytes.size}; name=${item.name.take(100)}")
                room.localParticipant.publishData(requestBytes,topic="promagh-gallery-control").getOrThrow()
                recordRemoteMediaDiagnostic("GALLERY_DOWNLOAD_REQUEST_PUBLISH_SUCCESS", "kind=${item.kind}; id=${item.id}")
                toast("Meminta unduhan " + item.name + " dari nmaX…")
            } catch (error: Throwable) {
                recordRemoteMediaDiagnostic("GALLERY_DOWNLOAD_REQUEST_PUBLISH_FAILED", "kind=${item.kind}; id=${item.id}; type=${error.javaClass.simpleName}; message=${error.localizedMessage}")
                toast("Permintaan unduhan gagal: " + (error.localizedMessage ?: "koneksi terputus"))
            }
        }
    }

    internal suspend fun receiveRemoteGalleryFile(reader: ByteStreamReceiver) {
        receiveRemoteGalleryFile(
            context = this,
            reader = reader,
            showToast = { message -> toast(message) }
        )
    }

    internal val remoteMediaPickerLauncher: RemoteMediaPickerLauncher by lazy { createRemoteMediaPickerLauncher() }

    internal fun launchRemoteMediaPicker(
        mode: String,
        mimeType: String,
        extraMimeTypes: Array<String>? = null,
        allowedExtensions: Set<String>? = null
    ) = remoteMediaPickerLauncher.launch(mode, mimeType, extraMimeTypes, allowedExtensions)

    internal val remoteMediaUploadManager: RemoteMediaUploadManager by lazy { createRemoteMediaUploadManager() }

    internal fun uploadRemoteMedia(
        uri: Uri,
        code: String?,
        mode: String,
        allowedExtensions: Set<String>? = null
    ) = remoteMediaUploadManager.upload(uri, code, mode, allowedExtensions)

    internal val remoteMediaSessionCloser: RemoteMediaSessionCloser by lazy { createRemoteMediaSessionCloser() }

    internal fun closeRemoteMediaSession(sendDisconnect: Boolean = true) {
        remoteMediaSessionCloser.close(sendDisconnect)
    }

    internal fun remoteMediaDiagnostics() = RemoteMediaDiagnostics(
        context = this,
        toast = { message -> toast(message) },
        styleDialog = { dialog -> stylePromaghDialog(dialog) }
    )

    internal fun recordRemoteMediaDiagnostic(event: String, detail: String = "") {
        remoteMediaDiagnostics().record(event, detail)
    }

    internal fun showRemoteMediaDiagnosticsDialog() {
        remoteMediaDiagnostics().showDialog()
    }

    internal fun startRemoteMediaTransferAnimation(baseText: String) {
        remoteMediaTransferAnimator.start(baseText)
    }

    internal fun stopRemoteMediaTransferAnimation() {
        remoteMediaTransferAnimator.stop()
    }

    internal val remoteMediaStatusPresenter: RemoteMediaStatusPresenter by lazy { createRemoteMediaStatusPresenter() }

    internal fun watchRemoteMediaStatus(code: String) {
        remoteMediaStatusListener?.remove()
        remoteMediaStatusListener = remoteMediaStatusWatcher.watch(code) { update ->
            remoteMediaStatusPresenter.present(
                update = update,
                pendingKind = pendingRemoteMediaKind,
                sendStartedAt = pendingRemoteMediaSendStartedAt,
                childName = selectedChildName,
                setPendingKind = { pendingRemoteMediaKind = it }
            )
        }
    }

    internal fun stopRemoteMediaStatusWatch() {
        stopRemoteMediaTransferAnimation()
        pendingRemoteMediaKind = null
        pendingRemoteMediaSendStartedAt = 0L
        remoteMediaStatusListener?.remove()
        remoteMediaStatusListener = null
        remoteMediaVisualizer?.stopAnimating()
        remoteMediaVisualizer = null
        remoteMediaStatusText = null
    }

    // Animated headset illustration for the standalone one-way audio connection page.

    internal val remoteAudioViewerPage: RemoteAudioViewerPage by lazy { createRemoteAudioViewerPage() }

    internal val remoteAudioSessionController: RemoteAudioSessionController by lazy { createRemoteAudioSessionController() }

    internal val remoteResolutionListenerManager: RemoteResolutionListener by lazy { createRemoteResolutionListenerManager() }

    internal val remoteViewerChrome: RemoteViewerChrome by lazy { createRemoteViewerChrome() }

    internal val remoteViewerControlBar: RemoteViewerControlBar by lazy { createRemoteViewerControlBar() }

    internal val remoteSessionStartupController: RemoteSessionStartupController by lazy { createRemoteSessionStartupController() }

    internal val remoteCameraSessionDiagnostics: RemoteCameraSessionDiagnostics by lazy { createRemoteCameraSessionDiagnostics() }

    internal val remoteSessionStatusPresenter: RemoteSessionStatusPresenter by lazy { createRemoteSessionStatusPresenter() }

    internal val remoteRoomTrackSubscription by lazy { RemoteRoomTrackSubscription() }

    internal val remoteRoomConnectionController: RemoteRoomConnectionController by lazy { createRemoteRoomConnectionController() }

    internal val remoteRoomEventHandler: RemoteRoomEventHandler by lazy { createRemoteRoomEventHandler() }

    internal fun handleRemoteRoomEvent(
        event: RoomEvent,
        feature: String,
        code: String,
        candidateRoom: Room,
        renderer: TextureViewRenderer
    ) = remoteRoomEventHandler.handle(event, feature, code, candidateRoom, renderer)

    internal val parentCameraDiagnosticsManager: ParentCameraDiagnosticsManager by lazy { createParentCameraDiagnosticsManager() }

    internal fun showCameraDiagnosticsDialog() = parentCameraDiagnosticsManager.show()

    internal val remoteVideoTrackController: RemoteVideoTrackController by lazy { createRemoteVideoTrackController() }

    internal fun attachRemoteVideoTrack(track: VideoTrack, renderer: TextureViewRenderer) =
        remoteVideoTrackController.attach(track, renderer)

    internal val remoteResolutionPickerDialog: RemoteResolutionPickerDialog by lazy { createRemoteResolutionPickerDialog() }

    internal val remoteScreenAudioPopup: RemoteScreenAudioPopup by lazy { createRemoteScreenAudioPopup() }

    internal fun handleRemoteTouchEvent(event: MotionEvent) = remoteScreenControl.handleTouchEvent(event)

    internal fun confirmCloseRemoteRoom() {
        AlertDialog.Builder(this)
            .setTitle("Keluar dari Screen Mirroring?")
            .setMessage("Apakah boskuh yakin ingin mengakhiri sesi pencerminan layar?")
            .setNegativeButton("Batal", null)
            .setPositiveButton("Keluar") { _, _ ->
                closeRemoteRoom()
                dashboardEntrancePending = true
                showDashboard()
            }
            .show().also { stylePromaghDialog(it) }
    }

    internal val remoteSessionCleanupController: RemoteSessionCleanupController by lazy { createRemoteSessionCleanupController() }

    internal fun closeRemoteRoom(keepTaskGuard: Boolean = false, sendStopCommand: Boolean = true) =
        remoteSessionCleanupController.close(
            feature = remoteActiveFeature,
            sessionCode = remoteSessionCode,
            keepTaskGuard = keepTaskGuard,
            sendStopCommand = sendStopCommand
        )

    @Deprecated("Deprecated in Android API; retained for consistent physical Back handling.")
    internal val remoteGalleryExitDialog: RemoteGalleryExitDialog by lazy { createRemoteGalleryExitDialog() }

    internal val parentExitConfirmationDialog: ParentExitConfirmationDialog by lazy { createParentExitConfirmationDialog() }

    internal val remoteSessionExitDialogs: RemoteSessionExitDialogs by lazy { createRemoteSessionExitDialogs() }

    internal val parentBackNavigationController: ParentBackNavigationController by lazy { createParentBackNavigationController() }

    override fun onBackPressed() {
        if (notificationReaderPageOpen && parentNotificationReaderPage.handleSettingsBack()) return
        if (requiredPermissionsPageOpen) {
            parentRequiredPermissionsPage.release()
            requiredPermissionsPageOpen = false
            updateStatusBar(page, darkIcons = true, navigationColor = page)
            dashboardEntrancePending = true
            showDashboard()
            return
        }
        if (!parentBackNavigationController.handle()) super.onBackPressed()
    }

    internal fun loadFamilyMembers(body: LinearLayout, ownerUid: String) =
        parentFamilyMembersManager.load(body, ownerUid)

    internal val remoteScreenControl: RemoteScreenControl by lazy { createRemoteScreenControl() }

    internal val parentUiFactory: ParentUiFactory by lazy { createParentUiFactory() }

    internal val parentWindowUiController by lazy { ParentWindowUiController(this) }

    internal val parentConnectionGateScreen: ParentConnectionGateScreen by lazy { createParentConnectionGateScreen() }

    internal val parentInitialChildManager: ParentInitialChildManager by lazy { createParentInitialChildManager() }

    internal val parentDialogStyler: ParentDialogStyler by lazy { createParentDialogStyler() }

    internal val parentGoogleSignInController: ParentGoogleSignInController by lazy { createParentGoogleSignInController() }

    internal val parentDevicePickerDialog: ParentDevicePickerDialog by lazy { createParentDevicePickerDialog() }

    internal val parentPairingCodeManager: ParentPairingCodeManager by lazy { createParentPairingCodeManager() }

    internal val parentNetworkMonitor: ParentNetworkMonitor by lazy { createParentNetworkMonitor() }

    internal val parentConnectionGate: ParentConnectionGate by lazy { createParentConnectionGate() }

    internal val parentChildAvatarManager: ParentChildAvatarManager by lazy { createParentChildAvatarManager() }

    internal val parentFamilyMembersManager: ParentFamilyMembersManager by lazy { createParentFamilyMembersManager() }

    internal val parentChildMenuManager: ParentChildMenuManager by lazy { createParentChildMenuManager() }

    internal val parentChildDevicesManager: ParentChildDevicesManager by lazy { createParentChildDevicesManager() }

    internal val parentAvatarPickerDialog: ParentAvatarPickerDialog by lazy { createParentAvatarPickerDialog() }

    internal val familyInvitationManager: ParentFamilyInvitationManager by lazy { createFamilyInvitationManager() }

    internal fun showInviteDialog() = familyInvitationManager.showInviteDialog()

    internal fun resolveFamilyMembership(done: () -> Unit) =
        familyInvitationManager.resolveFamilyMembership(done)

    internal fun handleFamilyInviteAfterLogin(done: () -> Unit) =
        familyInvitationManager.handleFamilyInviteAfterLogin(done)

    internal fun loadChildDevices(target: LinearLayout, ownerUid: String, isOwner: Boolean) =
        parentChildDevicesManager.load(target, ownerUid, isOwner)

    internal fun showChildMenu(code: String, currentName: String, locked: Boolean) =
        parentChildMenuManager.show(code, currentName, locked)

    internal fun showAvatarPicker(code: String, childName: String) =
        parentAvatarPickerDialog.show(code, childName)

    internal fun clearRemoteGalleryCache() = remoteGalleryCacheManager.clear()

    internal val parentAccountLogoutManager: ParentAccountLogoutManager by lazy { createParentAccountLogoutManager() }

    internal fun confirmAccountLogout() = parentAccountLogoutManager.confirm()

    internal fun bottomNavigation(): View = buildParentBottomNavigation(
        context = this,
        selectedTab = selectedTab,
        blue = blue,
        muted = muted,
        pastelBlue = pastelBlue,
        dp = ::dp,
        rounded = { color, radius -> rounded(color, radius) },
        label = { value, size, color, bold -> label(value, size, color, bold) },
        onWhatsApp = { openAdminWhatsApp() },
        onNavigate = { tab -> navigateToDashboard(tab) }
    )

    internal val parentAdminContactLauncher: ParentAdminContactLauncher by lazy { createParentAdminContactLauncher() }

    internal fun openAdminWhatsApp() = parentAdminContactLauncher.openWhatsApp()

    internal fun createPairingCode(codeText: TextView) = parentPairingCodeManager.create(codeText)

    internal fun clearPairingCodeListener() = parentPairingCodeManager.release()

    internal fun pageTitle(body: LinearLayout, title: String) {
        body.addView(label(title, 22f, ink, true).apply { setPadding(dp(4), dp(8), 0, dp(8)) })
    }

    internal fun stylePromaghDialog(dialog: AlertDialog) = parentDialogStyler.apply(dialog)

    internal fun card(parent: LinearLayout, content: LinearLayout.() -> Unit) = parentUiFactory.card(parent, content)

    internal fun menuRow(icon: String, title: String, action: () -> Unit): View = parentUiFactory.menuRow(icon, title, action)

    internal fun label(value: String, size: Float, color: Int, bold: Boolean = false): TextView = parentUiFactory.label(value, size, color, bold)

    internal fun button(value: String, action: () -> Unit): Button = parentUiFactory.button(value, action)

    internal fun applyPressFeedback(view: View) = applyPromaghPressFeedback(view)

    internal fun rounded(color: Int, radius: Int, tl: Int = radius, tr: Int = radius, br: Int = radius, bl: Int = radius): GradientDrawable = parentUiFactory.rounded(color, radius, tl, tr, br, bl)

    internal fun matchWrap() = parentUiFactory.matchWrap()
    internal fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
    internal fun placeholderToast(message: String) = toast(message)
    internal fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_LONG).show()

    override fun onDestroy() {
        // Release Activity-scoped listeners and callbacks before destruction.
        parentConnectionGate.release()
        parentInitialChildManager.release()
        serverManagerPageOpen = false
        stopRemoteMediaStatusWatch()
        closeRemoteMediaSession()
        closeRemoteRoom(keepTaskGuard = true)
        remoteScope.cancel()
        clearPairingCodeListener()
        selectedChildStatusListener?.remove()
        notificationUnreadListener?.remove()
        notificationUnreadListener = null
        notificationSettingsListener?.remove()
        notificationSettingsListener = null
        parentNotificationReaderPage.release()
        parentRequiredPermissionsPage.release()
        super.onDestroy()
    }
}
