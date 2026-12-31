package com.yet1other.bit.mesh.wire

import com.yet1other.bit.common.bytes.Decoded

object Fragments {
    /** A fragment packet carries at most 960 B of payload, its own 13 B header included (§5.6). */
    const val MAX_FRAGMENT_PAYLOAD = 960
    const val MAX_DATA = MAX_FRAGMENT_PAYLOAD - FragmentPayload.HEADER
    const val MAX_MESSAGE = 64 * 1024
    const val MAX_COUNT = (MAX_MESSAGE + MAX_DATA - 1) / MAX_DATA

    /**
     * From this many fragments on a packet is large: it goes behind small ones on every link. The longest text (4 096
     * B) has 5 fragments, a full part of a voice note 9.
     */
    const val LARGE_COUNT = 6

    fun isLarge(fragments: Int): Boolean = fragments >= LARGE_COUNT

    /** The same for a relay, from the FRAGMENT [payload] of another phone. */
    fun isPartOfLarge(payload: ByteArray): Boolean =
        (FragmentPayload.decode(payload) as? Decoded.Ok)?.value?.count?.let(::isLarge) ?: false

    /** Whether [payload] of a packet with [recipient] fits one packet without fragments. */
    fun fitsOnePacket(payloadSize: Int, directed: Boolean): Boolean =
        payloadSize + (if (directed) MeshPacket.DIRECTED_HEADER else MeshPacket.BROADCAST_HEADER) <= MeshPacket.MAX_SIZE

    /** Splits [payload] into fragment payloads, in index order. */
    fun split(fragmentId: Long, originalType: PacketType, payload: ByteArray): List<FragmentPayload> {
        require(payload.size <= MAX_MESSAGE) { "message over 64 KiB" }
        val chunks = payload.toList().chunked(MAX_DATA).map { it.toByteArray() }
        require(chunks.size >= 2) { "one packet is enough" }
        return chunks.mapIndexed { index, chunk ->
            FragmentPayload(fragmentId, index, chunks.size, originalType, chunk)
        }
    }
}
