package com.yet1other.bit.mesh

import com.yet1other.bit.mesh.wire.Announce
import com.yet1other.bit.transport.PeerId

/**
 * The accepted announces (ADR-033 §4), in two caches so throwaway identities cannot push out a real neighbour:
 *
 * - **pinned**: senders in range (a Ready link, or a session the protocol side holds). Never evicted by others; an
 *   entry is unpinned [unpinAfterMs] (24 h) after its peer was last seen in range, and then moves to the others. At
 *   most [pinnedCapacity] (1 024): pinning rests on the LINK_HELLO hint, so cycling links could pin throwaway
 *   identities. At the cap, the pin not in range now with the oldest last-in-range moves to the others; only if every
 *   pin is in range now does the new peer go to the others (review 1.2, R3).
 * - **others**: every other sender, least recently used first out, at most [othersCapacity] (256). It can evict only
 *   its own entries.
 *
 * "In range" is a predicate of the caller. [put] (every accepted announce) pins a sender in range and stamps a pinned
 * one; [refresh] (every link change) re-evaluates all entries. The last time a pinned peer was in range is the last
 * such call that found it so. Time is the monotonic clock. Not thread-safe: the router's coroutine owns it.
 */
class AnnounceCache(
    private val othersCapacity: Int = 256,
    private val pinnedCapacity: Int = 1_024,
    private val unpinAfterMs: Long = 24 * 60 * 60_000L,
) {
    private class Pin(var announce: Announce, var lastInRangeMs: Long)

    private val pinned = HashMap<PeerId, Pin>()
    private val others = LinkedHashMap<PeerId, Announce>() // insertion order = least recently used first

    val pinnedCount: Int
        get() = pinned.size

    val othersCount: Int
        get() = others.size

    fun isPinned(peer: PeerId): Boolean = peer in pinned

    /** The accepted announce of [peer], if any. A hit in the others refreshes its place. */
    operator fun get(peer: PeerId): Announce? {
        pinned[peer]?.let {
            return it.announce
        }
        val other = others.remove(peer) ?: return null
        others[peer] = other
        return other
    }

    /**
     * Keeps [announce] (already accepted) for [peer]: pinned when [inRange] or already pinned, else in the others.
     * [inRangeNow] tells, at the cap, which pins may make room (default: none may).
     */
    fun put(
        peer: PeerId,
        announce: Announce,
        inRange: Boolean,
        nowMs: Long,
        inRangeNow: (PeerId) -> Boolean = { true },
    ) {
        val pin = pinned[peer]
        when {
            pin != null -> {
                pin.announce = announce
                if (inRange) pin.lastInRangeMs = nowMs
            }
            inRange -> pin(peer, announce, nowMs, inRangeNow)
            else -> putOther(peer, announce)
        }
    }

    /**
     * Pins the others now [inRange], stamps the pinned ones in range, and unpins those out of range for [unpinAfterMs].
     * [wasInRange]: peers known to have been in range until now (a link that just went down).
     */
    fun refresh(nowMs: Long, inRange: (PeerId) -> Boolean, wasInRange: Set<PeerId> = emptySet()) {
        val unpin = ArrayList<PeerId>()
        for ((peer, pin) in pinned) {
            when {
                peer in wasInRange || inRange(peer) -> pin.lastInRangeMs = nowMs
                nowMs - pin.lastInRangeMs >= unpinAfterMs -> unpin += peer
            }
        }
        for (peer in unpin) putOther(peer, pinned.remove(peer)!!.announce)
        val promote = others.keys.filter(inRange)
        for (peer in promote) {
            val announce = others[peer] ?: continue // made room for an earlier promotion and fell out of the others
            pin(peer, announce, nowMs, inRange)
        }
    }

    /** Pins [peer], making room at the cap from a pin not in range now; with no such pin it stays in the others. */
    private fun pin(peer: PeerId, announce: Announce, nowMs: Long, inRangeNow: (PeerId) -> Boolean) {
        if (pinned.size >= pinnedCapacity) {
            val victim = pinned.entries.filter { !inRangeNow(it.key) }.minByOrNull { it.value.lastInRangeMs }?.key
            if (victim == null) return putOther(peer, announce)
            putOther(victim, pinned.remove(victim)!!.announce)
        }
        others.remove(peer)
        pinned[peer] = Pin(announce, nowMs)
    }

    private fun putOther(peer: PeerId, announce: Announce) {
        others.remove(peer)
        others[peer] = announce
        while (others.size > othersCapacity) others.remove(others.keys.first())
    }
}
