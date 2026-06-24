package com.offlinevideocall.data.webrtc

import android.content.Context
import android.util.Log
import com.offlinevideocall.util.Constants
import dagger.hilt.android.qualifiers.ApplicationContext
import org.webrtc.AudioSource
import org.webrtc.AudioTrack
import org.webrtc.Camera2Enumerator
import org.webrtc.CameraVideoCapturer
import org.webrtc.DefaultVideoDecoderFactory
import org.webrtc.DefaultVideoEncoderFactory
import org.webrtc.EglBase
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.MediaStreamTrack
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.RtpParameters
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription
import org.webrtc.SurfaceTextureHelper
import org.webrtc.SurfaceViewRenderer
import org.webrtc.VideoCapturer
import org.webrtc.VideoSource
import org.webrtc.VideoTrack
import org.webrtc.audio.JavaAudioDeviceModule
import java.util.concurrent.Executors
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Owns the WebRTC stack for a single call: [PeerConnectionFactory], local camera/mic capture,
 * the [PeerConnection], and rendering. Media transport is secured by WebRTC's built-in
 * **DTLS-SRTP** (mandatory in modern WebRTC). Audio processing (AEC/NS/AGC) is enabled via the
 * hardware audio device module plus media constraints.
 *
 * Threading: native WebRTC objects are NOT thread-safe. To avoid native crashes, **every**
 * factory / peer-connection / track / capturer operation is funnelled through a single dedicated
 * [executor] thread (the pattern used by Google's AppRTC sample). Renderer init/release runs on
 * the caller (UI) thread because [SurfaceViewRenderer] manages its own EGL thread.
 */
@Singleton
class WebRTCManager @Inject constructor(
    @ApplicationContext private val context: Context,
) {

    interface Listener {
        fun onLocalSdpReady(sdp: SessionDescription)
        fun onLocalIceCandidate(candidate: IceCandidate)
        fun onIceConnected()
        fun onIceDisconnected()
        fun onRenegotiationNeeded()
        fun onError(message: String)
    }

    /** Single thread that owns all native WebRTC calls. */
    private val executor = Executors.newSingleThreadExecutor()

    val eglBase: EglBase by lazy { EglBase.create() }

    @Volatile private var globalInitDone = false
    @Volatile private var factory: PeerConnectionFactory? = null
    @Volatile private var peerConnection: PeerConnection? = null

    @Volatile private var videoCapturer: VideoCapturer? = null
    @Volatile private var videoSource: VideoSource? = null
    @Volatile private var audioSource: AudioSource? = null
    @Volatile private var localVideoTrack: VideoTrack? = null
    @Volatile private var localAudioTrack: AudioTrack? = null
    @Volatile private var remoteVideoTrack: VideoTrack? = null
    @Volatile private var surfaceTextureHelper: SurfaceTextureHelper? = null

    @Volatile private var localRenderer: SurfaceViewRenderer? = null
    @Volatile private var remoteRenderer: SurfaceViewRenderer? = null

    @Volatile private var listener: Listener? = null
    @Volatile private var isFrontCamera = true

    fun setListener(listener: Listener?) {
        this.listener = listener
    }

    /** Initialises the factory once. Safe to call repeatedly and from any thread. */
    fun initialize() {
        executor.execute { ensureFactory() }
    }

    private fun ensureFactory() {
        if (factory != null) return
        if (!globalInitDone) {
            PeerConnectionFactory.initialize(
                PeerConnectionFactory.InitializationOptions.builder(context)
                    .setEnableInternalTracer(false)
                    .createInitializationOptions(),
            )
            globalInitDone = true
        }

        val audioDeviceModule = JavaAudioDeviceModule.builder(context)
            .setUseHardwareAcousticEchoCanceler(true)
            .setUseHardwareNoiseSuppressor(true)
            .createAudioDeviceModule()

        // enableH264HighProfile = false: high-profile HW H.264 encoders crash natively on many
        // budget/older chipsets (e.g. some MediaTek SoCs) the moment encoding starts. VP8 HW is
        // kept enabled and is broadly stable.
        val encoderFactory = DefaultVideoEncoderFactory(
            eglBase.eglBaseContext, /* enableIntelVp8Encoder = */ true, /* enableH264HighProfile = */ false,
        )
        val decoderFactory = DefaultVideoDecoderFactory(eglBase.eglBaseContext)

        factory = PeerConnectionFactory.builder()
            .setOptions(PeerConnectionFactory.Options())
            .setAudioDeviceModule(audioDeviceModule)
            .setVideoEncoderFactory(encoderFactory)
            .setVideoDecoderFactory(decoderFactory)
            .createPeerConnectionFactory()
    }

    // ---- Renderers (UI thread) ----

    fun initRenderers(local: SurfaceViewRenderer, remote: SurfaceViewRenderer) {
        localRenderer = local
        remoteRenderer = remote
        // The local preview is a second SurfaceView stacked over the full-screen remote one. It
        // MUST be flagged as a media overlay (before init) or it punches a hole and the remote
        // renderer shows black. Order matters: set z-order before init().
        runCatching { local.setZOrderMediaOverlay(true) }
        runCatching { local.init(eglBase.eglBaseContext, null) }
        local.setMirror(isFrontCamera)
        local.setEnableHardwareScaler(true)
        runCatching { remote.init(eglBase.eglBaseContext, null) }
        remote.setMirror(false)
        remote.setEnableHardwareScaler(true)
        // Tracks may already exist if media started before this screen opened; wire them now.
        executor.execute {
            attachLocalSink()
            attachRemoteSink()
        }
    }

    fun releaseRenderers() {
        val local = localRenderer
        val remote = remoteRenderer
        localRenderer = null
        remoteRenderer = null
        runCatching { local?.release() }
        runCatching { remote?.release() }
    }

    private fun attachLocalSink() {
        val renderer = localRenderer ?: return
        localVideoTrack?.let {
            runCatching { it.removeSink(renderer) }
            runCatching { it.addSink(renderer) }
        }
    }

    private fun attachRemoteSink() {
        val renderer = remoteRenderer ?: return
        remoteVideoTrack?.let {
            runCatching { it.removeSink(renderer) }
            runCatching { it.addSink(renderer) }
        }
    }

    // ---- Media bring-up (executor thread) ----

    fun startLocalMedia() {
        executor.execute {
            try {
                ensureFactory()
                val pcFactory = factory ?: run {
                    listener?.onError("WebRTC not initialized")
                    return@execute
                }
                createPeerConnection(pcFactory)
                createLocalTracks(pcFactory)
            } catch (t: Throwable) {
                Log.e(TAG, "startLocalMedia failed", t)
                listener?.onError("Media setup failed: ${t.message}")
            }
        }
    }

    private fun createPeerConnection(pcFactory: PeerConnectionFactory) {
        // No ICE servers: purely local Wi-Fi Direct link, host candidates only.
        val rtcConfig = PeerConnection.RTCConfiguration(emptyList()).apply {
            sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
            // DTLS-SRTP is mandatory/always-on in modern WebRTC, so all media is encrypted.
            continualGatheringPolicy =
                PeerConnection.ContinualGatheringPolicy.GATHER_CONTINUALLY
            bundlePolicy = PeerConnection.BundlePolicy.MAXBUNDLE
            rtcpMuxPolicy = PeerConnection.RtcpMuxPolicy.REQUIRE
        }

        peerConnection = pcFactory.createPeerConnection(
            rtcConfig,
            object : PeerConnectionObserver() {
                override fun onIceCandidate(candidate: IceCandidate) {
                    listener?.onLocalIceCandidate(candidate)
                }

                override fun onIceConnectionChange(state: PeerConnection.IceConnectionState) {
                    when (state) {
                        PeerConnection.IceConnectionState.CONNECTED,
                        PeerConnection.IceConnectionState.COMPLETED -> listener?.onIceConnected()
                        PeerConnection.IceConnectionState.DISCONNECTED,
                        PeerConnection.IceConnectionState.FAILED,
                        PeerConnection.IceConnectionState.CLOSED -> listener?.onIceDisconnected()
                        else -> Unit
                    }
                }

                override fun onAddTrack(
                    receiver: org.webrtc.RtpReceiver?,
                    mediaStreams: Array<out org.webrtc.MediaStream>?,
                ) {
                    val track = receiver?.track() ?: return
                    if (track is VideoTrack) {
                        track.setEnabled(true)
                        remoteVideoTrack = track
                        attachRemoteSink()
                    }
                }

                override fun onRenegotiationNeeded() {
                    listener?.onRenegotiationNeeded()
                }
            },
        )
        if (peerConnection == null) listener?.onError("Failed to create PeerConnection")
    }

    private fun createLocalTracks(pcFactory: PeerConnectionFactory) {
        // ---- Audio with software AEC/NS/AGC/highpass constraints ----
        val audioConstraints = MediaConstraints().apply {
            mandatory.add(MediaConstraints.KeyValuePair("googEchoCancellation", "true"))
            mandatory.add(MediaConstraints.KeyValuePair("googNoiseSuppression", "true"))
            mandatory.add(MediaConstraints.KeyValuePair("googAutoGainControl", "true"))
            mandatory.add(MediaConstraints.KeyValuePair("googHighpassFilter", "true"))
        }
        audioSource = pcFactory.createAudioSource(audioConstraints)
        localAudioTrack = pcFactory.createAudioTrack(Constants.AUDIO_TRACK_ID, audioSource).apply {
            setEnabled(true)
        }

        // ---- Video from camera capturer at 720p/30fps ----
        val capturer = createCameraCapturer()
        if (capturer == null) {
            listener?.onError("No camera available")
        } else {
            videoCapturer = capturer
            val helper = SurfaceTextureHelper.create("CaptureThread", eglBase.eglBaseContext)
            surfaceTextureHelper = helper
            val source = pcFactory.createVideoSource(capturer.isScreencast)
            videoSource = source
            capturer.initialize(helper, context, source.capturerObserver)
            runCatching {
                capturer.startCapture(Constants.VIDEO_WIDTH, Constants.VIDEO_HEIGHT, Constants.VIDEO_FPS)
            }.onFailure { Log.e(TAG, "startCapture failed", it) }

            localVideoTrack = pcFactory.createVideoTrack(Constants.VIDEO_TRACK_ID, source).apply {
                setEnabled(true)
            }
            attachLocalSink()
        }

        val streamIds = listOf(Constants.LOCAL_MEDIA_STREAM_ID)
        localVideoTrack?.let { peerConnection?.addTrack(it, streamIds) }
        localAudioTrack?.let { peerConnection?.addTrack(it, streamIds) }

        applyAdaptiveBitrate()
    }

    private fun applyAdaptiveBitrate() {
        // Bound the bandwidth estimator: keeps a high ceiling for crisp close-range video while
        // allowing a very low floor so the stream survives (rather than freezes) when the peers
        // move apart and the Wi-Fi Direct link weakens.
        runCatching {
            peerConnection?.setBitrate(
                Constants.VIDEO_MIN_BITRATE_BPS,
                Constants.VIDEO_START_BITRATE_BPS,
                Constants.VIDEO_MAX_BITRATE_BPS,
            )
        }.onFailure { Log.w(TAG, "setBitrate skipped: ${it.message}") }

        runCatching {
            val sender = peerConnection?.senders?.firstOrNull {
                it.track()?.kind() == MediaStreamTrack.VIDEO_TRACK_KIND
            } ?: return
            val params: RtpParameters = sender.parameters
            if (params.encodings.isNullOrEmpty()) return
            // BALANCED trades resolution and frame rate together as bandwidth drops, which keeps a
            // usable picture for talking-head video calls.
            params.degradationPreference = RtpParameters.DegradationPreference.BALANCED
            params.encodings.forEach { encoding ->
                encoding.maxBitrateBps = Constants.VIDEO_MAX_BITRATE_BPS
                encoding.minBitrateBps = Constants.VIDEO_MIN_BITRATE_BPS
                encoding.maxFramerate = Constants.VIDEO_FPS
            }
            sender.parameters = params
        }.onFailure { Log.w(TAG, "applyAdaptiveBitrate skipped: ${it.message}") }
    }

    private fun createCameraCapturer(): VideoCapturer? {
        val enumerator = Camera2Enumerator(context)
        val deviceNames = enumerator.deviceNames
        deviceNames.firstOrNull { enumerator.isFrontFacing(it) }?.let {
            isFrontCamera = true
            return enumerator.createCapturer(it, null)
        }
        deviceNames.firstOrNull { enumerator.isBackFacing(it) }?.let {
            isFrontCamera = false
            return enumerator.createCapturer(it, null)
        }
        return null
    }

    // ---- Offer / Answer (executor thread) ----

    fun createOffer() {
        executor.execute {
            peerConnection?.createOffer(object : SimpleSdpObserver() {
                override fun onCreateSuccess(sdp: SessionDescription) {
                    executor.execute {
                        peerConnection?.setLocalDescription(SimpleSdpObserver(), sdp)
                        listener?.onLocalSdpReady(sdp)
                    }
                }

                override fun onCreateFailure(error: String?) {
                    listener?.onError("Create offer failed: $error")
                }
            }, mediaConstraints())
        }
    }

    fun createAnswer() {
        executor.execute {
            peerConnection?.createAnswer(object : SimpleSdpObserver() {
                override fun onCreateSuccess(sdp: SessionDescription) {
                    executor.execute {
                        peerConnection?.setLocalDescription(SimpleSdpObserver(), sdp)
                        listener?.onLocalSdpReady(sdp)
                    }
                }

                override fun onCreateFailure(error: String?) {
                    listener?.onError("Create answer failed: $error")
                }
            }, mediaConstraints())
        }
    }

    fun setRemoteDescription(sdp: SessionDescription) {
        executor.execute {
            runCatching { peerConnection?.setRemoteDescription(SimpleSdpObserver(), sdp) }
                .onFailure { Log.e(TAG, "setRemoteDescription failed", it) }
        }
    }

    fun addRemoteIceCandidate(candidate: IceCandidate) {
        executor.execute {
            runCatching { peerConnection?.addIceCandidate(candidate) }
                .onFailure { Log.w(TAG, "addIceCandidate failed", it) }
        }
    }

    private fun mediaConstraints() = MediaConstraints().apply {
        mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveAudio", "true"))
        mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveVideo", "true"))
    }

    // ---- Controls (executor thread) ----

    fun setMicrophoneMuted(muted: Boolean) {
        executor.execute { localAudioTrack?.setEnabled(!muted) }
    }

    fun setCameraEnabled(enabled: Boolean) {
        executor.execute { localVideoTrack?.setEnabled(enabled) }
    }

    fun switchCamera(onSwitched: (isFront: Boolean) -> Unit) {
        executor.execute {
            val capturer = videoCapturer as? CameraVideoCapturer ?: return@execute
            capturer.switchCamera(object : CameraVideoCapturer.CameraSwitchHandler {
                override fun onCameraSwitchDone(isFrontFacing: Boolean) {
                    isFrontCamera = isFrontFacing
                    localRenderer?.setMirror(isFrontFacing)
                    onSwitched(isFrontFacing)
                }

                override fun onCameraSwitchError(error: String?) {
                    listener?.onError("Camera switch failed: $error")
                }
            })
        }
    }

    fun peerConnectionForStats(): PeerConnection? = peerConnection

    /** Tears down media + peer connection on the executor thread. Safe to call repeatedly. */
    fun close() {
        executor.execute {
            runCatching { videoCapturer?.stopCapture() }
            runCatching { videoCapturer?.dispose() }
            videoCapturer = null

            localVideoTrack?.let { track -> localRenderer?.let { runCatching { track.removeSink(it) } } }
            remoteVideoTrack?.let { track -> remoteRenderer?.let { runCatching { track.removeSink(it) } } }
            remoteVideoTrack = null
            runCatching { videoSource?.dispose() }
            runCatching { audioSource?.dispose() }
            runCatching { surfaceTextureHelper?.dispose() }
            surfaceTextureHelper = null
            videoSource = null
            audioSource = null
            localVideoTrack = null
            localAudioTrack = null

            runCatching { peerConnection?.dispose() }
            peerConnection = null
        }
    }

    fun shutdown() {
        executor.execute {
            runCatching { factory?.dispose() }
            factory = null
            runCatching { eglBase.release() }
        }
    }

    private open class SimpleSdpObserver : SdpObserver {
        override fun onCreateSuccess(sdp: SessionDescription) {}
        override fun onSetSuccess() {}
        override fun onCreateFailure(error: String?) {
            Log.w(TAG, "SDP create failure: $error")
        }

        override fun onSetFailure(error: String?) {
            Log.w(TAG, "SDP set failure: $error")
        }
    }

    companion object {
        private const val TAG = "WebRTCManager"
    }
}
