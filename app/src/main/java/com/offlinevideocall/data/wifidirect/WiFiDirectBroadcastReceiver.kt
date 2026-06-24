package com.offlinevideocall.data.wifidirect

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.wifi.p2p.WifiP2pDevice
import android.net.wifi.p2p.WifiP2pInfo
import android.net.wifi.p2p.WifiP2pManager
import android.os.Build

/**
 * Listens to system Wi-Fi Direct broadcasts and forwards the parsed results to
 * [WiFiDirectManager] via callbacks. Kept separate so the manager stays free of
 * BroadcastReceiver plumbing.
 */
class WiFiDirectBroadcastReceiver(
    private val manager: WifiP2pManager,
    private val channel: WifiP2pManager.Channel,
    private val onPeersAvailable: (List<WifiP2pDevice>) -> Unit,
    private val onConnectionChanged: (WifiP2pInfo) -> Unit,
    private val onStateChanged: (enabled: Boolean) -> Unit,
) : BroadcastReceiver() {

    @SuppressLint("MissingPermission")
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            WifiP2pManager.WIFI_P2P_STATE_CHANGED_ACTION -> {
                val state = intent.getIntExtra(WifiP2pManager.EXTRA_WIFI_STATE, -1)
                onStateChanged(state == WifiP2pManager.WIFI_P2P_STATE_ENABLED)
            }

            WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION -> {
                manager.requestPeers(channel) { peers ->
                    onPeersAvailable(peers.deviceList.toList())
                }
            }

            WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION -> {
                val networkInfoConnected = isConnected(intent)
                if (networkInfoConnected) {
                    manager.requestConnectionInfo(channel) { info -> onConnectionChanged(info) }
                } else {
                    // Provide an empty info object to signal disconnection.
                    onConnectionChanged(WifiP2pInfo())
                }
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun isConnected(intent: Intent): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            // NetworkInfo extra is deprecated; rely on requestConnectionInfo which we always call.
            true
        } else {
            val networkInfo: android.net.NetworkInfo? =
                intent.getParcelableExtra(WifiP2pManager.EXTRA_NETWORK_INFO)
            networkInfo?.isConnected == true
        }
    }
}
