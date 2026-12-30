package com.yet1other.bit.database.chat

/** Peers and their private chats. */
/**
 * Keys proven by a Noise handshake (ADR-029), and what the peer's app knows, as it said there; null: leave what is
 * stored.
 */
class ProvenPeer(
    val peerId: ByteArray,
    val fingerprint: ByteArray,
    val noiseKey: ByteArray,
    val signingKey: ByteArray,
    val capabilities: Int? = null,
)
