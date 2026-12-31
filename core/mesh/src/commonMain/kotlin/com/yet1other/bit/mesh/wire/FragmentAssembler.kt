package com.yet1other.bit.mesh.wire

import com.yet1other.bit.common.bytes.bytes
import com.yet1other.bit.transport.PeerId
import kotlinx.io.Buffer
import kotlinx.io.readByteArray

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
