package com.promagh.parent.livekit

import com.promagh.parent.BuildConfig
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
        val serverSlot: Int
    )

    data class ServerStatus(
        val slot: Int,
        val status: String,
        val url: String?
    )

    suspend fun saveServerConfig(url: String, apiKey: String, apiSecret: String, slot: Int = 1) =
        withContext(Dispatchers.IO) {
            require(url.startsWith("wss://") && apiKey.isNotBlank() && apiSecret.isNotBlank()) {
                "Lengkapi URL, API Key, dan API Secret LiveKit."
            }
            val user = FirebaseAuth.getInstance().currentUser
                ?: throw IllegalStateException("Pengguna belum masuk ke Promagh.")
            val idToken = user.getIdToken(false).await().token
                ?: throw IllegalStateException("Token Firebase tidak tersedia.")
            val connection = (URL(BuildConfig.REMOTE_TOKEN_ENDPOINT).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 8_000
                readTimeout = 8_000
                doOutput = true
                setRequestProperty("Authorization", "Bearer $idToken")
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
            }
            try {
                val body = JSONObject()
                    .put("action", "save_server_config")
                    .put("slot", slot)
                    .put("url", url.trim())
                    .put("apiKey", apiKey.trim())
                    .put("apiSecret", apiSecret.trim())
                    .toString()
                connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                val status = connection.responseCode
                val stream = if (status in 200..299) connection.inputStream else connection.errorStream
                val responseText = stream?.use { BufferedReader(InputStreamReader(it, Charsets.UTF_8)).readText() }.orEmpty()
                val response = try { JSONObject(responseText) } catch (_: Exception) { JSONObject() }
                if (status !in 200..299 || !response.optBoolean("saved")) {
                    val reason = response.optString("error", "server_config_save_failed")
                    throw IllegalStateException("Gagal menyimpan konfigurasi ($status): $reason")
                }
            } finally {
                connection.disconnect()
            }
        }

    suspend fun resetServerStatus(slot: Int) = withContext(Dispatchers.IO) {
        require(slot in 1..15) { "Nomor server tidak valid." }
        val user = FirebaseAuth.getInstance().currentUser
            ?: throw IllegalStateException("Pengguna belum masuk ke Promagh.")
        val idToken = user.getIdToken(false).await().token
            ?: throw IllegalStateException("Token Firebase tidak tersedia.")
        val connection = (URL(BuildConfig.REMOTE_TOKEN_ENDPOINT).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 8_000
            readTimeout = 8_000
            doOutput = true
            setRequestProperty("Authorization", "Bearer $idToken")
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
        }
        try {
            val body = JSONObject().put("action", "reset_server_status").put("slot", slot).toString()
            connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val status = connection.responseCode
            if (status !in 200..299) {
                val stream = connection.errorStream
                val response = stream?.use { BufferedReader(InputStreamReader(it, Charsets.UTF_8)).readText() }.orEmpty()
                throw IllegalStateException("Gagal mengatur ulang status server ($status): $response")
            }
        } finally {
            connection.disconnect()
        }
    }

    suspend fun getServerStatuses(): List<ServerStatus> = withContext(Dispatchers.IO) {
        val user = FirebaseAuth.getInstance().currentUser
            ?: throw IllegalStateException("Pengguna belum masuk ke Promagh.")
        val idToken = user.getIdToken(false).await().token
            ?: throw IllegalStateException("Token Firebase tidak tersedia.")
        val connection = (URL(BuildConfig.REMOTE_TOKEN_ENDPOINT).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15_000
            readTimeout = 45_000
            doOutput = true
            setRequestProperty("Authorization", "Bearer $idToken")
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
        }
        try {
            connection.outputStream.use {
                it.write(JSONObject().put("action", "get_server_status").toString().toByteArray(Charsets.UTF_8))
            }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val responseText = stream?.use { BufferedReader(InputStreamReader(it, Charsets.UTF_8)).readText() }.orEmpty()
            val response = try { JSONObject(responseText) } catch (_: Exception) { JSONObject() }
            if (status !in 200..299) {
                throw IllegalStateException("Gagal memeriksa server ($status): " + response.optString("error", "status_check_failed"))
            }
            val array = response.optJSONArray("statuses") ?: JSONArray()
            (0 until array.length()).map { index ->
                val item = array.optJSONObject(index) ?: JSONObject()
                ServerStatus(
                    item.optInt("slot"),
                    item.optString("status", "inactive"),
                    item.optString("url").takeIf { value -> value.isNotBlank() }
                )
            }
        } finally {
            connection.disconnect()
        }
    }


    suspend fun request(pairingCode: String, role: String, feature: String, excludedServerSlots: List<Int> = emptyList(), preferredServerSlot: Int = 0, serverSlotStart: Int = 1, serverSlotEnd: Int = 15): Session =
        withContext(Dispatchers.IO) {
            require(pairingCode.matches(Regex("^[0-9]{8}$"))) { "Kode perangkat tidak valid." }
            require(role == "parent" || role == "child") { "Peran perangkat tidak valid." }
            require(feature == "camera" || feature == "audio" || feature == "screen" || feature == "media") { "Fitur tidak valid." }

            val user = FirebaseAuth.getInstance().currentUser
                ?: throw IllegalStateException("Pengguna belum masuk ke Promagh.")
            val idToken = user.getIdToken(false).await().token
                ?: throw IllegalStateException("Token Firebase tidak tersedia.")

            val connection = (URL(BuildConfig.REMOTE_TOKEN_ENDPOINT).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 15_000
                readTimeout = 15_000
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
                Session(serverUrl, participantToken, room, responseFeature, response.optInt("serverSlot", 1))
            } finally {
                connection.disconnect()
            }
        }

    /**
     * Connects using the feature-specific failover policy. For Parent Live Camera,
     * each request is restricted to one exact slot; the caller controls the
     * three-slot batches and advances only after its 10-second Child response
     * window expires. Child Live Camera remains restricted to Parent's exact slot.
     * Other features retain their existing Worker-managed failover behavior.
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
        // LiveKit Cloud may reject new WebRTC joins when the monthly
        // participant-minute allowance is exhausted. The Android SDK can
        // surface the signaling rejection as an exception message.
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

    /**
     * A failed Parent camera slot owns a full 10-second evaluation window.
     * Fast Worker quota/unavailable responses must not collapse the 1–3,
     * 4–6, ... batch timing and trigger Child START prematurely.
     */
    private suspend fun waitForCameraSlotWindow(startedAtNanos: Long) {
        val elapsedMs = (System.nanoTime() - startedAtNanos) / 1_000_000L
        val remainingMs = 10_000L - elapsedMs
        if (remainingMs > 0L) delay(remainingMs)
    }

    suspend fun <T> connectWithFailover(
        pairingCode: String,
        role: String,
        feature: String,
        preferredServerSlot: Int = 0,
        maxAttempts: Int = Int.MAX_VALUE,
        initialExcludedServerSlots: List<Int> = emptyList(),
        serverSlotStart: Int = 1,
        serverSlotEnd: Int = 15,
        connect: suspend (Session) -> T
    ): T {
        val excluded = linkedSetOf<Int>().apply { addAll(initialExcludedServerSlots) }
        val parentCamera = feature == "camera" && role == "parent"
        var attempt = 0
        var lastError: Throwable? = null
        while (attempt < maxAttempts.coerceAtLeast(1)) {
            val attemptStartedAtNanos = System.nanoTime()
            var session: Session? = null
            // Promagh requests exactly one slot per attempt. Worker must not scan
            // the rest of the batch; only Promagh advances after this slot fails.
            val requestedSlot = if (parentCamera) {
                (serverSlotStart..serverSlotEnd)
                    .firstOrNull { it !in excluded }
                    ?: throw IllegalStateException(
                        "livekit_batch_exhausted: Tidak ada slot tersisa dalam kelompok ini."
                    )
            } else {
                preferredServerSlot
            }
            val requestStart = if (parentCamera) requestedSlot else serverSlotStart
            val requestEnd = if (parentCamera) requestedSlot else serverSlotEnd
            try {
                val result = kotlinx.coroutines.withTimeout(if (parentCamera) 60_000L else 40_000L) {
                    val requestedSession = request(
                        pairingCode, role, feature, excluded.toList(),
                        requestedSlot, requestStart, requestEnd
                    )
                    if (parentCamera && requestedSession.serverSlot != requestedSlot) {
                        throw IllegalStateException(
                            "Worker mengembalikan Server ${requestedSession.serverSlot}, padahal Promagh meminta Server $requestedSlot."
                        )
                    }
                    session = requestedSession
                    connect(session!!)
                }
                session?.let { reportServerStatus(pairingCode, role, feature, it.serverSlot, "active") }
                return result
            } catch (timeout: kotlinx.coroutines.TimeoutCancellationException) {
                lastError = timeout
                if (parentCamera) waitForCameraSlotWindow(attemptStartedAtNanos)
                if (session != null) excluded.add(session.serverSlot)
                if (parentCamera) excluded.add(requestedSlot)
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
                if (parentCamera) waitForCameraSlotWindow(attemptStartedAtNanos)
                if (session != null) excluded.add(session.serverSlot)
                if (parentCamera) excluded.add(requestedSlot)
                if (excluded.size >= 15) excluded.clear()
                attempt++
                if (attempt < maxAttempts) delay(150L)
            } catch (error: Throwable) {
                lastError = error
                if (session != null && isExplicitQuotaError(error)) {
                    reportServerStatus(pairingCode, role, feature, session!!.serverSlot, "quota_exhausted")
                }
                val message = error.localizedMessage.orEmpty()
                val workerStatus = Regex("""Worker menolak permintaan \((\d+)\)""")
                    .find(message)?.groupValues?.getOrNull(1)?.toIntOrNull()
                if (error is IllegalArgumentException ||
                    message.contains("Pengguna belum masuk") ||
                    message.contains("Token Firebase tidak tersedia") ||
                    (workerStatus != null && workerStatus in 400..499 && workerStatus != 503)) {
                    throw error
                }

                // A 503 for an exact Parent camera request means this slot is
                // unavailable, unconfigured, unhealthy, or quota-exhausted.
                // Exclude it and let Promagh request the next slot in this batch.
                if (parentCamera && (
                        workerStatus == 503 ||
                        message.contains("no_livekit_server_available", ignoreCase = true) ||
                        message.contains("preferred_livekit_server_unavailable", ignoreCase = true) ||
                        message.contains("preferred_livekit_server_quota_exhausted", ignoreCase = true) ||
                        message.contains("parent_selected_server_not_configured", ignoreCase = true)
                    )) {
                    waitForCameraSlotWindow(attemptStartedAtNanos)
                    excluded.add(requestedSlot)
                    attempt++
                    if (attempt < maxAttempts) delay(150L)
                    continue
                }

                if (parentCamera) waitForCameraSlotWindow(attemptStartedAtNanos)

                if (message.contains("no_livekit_server_available", ignoreCase = true) ||
                    message.contains("preferred_livekit_server_unavailable", ignoreCase = true)) {
                    if (maxAttempts != Int.MAX_VALUE) {
                        throw IllegalStateException("livekit_batch_exhausted: Tidak ada server aktif dalam kelompok ini.", error)
                    }
                    throw error
                }
                if (session != null) excluded.add(session.serverSlot)
                if (parentCamera) excluded.add(requestedSlot)
                if (excluded.size >= 15) excluded.clear()
                attempt++
                if (attempt < maxAttempts) delay(150L)
            }
        }
        throw IllegalStateException("livekit_batch_exhausted: Koneksi remote gagal setelah ${maxAttempts.coerceAtLeast(1)} percobaan.", lastError)
    }
}
