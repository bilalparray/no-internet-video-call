package com.offlinevideocall.domain.usecase

import com.offlinevideocall.domain.model.ConnectionState
import com.offlinevideocall.domain.model.NearbyDevice
import com.offlinevideocall.domain.repository.ConnectionRepository
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject

/** Starts (or restarts) Wi-Fi Direct peer discovery. */
class StartDiscoveryUseCase @Inject constructor(
    private val repository: ConnectionRepository,
) {
    operator fun invoke() = repository.startDiscovery()
}

/** Stops Wi-Fi Direct peer discovery. */
class StopDiscoveryUseCase @Inject constructor(
    private val repository: ConnectionRepository,
) {
    operator fun invoke() = repository.stopDiscovery()
}

/** Connects to a chosen nearby device. */
class ConnectToDeviceUseCase @Inject constructor(
    private val repository: ConnectionRepository,
) {
    operator fun invoke(device: NearbyDevice) = repository.connect(device)
}

/** Disconnects the current Wi-Fi Direct group. */
class DisconnectUseCase @Inject constructor(
    private val repository: ConnectionRepository,
) {
    operator fun invoke() = repository.disconnect()
}

/** Streams of discovery + connection state for the presentation layer. */
class ObserveConnectionUseCase @Inject constructor(
    private val repository: ConnectionRepository,
) {
    val connectionState: StateFlow<ConnectionState> get() = repository.connectionState
    val devices: StateFlow<List<NearbyDevice>> get() = repository.discoveredDevices
}
