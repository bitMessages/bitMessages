package com.yet1other.bit.mesh

import com.yet1other.bit.transport.PeerId

/**
 * Hands mesh the local identity for signed broadcasts without exposing the private key (architecture §2.2).
 * Implemented on the protocol side over the identity signing key (Ed25519). Called on the caller's thread of
 * [MeshRouter.broadcast]; must not block for long and must not suspend.
 */
interface PacketSigner {
    /** Our `PeerId`: the first 8 bytes of our fingerprint (ADR-018). Every packet we sign names it as sender. */
    val self: PeerId

    /**
     * A 64-byte Ed25519 signature over [bytes] ([com.yet1other.bit.mesh.wire.PacketCodec.signedBytes]). ADR-032:
     * [bytes] always start with `"bitmessage/pkt/1"`; the implementation refuses (throws) anything else, so this is
     * not a general signing oracle on the identity key.
     */
    fun sign(bytes: ByteArray): ByteArray
}

/**
 * The checks mesh needs before it delivers (and, from M3 phase 3, relays) a signed broadcast (ADR-011, ADR-018).
 * Implemented on the protocol side; mesh holds no crypto. Pure and fast: called on the router's coroutine.
 */
interface PacketVerifier {
    /** True if [signature] (64 B) is a valid Ed25519 signature of [signed] under [signingKey] (32 B). */
    fun verify(signingKey: ByteArray, signed: ByteArray, signature: ByteArray): Boolean

    /**
     * The `PeerId` these keys name: the first 8 bytes of `SHA-256("bitmessage/fp/1" ‖ noiseStaticKey ‖
     * signingKey)` (ADR-018). An ANNOUNCE is taken only when this equals its sender, so nobody can announce
     * their own keys under someone else's id.
     */
    fun peerIdOf(noiseStaticKey: ByteArray, signingKey: ByteArray): PeerId
}

/**
 * The protocol side's decision on an ANNOUNCE (ADR-033 §3). Mesh asks only after the signature verified, the keys
 * name the sender, the keys match any already kept for the sender, and the sequence is higher. The protocol side
 * compares the signing key with the one bound in the handshake (ADR-029) when a session exists, and pins the keys
 * to the `PeerId`. A refused announce is dropped (`bad_signature_drops`) and the kept one stays; live messages are
 * verified only with keys this gate accepted. Called on the router's coroutine: fast, thread-safe, no suspension.
 */
interface AnnounceGate {
    fun accept(sender: PeerId, noiseStaticKey: ByteArray, signingKey: ByteArray): Boolean

    /**
     * True while an established session with [peer] exists. With a Ready link, this is what "in range" means for
     * the pinned announce cache (ADR-033 §4).
     */
    fun hasSession(peer: PeerId): Boolean

    /**
     * True only for a peer the user has a relationship with (Ruslan's decision, re-review 5 U1):
     * - a private chat where the user sent at least one message;
     * - a contact the user added;
     * - a key the user verified.
     *
     * Never true for anything an attacker can produce alone:
     * - a key the protocol side pinned (it pins every accepted announce);
     * - an automatic session (a handshake);
     * - incoming chat history alone (anyone can message the user).
     *
     * Such a peer is never evicted from the broadcast seen-set; everyone else is, the newest first-seen first, when
     * a pool or the set is full. Called on the router's coroutine for each eviction candidate: O(1), thread-safe, no
     * suspension, no database read (the answer is mirrored in memory by the side that implements it, from the chat,
     * contact and verification tables). The default answers false until 1.3 implements it; a neighbour that is not
     * known is protected only by having been seen before the flood, also after 1.3.
     *
     * The 1.3 negative test: a peer that only announced, only completed a handshake, or only sent messages is not
     * known.
     */
    fun isKnownPeer(peer: PeerId): Boolean = false
}
