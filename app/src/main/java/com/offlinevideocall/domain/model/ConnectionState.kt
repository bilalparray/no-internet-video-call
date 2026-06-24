package com.offlinevideocall.domain.model

/**
 * High-level Wi-Fi Direct connection lifecycle as required by the spec.
 */
sealed interface ConnectionState {
    data object Idle : ConnectionState
    data object Searching : ConnectionState
    data class DeviceFound(val devices: List<NearbyDevice>) : ConnectionState
    data class Connecting(val device: NearbyDevice) : ConnectionState

    /**
     * @param isGroupOwner determines whether this device hosts the signaling server.
     * @param groupOwnerAddress the IP address of the group owner (signaling host).
     */
    data class Connected(
        val device: NearbyDevice?,
        val isGroupOwner: Boolean,
        val groupOwnerAddress: String,
    ) : ConnectionState

    data object Disconnected : ConnectionState
    data class ConnectionFailed(val reason: String) : ConnectionState
}
