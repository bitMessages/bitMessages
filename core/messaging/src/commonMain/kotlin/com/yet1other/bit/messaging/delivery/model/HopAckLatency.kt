package com.yet1other.bit.messaging.delivery.model

/**
 * ADR-031 item 3: time from a packet's write (its frame left our link queue) to its hop ack, for every packet that is
 * hop-acked, also one whose attempt the hop-ack timeout already requeued. Bounded: the write times of the last
 * [PENDING] packets without a hop ack, the maximum, four buckets, and [unmeasured].
 */
data class HopAckLatency(
    /** Packet id → write time (monotonic ms), oldest first. */
    val pending: Map<Long, Long> = emptyMap(),
    /**
     * Hop acks seen before the packet's Written (the two are collected by separate coroutines), newest last, at most
     * [EARLY]: their Written is then counted as [unmeasured] and leaves no write time behind.
     */
    val ackedEarly: Set<Long> = emptySet(),
    val maxMs: Long = 0,
    val under1s: Long = 0,
    val from1to5s: Long = 0,
    val from5to10s: Long = 0,
    val over10s: Long = 0,
    /**
     * Samples the buckets miss: a write time evicted before its hop ack (the slowest acks, or packets never acked,
     * under sustained load), and a hop ack collected before its Written.
     */
    val unmeasured: Long = 0,
) {
    fun written(packetId: Long, atMs: Long): HopAckLatency {
        if (packetId in ackedEarly) return copy(ackedEarly = ackedEarly - packetId, unmeasured = unmeasured + 1)
        if (packetId in pending) return this
        val updated = pending + (packetId to atMs)
        if (updated.size <= PENDING) return copy(pending = updated)
        val evicted = updated.size - PENDING
        return copy(
            pending = updated.entries.drop(evicted).associate { it.toPair() },
            unmeasured = unmeasured + evicted,
        )
    }

    fun hopAcked(packetIds: List<Long>, atMs: Long): HopAckLatency {
        var next = this
        for (id in packetIds) {
            val at = next.pending[id]
            if (at == null) {
                // Its Written may still come (counted as unmeasured then); or a repeated or unknown hop ack (ignored).
                val early = next.ackedEarly + id
                next = next.copy(ackedEarly = if (early.size > EARLY) early.drop(early.size - EARLY).toSet() else early)
                continue
            }
            val ms = (atMs - at).coerceAtLeast(0)
            next =
                next.copy(
                    pending = next.pending - id,
                    maxMs = maxOf(next.maxMs, ms),
                    under1s = next.under1s + if (ms < 1_000) 1 else 0,
                    from1to5s = next.from1to5s + if (ms in 1_000 until 5_000) 1 else 0,
                    from5to10s = next.from5to10s + if (ms in 5_000 until 10_000) 1 else 0,
                    over10s = next.over10s + if (ms >= 10_000) 1 else 0,
                )
        }
        return next
    }

    companion object {
        const val PENDING = 512
        const val EARLY = 64
    }
}
