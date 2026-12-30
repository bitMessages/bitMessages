package com.yet1other.bit.crypto

import dev.whyoleg.cryptography.algorithms.ChaCha20Poly1305

/** ChaCha20-Poly1305 (RFC 8439) with a caller-chosen 12-byte nonce, as Noise uses it. */
object ChaChaPoly {
    const val TAG_SIZE = 16
    private val aead
        get() = platformProvider.get(ChaCha20Poly1305)

    /** ciphertext ‖ tag. */
    fun seal(key: ByteArray, nonce: ByteArray, ad: ByteArray, plaintext: ByteArray): ByteArray =
        aead
            .keyDecoder()
            .decodeFromByteArrayBlocking(ChaCha20Poly1305.Key.Format.RAW, key)
            .cipher()
            .encryptWithIvBlocking(nonce, plaintext, ad)

    /** The plaintext, or null when the tag does not match. Never throws. */
    fun open(key: ByteArray, nonce: ByteArray, ad: ByteArray, ciphertext: ByteArray): ByteArray? = runCatching {
        if (ciphertext.size < TAG_SIZE) return null
        aead
            .keyDecoder()
            .decodeFromByteArrayBlocking(ChaCha20Poly1305.Key.Format.RAW, key)
            .cipher()
            .decryptWithIvBlocking(nonce, ciphertext, ad)
    }
        .getOrNull()
}
