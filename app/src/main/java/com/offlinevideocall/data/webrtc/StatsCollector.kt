package com.offlinevideocall.data.webrtc

import com.offlinevideocall.domain.model.ConnectionQuality
import org.webrtc.PeerConnection

/**
 * Periodically polls [PeerConnection.getStats] and reduces the report into the few values the
 * UI cares about: connection quality (RTT + loss), received resolution and FPS.
 */
class StatsCollector {

    data class Snapshot(
        val quality: ConnectionQuality,
        val resolution: String,
        val fps: Int,
    )

    private var lastPacketsLost = 0L
    private var lastPacketsReceived = 0L

    fun collect(peerConnection: PeerConnection?, onResult: (Snapshot) -> Unit) {
        peerConnection ?: return
        peerConnection.getStats { report ->
            var rttMs = 0.0
            var fractionLost = 0.0
            var width = 0
            var height = 0
            var fps = 0

            report.statsMap.values.forEach { stats ->
                when (stats.type) {
                    "candidate-pair" -> {
                        val nominated = stats.members["nominated"] as? Boolean ?: false
                        val state = stats.members["state"] as? String
                        if (nominated || state == "succeeded") {
                            (stats.members["currentRoundTripTime"] as? Number)?.let {
                                rttMs = it.toDouble() * 1000.0
                            }
                        }
                    }

                    "inbound-rtp" -> {
                        val kind = stats.members["kind"] as? String
                        if (kind == "video") {
                            (stats.members["frameWidth"] as? Number)?.let { width = it.toInt() }
                            (stats.members["frameHeight"] as? Number)?.let { height = it.toInt() }
                            (stats.members["framesPerSecond"] as? Number)?.let { fps = it.toInt() }

                            val packetsLost = (stats.members["packetsLost"] as? Number)?.toLong() ?: 0L
                            val packetsReceived =
                                (stats.members["packetsReceived"] as? Number)?.toLong() ?: 0L
                            val deltaLost = (packetsLost - lastPacketsLost).coerceAtLeast(0)
                            val deltaReceived =
                                (packetsReceived - lastPacketsReceived).coerceAtLeast(0)
                            fractionLost = if (deltaReceived + deltaLost > 0) {
                                deltaLost.toDouble() / (deltaReceived + deltaLost)
                            } else 0.0
                            lastPacketsLost = packetsLost
                            lastPacketsReceived = packetsReceived
                        }
                    }
                }
            }

            val resolution = if (width > 0 && height > 0) "${width}x$height" else "—"
            onResult(
                Snapshot(
                    quality = ConnectionQuality.from(rttMs, fractionLost),
                    resolution = resolution,
                    fps = fps,
                ),
            )
        }
    }
}
