package com.yet1other.bit.mesh.wire

import com.yet1other.bit.transport.PeerId

/**
 * The mesh dedup set (architecture §5.7): `(sender, packetId)` pairs, at most [capacity] entries, each remembered for
 * [lifetimeMs]. In memory only. Time is an input. Not thread-safe: one owner uses it.
 */
class SeenSet(
    private val capacity: Int = 16_384,
    private val lifetimeMs: Long = 15 * 60_000L,
) {
    private class Key(val sender: Long, val packetId: Long) {
        override fun equals(other: Any?) = other is Key && sender == other.sender && packetId == other.packetId

        override fun hashCode() = sender.hashCode() * 31 + packetId.hashCode()
    }

    private val seenAt = LinkedHashMap<Key, Long>() // insertion order = age

    val size: Int
        get() = seenAt.size

    fun contains(sender: PeerId, packetId: PacketId, nowMs: Long): Boolean {
        expire(nowMs)
        return seenAt.containsKey(Key(sender.value, packetId.value))
    }

    /** Records the pair; returns false if it was already seen (a duplicate to drop). */
    fun firstSeen(sender: PeerId, packetId: PacketId, nowMs: Long): Boolean {
        expire(nowMs)
        val key = Key(sender.value, packetId.value)
        if (seenAt.containsKey(key)) return false
        if (seenAt.size >= capacity) seenAt.remove(seenAt.keys.first())
        seenAt[key] = nowMs
        return true
    }

    private fun expire(nowMs: Long) {
        val iterator = seenAt.values.iterator()
        while (iterator.hasNext()) {
            if (nowMs - iterator.next() >= lifetimeMs) iterator.remove() else break
        }
    }
}
