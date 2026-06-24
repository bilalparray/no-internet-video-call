package com.offlinevideocall.presentation.incoming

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
import com.offlinevideocall.databinding.FragmentIncomingCallBinding
import com.offlinevideocall.domain.model.CallState
import com.offlinevideocall.presentation.call.CallViewModel
import com.offlinevideocall.util.toast
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch

@AndroidEntryPoint
class IncomingCallFragment : Fragment() {

    private var _binding: FragmentIncomingCallBinding? = null
    private val binding get() = _binding!!

    private val args: IncomingCallFragmentArgs by navArgs()
    private val callViewModel: CallViewModel by activityViewModels()

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = FragmentIncomingCallBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        binding.callerName.text = args.remoteName

        binding.acceptButton.setOnClickListener { callViewModel.accept() }
        binding.rejectButton.setOnClickListener {
            callViewModel.reject()
            goHome()
        }

        binding.avatarContainer.startAnimation(
            AnimationUtils.loadAnimation(requireContext(), R.anim.pulse),
        )

        observeCallState()
    }

    private fun observeCallState() {
        viewLifecycleOwner.lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                callViewModel.callState.collect { state ->
                    when (state) {
                        is CallState.Failed -> {
                            toast(state.reason)
                            goHome()
                        }

                        is CallState.Ended,
                        is CallState.Rejected,
                        CallState.Idle -> goHome()

                        else -> Unit // Active transition handled by MainActivity
                    }
                }
            }
        }
    }

    private fun goHome() {
        if (findNavController().currentDestination?.id == R.id.incomingCallFragment) {
            findNavController().navigate(R.id.action_incoming_to_home)
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
