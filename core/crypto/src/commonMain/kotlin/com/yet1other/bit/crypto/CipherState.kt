package com.yet1other.bit.crypto

/**
 * Noise CipherState for the handshake (implicit nonces; transport uses [TransportCipher]). Its key array is its own,
 * and zeroed when the next one comes.
 */
internal class CipherState {
    var key: ByteArray? = null
        private set

    private var nonce = 0L

    /** Takes [k] for itself. */
    fun initializeKey(k: ByteArray) {
        destroy()
        key = k
        nonce = 0
    }

    fun encryptWithAd(ad: ByteArray, plaintext: ByteArray): ByteArray {
        val k = key ?: return plaintext
        return ChaChaPoly.seal(k, noiseNonce(nonce++), ad, plaintext)
    }

    fun decryptWithAd(ad: ByteArray, ciphertext: ByteArray): ByteArray? {
        val k = key ?: return ciphertext
        val plaintext = ChaChaPoly.open(k, noiseNonce(nonce), ad, ciphertext) ?: return null
        nonce++
        return plaintext
    }

    fun destroy() {
        key?.fill(0)
    }

    fun copy(): CipherState =
        CipherState().also {
            it.key = key?.copyOf()
            it.nonce = nonce
        }
}
