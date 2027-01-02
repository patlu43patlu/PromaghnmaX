package com.nmax.child

import android.app.Notification
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.util.Base64
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.ListenerRegistration
import java.io.ByteArrayOutputStream
import java.security.MessageDigest

/** User-opt-in notification forwarding with Parent-managed app allowlisting. */
class ChildNotificationListenerService : NotificationListenerService() {
    private val auth by lazy { FirebaseAuth.getInstance() }
    private val db by lazy { FirebaseFirestore.getInstance() }
    private var settingsListener: ListenerRegistration? = null
    private var settingsCode: String? = null
    private val enabledPackages = mutableSetOf<String>()
    @Volatile private var allAppsEnabled = false
    @Volatile private var settingsReady = false
    @Volatile private var catalogRefreshInFlight = false
    private val seenEventIds = LinkedHashSet<String>()
    @Volatile private var seenEventIdsLoadedCode: String? = null

    override fun onListenerConnected() {
        super.onListenerConnected()
        ensureSettingsListener()
        if (!NmaxPreferences.get(this).getBoolean("notification_reader_consent", false)) {
            releaseSettingsListener()
            return
        }
        if (auth.currentUser?.isAnonymous == true) {
            currentPairingCode()?.let(::publishInstalledApps)
        }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        sbn ?: return
        ensureSettingsListener()
        val prefs = NmaxPreferences.get(this)
        if (!prefs.getBoolean("notification_reader_consent", false)) return
        val code = currentPairingCode() ?: return
        if (auth.currentUser?.isAnonymous != true || sbn.packageName == packageName) return
        // Android creates group-summary notifications such as "9 pesan baru".
        // They describe a bundle of child notifications, not a separate message.
        if ((sbn.notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return

        // Refresh the launchable-app catalog occasionally with persistent backoff.
        val now = System.currentTimeMillis()
        val lastRefreshAt = prefs.getLong(catalogLastRefreshKey(code), 0L)
        val retryAfterAt = prefs.getLong(catalogRetryAfterKey(code), 0L)
        if (now >= retryAfterAt && now - lastRefreshAt > CATALOG_REFRESH_INTERVAL_MS) {
            publishInstalledApps(code)
        }

        val allowed = synchronized(enabledPackages) {
            allAppsEnabled || sbn.packageName in enabledPackages
        }
        // Fail closed until Parent's app-selection settings have loaded.
        if (!settingsReady || !allowed) return

        val extras = sbn.notification.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)
            ?.toString()?.trim().orEmpty()
        val messagingMessages = extractMessagingMessages(sbn.notification)
        if (isMessageCountSummary(title)) return

        val appName = try {
            val info = packageManager.getApplicationInfo(sbn.packageName, 0)
            packageManager.getApplicationLabel(info).toString()
        } catch (_: Exception) { sbn.packageName }

        if (messagingMessages.isNotEmpty()) {
            messagingMessages.forEachIndexed { index, (messageBody, sender, messageTimestamp) ->
                if (messageBody.isBlank() || isMessageCountSummary(messageBody)) return@forEachIndexed
                if (SECURITY_CODE_PATTERN.containsMatchIn("$title $messageBody")) return@forEachIndexed

                // MessagingStyle exposes the original message timestamp. Use it as
                // the stable identity so Android reposts do not create duplicates.
                // If an app omits that timestamp, fall back to this post + entry index.
                val effectiveTimestamp = messageTimestamp.takeIf { it > 0L } ?: sbn.postTime
                val identity = if (messageTimestamp > 0L) {
                    "${sbn.packageName}|${sbn.key}|${messageTimestamp}|${sender}|${messageBody}"
                } else {
                    "${sbn.packageName}|${sbn.key}|${sbn.postTime}|${index}|${sender}|${messageBody}"
                }
                val eventId = stableId(identity)
                if (!markEventSeen(code, eventId)) return@forEachIndexed
                val payload = hashMapOf<String, Any>(
                    "packageName" to sbn.packageName.take(180),
                    "appName" to appName.take(100),
                    "title" to title.take(180),
                    "body" to messageBody.take(MAX_NOTIFICATION_BODY_CHARS),
                    "postedAt" to effectiveTimestamp,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "read" to false,
                    "source" to "nmax_notification_listener"
                )
                // Local dedupe avoids reposting every message in a thread and piling
                // up doomed PERMISSION_DENIED writes against create-only rules.
                db.collection("pairingCodes").document(code)
                    .collection("notifications").document(eventId).set(payload)
                    .addOnFailureListener { error ->
                        val fsError = error as? FirebaseFirestoreException
                        if (fsError?.code != FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                            forgetEventSeen(code, eventId)
                        }
                    }
            }
            return
        }

        // Skip ongoing/progress notifications (music players, downloads, timers)
        // whose postTime changes continuously and would flood Firestore.
        if (sbn.isOngoing || (sbn.notification.flags and Notification.FLAG_ONGOING_EVENT) != 0) return

        // Keep the existing single-record fallback for non-MessagingStyle apps.
        val body = extractNotificationBody(sbn.notification)
        if (body.isBlank() || isMessageCountSummary(body)) return
        if (SECURITY_CODE_PATTERN.containsMatchIn("$title $body")) return

        val eventId = stableId("${sbn.packageName}|${sbn.key}|${sbn.postTime}|$title|$body")
        if (!markEventSeen(code, eventId)) return
        val payload = hashMapOf<String, Any>(
            "packageName" to sbn.packageName.take(180),
            "appName" to appName.take(100),
            "title" to title.take(180),
            "body" to body.take(MAX_NOTIFICATION_BODY_CHARS),
            "postedAt" to sbn.postTime,
            "createdAt" to FieldValue.serverTimestamp(),
            "read" to false,
            "source" to "nmax_notification_listener"
        )
        db.collection("pairingCodes").document(code)
            .collection("notifications").document(eventId).set(payload)
            .addOnFailureListener { error ->
                val fsError = error as? FirebaseFirestoreException
                if (fsError?.code != FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                    forgetEventSeen(code, eventId)
                }
            }
    }

    /**
     * Extract individual MessagingStyle entries instead of combining a conversation
     * into one body. Preserve each message timestamp and sender for stable IDs.
     */
    private fun extractMessagingMessages(notification: Notification): List<Triple<String, String, Long>> {
        val extras = notification.extras ?: return emptyList()
        return extras.getParcelableArray(Notification.EXTRA_MESSAGES)
            ?.mapNotNull { item ->
                val bundle = item as? android.os.Bundle ?: return@mapNotNull null
                val messageText = bundle.getCharSequence("text")
                    ?.toString()?.trim().orEmpty()
                if (messageText.isBlank()) return@mapNotNull null
                val sender = bundle.getCharSequence("sender")
                    ?.toString()?.trim().orEmpty()
                val timestamp = bundle.getLong("time", 0L)
                Triple(messageText, sender, timestamp)
            }
            // Duplicate copies of the same message can appear in a reposted bundle.
            ?.distinctBy { "${it.third}|${it.second}|${it.first}" }
            .orEmpty()
    }

    /**
     * Notification layouts differ by app and Android version. Collect all common
     * text-bearing extras, including MessagingStyle and InboxStyle, then deduplicate.
     */
    private fun extractNotificationBody(notification: Notification): String {
        val extras = notification.extras ?: return ""

        fun text(value: CharSequence?): String =
            value?.toString()?.trim().orEmpty()

        // Prefer actual MessagingStyle message entries. Do not append EXTRA_TEXT,
        // BIG_TEXT and summary fields to them: those often repeat the same content.
        val messages = extras.getParcelableArray(Notification.EXTRA_MESSAGES)
            ?.mapNotNull { item ->
                val bundle = item as? android.os.Bundle ?: return@mapNotNull null
                text(bundle.getCharSequence("text")).takeIf { it.isNotBlank() }
            }
            ?.distinct()
            .orEmpty()
        if (messages.isNotEmpty()) {
            return messages.joinToString("\n").take(MAX_NOTIFICATION_BODY_CHARS)
        }

        // InboxStyle contains separate message lines; use it as one source only.
        @Suppress("DEPRECATION")
        val inboxLines = extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)
            ?.map(::text)
            ?.filter { it.isNotBlank() }
            ?.distinct()
            .orEmpty()
        if (inboxLines.isNotEmpty()) {
            return inboxLines.joinToString("\n").take(MAX_NOTIFICATION_BODY_CHARS)
        }

        // Fall back through one preferred field at a time to avoid mixed duplicates.
        val bigText = text(extras.getCharSequence(Notification.EXTRA_BIG_TEXT))
        if (bigText.isNotBlank()) return bigText.take(MAX_NOTIFICATION_BODY_CHARS)

        val normalText = text(extras.getCharSequence(Notification.EXTRA_TEXT))
        if (normalText.isNotBlank()) return normalText.take(MAX_NOTIFICATION_BODY_CHARS)

        val templateBigText = text(extras.getCharSequence("android.bigText"))
        if (templateBigText.isNotBlank()) return templateBigText.take(MAX_NOTIFICATION_BODY_CHARS)

        val summary = text(extras.getCharSequence(Notification.EXTRA_SUMMARY_TEXT))
        if (summary.isNotBlank()) return summary.take(MAX_NOTIFICATION_BODY_CHARS)

        return text(extras.getCharSequence("android.title.big"))
            .take(MAX_NOTIFICATION_BODY_CHARS)
    }

    private fun isMessageCountSummary(value: String): Boolean {
        val normalized = value.trim()
            .replace(Regex("\\s+"), " ")
            .trimEnd('.', '!', '…')
        return MESSAGE_COUNT_SUMMARY_PATTERN.matches(normalized)
    }

    private fun currentPairingCode(): String? =
        NmaxPreferences.get(this).getString("paired_code", null)
            ?.takeIf { it.matches(Regex("^[0-9]{8}$")) }

    private fun publishInstalledApps(code: String) {
        val prefs = NmaxPreferences.get(this)
        // The app catalog is private usage metadata: never publish it without consent.
        if (!prefs.getBoolean("notification_reader_consent", false)) return
        if (auth.currentUser?.isAnonymous != true || currentPairingCode() != code) return
        val now = System.currentTimeMillis()
        if (now < prefs.getLong(catalogRetryAfterKey(code), 0L)) return
        if (now - prefs.getLong(catalogLastRefreshKey(code), 0L) <= CATALOG_REFRESH_INTERVAL_MS) return
        if (catalogRefreshInFlight) return
        catalogRefreshInFlight = true

        val launchIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        // Launcher activities normally declare MAIN + LAUNCHER, not DEFAULT.
        @Suppress("DEPRECATION")
        val launchables = packageManager.queryIntentActivities(launchIntent, 0)
        val apps = launchables.mapNotNull { resolve ->
            val info = resolve.activityInfo?.applicationInfo ?: return@mapNotNull null
            val pkg = info.packageName
            if (pkg == packageName || pkg.isBlank() || pkg.length > 180) return@mapNotNull null
            val name = try {
                packageManager.getApplicationLabel(info).toString().trim()
            } catch (_: Exception) { pkg }
            if (name.isBlank()) null else Triple(pkg, name.take(100), applicationIconPngBase64(info))
        }.distinctBy { it.first }
            .sortedBy { it.second.lowercase(java.util.Locale.ROOT) }
            .take(MAX_CATALOG_APPS)

        val catalog = db.collection("pairingCodes").document(code)
            .collection("notificationAppCatalog")

        // Read first, then reconcile in safe chunks. Firestore batches are limited to 500 writes.
        catalog.get()
            .addOnSuccessListener { existing ->
                if (!NmaxPreferences.get(this).getBoolean("notification_reader_consent", false) ||
                    currentPairingCode() != code || auth.currentUser?.isAnonymous != true) {
                    catalogRefreshInFlight = false
                    return@addOnSuccessListener
                }

                val existingById = existing.documents.associateBy { it.id }
                val installedPackages = apps.mapTo(mutableSetOf()) { it.first }
                val staleDocuments = existing.documents.filterNot { it.id in installedPackages }
                val writes = mutableListOf<(com.google.firebase.firestore.WriteBatch) -> Unit>()

                apps.forEach { (pkg, name, iconPng) ->
                    val current = existingById[pkg]
                    val unchanged = current != null &&
                        current.getString("appName") == name &&
                        current.getString("iconPng").orEmpty() == iconPng.orEmpty()
                    if (!unchanged) {
                        writes.add { batch ->
                            val data = hashMapOf<String, Any>(
                                "appName" to name,
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                            if (!iconPng.isNullOrBlank()) data["iconPng"] = iconPng
                            batch.set(catalog.document(pkg), data)
                        }
                    }
                }
                staleDocuments.forEach { stale ->
                    writes.add { batch -> batch.delete(stale.reference) }
                }

                if (writes.isEmpty()) {
                    recordCatalogSuccess(code)
                    catalogRefreshInFlight = false
                    return@addOnSuccessListener
                }

                fun commitChunk(start: Int) {
                    if (start >= writes.size) {
                        recordCatalogSuccess(code)
                        catalogRefreshInFlight = false
                        return
                    }
                    val end = minOf(start + CATALOG_BATCH_SIZE, writes.size)
                    val batch = db.batch()
                    for (index in start until end) writes[index](batch)
                    batch.commit()
                        .addOnSuccessListener { commitChunk(end) }
                        .addOnFailureListener {
                            recordCatalogFailure(code)
                            catalogRefreshInFlight = false
                        }
                }
                commitChunk(0)
            }
            .addOnFailureListener {
                recordCatalogFailure(code)
                catalogRefreshInFlight = false
            }
    }

    private fun applicationIconPngBase64(info: android.content.pm.ApplicationInfo): String? {
        return try {
            val size = 48
            val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            val drawable = packageManager.getApplicationIcon(info)
            drawable.setBounds(0, 0, size, size)
            drawable.draw(canvas)
            val output = ByteArrayOutputStream()
            val compressed = bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)
            bitmap.recycle()
            if (!compressed) return null
            Base64.encodeToString(output.toByteArray(), Base64.NO_WRAP)
                .takeIf { it.length in 1..24000 }
        } catch (_: Exception) {
            null
        }
    }

    private fun ensureSettingsListener() {
        val prefs = NmaxPreferences.get(this)
        if (!prefs.getBoolean("notification_reader_consent", false)) {
            releaseSettingsListener()
            return
        }
        val code = currentPairingCode()
        if (code == null || auth.currentUser?.isAnonymous != true) {
            releaseSettingsListener()
            return
        }
        if (settingsCode == code && settingsListener != null) return
        releaseSettingsListener()
        settingsCode = code
        settingsListener = db.collection("pairingCodes").document(code)
            .collection("notificationAppSettings")
            .addSnapshotListener { snapshot, error ->
                if (error != null || snapshot == null) {
                    settingsReady = false
                    return@addSnapshotListener
                }
                val allEnabled = snapshot.documents
                    .firstOrNull { it.id == ALL_APPS_SETTING_ID }
                    ?.getBoolean("enabled") == true
                val enabled = snapshot.documents
                    .filter { it.id != ALL_APPS_SETTING_ID && it.getBoolean("enabled") == true }
                    .mapNotNull { it.id }
                    .toSet()
                synchronized(enabledPackages) {
                    enabledPackages.clear()
                    enabledPackages.addAll(enabled)
                    allAppsEnabled = allEnabled
                }
                settingsReady = true
            }
    }

    private fun releaseSettingsListener() {
        settingsListener?.remove()
        settingsListener = null
        settingsCode = null
        settingsReady = false
        allAppsEnabled = false
        synchronized(enabledPackages) { enabledPackages.clear() }
    }

    override fun onDestroy() {
        releaseSettingsListener()
        super.onDestroy()
    }

    private fun markEventSeen(code: String, eventId: String): Boolean {
        synchronized(seenEventIds) {
            ensureSeenEventsLoaded(code)
            if (eventId in seenEventIds) return false
            seenEventIds.add(eventId)
            while (seenEventIds.size > MAX_SEEN_EVENT_IDS) {
                val oldest = seenEventIds.iterator().next()
                seenEventIds.remove(oldest)
            }
            persistSeenEvents(code)
            return true
        }
    }

    private fun forgetEventSeen(code: String, eventId: String) {
        synchronized(seenEventIds) {
            if (seenEventIdsLoadedCode != code) return
            if (seenEventIds.remove(eventId)) {
                persistSeenEvents(code)
            }
        }
    }

    private fun ensureSeenEventsLoaded(code: String) {
        if (seenEventIdsLoadedCode == code) return
        seenEventIds.clear()
        seenEventIdsLoadedCode = code
        val raw = NmaxPreferences.get(this).getString(seenEventsKey(code), "").orEmpty()
        if (raw.isNotBlank()) {
            raw.split(",").filter { it.isNotBlank() }.takeLast(MAX_SEEN_EVENT_IDS)
                .forEach { seenEventIds.add(it) }
        }
    }

    private fun persistSeenEvents(code: String) {
        NmaxPreferences.get(this).edit()
            .putString(seenEventsKey(code), seenEventIds.joinToString(","))
            .apply()
    }

    private fun recordCatalogSuccess(code: String) {
        NmaxPreferences.get(this).edit()
            .putLong(catalogLastRefreshKey(code), System.currentTimeMillis())
            .remove(catalogRetryAfterKey(code))
            .remove(catalogRetryCountKey(code))
            .apply()
    }

    private fun recordCatalogFailure(code: String) {
        val prefs = NmaxPreferences.get(this)
        val attempts = (prefs.getInt(catalogRetryCountKey(code), 0) + 1).coerceAtMost(8)
        val backoffMs = (CATALOG_FAILURE_BACKOFF_BASE_MS * (1L shl (attempts - 1)))
            .coerceAtMost(CATALOG_REFRESH_INTERVAL_MS)
        prefs.edit()
            .putInt(catalogRetryCountKey(code), attempts)
            .putLong(catalogRetryAfterKey(code), System.currentTimeMillis() + backoffMs)
            .apply()
    }

    private fun seenEventsKey(code: String) = "notif_seen_ids_$code"
    private fun catalogLastRefreshKey(code: String) = "notif_catalog_last_refresh_$code"
    private fun catalogRetryAfterKey(code: String) = "notif_catalog_retry_after_$code"
    private fun catalogRetryCountKey(code: String) = "notif_catalog_retry_count_$code"

    private fun stableId(value: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(value.toByteArray())
        return digest.take(16).joinToString("") { "%02x".format(it) }
    }

    companion object {
        private const val ALL_APPS_SETTING_ID = "_all_apps"
        private const val MAX_CATALOG_APPS = 300
        private const val CATALOG_BATCH_SIZE = 100
        private const val MAX_SEEN_EVENT_IDS = 400
        private const val MAX_NOTIFICATION_BODY_CHARS = 6000
        private const val CATALOG_REFRESH_INTERVAL_MS = 6 * 60 * 60 * 1000L
        private const val CATALOG_FAILURE_BACKOFF_BASE_MS = 5 * 60 * 1000L
        private val MESSAGE_COUNT_SUMMARY_PATTERN = Regex(
            "(?i)^\\d+\\s+(?:pesan\\s+baru|new\\s+messages?)$"
        )
        // Best-effort only: never forward messages that explicitly identify a code.
        private val SECURITY_CODE_PATTERN = Regex(
            "(?i)(otp|one[ -]?time password|verification code|security code|kode verifikasi|kode otp|passcode|2fa|authenticator|\\b(?:code|kode)\\b.{0,32}\\b\\d{4,8}\\b|\\b\\d{4,8}\\b.{0,32}\\b(?:code|kode)\\b)"
        )
    }
}
