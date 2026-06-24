package com.offlinevideocall.presentation.outgoing

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.animation.AnimationUtils
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import androidx.navigation.fragment.navArgs
import com.offlinevideocall.R
import com.offlinevideocall.databinding.FragmentOutgoingCallBinding
import com.offlinevideocall.domain.model.CallState
import com.offlinevideocall.presentation.call.CallViewModel
import com.offlinevideocall.util.toast
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch

@AndroidEntryPoint
class OutgoingCallFragment : Fragment() {

    private var _binding: FragmentOutgoingCallBinding? = null
    private val binding get() = _binding!!

    private val args: OutgoingCallFragmentArgs by navArgs()
    private val callViewModel: CallViewModel by activityViewModels()

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = FragmentOutgoingCallBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        binding.remoteName.text = args.remoteName
        binding.cancelButton.setOnClickListener {
            callViewModel.end()
            goHome()
        }
        pulseAvatar()
        observeCallState()
    }

    private fun pulseAvatar() {
        val pulse = AnimationUtils.loadAnimation(requireContext(), R.anim.pulse)
        binding.avatarContainer.startAnimation(pulse)
    }

    private fun observeCallState() {
        viewLifecycleOwner.lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                callViewModel.callState.collect { state ->
                    when (state) {
                        is CallState.Rejected -> {
                            toast(getString(R.string.error_call_rejected))
                            goHome()
                        }

                        is CallState.Failed -> {
                            toast(state.reason)
                            goHome()
                        }

                        is CallState.Ended,
                        CallState.Idle -> goHome()

                        else -> Unit // Active transition handled by MainActivity
                    }
                }
            }
        }
    }

    private fun goHome() {
        if (findNavController().currentDestination?.id == R.id.outgoingCallFragment) {
            findNavController().navigate(R.id.action_outgoing_to_home)
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
