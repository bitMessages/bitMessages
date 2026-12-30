package com.yet1other.bit.mesh.wire

import com.yet1other.bit.common.bytes.Decoded
import com.yet1other.bit.common.bytes.decodeTotal
import com.yet1other.bit.common.bytes.malformed
import com.yet1other.bit.mesh.wire.Tlv.readAll

/**
 * The payload of an ANNOUNCE packet (architecture §5.5, ADR-018): who the sender is, signed by the sender. No neighbor
 * lists, capabilities or status text (ADR-018).
 *
 * TLV: 0x01 nickname (1..32 B UTF-8), 0x82 noiseStaticKey (32), 0x83 signingKey (32), 0x04 announceSeq (4, unsigned
 * big-endian). These four are required (ADR-033 §1): the TLV number class only says what an older receiver does with an
 * unknown type. 0x05 avatarSeed is optional ([AvatarSeedTlv]).
 */
class Announce(
    val nickname: String,
    val noiseStaticKey: ByteArray,
    val signingKey: ByteArray,
    /** 0..2^32-1; strictly increasing per sender across restarts (ADR-033 §2, kept by messaging). */
    val announceSeq: Long,
    /**
     * The sender's avatar, 3 bytes, unchecked (ADR-055 §3). Null: an older build, or a length this one does not know.
     */
    val avatarSeed: Int? = null,
) : SignedBroadcast {
    override val type: PacketType
        get() = PacketType.Announce

    init {
        require(nickname.isNotEmpty() && nickname.encodeToByteArray().size <= MAX_NICKNAME_BYTES) {
            "nickname is 1..$MAX_NICKNAME_BYTES B"
        }
        require(noiseStaticKey.size == KEY_SIZE) { "noise static key is $KEY_SIZE bytes" }
        require(signingKey.size == KEY_SIZE) { "signing key is $KEY_SIZE bytes" }
        require(announceSeq in 0..MAX_SEQ) { "announce seq is 4 bytes unsigned" }
        require(avatarSeed == null || AvatarSeedTlv.isSeed(avatarSeed)) { "an avatar seed is 3 bytes" }
    }

    override fun encode(): ByteArray =
        Tlv.Writer()
            .apply {
                put(NICKNAME, nickname.encodeToByteArray())
                put(NOISE_STATIC_KEY, noiseStaticKey)
                put(SIGNING_KEY, signingKey)
                put(ANNOUNCE_SEQ, ByteArray(4) { i -> (announceSeq ushr (24 - 8 * i)).toByte() })
                avatarSeed?.let { put(AvatarSeedTlv.TYPE, AvatarSeedTlv.encode(it)) }
            }
            .toByteArray()

    /** The same identity keys (everything else may differ). */
    fun sameKeys(other: Announce): Boolean =
        noiseStaticKey.contentEquals(other.noiseStaticKey) && signingKey.contentEquals(other.signingKey)

    override fun equals(other: Any?): Boolean =
        other is Announce &&
            nickname == other.nickname &&
            noiseStaticKey.contentEquals(other.noiseStaticKey) &&
            signingKey.contentEquals(other.signingKey) &&
            announceSeq == other.announceSeq &&
            avatarSeed == other.avatarSeed

    override fun hashCode(): Int = signingKey.contentHashCode()

    /** No key bytes: logs may print it. */
    override fun toString(): String = "Announce(nickname=${nickname.length} chars, seq=$announceSeq)"

    companion object {
        const val NICKNAME = 0x01
        const val NOISE_STATIC_KEY = 0x82
        const val SIGNING_KEY = 0x83
        const val ANNOUNCE_SEQ = 0x04

        const val MAX_NICKNAME_BYTES = 32
        const val KEY_SIZE = 32
        const val MAX_SEQ = 0xFFFF_FFFFL

        private val LIMITS =
            mapOf(
                NICKNAME to MAX_NICKNAME_BYTES,
                NOISE_STATIC_KEY to KEY_SIZE,
                SIGNING_KEY to KEY_SIZE,
                ANNOUNCE_SEQ to 4,
                AvatarSeedTlv.TYPE to AvatarSeedTlv.LIMIT,
            )

        fun decode(bytes: ByteArray): Decoded<Announce> =
            decodeTotal(bytes) {
                val tlv = readAll(LIMITS)
                val nickname = tlv[NICKNAME] ?: malformed("missing nickname")
                if (nickname.isEmpty()) malformed("empty nickname")
                val noise = tlv[NOISE_STATIC_KEY] ?: malformed("missing noise static key")
                val signing = tlv[SIGNING_KEY] ?: malformed("missing signing key")
                val seq = (tlv[ANNOUNCE_SEQ] ?: malformed("missing announce seq")).exactly(4, "announce seq")
                Announce(
                    nickname = utf8(nickname, "nickname"),
                    noiseStaticKey = noise.exactly(KEY_SIZE, "noise static key"),
                    signingKey = signing.exactly(KEY_SIZE, "signing key"),
                    announceSeq = seq.fold(0L) { acc, byte -> (acc shl 8) or (byte.toLong() and 0xFF) },
                    avatarSeed = AvatarSeedTlv.decode(tlv[AvatarSeedTlv.TYPE]),
                )
            }
    }
}
