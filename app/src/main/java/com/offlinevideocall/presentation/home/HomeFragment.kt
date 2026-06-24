package com.offlinevideocall.presentation.home

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import com.offlinevideocall.R
import com.offlinevideocall.databinding.FragmentHomeBinding
import com.offlinevideocall.domain.model.ConnectionState
import com.offlinevideocall.domain.model.NearbyDevice
import com.offlinevideocall.presentation.call.CallViewModel
import com.offlinevideocall.util.hide
import com.offlinevideocall.util.show
import com.offlinevideocall.util.toast
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch

/**
 * Home screen: discovers nearby devices, shows connection status, and initiates outgoing calls.
 * When the local user taps Connect, we remember the target so that once the Wi-Fi Direct group
 * forms we automatically place an (encrypted) outgoing call to it.
 */
@AndroidEntryPoint
class HomeFragment : Fragment() {

    private var _binding: FragmentHomeBinding? = null
    private val binding get() = _binding!!

    private val homeViewModel: HomeViewModel by viewModels()
    private val callViewModel: CallViewModel by activityViewModels()

    private lateinit var adapter: DeviceAdapter
    private var pendingCallTarget: NearbyDevice? = null

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = FragmentHomeBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        adapter = DeviceAdapter(
            onConnect = ::onConnectClicked,
            onCall = ::onCallClicked,
        )
        binding.devicesRecycler.adapter = adapter
        binding.refreshButton.setOnClickListener { homeViewModel.refresh() }

        observeState()
        homeViewModel.start()
    }

    private fun onConnectClicked(device: NearbyDevice) {
        pendingCallTarget = device
        homeViewModel.connect(device)
    }

    private fun onCallClicked(device: NearbyDevice) {
        // Already connected (group formed): place the outgoing call directly.
        pendingCallTarget = null
        startOutgoing(device.name)
    }

    private fun observeState() {
        viewLifecycleOwner.lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    homeViewModel.devices.collect { devices ->
                        adapter.submitList(devices)
                        binding.emptyState.visibility =
                            if (devices.isEmpty()) View.VISIBLE else View.GONE
                    }
                }
                launch {
                    homeViewModel.connectionState.collect(::renderConnectionState)
                }
            }
        }
    }

    private fun renderConnectionState(state: ConnectionState) {
        when (state) {
            is ConnectionState.Searching -> {
                binding.statusPill.setText(R.string.status_searching)
                binding.discoveryProgress.show()
            }

            is ConnectionState.DeviceFound -> {
                binding.statusPill.setText(R.string.status_device_found)
                binding.discoveryProgress.hide()
            }

            is ConnectionState.Connecting -> {
                binding.statusPill.setText(R.string.status_connecting)
                binding.discoveryProgress.show()
            }

            is ConnectionState.Connected -> {
                binding.statusPill.setText(R.string.status_connected)
                binding.discoveryProgress.hide()
                // If this device initiated, start the outgoing call now that the group is formed.
                pendingCallTarget?.let { target ->
                    pendingCallTarget = null
                    startOutgoing(target.name)
                }
            }

            is ConnectionState.Disconnected -> {
                binding.statusPill.setText(R.string.status_disconnected)
                binding.discoveryProgress.hide()
            }

            is ConnectionState.ConnectionFailed -> {
                binding.statusPill.setText(R.string.status_failed)
                binding.discoveryProgress.hide()
                pendingCallTarget = null
                toast(state.reason)
            }

            ConnectionState.Idle -> {
                binding.statusPill.setText(R.string.status_idle)
                binding.discoveryProgress.hide()
            }
        }
    }

    private fun startOutgoing(remoteName: String) {
        callViewModel.startOutgoingCall(remoteName)
        if (findNavController().currentDestination?.id == R.id.homeFragment) {
            findNavController().navigate(
                R.id.action_home_to_outgoing,
                androidx.core.os.bundleOf("remoteName" to remoteName),
            )
        }
    }

    override fun onResume() {
        super.onResume()
        homeViewModel.start()
    }

    override fun onPause() {
        super.onPause()
        homeViewModel.stop()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        binding.devicesRecycler.adapter = null
        _binding = null
    }
}
