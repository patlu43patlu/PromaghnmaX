package com.promagh.parent.livekit
import livekit.org.webrtc.RTCStatsReport

/** Read-only video RTP, codec, encoder/decoder and active ICE-path statistics. */
internal data class RtcVideoStatsSnapshot(
    val fps: Double?,
    val bytes: Long?,
    val packetsLost: Long?,
    val packetsReceived: Long?,
    val jitterMs: Double?,
    val rttMs: Double?,
    val framesEncoded: Long?,
    val framesDecoded: Long?,
    val framesDropped: Long?,
    val frameWidth: Int?,
    val frameHeight: Int?,
    val totalEncodeTimeSeconds: Double?,
    val totalDecodeTimeSeconds: Double?,
    val qpSum: Long?,
    val nackCount: Long?,
    val pliCount: Long?,
    val firCount: Long?,
    val freezeCount: Long?,
    val totalFreezesDurationSeconds: Double?,
    val jitterBufferDelaySeconds: Double?,
    val jitterBufferEmittedCount: Long?,
    val totalPacketSendDelaySeconds: Double?,
    val retransmittedPackets: Long?,
    val retransmittedBytes: Long?,
    val targetBitrateBps: Long?,
    val codecMimeType: String?,
    val encoderImplementation: String?,
    val decoderImplementation: String?,
    val powerEfficientCodec: String?,
    val qualityLimitationReason: String?,
    val localProtocol: String?,
    val remoteProtocol: String?,
    val localCandidateType: String?,
    val remoteCandidateType: String?,
    val relayProtocol: String?,
    val candidatePairState: String?,
    val availableOutgoingBitrateBps: Long?,
    val availableIncomingBitrateBps: Long?,
) {
    fun bitrateBpsSince(previousBytes: Long?, elapsedMs: Long): Long? {
        val current = bytes ?: return null
        val previous = previousBytes ?: return null
        if (current < previous || elapsedMs <= 0L) return null
        return ((current - previous) * 8_000L / elapsedMs).coerceAtLeast(0L)
    }

    companion object {
        fun from(report: RTCStatsReport?, direction: String): RtcVideoStatsSnapshot? {
            report ?: return null
            val rtpStats = report.statsMap.values.filter { stat ->
                stat.type == "${direction}-rtp" &&
                    (stat.members["kind"]?.toString()?.equals("video", true) != false) &&
                    (stat.members["mediaType"]?.toString()?.equals("video", true) != false)
            }
            if (rtpStats.isEmpty()) return null
            fun sumLong(key: String): Long? =
                rtpStats.mapNotNull { (it.members[key] as? Number)?.toLong() }
                    .takeIf { it.isNotEmpty() }?.sum()
            fun sumDouble(key: String): Double? =
                rtpStats.mapNotNull { (it.members[key] as? Number)?.toDouble() }
                    .takeIf { it.isNotEmpty() }?.sum()
            fun maxDouble(key: String): Double? =
                rtpStats.mapNotNull { (it.members[key] as? Number)?.toDouble() }.maxOrNull()
            fun maxInt(key: String): Int? =
                rtpStats.mapNotNull { (it.members[key] as? Number)?.toInt() }.maxOrNull()
            fun firstString(key: String): String? =
                rtpStats.mapNotNull { it.members[key]?.toString()?.takeIf(String::isNotBlank) }.firstOrNull()

            val codecId = firstString("codecId")
            val codec = codecId?.let { report.statsMap[it] }
            val selectedPairId = report.statsMap.values
                .filter { it.type == "transport" }
                .firstNotNullOfOrNull { it.members["selectedCandidatePairId"]?.toString()?.takeIf(String::isNotBlank) }
            val candidate = selectedPairId?.let { report.statsMap[it] }
                ?: report.statsMap.values.filter { it.type == "candidate-pair" }
                    .firstOrNull { it.members["state"]?.toString() == "succeeded" && it.members["nominated"] == true }
                ?: report.statsMap.values.filter { it.type == "candidate-pair" }
                    .firstOrNull { it.members["state"]?.toString() == "succeeded" }
            fun candidateMember(pairKey: String, member: String): String? {
                val candidateId = candidate?.members?.get(pairKey)?.toString() ?: return null
                return report.statsMap[candidateId]?.members?.get(member)?.toString()
                    ?.takeIf { it.isNotBlank() }
            }
            val limitation = rtpStats.mapNotNull { it.members["qualityLimitationReason"]?.toString() }
                .firstOrNull { it.isNotBlank() && it != "none" }

            return RtcVideoStatsSnapshot(
                fps = maxDouble("framesPerSecond"),
                bytes = sumLong(if (direction == "outbound") "bytesSent" else "bytesReceived"),
                packetsLost = sumLong("packetsLost")?.coerceAtLeast(0L),
                packetsReceived = sumLong(if (direction == "outbound") "packetsSent" else "packetsReceived"),
                jitterMs = maxDouble("jitter")?.times(1_000.0),
                rttMs = (candidate?.members?.get("currentRoundTripTime") as? Number)?.toDouble()?.times(1_000.0),
                framesEncoded = sumLong("framesEncoded"),
                framesDecoded = sumLong("framesDecoded"),
                framesDropped = sumLong("framesDropped"),
                frameWidth = maxInt("frameWidth"),
                frameHeight = maxInt("frameHeight"),
                totalEncodeTimeSeconds = sumDouble("totalEncodeTime"),
                totalDecodeTimeSeconds = sumDouble("totalDecodeTime"),
                qpSum = sumLong("qpSum"),
                nackCount = sumLong("nackCount"),
                pliCount = sumLong("pliCount"),
                firCount = sumLong("firCount"),
                freezeCount = sumLong("freezeCount"),
                totalFreezesDurationSeconds = sumDouble("totalFreezesDuration"),
                jitterBufferDelaySeconds = sumDouble("jitterBufferDelay"),
                jitterBufferEmittedCount = sumLong("jitterBufferEmittedCount"),
                totalPacketSendDelaySeconds = sumDouble("totalPacketSendDelay"),
                retransmittedPackets = sumLong("retransmittedPacketsSent"),
                retransmittedBytes = sumLong("retransmittedBytesSent"),
                targetBitrateBps = maxDouble("targetBitrate")?.toLong(),
                codecMimeType = codec?.members?.get("mimeType")?.toString(),
                encoderImplementation = firstString("encoderImplementation"),
                decoderImplementation = firstString("decoderImplementation"),
                powerEfficientCodec = firstString("powerEfficientEncoder") ?: firstString("powerEfficientDecoder"),
                qualityLimitationReason = limitation,
                localProtocol = candidateMember("localCandidateId", "protocol")?.uppercase(),
                remoteProtocol = candidateMember("remoteCandidateId", "protocol")?.uppercase(),
                localCandidateType = candidateMember("localCandidateId", "candidateType"),
                remoteCandidateType = candidateMember("remoteCandidateId", "candidateType"),
                relayProtocol = candidateMember("localCandidateId", "relayProtocol")?.uppercase(),
                candidatePairState = candidate?.members?.get("state")?.toString(),
                availableOutgoingBitrateBps = (candidate?.members?.get("availableOutgoingBitrate") as? Number)?.toLong(),
                availableIncomingBitrateBps = (candidate?.members?.get("availableIncomingBitrate") as? Number)?.toLong(),
            )
        }
    }
}

internal fun formatVideoBitrate(bps: Long?): String = when {
    bps == null -> "belum tersedia"
    bps >= 1_000_000L -> "${"%.1f".format(java.util.Locale.US, bps / 1_000_000.0)} Mbps"
    else -> "${(bps / 1_000L).coerceAtLeast(0L)} kbps"
}

internal fun formatVideoMetric(value: Double?, suffix: String): String =
    value?.takeIf { it.isFinite() }?.let { "${"%.1f".format(java.util.Locale.US, it)}$suffix" } ?: "belum tersedia"
