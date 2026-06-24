package com.offlinevideocall.presentation.call

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import androidx.activity.addCallback
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import androidx.navigation.fragment.navArgs
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.offlinevideocall.R
import com.offlinevideocall.databinding.DialogFingerprintBinding
import com.offlinevideocall.databinding.FragmentVideoCallBinding
import com.offlinevideocall.domain.model.CallControlsState
import com.offlinevideocall.domain.model.CallInfo
import com.offlinevideocall.domain.model.CallState
import com.offlinevideocall.domain.model.ConnectionQuality
import com.offlinevideocall.presentation.MainActivity
import com.offlinevideocall.util.QrGenerator
import com.offlinevideocall.util.formatCallDuration
import com.offlinevideocall.util.hide
import com.offlinevideocall.util.show
import com.offlinevideocall.util.toast
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch

/**
 * The in-call screen. Renders remote video full-screen with a floating local preview, shows
 * live call info (duration, quality, resolution, encryption), exposes all call controls, and
 * supports tap-to-toggle UI + Picture-in-Picture.
 */
@AndroidEntryPoint
class VideoCallFragment : Fragment(), MainActivity.PipAware {

    private var _binding: FragmentVideoCallBinding? = null
    private val binding get() = _binding!!

    private val args: VideoCallFragmentArgs by navArgs()
    private val callViewModel: CallViewModel by activityViewModels()

    private var controlsVisible = true

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = FragmentVideoCallBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        keepScreenOn(true)

        binding.remoteNameText.text = args.remoteName

        // Bind renderers to the WebRTC pipeline.
        callViewModel.attachRenderers(binding.localRenderer, binding.remoteRenderer)

        setupControls()
        observeState()

        // Android Back ends the call (same as the End button) rather than navigating back into
        // the now-obsolete ringing screen.
        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner) {
            callViewModel.end()
            goHome()
        }
    }

    private fun setupControls() {
        binding.endCallButton.setOnClickListener {
            callViewModel.end()
            goHome()
        }
        binding.muteButton.setOnClickListener { callViewModel.toggleMic() }
        binding.cameraButton.setOnClickListener { callViewModel.toggleCamera() }
        binding.switchCameraButton.setOnClickListener { callViewModel.switchCamera() }
        binding.speakerButton.setOnClickListener { callViewModel.toggleSpeaker() }
        binding.verifyButton.setOnClickListener { showFingerprintDialog() }
        binding.callRoot.setOnClickListener { toggleControls() }
    }

    private fun observeState() {
        viewLifecycleOwner.lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { callViewModel.callInfo.collect(::renderCallInfo) }
                launch { callViewModel.controlsState.collect(::renderControls) }
                launch { callViewModel.callState.collect(::renderCallState) }
            }
        }
    }

    private fun renderCallInfo(info: CallInfo) {
        binding.callDuration.text = info.durationMs.formatCallDuration()
        binding.resolutionChip.text =
            if (info.fps > 0) "${info.videoResolution} · ${info.fps}fps" else info.videoResolution
        binding.encryptedBadge.visibility = if (info.isEncrypted) View.VISIBLE else View.GONE
        renderQuality(info.quality)
    }

    private fun renderQuality(quality: ConnectionQuality) {
        val (labelRes, colorRes) = when (quality) {
            ConnectionQuality.EXCELLENT -> R.string.quality_excellent to R.color.quality_excellent
            ConnectionQuality.GOOD -> R.string.quality_good to R.color.quality_good
            ConnectionQuality.FAIR -> R.string.quality_fair to R.color.quality_fair
            ConnectionQuality.POOR -> R.string.quality_poor to R.color.quality_poor
            ConnectionQuality.UNKNOWN -> R.string.quality_unknown to R.color.md_on_surface_variant
        }
        binding.qualityChip.text = getString(labelRes)
        binding.qualityChip.setTextColor(ContextCompat.getColor(requireContext(), colorRes))
    }

    private fun renderControls(controls: CallControlsState) {
        binding.muteButton.setImageResource(
            if (controls.isMicMuted) R.drawable.ic_mic_off else R.drawable.ic_mic,
        )
        binding.muteButton.setBackgroundResource(
            if (controls.isMicMuted) R.drawable.bg_circle_control_active
            else R.drawable.bg_circle_control,
        )
        binding.muteButton.setColorFilter(controlTint(controls.isMicMuted))

        binding.cameraButton.setImageResource(
            if (controls.isCameraEnabled) R.drawable.ic_videocam else R.drawable.ic_videocam_off,
        )
        binding.cameraButton.setBackgroundResource(
            if (!controls.isCameraEnabled) R.drawable.bg_circle_control_active
            else R.drawable.bg_circle_control,
        )
        binding.cameraButton.setColorFilter(controlTint(!controls.isCameraEnabled))

        binding.speakerButton.setBackgroundResource(
            if (controls.isSpeakerOn) R.drawable.bg_circle_control_active
            else R.drawable.bg_circle_control,
        )
        binding.speakerButton.setColorFilter(controlTint(controls.isSpeakerOn))
    }

    private fun controlTint(active: Boolean): Int = ContextCompat.getColor(
        requireContext(),
        if (active) R.color.black else R.color.white,
    )

    private fun renderCallState(state: CallState) {
        when (state) {
            is CallState.Ended -> {
                toast(getString(R.string.call_ended))
                goHome()
            }

            is CallState.Failed -> {
                toast(state.reason)
                goHome()
            }

            CallState.Idle -> goHome()
            else -> Unit
        }
    }

    private fun toggleControls() {
        controlsVisible = !controlsVisible
        if (controlsVisible) {
            binding.topBar.show()
            binding.controlsBar.show()
            binding.verifyButton.show()
        } else {
            binding.topBar.hide()
            binding.controlsBar.hide()
            binding.verifyButton.hide()
        }
    }

    private fun showFingerprintDialog() {
        val dialogBinding = DialogFingerprintBinding.inflate(layoutInflater)
        val fingerprint = callViewModel.fingerprint()
        dialogBinding.fingerprintText.text = fingerprint
        QrGenerator.generate(fingerprint)?.let { dialogBinding.qrImage.setImageBitmap(it) }

        MaterialAlertDialogBuilder(requireContext())
            .setView(dialogBinding.root)
            .setPositiveButton(R.string.close, null)
            .show()
    }

    // ---- Picture in Picture ----

    override fun onPipChanged(inPip: Boolean) {
        _binding ?: return
        if (inPip) {
            binding.topBar.hide()
            binding.controlsBar.hide()
            binding.verifyButton.hide()
            binding.localPreviewCard.hide()
        } else {
            binding.localPreviewCard.show()
            controlsVisible = true
            binding.topBar.show()
            binding.controlsBar.show()
            binding.verifyButton.show()
        }
    }

    private fun keepScreenOn(on: Boolean) {
        if (on) {
            requireActivity().window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            requireActivity().window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    private fun goHome() {
        if (findNavController().currentDestination?.id == R.id.videoCallFragment) {
            findNavController().navigate(R.id.action_call_to_home)
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        keepScreenOn(false)
        callViewModel.detachRenderers()
        _binding = null
    }
}
