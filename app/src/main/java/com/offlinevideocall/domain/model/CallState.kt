package com.offlinevideocall.domain.model

/**
 * Lifecycle of a single call, independent of the underlying Wi-Fi connection.
 */
sealed interface CallState {
    data object Idle : CallState

    /** A locally-initiated call awaiting the remote's accept/reject. */
    data class Outgoing(val remoteName: String) : CallState

    /** A remotely-initiated call awaiting the local user's accept/reject. */
    data class Incoming(val remoteName: String) : CallState

    /** Media is negotiated and flowing. */
    data class Active(val remoteName: String) : CallState

    data object Ended : CallState
    data class Rejected(val remoteName: String) : CallState
    data class Failed(val reason: String) : CallState
}
