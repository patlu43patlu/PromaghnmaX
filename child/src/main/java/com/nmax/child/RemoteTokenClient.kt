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
        val serverSlot: Int
    )

    suspend fun request(pairingCode: String, role: String, feature: String, excludedServerSlots: List<Int> = emptyList(), preferredServerSlot: Int = 0): Session =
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
     * Connects through the first configured LiveKit slot. If the selected server
     * cannot be reached, request a fresh token for the next configured slot.
     * Empty slots are skipped by the Worker; when all configured slots fail,
     * the cycle restarts at Server 01 after a short backoff.
     */
    suspend fun <T> connectWithFailover(
        pairingCode: String,
        role: String,
        feature: String,
        preferredServerSlot: Int = 0,
        connect: suspend (Session) -> T
    ): T {
        val excluded = linkedSetOf<Int>()
        var attempt = 0
        while (true) {
            var session: Session? = null
            try {
                session = request(pairingCode, role, feature, excluded.toList(), preferredServerSlot)
                return connect(session)
            } catch (timeout: kotlinx.coroutines.TimeoutCancellationException) {
                if (session != null) excluded.add(session.serverSlot)
                if (excluded.size >= 15) excluded.clear()
                attempt++
                delay(minOf(15_000L, 2_000L * attempt.coerceAtMost(7)))
            } catch (cancelled: CancellationException) {
                // LiveKit may surface a failed connection as CancellationException.
                // Only propagate when the caller's coroutine was actually cancelled.
                // Otherwise treat it as a server failure and try the next configured slot.
                if (!currentCoroutineContext().isActive) throw cancelled
                if (session != null) excluded.add(session.serverSlot)
                if (excluded.size >= 15) excluded.clear()
                attempt++
                delay(minOf(15_000L, 2_000L * attempt.coerceAtMost(7)))
            } catch (error: Throwable) {
                val message = error.localizedMessage.orEmpty()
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
                delay(minOf(15_000L, 2_000L * attempt.coerceAtMost(7)))
            }
        }
    }
}
