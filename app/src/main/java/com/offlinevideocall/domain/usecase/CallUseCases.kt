package com.offlinevideocall.domain.usecase

import com.offlinevideocall.domain.model.CallControlsState
import com.offlinevideocall.domain.model.CallInfo
import com.offlinevideocall.domain.model.CallState
import com.offlinevideocall.domain.repository.CallRepository
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject

class StartOutgoingCallUseCase @Inject constructor(
    private val repository: CallRepository,
) {
    suspend operator fun invoke(remoteName: String) = repository.startOutgoingCall(remoteName)
}

class AcceptCallUseCase @Inject constructor(
    private val repository: CallRepository,
) {
    suspend operator fun invoke() = repository.acceptCall()
}

class RejectCallUseCase @Inject constructor(
    private val repository: CallRepository,
) {
    operator fun invoke() = repository.rejectCall()
}

class EndCallUseCase @Inject constructor(
    private val repository: CallRepository,
) {
    operator fun invoke() = repository.endCall()
}

class ObserveCallUseCase @Inject constructor(
    private val repository: CallRepository,
) {
    val callState: StateFlow<CallState> get() = repository.callState
    val callInfo: StateFlow<CallInfo> get() = repository.callInfo
    val controls: StateFlow<CallControlsState> get() = repository.controlsState
}

/** Groups the in-call control toggles to keep ViewModels lean. */
class CallControlsUseCase @Inject constructor(
    private val repository: CallRepository,
) {
    fun toggleMic(): Boolean = repository.toggleMicrophone()
    fun toggleCamera(): Boolean = repository.toggleCamera()
    fun switchCamera() = repository.switchCamera()
    fun toggleSpeaker(): Boolean = repository.toggleSpeaker()
    fun fingerprint(): String = repository.sessionFingerprint()
}
