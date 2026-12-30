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

/** Retrieves the active short-lived session created by Promagh; nmaX never selects or scans server slots. */
internal object AgoraScreenMirrorTokenClient {
    data class TokenSession(val appId: String, val channel: String, val uid: Int, val token: String, val serverSlot: Int)

    suspend fun requestToken(pairingCode: String): TokenSession = withContext(Dispatchers.IO) {
        require(pairingCode.matches(Regex("^[0-9]{8}$")))
        val user = FirebaseAuth.getInstance().currentUser ?: throw IllegalStateException("Akun nmaX belum tersedia.")
        val idToken = user.getIdToken(false).await().token ?: throw IllegalStateException("Token Firebase tidak tersedia.")
        val connection = (URL(BuildConfig.REMOTE_TOKEN_ENDPOINT).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15_000
            readTimeout = 15_000
            doOutput = true
            setRequestProperty("Authorization", "Bearer $idToken")
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
        }
        try {
            val body = JSONObject().put("pairingCode", pairingCode).put("role", "child")
                .put("feature", "agora_screen_mirror")
            connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val raw = stream?.use { BufferedReader(InputStreamReader(it, Charsets.UTF_8)).readText() }.orEmpty()
            val response = try { JSONObject(raw) } catch (_: Exception) { JSONObject().put("error", "invalid_worker_response") }
            if (status !in 200..299) throw IllegalStateException(
                "Worker menolak token Cermin Agora ($status): " + response.optString("error", "token_request_failed")
            )
            val appId = response.optString("appId")
            val channel = response.optString("channel")
            val token = response.optString("participantToken")
            val uid = response.optInt("uid")
            val slot = response.optInt("serverSlot")
            if (appId.isBlank() || channel.isBlank() || token.isBlank() || uid <= 0 || slot !in 1..15) {
                throw IllegalStateException("Worker tidak mengembalikan sesi Cermin Agora yang dipilih Promagh.")
            }
            TokenSession(appId, channel, uid, token, slot)
        } finally { connection.disconnect() }
    }
}
