package com.offlinevideocall.data.signaling

import android.util.Base64
import android.util.Log
import com.offlinevideocall.data.encryption.EncryptionManager
import com.offlinevideocall.data.signaling.model.SignalingMessage
import com.offlinevideocall.data.signaling.model.SignalingType
import com.offlinevideocall.util.Constants
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Custom, internet-free signaling channel built on a local TCP socket established over the
 * Wi-Fi Direct link.
 *
 * Roles:
 *  - **Group owner** acts as the [ServerSocket] host.
 *  - **Client** connects to the group owner's IP.
 *
 * Security: immediately after the socket opens, peers exchange ephemeral ECDH public keys
 * (the only cleartext message). All subsequent messages are AES-256-GCM encrypted and framed
 * as newline-delimited JSON `{"enc": "<base64>"}`.
 */
@Singleton
class SignalingManager @Inject constructor(
    private val encryptionManager: EncryptionManager,
) {

    enum class State { DISCONNECTED, CONNECTING, HANDSHAKING, READY, LOST }

    private val _state = MutableStateFlow(State.DISCONNECTED)
    val state: StateFlow<State> = _state.asStateFlow()

    private val _incoming = MutableSharedFlow<SignalingMessage>(extraBufferCapacity = 32)
    val incoming: SharedFlow<SignalingMessage> = _incoming.asSharedFlow()

    /** Peer's advertised device name, captured during key exchange. */
    @Volatile
    var peerDeviceName: String = "Unknown"
        private set

    private var scope: CoroutineScope? = null
    private var serverSocket: ServerSocket? = null
    private var socket: Socket? = null
    private var writer: BufferedWriter? = null
    private var reader: BufferedReader? = null

    private var session: EncryptionManager.EncryptionSession? = null
    private val lastInboundAt = AtomicLong(0L)
    private var localDeviceName: String = "Android"

    /**
     * Starts the signaling channel. Returns once the encrypted channel is READY or throws
     * on failure. Suspend-friendly; the read/heartbeat loops continue on the internal scope.
     */
    suspend fun start(isGroupOwner: Boolean, groupOwnerAddress: String, deviceName: String) {
        stop() // ensure a clean slate
        localDeviceName = deviceName
        val newScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        scope = newScope
        session = encryptionManager.newSession()
        _state.value = State.CONNECTING

        withContext(Dispatchers.IO) {
            socket = if (isGroupOwner) acceptIncoming() else connectToOwner(groupOwnerAddress)
            val s = socket ?: error("Socket not established")
            s.tcpNoDelay = true
            writer = BufferedWriter(OutputStreamWriter(s.getOutputStream(), Charsets.UTF_8))
            reader = BufferedReader(InputStreamReader(s.getInputStream(), Charsets.UTF_8))
        }

        performHandshake()

        lastInboundAt.set(System.currentTimeMillis())
        newScope.launch { readLoop() }
        newScope.launch { heartbeatLoop() }
        newScope.launch { connectionWatchdog() }
    }

    private fun acceptIncoming(): Socket {
        // Create unbound first so SO_REUSEADDR is set before bind (avoids "address in use"
        // when a previous call's socket is still in TIME_WAIT).
        val server = ServerSocket()
        server.reuseAddress = true
        server.bind(InetSocketAddress(Constants.SIGNALING_PORT))
        serverSocket = server
        return server.accept()
    }

    /**
     * Connects to the group owner. After a Wi-Fi Direct group forms, the owner's server socket may
     * not be listening yet (and the local IP interface may need a moment), so we retry until the
     * connect window elapses instead of failing on the first refused connection.
     */
    private fun connectToOwner(address: String): Socket {
        val deadline = System.currentTimeMillis() + Constants.SIGNALING_CONNECT_RETRY_WINDOW_MS
        var lastError: Exception? = null
        while (System.currentTimeMillis() < deadline) {
            try {
                val s = Socket()
                s.connect(InetSocketAddress(address, Constants.SIGNALING_PORT), 3_000)
                return s
            } catch (e: Exception) {
                lastError = e
                Log.d(TAG, "Owner not reachable yet, retrying: ${e.message}")
                Thread.sleep(500)
            }
        }
        throw lastError ?: java.io.IOException("Unable to connect to group owner at $address")
    }

    /** Sends our public key in cleartext, waits for the peer's, then derives the session key. */
    private suspend fun performHandshake() = withContext(Dispatchers.IO) {
        _state.value = State.HANDSHAKING
        val currentSession = session ?: error("No session")

        val ourKey = Base64.encodeToString(currentSession.localPublicKeyBytes, Base64.NO_WRAP)
        writeLine(SignalingMessage.KeyExchange(ourKey, localDeviceName).toJson().toString())

        // First inbound line must be the peer's KEY_EXCHANGE (cleartext).
        val firstLine = reader?.readLine() ?: error("Peer closed during handshake")
        val json = JSONObject(firstLine)
        val message = SignalingMessage.fromJson(json)
        require(message is SignalingMessage.KeyExchange) { "Expected KEY_EXCHANGE, got ${message.type}" }

        peerDeviceName = message.deviceName
        val peerKeyBytes = Base64.decode(message.publicKeyBase64, Base64.NO_WRAP)
        currentSession.deriveSharedSecret(peerKeyBytes)
        _state.value = State.READY
        Log.i(TAG, "Secure signaling channel established. Fingerprint=${currentSession.fingerprint()}")
    }

    /** Encrypts and sends a typed signaling message. */
    suspend fun send(message: SignalingMessage) = withContext(Dispatchers.IO) {
        val currentSession = session ?: return@withContext
        if (!currentSession.isReady) return@withContext
        val plaintext = message.toJson().toString().toByteArray(Charsets.UTF_8)
        val encrypted = currentSession.encrypt(plaintext)
        val envelope = JSONObject().put("enc", Base64.encodeToString(encrypted, Base64.NO_WRAP))
        runCatching { writeLine(envelope.toString()) }
            .onFailure { Log.w(TAG, "Failed to send ${message.type}", it) }
    }

    private fun writeLine(line: String) {
        val w = writer ?: return
        synchronized(w) {
            w.write(line)
            w.write("\n")
            w.flush()
        }
    }

    private suspend fun readLoop() {
        val r = reader ?: return
        try {
            while (scope?.isActiveSafe() == true) {
                val line = r.readLine() ?: break
                lastInboundAt.set(System.currentTimeMillis())
                handleLine(line)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Read loop ended", e)
        }
        markLost()
    }

    private suspend fun handleLine(line: String) {
        val json = JSONObject(line)
        val message: SignalingMessage = if (json.has("enc")) {
            val currentSession = session ?: return
            val decrypted = currentSession.decrypt(Base64.decode(json.getString("enc"), Base64.NO_WRAP))
            SignalingMessage.fromJson(JSONObject(String(decrypted, Charsets.UTF_8)))
        } else {
            SignalingMessage.fromJson(json)
        }
        if (message.type == SignalingType.HEARTBEAT) return // internal keep-alive only
        _incoming.emit(message)
    }

    private suspend fun heartbeatLoop() {
        while (scope?.isActiveSafe() == true) {
            delay(Constants.HEARTBEAT_INTERVAL_MS)
            if (_state.value == State.READY) send(SignalingMessage.Heartbeat)
        }
    }

    private suspend fun connectionWatchdog() {
        while (scope?.isActiveSafe() == true) {
            delay(Constants.HEARTBEAT_INTERVAL_MS)
            val silent = System.currentTimeMillis() - lastInboundAt.get()
            if (_state.value == State.READY && silent > Constants.CONNECTION_LOST_TIMEOUT_MS) {
                Log.w(TAG, "No inbound traffic for ${silent}ms -> connection lost")
                markLost()
                break
            }
        }
    }

    private fun markLost() {
        if (_state.value == State.LOST || _state.value == State.DISCONNECTED) return
        _state.value = State.LOST
        scope?.launch { _incoming.emit(SignalingMessage.ConnectionLost) }
    }

    /** Returns the session fingerprint, or empty string before handshake completes. */
    fun fingerprint(): String = session?.fingerprint().orEmpty()

    /** Closes sockets and destroys ephemeral key material. */
    fun stop() {
        runCatching { writer?.flush() }
        runCatching { socket?.close() }
        runCatching { serverSocket?.close() }
        session?.destroy()
        session = null
        socket = null
        serverSocket = null
        writer = null
        reader = null
        scope?.cancel()
        scope = null
        if (_state.value != State.LOST) _state.value = State.DISCONNECTED
    }

    private fun CoroutineScope.isActiveSafe(): Boolean = (coroutineContext[Job]?.isActive ?: false)

    companion object {
        private const val TAG = "SignalingManager"
    }
}
