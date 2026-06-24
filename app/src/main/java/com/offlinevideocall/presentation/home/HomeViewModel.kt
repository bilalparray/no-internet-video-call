package com.offlinevideocall.presentation.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.offlinevideocall.domain.model.ConnectionState
import com.offlinevideocall.domain.model.NearbyDevice
import com.offlinevideocall.domain.usecase.ConnectToDeviceUseCase
import com.offlinevideocall.domain.usecase.DisconnectUseCase
import com.offlinevideocall.domain.usecase.ObserveConnectionUseCase
import com.offlinevideocall.domain.usecase.StartDiscoveryUseCase
import com.offlinevideocall.domain.usecase.StopDiscoveryUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val startDiscovery: StartDiscoveryUseCase,
    private val stopDiscovery: StopDiscoveryUseCase,
    private val connectToDevice: ConnectToDeviceUseCase,
    private val disconnectUseCase: DisconnectUseCase,
    observeConnection: ObserveConnectionUseCase,
) : ViewModel() {

    val connectionState: StateFlow<ConnectionState> = observeConnection.connectionState
    val devices: StateFlow<List<NearbyDevice>> = observeConnection.devices
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun refresh() = startDiscovery()
    fun start() = startDiscovery()
    fun stop() = stopDiscovery()
    fun connect(device: NearbyDevice) = connectToDevice(device)
    fun disconnect() = disconnectUseCase()
}
