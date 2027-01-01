package com.yet1other.bit.mesh

import com.yet1other.bit.common.bytes.readLongAt
import com.yet1other.bit.mesh.wire.PacketCodec
import com.yet1other.bit.transport.PeerId

/**
 * Stand-ins for Ed25519 and the fingerprint (the protocol side implements the real ones). The "signature" is the
 * signing key followed by a 32-byte digest of the signed bytes, so a changed byte or another key fails [verify]. Not a
 * security property, only a test double that is sensitive to every byte.
 */
object FakeCrypto : PacketVerifier {
    fun signature(signingKey: ByteArray, bytes: ByteArray): ByteArray = signingKey + digest(bytes)

    override fun verify(signingKey: ByteArray, signed: ByteArray, signature: ByteArray): Boolean =
        signature.contentEquals(signature(signingKey, signed))

    override fun peerIdOf(noiseStaticKey: ByteArray, signingKey: ByteArray): PeerId =
        PeerId(noiseStaticKey.readLongAt(0) xor signingKey.readLongAt(0))

    override fun digest(bytes: ByteArray): ByteArray =
        ByteArray(32) { i ->
            var h = 0x9E3779B9L * (i + 1)
            for (b in bytes) h = (h xor (b.toLong() and 0xFF)) * 0x100000001B3L
            // The last bytes moved only the low bits so far: without this a changed last byte could keep the digest.
            h = (h xor (h ushr 33)) * -0x00AE502812AA7333L
            (h ushr 24).toByte()
        }
}

/** One fake identity: its keys, its `PeerId` (from [FakeCrypto.peerIdOf]) and a signer. */
class FakeIdentity(val noiseStaticKey: ByteArray, val signingKey: ByteArray) : PacketSigner {
    /** Distinct keys and `PeerId` for every [seed] (its 4 bytes lead the noise key). */
    constructor(
        seed: Int,
    ) : this(
        ByteArray(32) { if (it < 4) (seed ushr (24 - 8 * it)).toByte() else (seed * 7 + it).toByte() },
        ByteArray(32) { if (it < 4) 0x55 else (seed * 13 + it * 3).toByte() },
    )

    override val self: PeerId = FakeCrypto.peerIdOf(noiseStaticKey, signingKey)

    override fun sign(bytes: ByteArray): ByteArray {
        val label = PacketCodec.SIGNATURE_LABEL
        require(bytes.size >= label.size && bytes.copyOf(label.size).contentEquals(label)) {
            "ADR-032: packet label only"
        }
        return FakeCrypto.signature(signingKey, bytes)
    }

    companion object {
        /**
         * Keys of [seed] whose `PeerId` under [FakeCrypto] is [target]'s: the stand-in for a 64-bit second preimage of
         * the truncated fingerprint (ADR-018), trivial with the fake.
         */
        fun collidingWith(target: FakeIdentity, seed: Int): FakeIdentity {
            val signing = FakeIdentity(seed).signingKey
            val noise = ByteArray(32) { (seed + it).toByte() }
            for (i in 0 until 8) noise[i] = (target.self.toBytes()[i].toInt() xor signing[i].toInt()).toByte()
            return FakeIdentity(noise, signing)
        }
    }
}

/** The protocol side's announce decision (ADR-033 §3), scripted by the test. */
class FakeGate(var accepts: (PeerId) -> Boolean = { true }) : AnnounceGate {
    val asked = mutableListOf<PeerId>()

    /** Peers with an established session. */
    var sessions: Set<PeerId> = emptySet()

    override fun hasSession(peer: PeerId): Boolean = peer in sessions

    /**
     * Peers the user has a relationship with (sent messages, contact, verified key): never evicted from the broadcast
     * seen-set.
     */
    var known: Set<PeerId> = emptySet()

    override fun isKnownPeer(peer: PeerId): Boolean = peer in known

    override fun accept(sender: PeerId, noiseStaticKey: ByteArray, signingKey: ByteArray): Boolean {
        asked += sender
        return accepts(sender)
    }
}
