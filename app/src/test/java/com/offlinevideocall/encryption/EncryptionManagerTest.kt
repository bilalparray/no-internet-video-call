package com.offlinevideocall.encryption

import com.offlinevideocall.data.encryption.EncryptionManager
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Validates the end-to-end-encryption primitives. These run on the plain JVM because
 * [EncryptionManager] uses only the Java Cryptography Architecture (no Android APIs).
 */
class EncryptionManagerTest {

    private lateinit var manager: EncryptionManager

    @Before
    fun setup() {
        manager = EncryptionManager()
    }

    @Test
    fun `two parties derive an identical session key and can talk both ways`() {
        val alice = manager.newSession()
        val bob = manager.newSession()

        // Exchange public keys and derive the shared secret.
        alice.deriveSharedSecret(bob.localPublicKeyBytes)
        bob.deriveSharedSecret(alice.localPublicKeyBytes)

        assertTrue(alice.isReady)
        assertTrue(bob.isReady)

        val message = "CALL_REQUEST from Alice".toByteArray()
        val ciphertext = alice.encrypt(message)
        // Ciphertext must differ from plaintext (sanity) and be decryptable by Bob.
        assertNotEquals(message.toList(), ciphertext.toList())
        assertArrayEquals(message, bob.decrypt(ciphertext))

        // Reverse direction also works (symmetric session key).
        val reply = "CALL_ACCEPT".toByteArray()
        assertArrayEquals(reply, alice.decrypt(bob.encrypt(reply)))
    }

    @Test
    fun `fingerprints match on both sides`() {
        val alice = manager.newSession()
        val bob = manager.newSession()
        alice.deriveSharedSecret(bob.localPublicKeyBytes)
        bob.deriveSharedSecret(alice.localPublicKeyBytes)

        assertEquals(alice.fingerprint(), bob.fingerprint())
        assertTrue(alice.fingerprint().isNotBlank())
    }

    @Test
    fun `each session uses fresh ephemeral keys (perfect forward secrecy)`() {
        val first = manager.newSession()
        val second = manager.newSession()
        // Different ephemeral key pairs => different public keys.
        assertNotEquals(
            first.localPublicKeyBytes.toList(),
            second.localPublicKeyBytes.toList(),
        )
    }

    @Test(expected = Exception::class)
    fun `tampered ciphertext fails GCM authentication`() {
        val alice = manager.newSession()
        val bob = manager.newSession()
        alice.deriveSharedSecret(bob.localPublicKeyBytes)
        bob.deriveSharedSecret(alice.localPublicKeyBytes)

        val ciphertext = alice.encrypt("secret".toByteArray())
        ciphertext[ciphertext.size - 1] = (ciphertext[ciphertext.size - 1] + 1).toByte()
        // Should throw AEADBadTagException because GCM authentication fails.
        bob.decrypt(ciphertext)
    }

    @Test
    fun `destroy clears session readiness`() {
        val session = manager.newSession()
        val peer = manager.newSession()
        session.deriveSharedSecret(peer.localPublicKeyBytes)
        assertTrue(session.isReady)
        session.destroy()
        assertFalse(session.isReady)
    }
}
