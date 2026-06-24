package com.offlinevideocall.data.wifidirect

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.wifi.p2p.WifiP2pConfig
import android.net.wifi.p2p.WifiP2pDevice
import android.net.wifi.p2p.WifiP2pManager
import android.util.Log
import androidx.core.content.ContextCompat
import com.offlinevideocall.domain.model.ConnectionState
import com.offlinevideocall.domain.model.DeviceStatus
import com.offlinevideocall.domain.model.NearbyDevice
import com.offlinevideocall.util.Constants
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Wraps [WifiP2pManager] to provide a coroutine/StateFlow-friendly Wi-Fi Direct API:
 * discovery with auto-refresh, connection, disconnection and lifecycle-aware broadcast handling.
 */
@Singleton
class WiFiDirectManager @Inject constructor(
    @ApplicationContext private val context: Context,
) {

    private val manager: WifiP2pManager? =
        context.getSystemService(Context.WIFI_P2P_SERVICE) as? WifiP2pManager
    private var channel: WifiP2pManager.Channel? = null
    private var receiver: BroadcastReceiver? = null
    private var scope: CoroutineScope? = null
    private var autoRefreshJob: Job? = null

    private val _connectionState = MutableStateFlow<ConnectionState>(ConnectionState.Idle)
    val connectionState: StateFlow<ConnectionState> = _connectionState.asStateFlow()

    private val _devices = MutableStateFlow<List<NearbyDevice>>(emptyList())
    val devices: StateFlow<List<NearbyDevice>> = _devices.asStateFlow()

    private var pendingConnectDevice: NearbyDevice? = null

    private val intentFilter = IntentFilter().apply {
        addAction(WifiP2pManager.WIFI_P2P_STATE_CHANGED_ACTION)
        addAction(WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION)
        addAction(WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION)
        addAction(WifiP2pManager.WIFI_P2P_THIS_DEVICE_CHANGED_ACTION)
    }

    fun register() {
        if (manager == null) {
            _connectionState.value = ConnectionState.ConnectionFailed("Wi-Fi Direct unsupported")
            return
        }
        if (receiver != null) return // already registered
        channel = manager.initialize(context, context.mainLooper, null)
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        receiver = WiFiDirectBroadcastReceiver(
            manager = manager,
            channel = channel!!,
            onPeersAvailable = ::onPeersAvailable,
            onConnectionChanged = ::onConnectionInfoAvailable,
            onStateChanged = { enabled ->
                if (!enabled) _connectionState.value =
                    ConnectionState.ConnectionFailed("Wi-Fi is turned off")
            },
        )
        ContextCompat.registerReceiver(
            context,
            receiver,
            intentFilter,
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
    }

    fun unregister() {
        autoRefreshJob?.cancel()
        runCatching { receiver?.let { context.unregisterReceiver(it) } }
        receiver = null
        scope?.let { it.coroutineContext[Job]?.cancel() }
        scope = null
    }

    @SuppressLint("MissingPermission")
    fun startDiscovery() {
        val mgr = manager ?: return
        val ch = channel ?: return
        _connectionState.value = ConnectionState.Searching
        mgr.discoverPeers(ch, object : WifiP2pManager.ActionListener {
            override fun onSuccess() {
                Log.d(TAG, "discoverPeers started")
            }

            override fun onFailure(reason: Int) {
                Log.w(TAG, "discoverPeers failed: ${reasonToString(reason)}")
                _connectionState.value =
                    ConnectionState.ConnectionFailed("Discovery failed: ${reasonToString(reason)}")
            }
        })
        startAutoRefresh()
    }

    private fun startAutoRefresh() {
        autoRefreshJob?.cancel()
        autoRefreshJob = scope?.launch {
            while (true) {
                delay(Constants.DISCOVERY_REFRESH_INTERVAL_MS)
                refreshPeers()
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun refreshPeers() {
        val mgr = manager ?: return
        val ch = channel ?: return
        mgr.discoverPeers(ch, null)
    }

    @SuppressLint("MissingPermission")
    fun stopDiscovery() {
        autoRefreshJob?.cancel()
        val mgr = manager ?: return
        val ch = channel ?: return
        mgr.stopPeerDiscovery(ch, null)
    }

    @SuppressLint("MissingPermission")
    fun connect(device: NearbyDevice) {
        val mgr = manager ?: return
        val ch = channel ?: return
        pendingConnectDevice = device
        _connectionState.value = ConnectionState.Connecting(device)

        val config = WifiP2pConfig().apply {
            deviceAddress = device.address
            // Reduce group-owner negotiation time for faster connection.
            groupOwnerIntent = 7
        }
        mgr.connect(ch, config, object : WifiP2pManager.ActionListener {
            override fun onSuccess() {
                Log.d(TAG, "connect() invitation sent to ${device.name}")
            }

            override fun onFailure(reason: Int) {
                _connectionState.value =
                    ConnectionState.ConnectionFailed("Connect failed: ${reasonToString(reason)}")
            }
        })

        // Timeout watchdog: if no connection forms, surface a failure.
        scope?.launch {
            delay(Constants.CONNECTION_TIMEOUT_MS)
            if (_connectionState.value is ConnectionState.Connecting) {
                _connectionState.value = ConnectionState.ConnectionFailed("Connection timed out")
            }
        }
    }

    fun disconnect() {
        val mgr = manager ?: return
        val ch = channel ?: return
        mgr.removeGroup(ch, object : WifiP2pManager.ActionListener {
            override fun onSuccess() {
                _connectionState.value = ConnectionState.Disconnected
            }

            override fun onFailure(reason: Int) {
                Log.w(TAG, "removeGroup failed: ${reasonToString(reason)}")
                _connectionState.value = ConnectionState.Disconnected
            }
        })
        pendingConnectDevice = null
    }

    private fun onPeersAvailable(devices: List<WifiP2pDevice>) {
        val mapped = devices.map { d ->
            NearbyDevice(
                name = d.deviceName.ifBlank { "Unknown device" },
                address = d.deviceAddress,
                status = DeviceStatus.fromWifiP2pStatus(d.status),
                signalLevel = null, // not exposed by the Wi-Fi Direct API
                isGroupOwner = d.isGroupOwner,
            )
        }
        _devices.value = mapped
        // Only downgrade to DeviceFound when we are still searching (not connecting/connected).
        if (_connectionState.value is ConnectionState.Searching ||
            _connectionState.value is ConnectionState.DeviceFound
        ) {
            _connectionState.value = ConnectionState.DeviceFound(mapped)
        }
    }

    private fun onConnectionInfoAvailable(info: android.net.wifi.p2p.WifiP2pInfo) {
        if (info.groupFormed) {
            val ownerAddress = info.groupOwnerAddress?.hostAddress.orEmpty()
            _connectionState.value = ConnectionState.Connected(
                device = pendingConnectDevice,
                isGroupOwner = info.isGroupOwner,
                groupOwnerAddress = ownerAddress,
            )
        } else if (_connectionState.value is ConnectionState.Connected) {
            _connectionState.value = ConnectionState.Disconnected
        }
    }

    private fun reasonToString(reason: Int): String = when (reason) {
        WifiP2pManager.P2P_UNSUPPORTED -> "P2P unsupported on this device"
        WifiP2pManager.ERROR -> "Internal error"
        WifiP2pManager.BUSY -> "Framework busy, try again"
        else -> "Unknown ($reason)"
    }

    companion object {
        private const val TAG = "WiFiDirectManager"
    }
}
