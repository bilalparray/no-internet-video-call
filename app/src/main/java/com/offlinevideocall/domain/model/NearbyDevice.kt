package com.offlinevideocall.domain.model

import android.os.Parcelable
import kotlinx.parcelize.Parcelize

/**
 * A device discovered via Wi-Fi Direct.
 *
 * @param name human-readable device name advertised over Wi-Fi Direct.
 * @param address the device's Wi-Fi P2P MAC address (used as a stable identifier).
 * @param status current availability of the peer.
 * @param signalLevel optional signal strength (0..100). Null when not reported by the platform.
 * @param isGroupOwner whether this peer is currently a group owner.
 */
@Parcelize
data class NearbyDevice(
    val name: String,
    val address: String,
    val status: DeviceStatus,
    val signalLevel: Int? = null,
    val isGroupOwner: Boolean = false,
) : Parcelable

enum class DeviceStatus {
    AVAILABLE,
    INVITED,
    CONNECTED,
    FAILED,
    UNAVAILABLE;

    companion object {
        /** Maps the integer status from [android.net.wifi.p2p.WifiP2pDevice] to our enum. */
        fun fromWifiP2pStatus(status: Int): DeviceStatus = when (status) {
            0 -> CONNECTED      // WifiP2pDevice.CONNECTED
            1 -> INVITED        // WifiP2pDevice.INVITED
            2 -> FAILED         // WifiP2pDevice.FAILED
            3 -> AVAILABLE      // WifiP2pDevice.AVAILABLE
            4 -> UNAVAILABLE    // WifiP2pDevice.UNAVAILABLE
            else -> UNAVAILABLE
        }
    }
}
