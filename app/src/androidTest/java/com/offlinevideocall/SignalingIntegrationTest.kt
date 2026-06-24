package com.offlinevideocall

import com.offlinevideocall.data.encryption.EncryptionManager
import com.offlinevideocall.data.signaling.SignalingManager
import com.offlinevideocall.data.signaling.model.SignalingMessage
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * End-to-end integration test for the encrypted signaling channel. It spins up a "group owner"
 * (server) and a "client" SignalingManager over the loopback interface, completes the ECDH
 * handshake, and verifies that an encrypted [SignalingMessage.CallRequest] is delivered and
 * decrypted correctly — and that both sides compute the same verification fingerprint.
 *
 * Runs as an instrumented test because it relies on the real android.util.Base64 / JSONObject.
 */
class SignalingIntegrationTest {

    @Test
    fun encryptedSignalingHandshakeAndMessageDelivery() = runBlocking {
        val server = SignalingManager(EncryptionManager())
        val client = SignalingManager(EncryptionManager())

        try {
            withTimeout(15_000) {
                // Server (group owner) starts listening; client connects to loopback.
                val serverStart = async {
                    server.start(isGroupOwner = true, groupOwnerAddress = "", deviceName = "Owner")
                }
                // Give the ServerSocket a moment to bind before connecting.
                delay(500)
                val clientStart = async {
                    client.start(
                        isGroupOwner = false,
                        groupOwnerAddress = "127.0.0.1",
                        deviceName = "Client",
                    )
                }
                serverStart.await()
                clientStart.await()

                // Both channels must reach READY.
                assertEquals(SignalingManager.State.READY, server.state.value)
                assertEquals(SignalingManager.State.READY, client.state.value)

                // Fingerprints must match (MITM detection guarantee).
                assertEquals(server.fingerprint(), client.fingerprint())
                assertTrue(server.fingerprint().isNotBlank())

                // Peer names captured during handshake.
                assertEquals("Client", server.peerDeviceName)
                assertEquals("Owner", client.peerDeviceName)

                // Encrypted message delivery: server -> client.
                val received = async { client.incoming.first() }
                // Ensure the collector has subscribed before emitting (SharedFlow has no replay).
                delay(300)
                server.send(SignalingMessage.CallRequest("Owner"))
                val message = received.await()

                assertTrue(message is SignalingMessage.CallRequest)
                assertEquals("Owner", (message as SignalingMessage.CallRequest).callerName)
            }
        } finally {
            server.stop()
            client.stop()
        }
    }
}
