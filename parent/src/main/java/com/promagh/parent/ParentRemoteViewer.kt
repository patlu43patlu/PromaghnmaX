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



internal fun MainActivity.startRemoteCameraSessionLimit(sessionId: String, startedAtWallClockMs: Long) {
    if (sessionId.isBlank() || startedAtWallClockMs <= 0L) return
    remoteCameraSessionLimitJob?.cancel()
    remoteCameraSessionLimitSessionId = sessionId
    val elapsedAtStart = (System.currentTimeMillis() - startedAtWallClockMs).coerceAtLeast(0L)
    val elapsedRealtimeStart = android.os.SystemClock.elapsedRealtime() - elapsedAtStart
    remoteCameraSessionLimitJob = remoteScope.launch {
        val elapsedBeforeWarning = android.os.SystemClock.elapsedRealtime() - elapsedRealtimeStart
        delay((55 * 60 * 1_000L - elapsedBeforeWarning).coerceAtLeast(0L))
        if (remoteCameraSessionLimitSessionId != sessionId ||
            !remotePageOpen || remoteActiveFeature != "camera") return@launch
        remoteStatusView?.apply {
            visibility = View.VISIBLE
            text = "Sesi Live Camera akan berakhir dalam 5 menit."
        }
        val elapsedBeforeEnd = android.os.SystemClock.elapsedRealtime() - elapsedRealtimeStart
        delay((60 * 60 * 1_000L - elapsedBeforeEnd).coerceAtLeast(0L))
        if (remoteCameraSessionLimitSessionId != sessionId ||
            !remotePageOpen || remoteActiveFeature != "camera") return@launch
        remoteStatusView?.text = "Batas waktu Live Camera 60 menit telah tercapai. Kamera nmaX sedang dihentikan."
        val sessionCode = remoteSessionCode
        if (!sessionCode.isNullOrBlank()) {
            db.collection("pairingCodes").document(sessionCode).update(mapOf(
                "remoteCameraCommand" to "stop",
                "remoteCameraCommandAt" to com.google.firebase.firestore.FieldValue.serverTimestamp(),
                "remoteCameraSessionId" to sessionId
            )).addOnFailureListener {
                CameraDiagnostics.record(this@startRemoteCameraSessionLimit, "CAMERA_LIMIT_STOP_COMMAND_FAILED", it.localizedMessage ?: "gagal mengirim perintah stop")
            }
        }
        remoteCameraActiveSessionId = null
        val expiredRoom = remoteRoom
        if (expiredRoom != null) {
            remoteVideoTrack?.let { track ->
                remoteFrameSink?.let { track.removeRenderer(it) }
                remoteRenderer?.let { track.removeRenderer(it) }
            }
            remoteVideoTrack = null
            remoteFrameSink = null
            remoteRoomConnectionController.discard(expiredRoom)
        }
        remoteCameraPageController.showSearchPage(
            "Batas waktu Live Camera 60 menit telah tercapai. Kamera nmaX kembali siaga.",
            failed = true
        )
        remoteCameraSessionLimitSessionId = null
        remoteCameraSessionLimitJob = null
    }
}

internal fun MainActivity.openRemoteViewer(feature: String = "camera") {
    if (feature != "camera" && feature != "screen") return
    val code = selectedChildCode
    if (code.isNullOrBlank()) {
        toast("Belum ada perangkat Child yang terhubung.")
        return
    }
    if (remotePageOpen) {
        toast("Halaman Remote Camera sudah terbuka.")
        return
    }

    if (feature == "camera") {
        if (!remoteCameraRetryBatchPending) remoteCameraNextServerSlot = 1
        remoteCameraRetryBatchPending = false
    }
    remotePageOpen = true
    remoteActiveFeature = feature
    if (feature == "camera") {
        CameraDiagnostics.record(this, "CAMERA_VIEW_OPENED", "Parent membuka Live Camera")
        registerParentNetworkMonitor()
    }
    remoteSessionCode = code
    startService(Intent(this, ParentSessionGuardService::class.java).putExtra(ParentSessionGuardService.EXTRA_CODE, code))
    remoteAppliedResolution = if (feature == "screen") "240p" else "540p"
    // Screen mirroring must preserve the full captured display; FIT also keeps touch mapping aligned.
    remoteScreenFill = false
    remoteScreenDeviceState = "unknown"
    remoteResolutionListener?.remove()
    remoteResolutionListener = remoteResolutionListenerManager.register(code, feature)
    remoteAudioTrackRegistry.reset()
    remoteFlashEnabled = false
    // Both live video experiences keep a true black canvas for maximum contrast.
    updateStatusBar(Color.BLACK, darkIcons = false)
    root.setBackgroundColor(Color.BLACK)
    root.removeAllViews()
    remoteCameraPageContainer = null

    val chrome = remoteViewerChrome.create(feature, selectedChildName)
    val page = chrome.page
    val toolbar = chrome.toolbar
    val status = chrome.status
    remoteStatusView = status

    // TextureView avoids SurfaceView compositor/layer issues on some Android vendor builds.
    // Report a live picture only after the first real frame reaches the renderer.
    val renderer = object : TextureViewRenderer(this@openRemoteViewer) {
        override fun onFirstFrameRendered() {
            super.onFirstFrameRendered()
            post {
                if (remoteRenderer === this && remotePageOpen) {
                    if (remoteActiveFeature == "camera") CameraDiagnostics.record(this@openRemoteViewer, "PARENT_FIRST_FRAME_RENDERED", "frame pertama tampil; size=${remoteFrameWidth.get()}x${remoteFrameHeight.get()}")
                    remoteStatusView?.text = if (remoteActiveFeature == "screen") "Tampilan layar Child berhasil diterima." else "Gambar kamera Child berhasil diterima."
                    if (remoteActiveFeature == "screen") remoteStatusView?.visibility = View.GONE
                    if (remoteActiveFeature == "camera") {
                        remoteCameraSearchVisible = false
                        updateStatusBar(Color.BLACK, darkIcons = false)
                    }
                }
            }
        }
    }
    remoteVideoTrackController.applyScreenScaling(renderer, feature == "screen" && remoteScreenFill)
    renderer.setMirror(false)
    remoteRenderer = renderer

    val videoSurface = RemoteViewerVideoSurface(
        context = this,
        feature = feature,
        renderer = renderer,
        status = status,
        dp = ::dp,
        rounded = { color, radius -> rounded(color, radius) },
        icon = { kind, color -> DashboardVectorIcon(this, kind, color) },
        appliedResolution = { remoteAppliedResolution },
        onDiagnostics = ::showCameraDiagnosticsDialog,
        onTouch = ::handleRemoteTouchEvent,
        onResolutionClick = { remoteResolutionPickerDialog.show() }
    ).create()
    val videoContainer = videoSurface.container
    remoteTouchOverlay = videoSurface.touchOverlay
    remoteLiveBadge = videoSurface.liveBadge
    remoteResolutionButton = videoSurface.resolutionButton
    remoteBufferSpinner = videoSurface.bufferingSpinner
    if (feature == "screen") {
        // Added before the navigation bar so its close button stays reachable.
        com.promagh.parent.ui.ScreenSearchOverlay(
            context = this,
            blue = blue,
            dp = ::dp,
            rounded = { color, radius -> rounded(color, radius) },
            childName = selectedChildName,
            onRetry = {
                closeRemoteRoom()
                showDashboard()
                openRemoteViewer("screen")
            }
        ).attach(videoContainer, status)
        RemoteScreenNavigationBar(
            context = this,
            dp = ::dp,
            rounded = { color, radius -> rounded(color, radius) },
            icon = { kind, color -> DashboardVectorIcon(this, kind, color) },
            label = ::label,
            sendNavigationCommand = { command, title ->
                val sessionCode = remoteSessionCode
                if (sessionCode != null) {
                    db.collection("pairingCodes").document(sessionCode).update(mapOf(
                        "remoteTouchCommand" to command,
                        "remoteTouchCommandAt" to FieldValue.serverTimestamp()
                    )).addOnFailureListener {
                        remoteStatusView?.text = "Perintah " + title + " gagal dikirim: " + (it.localizedMessage ?: "coba lagi")
                    }
                }
            },
            showAudioControls = { anchor ->
                remoteScreenAudioPopup.show(
                    anchor = anchor,
                    sessionCode = remoteSessionCode,
                    audioEnabled = remoteAudioTrackRegistry.isEnabled
                )
            },
            closeSession = ::confirmCloseRemoteRoom
        ).attachTo(videoContainer)
    }


    val bufferingSpinner = ProgressBar(this).apply {
        isIndeterminate = true
        visibility = View.GONE
    }
    remoteBufferSpinner = bufferingSpinner
    videoContainer.addView(bufferingSpinner, FrameLayout.LayoutParams(dp(48), dp(48), Gravity.CENTER))
    page.addView(videoContainer, LinearLayout.LayoutParams(-1, 0, 1f))

    val controlBar = remoteViewerControlBar.create(feature)
    val controls = controlBar.layout
    remoteAudioButton = controlBar.audioButton
    remoteFlashButton = controlBar.flashButton
    if (feature == "camera") {
        controls.removeAllViews()
        val cameraControlActions = RemoteCameraControlActions(
            db = db,
            sessionCode = { remoteSessionCode },
            audioEnabled = { remoteAudioTrackRegistry.isEnabled },
            setAudioEnabled = { remoteAudioTrackRegistry.setEnabled(it) },
            setAudioVolume = { enabled ->
                remoteAudioTrackRegistry.setEnabled(enabled)
            },
            flashEnabled = { remoteFlashEnabled },
            setFlashEnabled = { remoteFlashEnabled = it },
            status = { remoteStatusView?.text = it },
            toast = ::toast
        )
        cameraControlsPanel = RemoteCameraControlsPanel(
            context = this,
            dp = ::dp,
            rounded = { color, radius -> rounded(color, radius) },
            icon = { kind, color -> DashboardVectorIcon(this, kind, color) },
            controls = controls,
            page = page,
            videoContainer = videoContainer,
            toolbar = toolbar,
            status = status,
            resolutionButton = videoSurface.resolutionButton,
            cameraActions = cameraControlActions,
            renderer = { remoteRenderer },
            audioEnabled = { remoteAudioTrackRegistry.isEnabled },
            flashEnabled = { remoteFlashEnabled },
            styleDialog = ::stylePromaghDialog,
            closeRoom = ::closeRemoteRoom,
            showDashboard = ::showDashboard
        ).also { it.attach() }
    }
    if (feature == "camera") {
        // The page container displays exactly one page at a time:
        // search first, then the live viewer after video data arrives.
        val pageContainer = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        remoteCameraPageContainer = pageContainer
        remoteCameraLivePage = page
        root.addView(pageContainer, LinearLayout.LayoutParams(-1, -1))
        remoteCameraPageController.showSearchPage("Sedang mencari dan menghubungkan kamera perangkat $selectedChildName…", failed = false)
    } else {
        remoteCameraPageContainer = null
        remoteCameraLivePage = null
        root.addView(page, LinearLayout.LayoutParams(-1, -1))
    }

    remoteConnectJob = remoteSessionStartupController.start(
        pairingCode = code,
        feature = feature,
        renderer = renderer
    )
}
