package com.yet1other.bit.protocol

import com.yet1other.bit.transport.PeerId

/**
 * A peer whose `PeerId` the handshake proved: fingerprint = SHA-256(domain ‖ noiseKey ‖ signingKey). [epoch] names this
 * session (first 4 bytes of the handshake hash, never 0): hop acks carry it (ADR-028).
 */
class EstablishedPeer(
    val peer: PeerId,
    val fingerprint: ByteArray,
    val noiseKey: ByteArray,
    val signingKey: ByteArray,
    val epoch: Int = 0,
    /** What the peer's app understands beyond M2, from its handshake payload. */
    val capabilities: PeerCapabilities = PeerCapabilities.NONE,
)
