package com.yet1other.bit.mesh.wire

import com.yet1other.bit.transport.PeerId
import kotlin.jvm.JvmInline

/** 8 random bytes per transmission attempt (architecture §5.7). Drives mesh dedup; never the message identity. */
@JvmInline value class PacketId(val value: Long)

/**
 * A packet type byte (architecture §5.5). Open on purpose: unknown types decode fine and are dropped by the router
 * (§5.9), and a debug-only module may name its own type (raw mode, ADR-027).
 */
@JvmInline
value class PacketType(val code: Int) {
    init {
        require(code in 0..0xFF) { "packet type is one byte" }
    }

    companion object {
        val Announce = PacketType(0x01)
        val LiveMessage = PacketType(0x03)
        val GroupMessage = PacketType(0x20)
        val NoiseHandshake = PacketType(0x10)
        val NoiseTransport = PacketType(0x11)
        val Fragment = PacketType(0x30)
        val FileChunk = PacketType(0x40)
    }
}

/**
 * One mesh packet (architecture §5.3). [initialTtl] and [hops] share the `ttl` byte; [signature] is present only for
 * signed packets (M3 onwards; M1 never signs).
 */
class MeshPacket(
    val type: PacketType,
    val initialTtl: Int,
    val hops: Int,
    val padded: Boolean,
    val fragmentOfSigned: Boolean,
    val timestampMs: Long,
    val packetId: PacketId,
    val sender: PeerId,
    val recipient: PeerId?,
    val payload: ByteArray,
    val signature: ByteArray?,
) {
    init {
        require(initialTtl in 1..MAX_TTL) { "initial TTL is 1..7" }
        require(hops in 0..initialTtl) { "hops is 0..initial TTL" }
        require(signature == null || signature.size == SIGNATURE_SIZE) { "signature is 64 bytes" }
    }

    /** This packet with [signature] (and SIGNED on the wire). */
    fun withSignature(signature: ByteArray): MeshPacket =
        MeshPacket(
            type,
            initialTtl,
            hops,
            padded,
            fragmentOfSigned,
            timestampMs,
            packetId,
            sender,
            recipient,
            payload,
            signature,
        )

    /** This packet with another hop count. The signature does not cover it. */
    fun withHops(hops: Int): MeshPacket =
        MeshPacket(
            type,
            initialTtl,
            hops,
            padded,
            fragmentOfSigned,
            timestampMs,
            packetId,
            sender,
            recipient,
            payload,
            signature,
        )

    val headerSize: Int
        get() = if (recipient != null) DIRECTED_HEADER else BROADCAST_HEADER

    val encodedSize: Int
        get() = headerSize + payload.size + (signature?.size ?: 0)

    override fun equals(other: Any?): Boolean =
        other is MeshPacket &&
            type == other.type &&
            initialTtl == other.initialTtl &&
            hops == other.hops &&
            padded == other.padded &&
            fragmentOfSigned == other.fragmentOfSigned &&
            timestampMs == other.timestampMs &&
            packetId == other.packetId &&
            sender == other.sender &&
            recipient == other.recipient &&
            payload.contentEquals(other.payload) &&
            (signature?.contentEquals(other.signature ?: return false) ?: (other.signature == null))

    override fun hashCode(): Int = packetId.hashCode() * 31 + payload.contentHashCode()

    override fun toString(): String = "MeshPacket(type=${type.code}, ttl=$initialTtl/$hops, size=$encodedSize)"

    companion object {
        const val VERSION = 1
        const val MAX_TTL = 7
        const val MAX_SIZE = 1_024
        const val BROADCAST_HEADER = 30
        const val DIRECTED_HEADER = 38
        const val SIGNATURE_SIZE = 64
    }
}
