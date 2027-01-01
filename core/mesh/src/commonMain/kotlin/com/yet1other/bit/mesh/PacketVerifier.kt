package com.yet1other.bit.mesh

import com.yet1other.bit.transport.PeerId

/**
 * The checks mesh needs before it delivers (and, from M3 phase 3, relays) a signed broadcast (ADR-011, ADR-018).
 * Implemented on the protocol side; mesh holds no crypto. Pure and fast: called on the router's coroutine.
 */
interface PacketVerifier {
    /** True if [signature] (64 B) is a valid Ed25519 signature of [signed] under [signingKey] (32 B). */
    fun verify(signingKey: ByteArray, signed: ByteArray, signature: ByteArray): Boolean

    /**
     * The `PeerId` these keys name: the first 8 bytes of `SHA-256("bitmessage/fp/1" ‖ noiseStaticKey ‖ signingKey)`
     * (ADR-018). An ANNOUNCE is taken only when this equals its sender, so nobody can announce their own keys under
     * someone else's id.
     */
    fun peerIdOf(noiseStaticKey: ByteArray, signingKey: ByteArray): PeerId

    /** SHA-256 of [bytes]: the lot that decides between two Live talks that start together. */
    fun digest(bytes: ByteArray): ByteArray
}
