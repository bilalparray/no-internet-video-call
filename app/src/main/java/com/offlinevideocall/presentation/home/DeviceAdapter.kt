package com.offlinevideocall.presentation.home

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.offlinevideocall.R
import com.offlinevideocall.databinding.ItemDeviceBinding
import com.offlinevideocall.domain.model.DeviceStatus
import com.offlinevideocall.domain.model.NearbyDevice

/**
 * RecyclerView adapter for discovered Wi-Fi Direct peers. Uses DiffUtil for smooth auto-refresh
 * updates every 10s without flicker.
 */
class DeviceAdapter(
    private val onConnect: (NearbyDevice) -> Unit,
    private val onCall: (NearbyDevice) -> Unit,
) : ListAdapter<NearbyDevice, DeviceAdapter.DeviceViewHolder>(DIFF) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): DeviceViewHolder {
        val binding = ItemDeviceBinding.inflate(
            LayoutInflater.from(parent.context), parent, false,
        )
        return DeviceViewHolder(binding)
    }

    override fun onBindViewHolder(holder: DeviceViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    inner class DeviceViewHolder(
        private val binding: ItemDeviceBinding,
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(device: NearbyDevice) {
            binding.deviceName.text = device.name
            binding.deviceStatus.text = statusLabel(device)

            if (device.status == DeviceStatus.CONNECTED) {
                // The group is already formed; offer a direct Call action to (re)start a call.
                binding.connectButton.setText(R.string.call)
                binding.connectButton.setIconResource(R.drawable.ic_call)
                binding.connectButton.isEnabled = true
                binding.connectButton.alpha = 1f
                binding.connectButton.setOnClickListener { onCall(device) }
            } else {
                val connectable = device.status == DeviceStatus.AVAILABLE
                binding.connectButton.setText(R.string.connect)
                binding.connectButton.setIconResource(R.drawable.ic_call)
                binding.connectButton.isEnabled = connectable
                binding.connectButton.alpha = if (connectable) 1f else 0.4f
                binding.connectButton.setOnClickListener { onConnect(device) }
            }
        }

        private fun statusLabel(device: NearbyDevice): String {
            val context = binding.root.context
            val statusRes = when (device.status) {
                DeviceStatus.AVAILABLE -> R.string.device_available
                DeviceStatus.CONNECTED -> R.string.device_connected
                DeviceStatus.INVITED -> R.string.device_invited
                else -> R.string.device_unavailable
            }
            val base = context.getString(statusRes)
            return device.signalLevel?.let {
                "$base · ${context.getString(R.string.signal_strength, it)}"
            } ?: base
        }
    }

    companion object {
        private val DIFF = object : DiffUtil.ItemCallback<NearbyDevice>() {
            override fun areItemsTheSame(old: NearbyDevice, new: NearbyDevice) =
                old.address == new.address

            override fun areContentsTheSame(old: NearbyDevice, new: NearbyDevice) = old == new
        }
    }
}
