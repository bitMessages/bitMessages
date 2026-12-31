package com.yet1other.bit.messaging.delivery

import com.yet1other.bit.mesh.wire.MeshPacket

object DeliveryLimits {
    /** Messages written and not yet acked end to end (or being written) per peer. */
    const val WINDOW = 16

    /** Of [WINDOW], the most that entries with a missed DELIVERY_ACK ([Delivery.overdue]) take together. */
    const val OVERDUE_WINDOW = 4

    /**
     * Of [WINDOW], the most that parts of media take, so that an album never fills it and a text written after goes at
     * once. Under the link's queue for large packets (5), so parts do not come back from a full queue each second. A
     * part is 8 KiB: four are on the way for longer than an ack takes, and more at once would not be faster.
     */
    const val PART_WINDOW = 4

    /** Of [PART_WINDOW], the most that overdue parts take. */
    const val OVERDUE_PART_WINDOW = 2
    const val HOP_ACK_TIMEOUT_MS = 5_000L

    /** 5 s, then 10 s, then 20 s for a message whose hop ack keeps not coming (ADR-028). */
    fun hopAckTimeoutMs(timeouts: Int): Long = HOP_ACK_TIMEOUT_MS shl timeouts.coerceAtMost(2)

    const val ACK_TIMEOUT_MS = 30_000L
    const val BACKPRESSURE_RETRY_MS = 1_000L

    /** Dropped links remembered for transmit results that come late. */
    const val GONE_LINKS = 64

    /** Per relay on the route, added to the end-to-end timeout and to the backoff (3.6). */
    const val PER_RELAY_MS = 10_000L

    /**
     * The most relays a route can have: a packet starts with 0 hops, and each of [MeshPacket.MAX_TTL] relays adds one.
     * The count comes from the directory, which learns it from announces other phones send, so a forged count is capped
     * here.
     */
    const val MAX_RELAYS = MeshPacket.MAX_TTL

    private fun relayMs(relays: Int): Long = PER_RELAY_MS * relays.coerceIn(0, MAX_RELAYS)

    /**
     * The end-to-end timeout with [relays] on the route: 30 s + 10 s per relay (at most [MAX_RELAYS]), at most 120 s.
     */
    const val MAX_ACK_TIMEOUT_MS = 120_000L

    fun ackTimeoutMs(relays: Int): Long = (ACK_TIMEOUT_MS + relayMs(relays)).coerceAtMost(MAX_ACK_TIMEOUT_MS)

    /** Architecture §8.2: 5 s, 15 s, 60 s, then 5 min; plus 10 s per relay on the route (3.6), the 5 min cap kept. */
    fun retryMs(attempts: Int, relays: Int = 0): Long =
        (when (attempts) {
                0,
                1 -> 5_000L
                2 -> 15_000L
                3 -> 60_000L
                else -> 300_000L
            } + relayMs(relays))
            .coerceAtMost(300_000L)
}
