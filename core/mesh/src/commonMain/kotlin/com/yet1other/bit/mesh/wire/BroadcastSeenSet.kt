package com.yet1other.bit.mesh.wire

import com.yet1other.bit.transport.PeerId

/**
 * The dedup set of signed broadcasts (review 1.2, finding 1), apart from the directed [SeenSet]. A broadcast has no
 * Noise replay window behind it, so this set alone must refuse a replay for as long as the packet could pass the ±15
 * min clock check:
 *
 * - **Lifetime** [lifetimeMs] = 30 min (2 × the skew limit) from receipt. A packet accepted at receipt has a timestamp
 *   at most 15 min ahead of our wall clock, so it leaves the window at most 30 min after receipt. If our wall clock was
 *   set back meanwhile, its timestamp can still pass ([oldestAcceptedMs]): then the entry, or the mark, is kept for one
 *   more lifetime, and so on (review 1.2, R5).
 * - **No eviction of a single entry.** Evicting the oldest (as [SeenSet] does) lets anyone flush the set with valid
 *   broadcasts and then replay a captured one. Only a whole sender is evicted ([makeRoom]), and it leaves a mark
 *   (below) that keeps refusing its replays.
 * - **Per-sender budget** [perSender]: one sender (one identity) cannot use more than this, so a single flooder cannot
 *   fill the set and shut others out.
 * - **Two pools** of [capacity] each (review 1.2, R2): one for senders in range (a Ready link or a session, decided by
 *   the caller), one shared by everyone else. Throwaway identities are not in range, so they can fill only the shared
 *   pool (a jam of strangers' broadcasts, never a replay), and a real neighbour keeps its Live messages. When a sender
 *   leaves range, [leftRange] moves its entries to the shared pool (review 1.2, S2), still kept, so short links with
 *   throwaway hints cannot fill the in-range pool one after another: filling it takes 16 Ready links at once. The
 *   shared pool may then hold more than [capacity]; it refuses until enough entries expire.
 * - **A hard cap on the whole set** [maxSize] = 4 × [capacity] (review 1.2, T1). The moves above have no other bound:
 *   each link loss can move up to [perSender] entries, and the in-range pool is free again for the next short link. At
 *   the cap both pools refuse ([isFull]), which brings back a jam of neighbours too, but only after about 48 short
 *   links within 30 min, and memory stays bounded (65 536 entries, a few MB).
 * - **Eviction of a whole sender** (Ruslan's rule, after review 1.2 S2/T1): when a pool or the whole set is full,
 *   [makeRoom] evicts every entry of one sender: the newest first-seen identity first, never the incoming sender
 *   itself, never a sender the caller protects (`AnnounceGate.isKnownPeer`: a peer the user has a relationship with).
 *   Newest first, because a flood's throwaway identities are newer than the neighbours that were here before it.
 * - **Evicted-up-to marks** keep an evicted sender's replays out: the mark holds the highest packet timestamp recorded
 *   for that sender, and [evictedReplay] refuses its broadcasts stamped at or below it for [lifetimeMs]. Every packet
 *   we recorded from it is at or below the mark, so none of them passes again; its newer packets do. A mark is about 24
 *   B; at most [maxMarks]. When the marks are full, [makeRoom] evicts nothing and refuses, as before the rule: the
 *   worst case is a jam, never a replay.
 *
 * Time is the monotonic clock. Not thread-safe: the router's coroutine owns it.
 */
class BroadcastSeenSet(
    private val capacity: Int = 16_384,
    private val perSender: Int = 1_024,
    private val lifetimeMs: Long = 30 * 60_000L,
    private val maxSize: Int = 4 * capacity,
    private val maxMarks: Int = 4_096,
    /** The lowest packet timestamp the caller's clock check takes now (wall clock). The default: age alone decides. */
    private val oldestAcceptedMs: () -> Long = { Long.MAX_VALUE },
) {
    init {
        require(maxSize >= 2 * capacity) { "the cap must hold both pools full" }
    }

    private class Key(val sender: Long, val packetId: Long) {
        override fun equals(other: Any?) = other is Key && sender == other.sender && packetId == other.packetId

        override fun hashCode() = sender.hashCode() * 31 + packetId.hashCode()
    }

    private class Seen(var atMs: Long, var inRange: Boolean, val timestampMs: Long)

    /** Per sender with entries: how many (and how many in range), the highest timestamp, when it was first seen. */
    private class Sender(val order: Long) {
        var count = 0
        var inRange = 0
        var maxTimestampMs = Long.MIN_VALUE
    }

    private class Mark(val upToMs: Long, val atMs: Long)

    private val seenAt = LinkedHashMap<Key, Seen>() // insertion order = age = expiry order (one lifetime)
    private val bySender = HashMap<Long, Sender>()
    private val marks = LinkedHashMap<Long, Mark>() // insertion order = time order (a re-mark is re-inserted)
    private var inRangeCount = 0
    private var nextOrder = 0L

    val size: Int
        get() = seenAt.size

    fun contains(sender: PeerId, packetId: PacketId, nowMs: Long): Boolean {
        expire(nowMs)
        return seenAt.containsKey(Key(sender.value, packetId.value))
    }

    /** True when [sender] was evicted within [lifetimeMs] and [timestampMs] is at or below its mark: a replay. */
    fun evictedReplay(sender: PeerId, timestampMs: Long, nowMs: Long): Boolean {
        expire(nowMs)
        val mark = marks[sender.value] ?: return false
        return timestampMs <= mark.upToMs
    }

    /**
     * False when [sender]'s pool ([inRange] or shared) is full, the whole set is full, or [sender] used its budget: the
     * broadcast must be dropped, not recorded. Evicts nothing; see [makeRoom].
     */
    fun hasRoom(sender: PeerId, inRange: Boolean, nowMs: Long): Boolean {
        expire(nowMs)
        val pool = if (inRange) inRangeCount else seenAt.size - inRangeCount
        return seenAt.size < maxSize && pool < capacity && (bySender[sender.value]?.count ?: 0) < perSender
    }

    /**
     * [hasRoom], evicting whole senders when a pool or the whole set is full: the newest first-seen sender that has
     * entries where room is needed, never [sender] itself and never one [isProtected] names. Each evicted sender leaves
     * a mark. Returns how many senders it evicted (0 when there was room), or [NO_ROOM] when [sender] used its own
     * budget, no other sender can be evicted, or the marks are full: then the broadcast is refused.
     */
    fun makeRoom(sender: PeerId, inRange: Boolean, nowMs: Long, isProtected: (PeerId) -> Boolean): Int {
        var evicted = 0
        while (!hasRoom(sender, inRange, nowMs)) {
            if ((bySender[sender.value]?.count ?: 0) >= perSender)
                return NO_ROOM // its own budget: a plain refusal, no mark
            if (marks.size >= maxMarks) return NO_ROOM
            val poolFull = (if (inRange) inRangeCount else seenAt.size - inRangeCount) >= capacity
            val victim = newestEvictable(sender.value, inRange.takeIf { poolFull }, isProtected) ?: return NO_ROOM
            evict(victim, nowMs)
            evicted++
        }
        return evicted
    }

    /**
     * What [makeRoom] would answer, evicting nothing: a check before the signature, so an unverified packet never
     * evicts anyone. One eviction is always enough, so a candidate is all it needs.
     */
    fun canMakeRoom(sender: PeerId, inRange: Boolean, nowMs: Long, isProtected: (PeerId) -> Boolean): Boolean {
        if (hasRoom(sender, inRange, nowMs)) return true
        if ((bySender[sender.value]?.count ?: 0) >= perSender || marks.size >= maxMarks) return false
        val poolFull = (if (inRange) inRangeCount else seenAt.size - inRangeCount) >= capacity
        return newestEvictable(sender.value, inRange.takeIf { poolFull }, isProtected) != null
    }

    /** Records a verified broadcast in the pool [inRange] picks. The caller checked [contains] and [makeRoom]. */
    fun record(sender: PeerId, packetId: PacketId, inRange: Boolean, nowMs: Long, timestampMs: Long) {
        expire(nowMs) // a sender whose entries all expired is first-seen again
        val key = Key(sender.value, packetId.value)
        if (seenAt.containsKey(key)) return
        seenAt[key] = Seen(nowMs, inRange, timestampMs)
        if (inRange) inRangeCount++
        val info = bySender.getOrPut(sender.value) { Sender(nextOrder++) }
        info.count++
        if (inRange) info.inRange++
        if (timestampMs > info.maxTimestampMs) info.maxTimestampMs = timestampMs
    }

    /** Moves every entry of [senders] (no longer in range) to the shared pool. One pass over the set. */
    fun leftRange(senders: Set<PeerId>) {
        if (senders.isEmpty() || inRangeCount == 0) return
        val values = senders.mapTo(HashSet()) { it.value }
        for ((key, seen) in seenAt) {
            if (seen.inRange && key.sender in values) {
                seen.inRange = false
                inRangeCount--
                bySender[key.sender]?.let { it.inRange-- }
            }
        }
    }

    /** True when the whole set is at its hard cap: [hasRoom] is false for every sender in both pools. */
    fun isFull(nowMs: Long): Boolean {
        expire(nowMs)
        return seenAt.size >= maxSize
    }

    /** [pool]: null = any sender with entries; true / false = one with entries in the in-range / shared pool. */
    private fun newestEvictable(incoming: Long, pool: Boolean?, isProtected: (PeerId) -> Boolean): Long? {
        var best: Long? = null
        var bestOrder = Long.MIN_VALUE
        for ((peer, info) in bySender) {
            if (peer == incoming || info.order <= bestOrder) continue
            val inPool =
                when (pool) {
                    null -> info.count > 0
                    true -> info.inRange > 0
                    false -> info.count - info.inRange > 0
                }
            if (!inPool || isProtected(PeerId(peer))) continue
            best = peer
            bestOrder = info.order
        }
        return best
    }

    /**
     * One pass over the set. Each eviction takes a mark, and at most [maxMarks] are held at a time, so in any
     * [lifetimeMs] window it runs at most [maxMarks] times plus the marks that expire within it: about 2 x [maxMarks].
     */
    private fun evict(sender: Long, nowMs: Long) {
        val info = bySender.remove(sender) ?: return
        val iterator = seenAt.entries.iterator()
        while (iterator.hasNext()) {
            val entry = iterator.next()
            // Read the entry before removing it: Kotlin/Native invalidates an entry once its map changes.
            if (entry.key.sender != sender) continue
            val wasInRange = entry.value.inRange
            iterator.remove()
            if (wasInRange) inRangeCount--
        }
        val upTo = maxOf(info.maxTimestampMs, marks.remove(sender)?.upToMs ?: Long.MIN_VALUE)
        marks[sender] = Mark(upTo, nowMs)
    }

    private fun expire(nowMs: Long) {
        if (seenAt.isEmpty() && marks.isEmpty()) return
        val oldest = oldestAcceptedMs()
        while (true) {
            val (key, seen) = seenAt.entries.firstOrNull()?.let { it.key to it.value } ?: break
            if (nowMs - seen.atMs <= lifetimeMs) break
            seenAt.remove(key)
            if (seen.timestampMs >= oldest) {
                seen.atMs = nowMs
                seenAt[key] = seen // to the end: the map stays in time order
                continue
            }
            if (seen.inRange) inRangeCount--
            val info = bySender[key.sender] ?: continue
            info.count--
            if (seen.inRange) info.inRange--
            if (info.count == 0) bySender.remove(key.sender)
        }
        while (true) {
            val (sender, mark) = marks.entries.firstOrNull()?.let { it.key to it.value } ?: break
            if (nowMs - mark.atMs <= lifetimeMs) break
            marks.remove(sender)
            if (mark.upToMs >= oldest) marks[sender] = Mark(mark.upToMs, nowMs)
        }
    }

    companion object {
        /** [makeRoom]: no room, the broadcast is refused. */
        const val NO_ROOM = -1
    }
}
