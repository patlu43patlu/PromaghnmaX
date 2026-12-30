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

internal fun MainActivity.openAgoraLiveCameraViewer() {
    val code = selectedChildCode
    if (code.isNullOrBlank()) {
        toast("Belum ada perangkat nmaX yang terhubung.")
        return
    }
    if (remotePageOpen || remoteMediaPageOpen) {
        toast("Tutup sesi remote yang sedang terbuka terlebih dahulu.")
        return
    }
    startActivity(Intent(this, AgoraLiveCameraViewerActivity::class.java).apply {
        putExtra(AgoraLiveCameraViewerActivity.EXTRA_PAIRING_CODE, code)
    })
}

internal fun MainActivity.homePage(body: LinearLayout) {
    renderParentHomePage(
        context = this,
        body = body,
        ink = ink,
        muted = muted,
        dp = ::dp,
        label = { value, size, color, bold -> label(value, size, color, bold) },
        card = { parent, content -> card(parent, content) },
        menuRow = { icon, title, action -> menuRow(icon, title, action) },
        placeholderToast = { message -> placeholderToast(message) },
        addHomeShortcut = { target, title, subtitle, icon, background, accent, action ->
            addHomeShortcut(target, title, subtitle, icon, background, accent, action)
        },
        renderRecentApps = { renderRecentApps() },
        onRecentAppsRow = { row -> recentAppsRow = row },
        onOpenCamera = { openRemoteViewer("camera") },
        onOpenScreen = { openRemoteViewer("screen") },
        onOpenAgoraScreen = { openRemoteViewer("agora_screen") },
        onOpenAgoraCamera = { openAgoraLiveCameraViewer() },
        onOpenAudio = { remoteAudioSessionController.open() },
        onOpenRemoteMedia = { openRemoteMediaPage() }
    )
}

internal fun MainActivity.locationPage(body: LinearLayout) {
    renderParentLocationPage(
        context = this,
        body = body,
        pastelBlue = pastelBlue,
        pastelGreen = pastelGreen,
        blue = blue,
        ink = ink,
        muted = muted,
        dp = ::dp,
        rounded = { color, radius -> rounded(color, radius) },
        label = { value, size, color, bold -> label(value, size, color, bold) },
        pageTitle = { target, title -> pageTitle(target, title) },
        card = { parent, content -> card(parent, content) },
        menuRow = { icon, title, action -> menuRow(icon, title, action) },
        placeholderToast = { message -> placeholderToast(message) }
    )
}

internal fun MainActivity.familyPage(body: LinearLayout) {
    renderParentFamilyPage(
        body = body,
        ownerUid = familyOwnerUid ?: auth.currentUser?.uid.orEmpty(),
        currentUid = auth.currentUser?.uid,
        familySection = familySection,
        muted = muted,
        blue = blue,
        dp = ::dp,
        pageTitle = { target, title -> pageTitle(target, title) },
        card = { parent, content -> card(parent, content) },
        label = { value, size, color, bold -> label(value, size, color, bold) },
        button = { value, action -> button(value, action) },
        matchWrap = ::matchWrap,
        onInvite = { showInviteDialog() },
        onLoadMembers = { target, owner -> loadFamilyMembers(target, owner) },
        onCreatePairingCode = { codeText ->
            AlertDialog.Builder(this).setTitle("Kode pemasangan Child").setView(codeText)
                .setPositiveButton("Tutup", null).show().also { stylePromaghDialog(it) }
            createPairingCode(codeText)
        },
        onLoadChildDevices = { target, owner, isOwner -> loadChildDevices(target, owner, isOwner) }
    )
}

internal fun MainActivity.profilePage(body: LinearLayout) {
    renderParentProfilePage(
        context = this,
        body = body,
        displayName = auth.currentUser?.displayName ?: "Orang Tua",
        email = auth.currentUser?.email ?: "Akun Google",
        pastelBlue = pastelBlue,
        blue = blue,
        ink = ink,
        muted = muted,
        dp = ::dp,
        rounded = { color, radius -> rounded(color, radius) },
        label = { value, size, color, bold -> label(value, size, color, bold) },
        pageTitle = { target, title -> pageTitle(target, title) },
        card = { parent, content -> card(parent, content) },
        menuRow = { icon, title, action -> menuRow(icon, title, action) },
        matchWrap = ::matchWrap,
        onNavigate = { tab, section -> navigateToDashboard(tab, section) },
        onOpenServerManager = {
            serverManagerPageOpen = true
            showDashboard()
        },
        onClearCache = { clearRemoteGalleryCache() },
        onPlaceholder = { message -> placeholderToast(message) },
        onLogout = { confirmAccountLogout() }
    )
}

internal fun MainActivity.refreshSelectedChildStatus(refresh: SwipeRefreshLayout? = null) {
    fun finish() { refresh?.isRefreshing = false }
    val code = selectedChildCode
    if (code != null) {
        listenSelectedChildStatus(code, refresh)
        return
    }
    val ownerUid = familyOwnerUid ?: auth.currentUser?.uid.orEmpty()
    val isOwner = ownerUid == auth.currentUser?.uid
    var query = db.collection("pairingCodes").whereEqualTo("parentUid", ownerUid)
        .whereEqualTo("status", "connected")
    if (!isOwner) query = query.whereEqualTo("isLocked", false)
    query.limit(1).get()
        .addOnSuccessListener { result ->
            val doc = result.documents.firstOrNull()
            if (doc != null) {
                saveSelectedChild(doc.id, doc.getString("childName") ?: "Nama anak")
                listenSelectedChildStatus(doc.id, refresh)
            } else {
                selectedChildBattery = "--%"
                selectedChildCharging = false
                selectedChildNetwork = "Offline"
                selectedChildOperator = ""
                selectedChildWifiName = ""
                selectedChildOnline = false
                renderHeaderStatus()
                finish()
            }
        }.addOnFailureListener {
            toast("Gagal memperbarui status perangkat: ${it.localizedMessage}")
            finish()
        }
}
