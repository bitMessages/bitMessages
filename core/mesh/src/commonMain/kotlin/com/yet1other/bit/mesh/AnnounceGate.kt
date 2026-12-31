package com.yet1other.bit.mesh

import com.yet1other.bit.transport.PeerId

/**
 * The protocol side's decision on an ANNOUNCE (ADR-033 §3). Mesh asks only after the signature verified, the keys name
 * the sender, the keys match any already kept for the sender, and the sequence is higher. The protocol side compares
 * the signing key with the one bound in the handshake (ADR-029) when a session exists, and pins the keys to the
 * `PeerId`. A refused announce is dropped (`bad_signature_drops`) and the kept one stays; live messages are verified
 * only with keys this gate accepted. Called on the router's coroutine: fast, thread-safe, no suspension.
 */
interface AnnounceGate {
    fun accept(sender: PeerId, noiseStaticKey: ByteArray, signingKey: ByteArray): Boolean

    /**
     * True while an established session with [peer] exists. With a Ready link, this is what "in range" means for the
     * pinned announce cache (ADR-033 §4).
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
     * Such a peer is never evicted from the broadcast seen-set; everyone else is, the newest first-seen first, when a
     * pool or the set is full. Called on the router's coroutine for each eviction candidate: O(1), thread-safe, no
     * suspension, no database read (the answer is mirrored in memory by the side that implements it, from the chat,
     * contact and verification tables). The default answers false until 1.3 implements it; a neighbour that is not
     * known is protected only by having been seen before the flood, also after 1.3.
     *
     * The 1.3 negative test: a peer that only announced, only completed a handshake, or only sent messages is not
     * known.
     */
    fun isKnownPeer(peer: PeerId): Boolean = false
}
