package com.promagh.parent.livekit

import android.content.Context
import com.google.firebase.auth.FirebaseAuth
import com.promagh.parent.BuildConfig
import io.livekit.android.LiveKit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL

/**
 * Uji koneksi satu slot server LiveKit tanpa sesi live.
 *
 * Worker menerbitkan token uji untuk satu room singkat (aksi "probe_server").
 * Aplikasi terhubung beberapa detik lalu langsung memutus. Jika LiveKit menolak
 * dengan kuota menit habis, hasilnya dilaporkan lewat "report_probe_status"
 * sehingga slot tampil KUOTA HABIS di Pengelola Server.
 *
 * Kontrak Worker ada di docs/WORKER_PROBE_CONTRACT.md.
 */
internal object RemoteServerProbe {
    enum class Outcome { ACTIVE, QUOTA_EXHAUSTED, FAILED }

    data class Result(val outcome: Outcome, val message: String)

    private data class ProbeSession(val serverUrl: String, val participantToken: String)

    suspend fun probe(context: Context, slot: Int): Result {
        val label = "Server ${slot.toString().padStart(2, '0')}"
        val session = try {
            requestProbeSession(slot)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            return Result(Outcome.FAILED, "$label: ${error.localizedMessage ?: "uji koneksi gagal"}")
        }

        val room = LiveKit.create(context.applicationContext)
        val result = try {
            withTimeout(15_000L) {
                room.connect(session.serverUrl, session.participantToken)
            }
            Result(Outcome.ACTIVE, "$label terhubung. Kuota tersedia.")
        } catch (timeout: TimeoutCancellationException) {
            Result(Outcome.FAILED, "$label: koneksi uji melewati batas waktu.")
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Throwable) {
            if (isQuotaError(error)) {
                Result(Outcome.QUOTA_EXHAUSTED, "$label: kuota menit LiveKit habis.")
            } else {
                Result(Outcome.FAILED, "$label: ${error.localizedMessage ?: "koneksi uji ditolak"}")
            }
        } finally {
            try { room.disconnect() } catch (_: Throwable) {}
            try { room.release() } catch (_: Throwable) {}
        }

        val status = when (result.outcome) {
            Outcome.ACTIVE -> "active"
            Outcome.QUOTA_EXHAUSTED -> "quota_exhausted"
            Outcome.FAILED -> return result // Kegagalan sementara tidak menandai server sebagai mati.
        }
        return if (reportProbeStatus(slot, status)) result
        else result.copy(message = "${result.message} Status belum tersimpan di server.")
    }

    private fun isQuotaError(error: Throwable): Boolean {
        val messages = generateSequence(error) { it.cause }
            .take(6)
            .mapNotNull { it.message }
            .joinToString(" ")
            .lowercase()
        return listOf(
            "connection minutes limit exceeded",
            "participant minutes limit exceeded",
            "webrtc participant minutes limit exceeded",
            "quota exceeded",
            "quota exhausted",
            "usage limit exceeded"
        ).any(messages::contains) ||
            (messages.contains("http 429") && messages.contains("minutes"))
    }

    private suspend fun requestProbeSession(slot: Int): ProbeSession = withContext(Dispatchers.IO) {
        val user = FirebaseAuth.getInstance().currentUser
            ?: throw IllegalStateException("Pengguna belum masuk ke Promagh.")
        val idToken = user.getIdToken(false).await().token
            ?: throw IllegalStateException("Token Firebase tidak tersedia.")
        val connection = openWorkerConnection(idToken, connectTimeout = 8_000, readTimeout = 10_000)
        try {
            val body = JSONObject().put("action", "probe_server").put("slot", slot).toString()
            connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.use { BufferedReader(InputStreamReader(it, Charsets.UTF_8)).readText() }.orEmpty()
            val json = try { JSONObject(text) } catch (_: Exception) { JSONObject() }
            if (status !in 200..299) {
                val reason = json.optString("error", "probe_failed")
                throw IllegalStateException(
                    if (reason == "unknown_action" || reason == "invalid_request") "Worker belum mendukung uji koneksi. Konfigurasi tetap tersimpan."
                    else "Worker menolak uji koneksi ($status): $reason"
                )
            }
            val serverUrl = json.optString("serverUrl")
            val participantToken = json.optString("participantToken")
            if (serverUrl.isBlank() || participantToken.isBlank()) {
                throw IllegalStateException("Respons uji koneksi belum lengkap.")
            }
            ProbeSession(serverUrl, participantToken)
        } finally {
            connection.disconnect()
        }
    }

    private suspend fun reportProbeStatus(slot: Int, status: String): Boolean = withContext(Dispatchers.IO) {
        try {
            val user = FirebaseAuth.getInstance().currentUser ?: return@withContext false
            val idToken = user.getIdToken(false).await().token ?: return@withContext false
            val connection = openWorkerConnection(idToken, connectTimeout = 5_000, readTimeout = 5_000)
            try {
                val body = JSONObject()
                    .put("action", "report_probe_status")
                    .put("slot", slot)
                    .put("status", status)
                    .toString()
                connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                connection.responseCode in 200..299
            } finally {
                connection.disconnect()
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // Kegagalan lapor tidak boleh mengganggu aplikasi; cukup diberi tahu lewat pesan hasil.
            false
        }
    }

    private fun openWorkerConnection(idToken: String, connectTimeout: Int, readTimeout: Int): HttpURLConnection =
        (URL(BuildConfig.REMOTE_TOKEN_ENDPOINT).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            this.connectTimeout = connectTimeout
            this.readTimeout = readTimeout
            doOutput = true
            setRequestProperty("Authorization", "Bearer $idToken")
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
        }
}
