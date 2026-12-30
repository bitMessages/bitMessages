package com.yet1other.bit.mesh

import com.yet1other.bit.transport.PeerId

/**
 * The highest announce sequence per sender (ADR-033 §2), apart from the keys in [AnnounceCache]: a sender that fell out
 * of that cache cannot be rolled back to an older nickname with a captured announce (review 1.2, R4).
 *
 * Kept for [lifetimeMs] after the last announce: an older one is outside the 15 min clock window by then. At most
 * [capacity]: past it the oldest goes, but not one the caller protects. Not thread-safe: the router's coroutine owns
 * it.
 */
internal class AnnounceSequences(private val capacity: Int = 4_096, private val lifetimeMs: Long = 30 * 60_000L) {
    private class Highest(val seq: Long, val atMs: Long)

    private val bySender = LinkedHashMap<PeerId, Highest>() // oldest first

    val size: Int
        get() = bySender.size

    fun highest(sender: PeerId, nowMs: Long): Long? {
        expire(nowMs)
        return bySender[sender]?.seq
    }

    /** [seq] of an accepted announce, so not below the kept one. */
    fun put(sender: PeerId, seq: Long, nowMs: Long, isProtected: (PeerId) -> Boolean) {
        bySender.remove(sender)
        if (bySender.size >= capacity)
            bySender.remove(bySender.keys.firstOrNull { !isProtected(it) } ?: bySender.keys.first())
        bySender[sender] = Highest(seq, nowMs)
    }

    private fun expire(nowMs: Long) {
        while (true) {
            val (sender, highest) = bySender.entries.firstOrNull()?.let { it.key to it.value } ?: return
            if (nowMs - highest.atMs <= lifetimeMs) return
            bySender.remove(sender)
        }
    }
}
