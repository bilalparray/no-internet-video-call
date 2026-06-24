package com.offlinevideocall.domain.repository

import com.offlinevideocall.domain.model.ConnectionState
import com.offlinevideocall.domain.model.NearbyDevice
import kotlinx.coroutines.flow.StateFlow

/**
 * Abstraction over Wi-Fi Direct discovery and connection, keeping the domain/presentation
 * layers free of Android framework types.
 */
interface ConnectionRepository {

    /** Observable Wi-Fi Direct connection lifecycle. */
    val connectionState: StateFlow<ConnectionState>

    /** Latest list of discovered peers. */
    val discoveredDevices: StateFlow<List<NearbyDevice>>

    /** Begin (or restart) peer discovery. Idempotent. */
    fun startDiscovery()

    /** Stop peer discovery to save battery. */
    fun stopDiscovery()

    /** Initiate a Wi-Fi Direct connection to [device]. */
    fun connect(device: NearbyDevice)

    /** Tear down the current Wi-Fi Direct group. */
    fun disconnect()

    /** Register the broadcast receiver / start listening for system Wi-Fi Direct events. */
    fun register()

    /** Unregister and release resources. */
    fun unregister()
}
