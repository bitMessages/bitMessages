package com.yet1other.bit.crypto

/**
 * The bind signature of ADR-029: `Ed25519(signingKey, "bitmessage/bind/1" ‖ h)`, h = the handshake hash right before
 * the payload is encrypted. It binds the signing key to this handshake and its static key.
 */
object IdentityProof {
    private val DOMAIN = "bitmessage/bind/1".encodeToByteArray()

    fun sign(signingPrivateKey: ByteArray, handshakeHash: ByteArray): ByteArray =
        Ed25519.sign(signingPrivateKey, DOMAIN + handshakeHash)

    fun verify(signingPublicKey: ByteArray, handshakeHash: ByteArray, signature: ByteArray): Boolean =
        Ed25519.verify(signingPublicKey, DOMAIN + handshakeHash, signature)
}
