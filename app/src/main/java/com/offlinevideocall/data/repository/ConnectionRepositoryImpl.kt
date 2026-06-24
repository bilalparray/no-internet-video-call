package com.offlinevideocall.data.repository

import com.offlinevideocall.data.wifidirect.WiFiDirectManager
import com.offlinevideocall.domain.model.ConnectionState
import com.offlinevideocall.domain.model.NearbyDevice
import com.offlinevideocall.domain.repository.ConnectionRepository
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Thin adapter that exposes [WiFiDirectManager] through the domain-level [ConnectionRepository]
 * contract, keeping Android Wi-Fi Direct types out of the domain/presentation layers.
 */
@Singleton
class ConnectionRepositoryImpl @Inject constructor(
    private val wifiDirectManager: WiFiDirectManager,
) : ConnectionRepository {

    override val connectionState: StateFlow<ConnectionState> = wifiDirectManager.connectionState
    override val discoveredDevices: StateFlow<List<NearbyDevice>> = wifiDirectManager.devices

    override fun startDiscovery() = wifiDirectManager.startDiscovery()
    override fun stopDiscovery() = wifiDirectManager.stopDiscovery()
    override fun connect(device: NearbyDevice) = wifiDirectManager.connect(device)
    override fun disconnect() = wifiDirectManager.disconnect()
    override fun register() = wifiDirectManager.register()
    override fun unregister() = wifiDirectManager.unregister()
}
