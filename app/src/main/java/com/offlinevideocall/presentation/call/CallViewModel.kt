package com.offlinevideocall.presentation.call

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.offlinevideocall.domain.model.CallControlsState
import com.offlinevideocall.domain.model.CallInfo
import com.offlinevideocall.domain.model.CallState
import com.offlinevideocall.domain.repository.CallRepository
import com.offlinevideocall.domain.usecase.AcceptCallUseCase
import com.offlinevideocall.domain.usecase.CallControlsUseCase
import com.offlinevideocall.domain.usecase.EndCallUseCase
import com.offlinevideocall.domain.usecase.ObserveCallUseCase
import com.offlinevideocall.domain.usecase.RejectCallUseCase
import com.offlinevideocall.domain.usecase.StartOutgoingCallUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import org.webrtc.SurfaceViewRenderer
import javax.inject.Inject

/**
 * Activity-scoped ViewModel shared by the outgoing/incoming/in-call screens so call state
 * survives navigation between them.
 */
@HiltViewModel
class CallViewModel @Inject constructor(
    private val callRepository: CallRepository,
    private val startOutgoing: StartOutgoingCallUseCase,
    private val acceptCall: AcceptCallUseCase,
    private val rejectCall: RejectCallUseCase,
    private val endCall: EndCallUseCase,
    private val controls: CallControlsUseCase,
    observeCall: ObserveCallUseCase,
) : ViewModel() {

    val callState: StateFlow<CallState> = observeCall.callState
    val callInfo: StateFlow<CallInfo> = observeCall.callInfo
    val controlsState: StateFlow<CallControlsState> = observeCall.controls

    fun attachRenderers(local: SurfaceViewRenderer, remote: SurfaceViewRenderer) =
        callRepository.attachRenderers(local, remote)

    fun detachRenderers() = callRepository.detachRenderers()

    fun startOutgoingCall(remoteName: String) = viewModelScope.launch {
        startOutgoing(remoteName)
    }

    fun accept() = viewModelScope.launch { acceptCall() }

    fun reject() = rejectCall()

    fun end() = endCall()

    fun toggleMic(): Boolean = controls.toggleMic()
    fun toggleCamera(): Boolean = controls.toggleCamera()
    fun switchCamera() = controls.switchCamera()
    fun toggleSpeaker(): Boolean = controls.toggleSpeaker()
    fun fingerprint(): String = controls.fingerprint()
}
