package com.nmax.child

import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.json.JSONArray
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.delay
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL

/**
 * Requests a short-lived LiveKit participant token from the existing Cloudflare Worker.
 * LiveKit API credentials never leave Cloudflare.
 */
internal object RemoteTokenClient {
    data class Session(
        val serverUrl: String,
        val participantToken: String,
        val room: String,
        val feature: String,
        val serverSlot: Int,
        val serverTimeMs: Long,
        val serverTimeResponseReceivedElapsedRealtimeMs: Long
    ) {
        /**
         * Conservative estimate of current Worker time, independent of the
         * device wall clock. A small fixed safety margin covers typical response transit
         * without introducing device-specific round-trip-time offsets.
         */
        fun estimatedServerNowMs(): Long {
            if (serverTimeMs <= 0L || serverTimeResponseReceivedElapsedRealtimeMs <= 0L) return 0L
            val elapsed = (android.os.SystemClock.elapsedRealtime() -
                serverTimeResponseReceivedElapsedRealtimeMs).coerceAtLeast(0L)
            // A fixed cushion accounts for response transit without allowing
            // device-specific full RTTs to skew the two devices against each other.
            return serverTimeMs + elapsed + 2_000L
        }
    }

    suspend fun request(pairingCode: String, role: String, feature: String, excludedServerSlots: List<Int> = emptyList(), preferredServerSlot: Int = 0, serverSlotStart: Int = 1, serverSlotEnd: Int = 15, requestTimeoutMs: Long = 16_000L): Session =
        withContext(Dispatchers.IO) {
            require(pairingCode.matches(Regex("^[0-9]{8}$"))) { "Kode perangkat tidak valid." }
            require(role == "parent" || role == "child") { "Peran perangkat tidak valid." }
            require(feature == "camera" || feature == "audio" || feature == "screen") { "Fitur tidak valid." }

            val user = FirebaseAuth.getInstance().currentUser
                ?: throw IllegalStateException("Pengguna belum masuk ke nmaX.")
            val idToken = user.getIdToken(false).await().token
                ?: throw IllegalStateException("Token Firebase tidak tersedia.")

            val connection = (URL(BuildConfig.REMOTE_TOKEN_ENDPOINT).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = (requestTimeoutMs / 2L).coerceIn(1L, 8_000L).toInt()
                readTimeout = (requestTimeoutMs - requestTimeoutMs / 2L).coerceIn(1L, 8_000L).toInt()
                doOutput = true
                setRequestProperty("Authorization", "Bearer $idToken")
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
            }

            try {
                val requestBody = JSONObject()
                    .put("pairingCode", pairingCode)
                    .put("role", role)
                    .put("feature", feature)
                    .put("excludedServerSlots", JSONArray(excludedServerSlots))
                    .put("preferredServerSlot", preferredServerSlot)
                    .put("serverSlotStart", serverSlotStart)
                    .put("serverSlotEnd", serverSlotEnd)
                    .toString()
                connection.outputStream.use { it.write(requestBody.toByteArray(Charsets.UTF_8)) }

                val status = connection.responseCode
                val stream = if (status in 200..299) connection.inputStream else connection.errorStream
                val responseText = stream?.use { input ->
                    BufferedReader(InputStreamReader(input, Charsets.UTF_8)).readText()
                }.orEmpty()
                val serverTimeResponseReceivedElapsedRealtimeMs = android.os.SystemClock.elapsedRealtime()
                val response = try { JSONObject(responseText) } catch (_: Exception) {
                    JSONObject().put("error", "invalid_worker_response")
                }

                if (status !in 200..299) {
                    val reason = response.optString("error", "token_request_failed")
                    throw IllegalStateException("Worker menolak permintaan ($status): $reason")
                }

                val serverUrl = response.optString("serverUrl")
                val participantToken = response.optString("participantToken")
                val room = response.optString("room")
                val responseFeature = response.optString("feature")
                if (serverUrl.isBlank() || participantToken.isBlank() || room.isBlank()) {
                    throw IllegalStateException("Respons Worker belum lengkap.")
                }
                Session(
                    serverUrl,
                    participantToken,
                    room,
                    responseFeature,
                    response.optInt("serverSlot", 1),
                    response.optLong("serverTimeMs", 0L),
                    serverTimeResponseReceivedElapsedRealtimeMs
                )
            } finally {
                connection.disconnect()
            }
        }

    /**
     * Tries configured LiveKit candidates within the requested range. For Live
     * Camera, nmaX owns the selection and reports the successfully joined slot
     * and room to Promagh; Promagh must then join that exact room.
     */
    private suspend fun reportServerStatus(
        pairingCode: String,
        role: String,
        feature: String,
        slot: Int,
        status: String
    ) {
        withContext(Dispatchers.IO) {
            try {
                val user = FirebaseAuth.getInstance().currentUser ?: return@withContext
                val idToken = user.getIdToken(false).await().token ?: return@withContext
                val connection = (URL(BuildConfig.REMOTE_TOKEN_ENDPOINT).openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 5_000
                    readTimeout = 5_000
                    doOutput = true
                    setRequestProperty("Authorization", "Bearer $idToken")
                    setRequestProperty("Content-Type", "application/json; charset=utf-8")
                }
                try {
                    val body = JSONObject()
                        .put("action", "report_server_status")
                        .put("pairingCode", pairingCode)
                        .put("role", role)
                        .put("feature", feature)
                        .put("slot", slot)
                        .put("status", status)
                        .toString()
                    connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                    connection.responseCode
                } finally {
                    connection.disconnect()
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // Reporting must never interrupt an active or failover connection.
            }
        }
    }

    private fun isExplicitQuotaError(error: Throwable): Boolean {
        val messages = generateSequence(error) { it.cause }
            .take(6)
            .mapNotNull { it.message }
            .joinToString(" ")
            .lowercase()
        // LiveKit Cloud rejects new WebRTC joins after the Build-plan
        // participant-minute allowance is exhausted. Its signaling error can
        // be surfaced by the Android SDK as an exception message rather than
        // an HTTP response object, so match the documented quota wording.
        return listOf(
            "connection minutes limit exceeded",
            "participant minutes limit exceeded",
            "webrtc participant minutes limit exceeded",
            "participant-minute allowance exceeded",
            "quota exceeded",
            "quota exhausted",
            "usage limit exceeded",
            "participant limit reached",
            "maximum number of participants",
            "resource exhausted"
        ).any(messages::contains) ||
            (messages.contains("http 429") && messages.contains("connection") && messages.contains("minutes"))
    }

    suspend fun <T> connectWithFailover(
        pairingCode: String,
        role: String,
        feature: String,
        preferredServerSlot: Int = 0,
        maxAttempts: Int = Int.MAX_VALUE,
        attemptTimeoutMs: Long = 10_000L,
        serverSlotStart: Int = 1,
        serverSlotEnd: Int = 15,
        connect: suspend (Session) -> T
    ): T {
        val excluded = linkedSetOf<Int>()
        var attempt = 0
        var lastError: Throwable? = null
        while (attempt < maxAttempts.coerceAtLeast(1)) {
            var session: Session? = null
            try {
                val result = kotlinx.coroutines.withTimeout(attemptTimeoutMs) {
                    session = request(pairingCode, role, feature, excluded.toList(), preferredServerSlot, serverSlotStart, serverSlotEnd, attemptTimeoutMs)
                    connect(session!!)
                }
                session?.let { reportServerStatus(pairingCode, role, feature, it.serverSlot, "active") }
                return result
            } catch (timeout: kotlinx.coroutines.TimeoutCancellationException) {
                lastError = timeout
                if (session != null) excluded.add(session.serverSlot)
                if (excluded.size >= 15) excluded.clear()
                attempt++
                if (attempt < maxAttempts) delay(150L)
            } catch (cancelled: CancellationException) {
                // LiveKit may surface a failed connection as CancellationException.
                // Only propagate when the caller's coroutine was actually cancelled.
                if (!currentCoroutineContext().isActive) throw cancelled
                if (session != null && isExplicitQuotaError(cancelled)) {
                    reportServerStatus(pairingCode, role, feature, session!!.serverSlot, "quota_exhausted")
                }
                lastError = cancelled
                if (session != null) excluded.add(session.serverSlot)
                if (excluded.size >= 15) excluded.clear()
                attempt++
                if (attempt < maxAttempts) delay(150L)
            } catch (error: Throwable) {
                lastError = error
                if (session != null && isExplicitQuotaError(error)) {
                    reportServerStatus(pairingCode, role, feature, session!!.serverSlot, "quota_exhausted")
                }
                val message = error.localizedMessage.orEmpty()
                if (message.contains("no_livekit_server_available", ignoreCase = true) || message.contains("preferred_livekit_server_unavailable", ignoreCase = true)) throw error
                val workerStatus = Regex("""Worker menolak permintaan \((\d+)\)""")
                    .find(message)?.groupValues?.getOrNull(1)?.toIntOrNull()
                if (error is IllegalArgumentException ||
                    message.contains("Pengguna belum masuk") ||
                    message.contains("Token Firebase tidak tersedia") ||
                    (workerStatus != null && workerStatus in 400..499 && workerStatus != 503)) {
                    throw error
                }
                if (session != null) excluded.add(session.serverSlot)
                if (message.contains("no_livekit_server_available", ignoreCase = true) ||
                    excluded.size >= 15) {
                    excluded.clear()
                }
                attempt++
                if (attempt < maxAttempts) delay(150L)
            }
        }
        throw lastError ?: IllegalStateException("Koneksi remote gagal setelah ${maxAttempts.coerceAtLeast(1)} percobaan.")
    }
}
