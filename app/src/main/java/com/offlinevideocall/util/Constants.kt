package com.offlinevideocall.util

/**
 * Central place for app-wide constants. Keeping them here avoids magic numbers/strings
 * scattered across managers and makes tuning (timeouts, ports, video config) trivial.
 */
object Constants {

    // ---- Signaling (local TCP socket) ----
    /** Fixed TCP port the group owner listens on for encrypted signaling. */
    const val SIGNALING_PORT = 8888

    /** How long to wait for a socket connection before giving up (ms). */
    const val SOCKET_CONNECT_TIMEOUT_MS = 10_000

    /** Total window the client keeps retrying to reach the group owner's server socket (ms). */
    const val SIGNALING_CONNECT_RETRY_WINDOW_MS = 20_000L

    /** Interval between signaling heartbeats used to detect a dropped peer (ms). */
    const val HEARTBEAT_INTERVAL_MS = 3_000L

    /** If no heartbeat/message is seen within this window the peer is considered lost (ms). */
    const val CONNECTION_LOST_TIMEOUT_MS = 9_000L

    // ---- Wi-Fi Direct discovery ----
    /** Auto-refresh interval for peer discovery (ms). */
    const val DISCOVERY_REFRESH_INTERVAL_MS = 10_000L

    /** Connection attempt timeout for Wi-Fi Direct group formation (ms). */
    const val CONNECTION_TIMEOUT_MS = 30_000L

    /** Number of automatic reconnect attempts after an unexpected drop. */
    const val MAX_RECONNECT_ATTEMPTS = 3

    // ---- Call ----
    /** Time an outgoing/incoming call rings before auto-timeout (ms). */
    const val CALL_RING_TIMEOUT_MS = 45_000L

    // ---- WebRTC video configuration ----
    const val VIDEO_WIDTH = 1280
    const val VIDEO_HEIGHT = 720
    const val VIDEO_FPS = 30
    /**
     * Maximum target bitrate for adaptive video (bps). Higher ceiling = crisper picture on the
     * strong, close-range Wi-Fi Direct link.
     */
    const val VIDEO_MAX_BITRATE_BPS = 3_500_000
    /**
     * Floor the encoder may drop to when the link degrades (e.g. devices move apart). A low floor
     * lets the call keep flowing smoothly at reduced quality instead of freezing/disconnecting.
     */
    const val VIDEO_MIN_BITRATE_BPS = 120_000
    /** Bitrate the encoder starts at before bandwidth estimation ramps it up (bps). */
    const val VIDEO_START_BITRATE_BPS = 1_500_000

    const val VIDEO_TRACK_ID = "ARDAMSv0"
    const val AUDIO_TRACK_ID = "ARDAMSa0"
    const val LOCAL_MEDIA_STREAM_ID = "ARDAMS"

    // ---- Notifications / foreground service ----
    const val CALL_NOTIFICATION_CHANNEL_ID = "offline_video_call_channel"
    const val CALL_NOTIFICATION_ID = 1001

    // ---- Encryption ----
    const val EC_CURVE = "secp256r1" // NIST P-256
    const val KEY_AGREEMENT_ALGORITHM = "ECDH"
    const val SIGNATURE_ALGORITHM = "SHA256withECDSA"
    const val AES_ALGORITHM = "AES"
    const val AES_TRANSFORMATION = "AES/GCM/NoPadding"
    const val GCM_TAG_LENGTH_BITS = 128
    const val GCM_IV_LENGTH_BYTES = 12
    const val AES_KEY_LENGTH_BITS = 256
    /** HKDF salt/info labels for deriving session keys from the ECDH shared secret. */
    const val HKDF_INFO = "OfflineVideoCall-v1-session-key"

    // ---- Intent / argument keys ----
    const val EXTRA_IS_INCOMING = "extra_is_incoming"
    const val EXTRA_REMOTE_DEVICE_NAME = "extra_remote_device_name"
    const val EXTRA_REMOTE_DEVICE_ADDRESS = "extra_remote_device_address"

    // ---- Legal URLs ----
    const val TERMS_AND_CONDITIONS_URL = "https://qayham.com/products/terms"
    const val PRIVACY_POLICY_URL = "https://qayham.com/products/privacy"
}