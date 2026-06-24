package com.offlinevideocall.domain.model

/**
 * Snapshot of live, user-visible call information shown on the call screen overlay.
 *
 * @param durationMs elapsed call time in milliseconds.
 * @param quality current connection quality bucket.
 * @param videoResolution e.g. "1280x720".
 * @param fps current frames-per-second of the received video.
 * @param isEncrypted whether the media + signaling are end-to-end encrypted.
 * @param fingerprint short human-comparable session fingerprint for verification.
 */
data class CallInfo(
    val durationMs: Long = 0L,
    val quality: ConnectionQuality = ConnectionQuality.UNKNOWN,
    val videoResolution: String = "—",
    val fps: Int = 0,
    val isEncrypted: Boolean = false,
    val fingerprint: String = "",
)

/**
 * Toggleable call controls state, surfaced to the UI so buttons reflect reality.
 */
data class CallControlsState(
    val isMicMuted: Boolean = false,
    val isCameraEnabled: Boolean = true,
    val isFrontCamera: Boolean = true,
    val isSpeakerOn: Boolean = true,
    val isBluetoothActive: Boolean = false,
)
