package com.promagh.parent

import android.app.Activity
import android.content.Intent
import android.widget.Button
import android.widget.TextView
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.promagh.parent.audio.RemoteAudioWavRecorder
import com.promagh.parent.livekit.RemoteTokenClient
import io.livekit.android.LiveKit
import io.livekit.android.events.RoomEvent
import io.livekit.android.events.collect
import io.livekit.android.room.Room
import io.livekit.android.room.track.RemoteAudioTrack
import io.livekit.android.room.track.RemoteTrackPublication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

/**
 * Owns the standalone Parent-to-Child microphone session.
 * UI state remains in MainActivity and is accessed through callbacks.
 */
internal class RemoteAudioSessionController(
    private val activity: Activity,
    private val db: FirebaseFirestore,
    private val scope: CoroutineScope,
    private val page: RemoteAudioViewerPage,
    private val selectedChildCode: () -> String?,
    private val selectedChildName: () -> String,
    private val isPageOpen: () -> Boolean,
    private val isAudioFeature: () -> Boolean,
    private val setPageOpen: (Boolean) -> Unit,
    private val setActiveFeature: (String) -> Unit,
    private val setSessionCode: (String?) -> Unit,
    private val setAudioEnabled: (Boolean) -> Unit,
    private val getTrack: () -> RemoteAudioTrack?,
    private val setTrack: (RemoteAudioTrack?) -> Unit,
    private val getRecorder: () -> RemoteAudioWavRecorder?,
    private val setRecorder: (RemoteAudioWavRecorder?) -> Unit,
    private val getSearchView: () -> RemoteAudioSearchView?,
    private val setSearchView: (RemoteAudioSearchView?) -> Unit,
    private val getStatusView: () -> TextView?,
    private val setStatusView: (TextView?) -> Unit,
    private val getRecordButton: () -> Button?,
    private val setRecordButton: (Button?) -> Unit,
    private val getConnectJob: () -> Job?,
    private val setConnectJob: (Job?) -> Unit,
    private val getEventJob: () -> Job?,
    private val setEventJob: (Job?) -> Unit,
    private val setRoom: (Room?) -> Unit,
    private val preferredServerSlot: () -> Int,
    private val closeRemoteRoom: () -> Unit,
    private val showDashboard: () -> Unit,
    private val toast: (String) -> Unit
) {
    fun open() {
        val code = selectedChildCode()
        if (code.isNullOrBlank()) {
            toast("Belum ada perangkat Child yang terhubung.")
            return
        }
        if (isPageOpen()) {
            toast("Tutup sesi remote yang sedang terbuka terlebih dahulu.")
            return
        }

        setPageOpen(true)
        setActiveFeature("audio")
        setSessionCode(code)
        setAudioEnabled(true)
        setTrack(null)
        getRecorder()?.release()
        setRecorder(RemoteAudioWavRecorder(activity))
        activity.startService(
            Intent(activity, ParentSessionGuardService::class.java)
                .putExtra(ParentSessionGuardService.EXTRA_CODE, code)
        )

        val audioPage = page.show(selectedChildName()) {
            val recorder = getRecorder()
            if (recorder == null) {
                toast("Perekam audio belum siap.")
            } else if (recorder.isRecording()) {
                val file = recorder.stop()
                getRecordButton()?.text = "Rekam"
                getStatusView()?.text = "Rekaman tersimpan: ${file?.absolutePath ?: "file audio"}"
                if (file != null) toast("Rekaman disimpan: ${file.name}")
            } else if (getTrack() == null) {
                toast("Belum ada suara yang diterima dari mikrofon nmaX.")
            } else {
                try {
                    recorder.start()
                    getRecordButton()?.text = "Berhenti Rekam"
                    getStatusView()?.text = "Sedang merekam suara mikrofon nmaX..."
                } catch (error: Exception) {
                    toast("Perekaman gagal dimulai: ${error.localizedMessage ?: "coba lagi"}")
                }
            }
        }
        setSearchView(audioPage.searchView)
        setStatusView(audioPage.status)
        setRecordButton(audioPage.recordButton)

        db.collection("pairingCodes").document(code).update(
            mapOf(
                "remoteAudioSessionCommand" to "start",
                "remoteAudioSessionCommandAt" to FieldValue.serverTimestamp()
            )
        ).addOnFailureListener { error ->
            if (isPageOpen() && isAudioFeature()) {
                getStatusView()?.text = "Perintah mengaktifkan mikrofon gagal: ${error.localizedMessage ?: "coba lagi"}"
            }
        }

        getConnectJob()?.cancel()
        setConnectJob(scope.launch {
            try {
                val connectedRoom = RemoteTokenClient.connectWithFailover(
                    code, "parent", "audio", preferredServerSlot()
                ) { session ->
                    val candidateRoom = LiveKit.create(activity)
                    var candidateConnected = false
                    getEventJob()?.cancel()
                    setEventJob(scope.launch {
                        candidateRoom.events.collect { event ->
                            when (event) {
                                is RoomEvent.Connected -> candidateConnected = true
                                is RoomEvent.TrackPublished ->
                                    (event.publication as? RemoteTrackPublication)?.setSubscribed(true)
                                is RoomEvent.TrackSubscribed -> {
                                    val track = event.track
                                    if (track is RemoteAudioTrack && isPageOpen() && isAudioFeature()) {
                                        track.setVolume(1.0)
                                        getTrack()?.let { previous ->
                                            previous.setVolume(0.0)
                                            getRecorder()?.let { previous.removeSink(it) }
                                        }
                                        setTrack(track)
                                        getSearchView()?.stopSearch()
                                        getRecorder()?.let { track.addSink(it) }
                                        getRecordButton()?.isEnabled = true
                                        getStatusView()?.text = "Terhubung. Suara mikrofon nmaX sedang diterima."
                                    }
                                }
                                is RoomEvent.TrackUnsubscribed -> {
                                    val track = event.track
                                    if (track is RemoteAudioTrack && getTrack() === track) {
                                        getRecorder()?.let { track.removeSink(it) }
                                        setTrack(null)
                                        getSearchView()?.startSearch()
                                        getRecordButton()?.isEnabled = false
                                        getStatusView()?.text = "Suara nmaX terputus. Menunggu mikrofon tersambung kembali..."
                                    }
                                }
                                is RoomEvent.Reconnecting -> {
                                    if (candidateConnected && isPageOpen() && isAudioFeature()) {
                                        getStatusView()?.text = "Koneksi audio terputus. Sesi dihentikan agar mikrofon nmaX tidak terus aktif."
                                        closeRemoteRoom()
                                        showDashboard()
                                    }
                                }
                                is RoomEvent.Reconnected -> {
                                    if (isPageOpen() && isAudioFeature()) {
                                        getStatusView()?.text = "Koneksi audio pulih. Menunggu suara mikrofon nmaX..."
                                    }
                                }
                                is RoomEvent.Disconnected -> {
                                    if (candidateConnected && isPageOpen() && isAudioFeature()) {
                                        getStatusView()?.text = "Koneksi audio berakhir. Sesi dihentikan."
                                        closeRemoteRoom()
                                        showDashboard()
                                    }
                                }
                                else -> Unit
                            }
                        }
                    })
                    try {
                        withTimeout(25_000L) {
                            candidateRoom.connect(session.serverUrl, session.participantToken)
                        }
                        candidateConnected = true
                        candidateRoom
                    } catch (error: Throwable) {
                        getEventJob()?.cancel()
                        try { candidateRoom.disconnect() } catch (_: Throwable) { }
                        try { candidateRoom.release() } catch (_: Throwable) { }
                        throw error
                    }
                }
                setRoom(connectedRoom)
                if (isPageOpen() && isAudioFeature()) {
                    getSearchView()?.startSearch()
                    getStatusView()?.text = "Terhubung ke LiveKit. Menunggu track mikrofon nmaX..."
                }
            } catch (error: Throwable) {
                if (error is kotlinx.coroutines.CancellationException) return@launch
                db.collection("pairingCodes").document(code).update(
                    mapOf(
                        "remoteAudioSessionCommand" to "stop",
                        "remoteAudioSessionCommandAt" to FieldValue.serverTimestamp()
                    )
                )
                if (isPageOpen() && isAudioFeature()) {
                    getStatusView()?.text = "Gagal menghubungkan audio: ${error.localizedMessage ?: "periksa koneksi nmaX"}"
                }
            }
        })
    }

}
