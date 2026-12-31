package com.yet1other.bit.vault

import com.yet1other.bit.crypto.Fingerprint
import com.yet1other.bit.crypto.KeyPair

/**
 * The identity: an X25519 static key pair (Noise) and an Ed25519 signing key pair. The fingerprint and the `PeerId`
 * derive from the two public keys (ADR-018). Never printed.
 */
class IdentityKeys(val noiseStatic: KeyPair, val signing: KeyPair) {
    val fingerprint: ByteArray = Fingerprint.of(noiseStatic.publicKey, signing.publicKey)

    /** First 8 bytes of the fingerprint. */
    val peerId: ByteArray
        get() = fingerprint.copyOf(PEER_ID_SIZE)

    override fun toString(): String = "IdentityKeys(***)"

    companion object {
        const val PEER_ID_SIZE = Fingerprint.PEER_ID_SIZE
    }
}
