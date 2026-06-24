package com.offlinevideocall.domain.model

/**
 * Connection quality bucket derived from WebRTC stats (RTT, packet loss, bitrate).
 */
enum class ConnectionQuality {
    EXCELLENT,
    GOOD,
    FAIR,
    POOR,
    UNKNOWN;

    companion object {
        /**
         * Derives a quality bucket from round-trip time (ms) and fractional packet loss (0..1).
         */
        fun from(rttMs: Double, packetLoss: Double): ConnectionQuality = when {
            rttMs <= 0.0 -> UNKNOWN
            rttMs < 150 && packetLoss < 0.02 -> EXCELLENT
            rttMs < 300 && packetLoss < 0.05 -> GOOD
            rttMs < 500 && packetLoss < 0.10 -> FAIR
            else -> POOR
        }
    }
}
