package com.offlinevideocall.domain.repository

import com.offlinevideocall.domain.model.CallControlsState
import com.offlinevideocall.domain.model.CallInfo
import com.offlinevideocall.domain.model.CallState
import kotlinx.coroutines.flow.StateFlow
import org.webrtc.SurfaceViewRenderer

/**
 * Orchestrates an end-to-end-encrypted call: secure pairing, signaling, and WebRTC media.
 * Concrete implementation wires together EncryptionManager, SignalingManager and WebRTCManager.
 */
interface CallRepository {

    val callState: StateFlow<CallState>
    val callInfo: StateFlow<CallInfo>
    val controlsState: StateFlow<CallControlsState>

    /**
     * Bind the renderers that display local and remote video. Must be called after the
     * SurfaceViewRenderers have been initialised with the WebRTC EglBase context.
     */
    fun attachRenderers(local: SurfaceViewRenderer, remote: SurfaceViewRenderer)

    /** Release renderer references (e.g. on view destruction) without ending the call. */
    fun detachRenderers()

    /** Place an outgoing call to the already-connected peer. */
    suspend fun startOutgoingCall(remoteName: String)

    /** Prepare to receive media for an incoming, not-yet-accepted call. */
    fun prepareIncomingCall(remoteName: String)

    /** Accept the current incoming call and begin media negotiation. */
    suspend fun acceptCall()

    /** Reject the current incoming call. */
    fun rejectCall()

    /** Hang up the active/ringing call and clean up media + ephemeral keys. */
    fun endCall()

    // ---- Controls ----
    fun toggleMicrophone(): Boolean
    fun toggleCamera(): Boolean
    fun switchCamera()
    fun toggleSpeaker(): Boolean

    /** Returns the human-readable session fingerprint once pairing has completed. */
    fun sessionFingerprint(): String
}
