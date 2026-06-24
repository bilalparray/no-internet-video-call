package com.offlinevideocall.data.encryption

import com.offlinevideocall.util.Constants
import com.offlinevideocall.util.toHex
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.PublicKey
import java.security.SecureRandom
import java.security.spec.ECGenParameterSpec
import java.security.spec.X509EncodedKeySpec
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Handles all cryptography for a single call session:
 *
 *  1. Generates an **ephemeral** EC (P-256) key pair per call — never persisted.
 *  2. Performs **ECDH** key agreement with the peer's public key to obtain a shared secret.
 *  3. Derives a 256-bit AES session key via **HKDF (HMAC-SHA256)** for Perfect Forward Secrecy.
 *  4. Encrypts/decrypts payloads with **AES-256-GCM** (authenticated encryption).
 *  5. Produces a short verification **fingerprint** from both public keys.
 *
 * The ephemeral private key lives only in memory and is destroyed via [destroy] when the call
 * ends, guaranteeing that recording the (encrypted) traffic cannot decrypt past sessions.
 *
 * This class is intentionally stateful and single-session: create one [EncryptionSession] per call.
 */
@Singleton
class EncryptionManager @Inject constructor() {

    private val secureRandom = SecureRandom()

    /** Begin a fresh, ephemeral session. Any previous session keys are discarded. */
    fun newSession(): EncryptionSession = EncryptionSession(secureRandom)

    /**
     * One call's worth of cryptographic state. Holds the ephemeral key pair and, once the
     * peer key is supplied, the derived AES session key.
     */
    class EncryptionSession internal constructor(private val secureRandom: SecureRandom) {

        private var keyPair: KeyPair? = generateEphemeralKeyPair()
        private var sessionKey: SecretKeySpec? = null
        private var peerPublicKeyEncoded: ByteArray? = null

        val localPublicKeyBytes: ByteArray
            get() = keyPair?.public?.encoded
                ?: error("Session already destroyed")

        val isReady: Boolean get() = sessionKey != null

        private fun generateEphemeralKeyPair(): KeyPair {
            val generator = KeyPairGenerator.getInstance("EC")
            generator.initialize(ECGenParameterSpec(Constants.EC_CURVE), secureRandom)
            return generator.generateKeyPair()
        }

        /**
         * Completes the handshake: derives the shared secret with the peer's public key and
         * stretches it into a 256-bit AES key using HKDF.
         */
        fun deriveSharedSecret(peerPublicKeyBytes: ByteArray) {
            val pair = keyPair ?: error("Session already destroyed")
            peerPublicKeyEncoded = peerPublicKeyBytes.copyOf()

            val peerPublicKey: PublicKey = KeyFactory.getInstance("EC")
                .generatePublic(X509EncodedKeySpec(peerPublicKeyBytes))

            val agreement = KeyAgreement.getInstance(Constants.KEY_AGREEMENT_ALGORITHM)
            agreement.init(pair.private)
            agreement.doPhase(peerPublicKey, true)
            val sharedSecret = agreement.generateSecret()

            // HKDF-Extract then Expand using a deterministic salt derived from both public keys
            // so both peers compute identical keys regardless of role.
            val salt = sortedKeySalt(pair.public.encoded, peerPublicKeyBytes)
            val derived = hkdf(
                ikm = sharedSecret,
                salt = salt,
                info = Constants.HKDF_INFO.toByteArray(),
                outLength = Constants.AES_KEY_LENGTH_BITS / 8,
            )
            sessionKey = SecretKeySpec(derived, Constants.AES_ALGORITHM)

            // Wipe the intermediate shared secret.
            sharedSecret.fill(0)
        }

        /**
         * AES-256-GCM encrypt. Returns IV (12 bytes) prepended to the ciphertext+tag so the
         * receiver can decrypt without a separate IV channel.
         */
        fun encrypt(plaintext: ByteArray): ByteArray {
            val key = sessionKey ?: error("Session key not derived yet")
            val iv = ByteArray(Constants.GCM_IV_LENGTH_BYTES).also(secureRandom::nextBytes)
            val cipher = Cipher.getInstance(Constants.AES_TRANSFORMATION)
            cipher.init(
                Cipher.ENCRYPT_MODE,
                key,
                GCMParameterSpec(Constants.GCM_TAG_LENGTH_BITS, iv),
            )
            val ciphertext = cipher.doFinal(plaintext)
            return iv + ciphertext
        }

        /** Inverse of [encrypt]; expects IV prepended to the ciphertext. */
        fun decrypt(ivAndCiphertext: ByteArray): ByteArray {
            val key = sessionKey ?: error("Session key not derived yet")
            require(ivAndCiphertext.size > Constants.GCM_IV_LENGTH_BYTES) { "Ciphertext too short" }
            val iv = ivAndCiphertext.copyOfRange(0, Constants.GCM_IV_LENGTH_BYTES)
            val ciphertext = ivAndCiphertext.copyOfRange(
                Constants.GCM_IV_LENGTH_BYTES,
                ivAndCiphertext.size,
            )
            val cipher = Cipher.getInstance(Constants.AES_TRANSFORMATION)
            cipher.init(
                Cipher.DECRYPT_MODE,
                key,
                GCMParameterSpec(Constants.GCM_TAG_LENGTH_BITS, iv),
            )
            return cipher.doFinal(ciphertext)
        }

        /**
         * A short, human-comparable fingerprint of the session, computed as SHA-256 over the
         * concatenation of both public keys (order-independent). Both peers display the same
         * value; users can compare out-of-band or via QR to detect MITM.
         */
        fun fingerprint(): String {
            val local = keyPair?.public?.encoded ?: return ""
            val peer = peerPublicKeyEncoded ?: return ""
            val ordered = if (compareBytes(local, peer) <= 0) local + peer else peer + local
            val digest = MessageDigest.getInstance("SHA-256").digest(ordered)
            // Take the first 8 bytes -> 16 hex chars grouped for readability.
            return digest.copyOf(8).toHex().uppercase().chunked(4).joinToString(" ")
        }

        /** Securely destroys ephemeral key material at end of call (Perfect Forward Secrecy). */
        fun destroy() {
            sessionKey?.encoded?.fill(0)
            sessionKey = null
            peerPublicKeyEncoded?.fill(0)
            peerPublicKeyEncoded = null
            keyPair = null
        }

        // ---- helpers ----

        private fun sortedKeySalt(a: ByteArray, b: ByteArray): ByteArray {
            val ordered = if (compareBytes(a, b) <= 0) a + b else b + a
            return MessageDigest.getInstance("SHA-256").digest(ordered)
        }

        private fun compareBytes(a: ByteArray, b: ByteArray): Int {
            val len = minOf(a.size, b.size)
            for (i in 0 until len) {
                val cmp = (a[i].toInt() and 0xFF) - (b[i].toInt() and 0xFF)
                if (cmp != 0) return cmp
            }
            return a.size - b.size
        }

        /** RFC 5869 HKDF using HMAC-SHA256. */
        private fun hkdf(ikm: ByteArray, salt: ByteArray, info: ByteArray, outLength: Int): ByteArray {
            val hmac = Mac.getInstance("HmacSHA256")
            // Extract
            hmac.init(SecretKeySpec(salt, "HmacSHA256"))
            val prk = hmac.doFinal(ikm)
            // Expand
            hmac.init(SecretKeySpec(prk, "HmacSHA256"))
            val result = ByteArray(outLength)
            var previousBlock = ByteArray(0)
            var generated = 0
            var counter = 1
            while (generated < outLength) {
                hmac.reset()
                hmac.update(previousBlock)
                hmac.update(info)
                hmac.update(counter.toByte())
                previousBlock = hmac.doFinal()
                val toCopy = minOf(previousBlock.size, outLength - generated)
                System.arraycopy(previousBlock, 0, result, generated, toCopy)
                generated += toCopy
                counter++
            }
            prk.fill(0)
            return result
        }
    }
}
