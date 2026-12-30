package com.yet1other.bit.mesh.wire

import com.yet1other.bit.common.bytes.Decoded
import com.yet1other.bit.common.bytes.bytes
import com.yet1other.bit.common.bytes.decodeTotal
import com.yet1other.bit.common.bytes.malformed
import com.yet1other.bit.common.bytes.rest
import com.yet1other.bit.common.bytes.s64
import com.yet1other.bit.common.bytes.u16
import com.yet1other.bit.common.bytes.u8
import com.yet1other.bit.transport.PeerId
import kotlinx.io.Buffer
import kotlinx.io.readByteArray

/** FRAGMENT payload (architecture §5.5, §5.6): `fragmentId(8) index(2) count(2) origType(1) bytes`. */
data class FragmentPayload(
    val fragmentId: Long,
    val index: Int,
    val count: Int,
    val originalType: PacketType,
    val bytes: ByteArray,
) {
    fun encode(): ByteArray =
        Buffer()
            .apply {
                writeLong(fragmentId)
                writeShort(index.toShort())
                writeShort(count.toShort())
                writeByte(originalType.code.toByte())
                write(bytes)
            }
            .readByteArray()

    override fun equals(other: Any?): Boolean =
        other is FragmentPayload &&
            fragmentId == other.fragmentId &&
            index == other.index &&
            count == other.count &&
            originalType == other.originalType &&
            bytes.contentEquals(other.bytes)

    override fun hashCode(): Int = (fragmentId.hashCode() * 31 + index) * 31 + bytes.contentHashCode()

    companion object {
        const val HEADER = 13

        fun decode(payload: ByteArray): Decoded<FragmentPayload> =
            decodeTotal(payload) {
                val id = s64("fragmentId")
                val index = u16("index")
                val count = u16("count")
                val type = PacketType(u8("origType"))
                if (count !in 2..Fragments.MAX_COUNT || index >= count) malformed("fragment index/count")
                if (type == PacketType.Fragment) malformed("nested fragment")
                val data = rest()
                if (data.isEmpty() || data.size > Fragments.MAX_DATA) malformed("fragment data size")
                FragmentPayload(id, index, count, type, data)
            }
    }
}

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

/** A packet put back together from its fragments. [packetId] is the fragment id. */
data class Reassembled(
    val type: PacketType,
    val sender: PeerId,
    val recipient: PeerId?,
    val hops: Int,
    val timestampMs: Long,
    val packetId: PacketId,
    val payload: ByteArray,
    /** The packet id of every fragment that carried it, in index order. */
    val parts: List<PacketId> = listOf(packetId),
)

/**
 * Receiver-side reassembly (§5.6): at most [perSender] assemblies per sender and [total] in all, each dropped
 * [timeoutMs] after its first fragment, at most 64 KiB. When full, the oldest assembly goes first. Time is an input
 * ([nowMs]). Not thread-safe: one owner uses it.
 */
class FragmentAssembler(
    private val perSender: Int = 16,
    private val total: Int = 64,
    private val timeoutMs: Long = 30_000,
) {
    private class Key(val sender: PeerId, val fragmentId: Long) {
        override fun equals(other: Any?) = other is Key && sender == other.sender && fragmentId == other.fragmentId

        override fun hashCode() = sender.hashCode() * 31 + fragmentId.hashCode()
    }

    private class Assembly(
        val count: Int,
        val type: PacketType,
        val recipient: PeerId?,
        val hops: Int,
        val timestampMs: Long,
        val startedAtMs: Long,
    ) {
        val parts = arrayOfNulls<ByteArray>(count)
        val partIds = LongArray(count)
        var received = 0
        var bytes = 0
    }

    private val assemblies = LinkedHashMap<Key, Assembly>() // insertion order = age

    /** Assemblies dropped because they timed out (counter `fragment_timeouts`). */
    var timeouts: Long = 0
        private set

    val size: Int
        get() = assemblies.size

    /** Adds one fragment; returns the whole packet once its last fragment arrived, else null. */
    fun add(packet: MeshPacket, fragment: FragmentPayload, nowMs: Long): Reassembled? {
        expire(nowMs)
        val key = Key(packet.sender, fragment.fragmentId)
        val assembly =
            assemblies[key]
                ?: run {
                    makeRoom(packet.sender)
                    Assembly(
                            fragment.count,
                            fragment.originalType,
                            packet.recipient,
                            packet.hops,
                            packet.timestampMs,
                            nowMs,
                        )
                        .also { assemblies[key] = it }
                }
        if (assembly.count != fragment.count || assembly.type != fragment.originalType) {
            assemblies.remove(key) // inconsistent fragments: drop the whole assembly
            return null
        }
        if (assembly.parts[fragment.index] != null) return null // duplicate fragment
        if (assembly.bytes + fragment.bytes.size > Fragments.MAX_MESSAGE) {
            assemblies.remove(key)
            return null
        }
        assembly.parts[fragment.index] = fragment.bytes
        assembly.partIds[fragment.index] = packet.packetId.value
        assembly.received++
        assembly.bytes += fragment.bytes.size
        if (assembly.received < assembly.count) return null

        assemblies.remove(key)
        val payload = Buffer().apply { assembly.parts.forEach { write(it!!) } }.readByteArray()
        return Reassembled(
            type = assembly.type,
            sender = packet.sender,
            recipient = assembly.recipient,
            hops = assembly.hops,
            timestampMs = assembly.timestampMs,
            packetId = PacketId(fragment.fragmentId),
            payload = payload,
            parts = assembly.partIds.map(::PacketId),
        )
    }

    fun expire(nowMs: Long) {
        val iterator = assemblies.values.iterator()
        while (iterator.hasNext()) {
            if (nowMs - iterator.next().startedAtMs >= timeoutMs) {
                iterator.remove()
                timeouts++
            }
        }
    }

    private fun makeRoom(sender: PeerId) {
        val mine = assemblies.keys.filter { it.sender == sender }
        if (mine.size >= perSender) assemblies.remove(mine.first())
        if (assemblies.size >= total) assemblies.remove(assemblies.keys.first())
    }
}
