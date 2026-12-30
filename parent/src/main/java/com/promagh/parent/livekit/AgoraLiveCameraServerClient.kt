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

/** Dedicated Worker contract for Agora Live Camera; it never uses LiveKit server fields. */
internal object AgoraLiveCameraServerClient {
    data class SlotStatus(
        val slot: Int,
        val status: String,
        val configured: Boolean,
        val appId: String?
    )

    data class TokenSession(
        val appId: String,
        val channel: String,
        val uid: Int,
        val token: String,
        val serverSlot: Int
    )

    private suspend fun post(body: JSONObject, timeoutMs: Int = 12_000): JSONObject =
        withContext(Dispatchers.IO) {
            val user = FirebaseAuth.getInstance().currentUser
                ?: throw IllegalStateException("Pengguna belum masuk ke Promagh.")
            val idToken = user.getIdToken(false).await().token
                ?: throw IllegalStateException("Token Firebase tidak tersedia.")
            val connection = (URL(com.promagh.parent.BuildConfig.REMOTE_TOKEN_ENDPOINT)
                .openConnection() as HttpURLConnection).apply {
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
                val responseText = stream?.use {
                    BufferedReader(InputStreamReader(it, Charsets.UTF_8)).readText()
                }.orEmpty()
                val response = try { JSONObject(responseText) } catch (_: Exception) {
                    JSONObject().put("error", "invalid_worker_response")
                }
                if (status !in 200..299) {
                    throw IllegalStateException(
                        "Worker menolak permintaan ($status): " +
                            response.optString("error", "agora_camera_request_failed")
                    )
                }
                response
            } finally {
                connection.disconnect()
            }
        }

    suspend fun saveConfig(slot: Int, appId: String, appCertificate: String) {
        require(slot in 1..15) { "Nomor slot Agora tidak valid." }
        require(appId.matches(Regex("(?i)^[0-9a-f]{32}$"))) { "App ID harus 32 karakter heksadesimal." }
        require(appCertificate.matches(Regex("(?i)^[0-9a-f]{32}$"))) { "App Certificate harus 32 karakter heksadesimal." }
        val response = post(
            JSONObject()
                .put("action", "save_agora_camera_config")
                .put("slot", slot)
                .put("appId", appId.trim())
                .put("appCertificate", appCertificate.trim())
        )
        if (!response.optBoolean("saved")) throw IllegalStateException("Worker gagal menyimpan slot Agora.")
    }

    suspend fun deleteConfig(slot: Int) {
        require(slot in 1..15)
        val response = post(JSONObject().put("action", "delete_agora_camera_config").put("slot", slot))
        if (!response.optBoolean("deleted")) throw IllegalStateException("Worker gagal menghapus slot Agora.")
    }

    suspend fun getStatuses(): List<SlotStatus> {
        val response = post(JSONObject().put("action", "get_agora_camera_status"), 20_000)
        val array = response.optJSONArray("statuses") ?: JSONArray()
        return (0 until array.length()).map { index ->
            val item = array.optJSONObject(index) ?: JSONObject()
            SlotStatus(
                slot = item.optInt("slot"),
                status = item.optString("status", "unknown"),
                configured = item.optBoolean("configured"),
                appId = item.optString("appId").takeIf { it.isNotBlank() }
            )
        }
    }

    suspend fun requestToken(pairingCode: String, role: String, preferredSlot: Int = 0): TokenSession {
        require(pairingCode.matches(Regex("^[0-9]{8}$")))
        require(role == "parent" || role == "child")
        require(preferredSlot in 0..15)
        val response = post(
            JSONObject()
                .put("pairingCode", pairingCode)
                .put("role", role)
                .put("feature", "agora_camera")
                .put("preferredServerSlot", preferredSlot)
                .put("serverSlotStart", 1)
                .put("serverSlotEnd", 15),
            15_000
        )
        val appId = response.optString("appId")
        val channel = response.optString("channel")
        val token = response.optString("participantToken")
        val uid = response.optInt("uid")
        val slot = response.optInt("serverSlot")
        if (appId.isBlank() || channel.isBlank() || token.isBlank() || uid <= 0 || slot !in 1..15) {
            throw IllegalStateException("Respons token Agora dari Worker belum lengkap.")
        }
        return TokenSession(appId, channel, uid, token, slot)
    }

    suspend fun reportInvalidCredentials(pairingCode: String, role: String, slot: Int) {
        runCatching {
            post(
                JSONObject()
                    .put("action", "report_agora_camera_status")
                    .put("pairingCode", pairingCode)
                    .put("role", role)
                    .put("feature", "agora_camera")
                    .put("slot", slot)
                    .put("status", "invalid_credentials"),
                8_000
            )
        }
    }

    suspend fun reportActive(pairingCode: String, role: String, slot: Int) {
        runCatching {
            post(
                JSONObject()
                    .put("action", "report_agora_camera_status")
                    .put("pairingCode", pairingCode)
                    .put("role", role)
                    .put("feature", "agora_camera")
                    .put("slot", slot)
                    .put("status", "active"),
                8_000
            )
        }
    }
}
