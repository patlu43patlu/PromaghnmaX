package com.promagh.parent.livekit

import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL

/** Server-managed Agora Screen Mirror credentials and role-specific RTC tokens. */
internal object AgoraScreenMirrorServerClient {
    data class SlotStatus(val slot: Int, val status: String, val configured: Boolean, val appId: String?)
    data class TokenSession(val appId: String, val channel: String, val uid: Int, val token: String, val serverSlot: Int, val sessionId: String)

    private suspend fun post(body: JSONObject, timeoutMs: Int = 12_000): JSONObject = withContext(Dispatchers.IO) {
        val user = FirebaseAuth.getInstance().currentUser ?: throw IllegalStateException("Pengguna belum masuk.")
        val idToken = user.getIdToken(false).await().token ?: throw IllegalStateException("Token Firebase tidak tersedia.")
        val connection = (URL(com.promagh.parent.BuildConfig.REMOTE_TOKEN_ENDPOINT).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = timeoutMs
            readTimeout = timeoutMs
            doOutput = true
            setRequestProperty("Authorization", "Bearer $idToken")
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
        }
        try {
            connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val raw = stream?.use { BufferedReader(InputStreamReader(it, Charsets.UTF_8)).readText() }.orEmpty()
            val response = try { JSONObject(raw) } catch (_: Exception) { JSONObject().put("error", "invalid_worker_response") }
            if (status !in 200..299) throw IllegalStateException(
                "Worker menolak permintaan ($status): " + response.optString("error", "agora_screen_mirror_request_failed")
            )
            response
        } finally { connection.disconnect() }
    }

    suspend fun saveConfig(slot: Int, appId: String, appCertificate: String) {
        require(slot in 1..15)
        require(appId.matches(Regex("(?i)^[0-9a-f]{32}$")))
        require(appCertificate.matches(Regex("(?i)^[0-9a-f]{32}$")))
        val response = post(JSONObject().put("action", "save_agora_screen_mirror_config")
            .put("slot", slot).put("appId", appId.trim()).put("appCertificate", appCertificate.trim()))
        if (!response.optBoolean("saved")) throw IllegalStateException("Worker gagal menyimpan slot Cermin Agora.")
    }

    suspend fun deleteConfig(slot: Int) {
        require(slot in 1..15)
        val response = post(JSONObject().put("action", "delete_agora_screen_mirror_config").put("slot", slot))
        if (!response.optBoolean("deleted")) throw IllegalStateException("Worker gagal menghapus slot Cermin Agora.")
    }

    suspend fun getStatuses(): List<SlotStatus> {
        val response = post(JSONObject().put("action", "get_agora_screen_mirror_status"), 20_000)
        val array = response.optJSONArray("statuses") ?: JSONArray()
        return (0 until array.length()).map { index ->
            val item = array.optJSONObject(index) ?: JSONObject()
            SlotStatus(item.optInt("slot"), item.optString("status", "unknown"),
                item.optBoolean("configured"), item.optString("appId").takeIf { it.isNotBlank() })
        }
    }

    suspend fun requestToken(pairingCode: String, role: String, preferredSlot: Int = 0): TokenSession {
        require(pairingCode.matches(Regex("^[0-9]{8}$")))
        require(role == "parent" || role == "child")
        require(preferredSlot in 0..15)
        val response = post(JSONObject().put("pairingCode", pairingCode).put("role", role)
            .put("feature", "agora_screen_mirror").put("preferredServerSlot", preferredSlot), 15_000)
        val appId = response.optString("appId")
        val channel = response.optString("channel")
        val token = response.optString("participantToken")
        val uid = response.optInt("uid")
        val slot = response.optInt("serverSlot")
        val sessionId = response.optString("sessionId")
        if (appId.isBlank() || channel.isBlank() || token.isBlank() || uid <= 0 || slot !in 1..15 || sessionId.isBlank()) {
            throw IllegalStateException("Respons token Cermin Agora dari Worker belum lengkap.")
        }
        return TokenSession(appId, channel, uid, token, slot, sessionId)
    }
}
