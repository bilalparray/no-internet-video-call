package com.offlinevideocall.data.repository

import android.util.Log
import com.offlinevideocall.data.preferences.UserPreferences
import com.offlinevideocall.data.signaling.SignalingManager
import com.offlinevideocall.data.signaling.model.SignalingMessage
import com.offlinevideocall.data.webrtc.AudioRouteManager
import com.offlinevideocall.data.webrtc.StatsCollector
import com.offlinevideocall.data.webrtc.WebRTCManager
import com.offlinevideocall.domain.model.CallControlsState
import com.offlinevideocall.domain.model.CallInfo
import com.offlinevideocall.domain.model.CallState
import com.offlinevideocall.domain.model.ConnectionState
import com.offlinevideocall.domain.repository.CallRepository
import com.offlinevideocall.domain.repository.ConnectionRepository
import com.offlinevideocall.util.Constants
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.webrtc.IceCandidate
import org.webrtc.SessionDescription
import org.webrtc.SurfaceViewRenderer
import java.util.concurrent.CopyOnWriteArrayList
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The core call orchestrator. It wires together:
 *  - [ConnectionRepository] to learn the Wi-Fi Direct role (group owner / client) + address,
 *  - [SignalingManager] for the encrypted control channel (also performs ECDH pairing),
 *  - [WebRTCManager] for DTLS-SRTP media,
 *  - [AudioRouteManager] for speaker/Bluetooth routing,
 *  - [StatsCollector] for live quality/resolution/fps.
 *
 * It implements a small state machine matching the spec's call lifecycle and exposes everything
 * as StateFlows for the presentation layer.
 */
@Singleton
class CallRepositoryImpl @Inject constructor(
    private val connectionRepository: ConnectionRepository,
    private val signalingManager: SignalingManager,
    private val webRTCManager: WebRTCManager,
    private val audioRouteManager: AudioRouteManager,
    private val userPreferences: UserPreferences,
) : CallRepository {

    private val scope = CoroutineScope(SupervisorJob())

    private val _callState = MutableStateFlow<CallState>(CallState.Idle)
    override val callState: StateFlow<CallState> = _callState.asStateFlow()

    private val _callInfo = MutableStateFlow(CallInfo())
    override val callInfo: StateFlow<CallInfo> = _callInfo.asStateFlow()

    private val _controls = MutableStateFlow(CallControlsState())
    override val controlsState: StateFlow<CallControlsState> = _controls.asStateFlow()

    private val statsCollector = StatsCollector()

    // ICE candidates that arrive before the remote description is applied get buffered.
    private val pendingRemoteCandidates = CopyOnWriteArrayList<IceCandidate>()
    private var remoteDescriptionSet = false

    private var isCaller = false
    private var connectionInfo: ConnectionState.Connected? = null
    private var callStartedAt = 0L
    private var durationJob: Job? = null
    private var statsJob: Job? = null
    private var ringTimeoutJob: Job? = null

    init {
        observeConnection()
        observeSignaling()
    }

    // ---- Connection lifecycle: bring the signaling channel up when the group forms ----

    private fun observeConnection() {
        scope.launch {
            connectionRepository.connectionState.collect { state ->
                when (state) {
                    is ConnectionState.Connected -> {
                        connectionInfo = state
                        startSignaling(state)
                    }

                    is ConnectionState.Disconnected,
                    is ConnectionState.ConnectionFailed -> {
                        if (_callState.value != CallState.Idle) {
                            failCall("Connection lost")
                        }
                    }

                    else -> Unit
                }
            }
        }
    }

    private fun startSignaling(info: ConnectionState.Connected) {
        // Don't restart an already-active channel if Connected is re-emitted.
        val s = signalingManager.state.value
        if (s == SignalingManager.State.CONNECTING ||
            s == SignalingManager.State.HANDSHAKING ||
            s == SignalingManager.State.READY
        ) {
            return
        }
        scope.launch {
            runCatching {
                webRTCManager.initialize()
                val name = userPreferences.currentDeviceName()
                signalingManager.start(
                    isGroupOwner = info.isGroupOwner,
                    groupOwnerAddress = info.groupOwnerAddress,
                    deviceName = name,
                )
            }.onFailure { Log.e(TAG, "Signaling start failed", it) }
        }
    }

    // ---- Inbound signaling messages drive the state machine ----

    private fun observeSignaling() {
        scope.launch {
            signalingManager.incoming.collect { message ->
                when (message) {
                    is SignalingMessage.CallRequest -> onIncomingCallRequest(message.callerName)
                    is SignalingMessage.CallAccept -> onRemoteAccepted()
                    is SignalingMessage.CallReject -> onRemoteRejected()
                    is SignalingMessage.SdpOffer -> onRemoteOffer(message.sdp)
                    is SignalingMessage.SdpAnswer -> onRemoteAnswer(message.sdp)
                    is SignalingMessage.IceCandidate -> onRemoteIce(message)
                    is SignalingMessage.CallEnd -> onRemoteEnded()
                    is SignalingMessage.ConnectionLost -> failCall("Connection lost")
                    else -> Unit
                }
            }
        }
    }

    // ---- Renderers ----

    override fun attachRenderers(local: SurfaceViewRenderer, remote: SurfaceViewRenderer) {
        webRTCManager.initialize()
        webRTCManager.initRenderers(local, remote)
    }

    override fun detachRenderers() {
        webRTCManager.releaseRenderers()
    }

    // ---- Outgoing ----

    override suspend fun startOutgoingCall(remoteName: String) {
        isCaller = true
        webRTCManager.setListener(webRtcListener)
        _callState.value = CallState.Outgoing(remoteName)
        startRingTimeout()
        // The secure signaling channel may still be performing its socket connect + ECDH
        // handshake. Wait until it is READY before sending CALL_REQUEST, otherwise the message
        // would be silently dropped and the peer would never see an incoming call.
        if (!awaitSignalingReady()) {
            failCall("Could not establish a secure connection")
            return
        }
        signalingManager.send(SignalingMessage.CallRequest(userPreferences.currentDeviceName()))
    }

    private suspend fun awaitSignalingReady(
        timeoutMs: Long = Constants.SIGNALING_CONNECT_RETRY_WINDOW_MS + 10_000L,
    ): Boolean = withTimeoutOrNull(timeoutMs) {
        signalingManager.state.first { it == SignalingManager.State.READY }
        true
    } ?: false

    private fun onRemoteAccepted() {
        ringTimeoutJob?.cancel()
        // Caller begins media + creates the offer.
        beginMedia()
        webRTCManager.createOffer()
        transitionToActive()
    }

    private fun onRemoteRejected() {
        ringTimeoutJob?.cancel()
        val name = (_callState.value as? CallState.Outgoing)?.remoteName ?: peerName()
        _callState.value = CallState.Rejected(name)
        cleanupMedia()
    }

    // ---- Incoming ----

    private fun onIncomingCallRequest(callerName: String) {
        isCaller = false
        _callState.value = CallState.Incoming(callerName)
        startRingTimeout()
    }

    override fun prepareIncomingCall(remoteName: String) {
        if (_callState.value is CallState.Incoming) return
        _callState.value = CallState.Incoming(remoteName)
    }

    override suspend fun acceptCall() {
        ringTimeoutJob?.cancel()
        webRTCManager.setListener(webRtcListener)
        // Prepare the peer connection + local media BEFORE telling the caller to offer, so the
        // incoming SDP offer is never dropped due to a not-yet-created PeerConnection.
        beginMedia()
        transitionToActive()
        signalingManager.send(SignalingMessage.CallAccept)
    }

    override fun rejectCall() {
        ringTimeoutJob?.cancel()
        scope.launch { signalingManager.send(SignalingMessage.CallReject) }
        val name = (_callState.value as? CallState.Incoming)?.remoteName ?: peerName()
        _callState.value = CallState.Rejected(name)
    }

    // ---- WebRTC negotiation callbacks ----

    private val webRtcListener = object : WebRTCManager.Listener {
        override fun onLocalSdpReady(sdp: SessionDescription) {
            scope.launch {
                val message = when (sdp.type) {
                    SessionDescription.Type.OFFER -> SignalingMessage.SdpOffer(sdp.description)
                    SessionDescription.Type.ANSWER -> SignalingMessage.SdpAnswer(sdp.description)
                    else -> return@launch
                }
                signalingManager.send(message)
            }
        }

        override fun onLocalIceCandidate(candidate: IceCandidate) {
            scope.launch {
                signalingManager.send(
                    SignalingMessage.IceCandidate(
                        sdpMid = candidate.sdpMid,
                        sdpMLineIndex = candidate.sdpMLineIndex,
                        candidate = candidate.sdp,
                    ),
                )
            }
        }

        override fun onIceConnected() {
            Log.i(TAG, "ICE connected — media flowing")
        }

        override fun onIceDisconnected() {
            Log.w(TAG, "ICE disconnected")
        }

        override fun onRenegotiationNeeded() { /* single negotiation per call */ }

        override fun onError(message: String) {
            failCall(message)
        }
    }

    private fun onRemoteOffer(sdp: String) {
        webRTCManager.setRemoteDescription(SessionDescription(SessionDescription.Type.OFFER, sdp))
        remoteDescriptionSet = true
        drainPendingCandidates()
        webRTCManager.createAnswer()
    }

    private fun onRemoteAnswer(sdp: String) {
        webRTCManager.setRemoteDescription(SessionDescription(SessionDescription.Type.ANSWER, sdp))
        remoteDescriptionSet = true
        drainPendingCandidates()
    }

    private fun onRemoteIce(message: SignalingMessage.IceCandidate) {
        val candidate = IceCandidate(message.sdpMid, message.sdpMLineIndex, message.candidate)
        if (remoteDescriptionSet) {
            webRTCManager.addRemoteIceCandidate(candidate)
        } else {
            pendingRemoteCandidates.add(candidate)
        }
    }

    private fun drainPendingCandidates() {
        pendingRemoteCandidates.forEach { webRTCManager.addRemoteIceCandidate(it) }
        pendingRemoteCandidates.clear()
    }

    // ---- Media lifecycle ----

    private fun beginMedia() {
        webRTCManager.startLocalMedia()
        audioRouteManager.startCallAudio()
        _controls.value = CallControlsState(
            isSpeakerOn = audioRouteManager.isSpeakerOn(),
            isBluetoothActive = audioRouteManager.hasBluetoothHeadset(),
        )
    }

    private fun transitionToActive() {
        _callState.value = CallState.Active(peerName())
        _callInfo.value = _callInfo.value.copy(
            isEncrypted = true,
            fingerprint = signalingManager.fingerprint(),
        )
        callStartedAt = System.currentTimeMillis()
        startDurationTimer()
        startStatsPolling()
    }

    private fun startDurationTimer() {
        durationJob?.cancel()
        durationJob = scope.launch {
            while (true) {
                _callInfo.value = _callInfo.value.copy(
                    durationMs = System.currentTimeMillis() - callStartedAt,
                )
                delay(1000)
            }
        }
    }

    private fun startStatsPolling() {
        statsJob?.cancel()
        statsJob = scope.launch {
            while (true) {
                statsCollector.collect(webRTCManager.peerConnectionForStats()) { snapshot ->
                    _callInfo.value = _callInfo.value.copy(
                        quality = snapshot.quality,
                        videoResolution = snapshot.resolution,
                        fps = snapshot.fps,
                    )
                }
                delay(2000)
            }
        }
    }

    private fun startRingTimeout() {
        ringTimeoutJob?.cancel()
        ringTimeoutJob = scope.launch {
            delay(Constants.CALL_RING_TIMEOUT_MS)
            if (_callState.value is CallState.Outgoing || _callState.value is CallState.Incoming) {
                failCall("No answer")
            }
        }
    }

    // ---- Termination ----

    override fun endCall() {
        scope.launch { signalingManager.send(SignalingMessage.CallEnd) }
        _callState.value = CallState.Ended
        cleanupMedia()
    }

    private fun onRemoteEnded() {
        _callState.value = CallState.Ended
        cleanupMedia()
    }

    private fun failCall(reason: String) {
        _callState.value = CallState.Failed(reason)
        cleanupMedia()
    }

    private fun cleanupMedia() {
        durationJob?.cancel()
        statsJob?.cancel()
        ringTimeoutJob?.cancel()
        pendingRemoteCandidates.clear()
        remoteDescriptionSet = false
        webRTCManager.close()
        webRTCManager.setListener(null)
        audioRouteManager.stopCallAudio()
        _callInfo.value = CallInfo()
        _controls.value = CallControlsState()
    }

    // ---- Controls ----

    override fun toggleMicrophone(): Boolean {
        val muted = !_controls.value.isMicMuted
        webRTCManager.setMicrophoneMuted(muted)
        _controls.value = _controls.value.copy(isMicMuted = muted)
        return muted
    }

    override fun toggleCamera(): Boolean {
        val enabled = !_controls.value.isCameraEnabled
        webRTCManager.setCameraEnabled(enabled)
        _controls.value = _controls.value.copy(isCameraEnabled = enabled)
        return enabled
    }

    override fun switchCamera() {
        webRTCManager.switchCamera { isFront ->
            _controls.value = _controls.value.copy(isFrontCamera = isFront)
        }
    }

    override fun toggleSpeaker(): Boolean {
        val on = !_controls.value.isSpeakerOn
        audioRouteManager.setSpeaker(on)
        _controls.value = _controls.value.copy(isSpeakerOn = on)
        return on
    }

    override fun sessionFingerprint(): String = signalingManager.fingerprint()

    private fun peerName(): String = signalingManager.peerDeviceName

    companion object {
        private const val TAG = "CallRepositoryImpl"
    }
}
