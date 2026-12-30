package com.nmax.child

import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL

/** nmaX follower client for the exact Agora slot selected by Promagh. */
internal object AgoraLiveCameraTokenClient {
    data class TokenSession(
        val appId: String,
        val channel: String,
        val uid: Int,
        val token: String,
        val serverSlot: Int
    )

    private suspend fun post(body: JSONObject): JSONObject = withContext(Dispatchers.IO) {
        val user = FirebaseAuth.getInstance().currentUser
            ?: throw IllegalStateException("Pengguna belum masuk ke nmaX.")
        val idToken = user.getIdToken(false).await().token
            ?: throw IllegalStateException("Token Firebase tidak tersedia.")
        val connection = (URL(BuildConfig.REMOTE_TOKEN_ENDPOINT).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 12_000
            readTimeout = 15_000
            doOutput = true
            setRequestProperty("Authorization", "Bearer $idToken")
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
        }
        try {
            connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.use { BufferedReader(InputStreamReader(it, Charsets.UTF_8)).readText() }.orEmpty()
            val response = try { JSONObject(text) } catch (_: Exception) {
                JSONObject().put("error", "invalid_worker_response")
            }
            if (status !in 200..299) {
                throw IllegalStateException(
                    "Worker menolak permintaan ($status): " +
                        response.optString("error", "agora_camera_token_failed")
                )
            }
            response
        } finally {
            connection.disconnect()
        }
    }

    suspend fun requestToken(pairingCode: String, preferredSlot: Int): TokenSession {
        require(pairingCode.matches(Regex("^[0-9]{8}$")))
        require(preferredSlot in 1..15) { "Slot Agora dari Promagh tidak valid." }
        val response = post(
            JSONObject()
                .put("pairingCode", pairingCode)
                .put("role", "child")
                .put("feature", "agora_camera")
                .put("preferredServerSlot", preferredSlot)
                .put("serverSlotStart", preferredSlot)
                .put("serverSlotEnd", preferredSlot)
        )
        val appId = response.optString("appId")
        val channel = response.optString("channel")
        val token = response.optString("participantToken")
        val uid = response.optInt("uid")
        val slot = response.optInt("serverSlot")
        if (appId.isBlank() || channel.isBlank() || token.isBlank() || uid <= 0 || slot != preferredSlot) {
            throw IllegalStateException("Worker tidak mengembalikan slot Agora yang dipilih Promagh.")
        }
        return TokenSession(appId, channel, uid, token, slot)
    }

    suspend fun reportInvalidCredentials(pairingCode: String, slot: Int) {
        runCatching {
            post(
                JSONObject()
                    .put("action", "report_agora_camera_status")
                    .put("pairingCode", pairingCode)
                    .put("role", "child")
                    .put("feature", "agora_camera")
                    .put("slot", slot)
                    .put("status", "invalid_credentials")
            )
        }
    }

    suspend fun reportActive(pairingCode: String, slot: Int) {
        runCatching {
            post(
                JSONObject()
                    .put("action", "report_agora_camera_status")
                    .put("pairingCode", pairingCode)
                    .put("role", "child")
                    .put("feature", "agora_camera")
                    .put("slot", slot)
                    .put("status", "active")
            )
        }
    }
}
