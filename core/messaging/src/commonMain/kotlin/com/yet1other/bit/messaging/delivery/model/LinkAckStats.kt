package com.yet1other.bit.messaging.delivery.model

import com.yet1other.bit.transport.LinkId

/**
 * ADR-031 item 3, data for the owed-traffic check C (M3). Counting only; nothing closes a link. Per link:
 * - timeouts without any hop ack: hop-ack timeouts of packets written to a link from which no hop ack at all has
 *   arrived so far (a link that never took our frames, the V2 D6 pattern);
 * - timeouts in a row: hop-ack timeouts since the link's last hop ack (a link that worked and then stopped). Link ids
 *   only grow, so only [LinkAckStats.RECENT] links are kept (eviction order in [update]). The maxima and the count of
 *   ended links cover every link since the start. "Open" values look at kept links not yet ended: a link whose loss was
 *   never reported (the conflated `links` flow) stays open until it is the least recently updated and no ended link is
 *   left to evict, so they can overstate for a while.
 */
data class LinkAckStats(
    /** The recent links, oldest first. */
    val recent: Map<LinkId, LinkAcks> = emptyMap(),
    /** The highest [LinkAcks.timeoutsWithoutHopAck] of any link since the start. */
    val maxTimeoutsWithoutHopAck: Long = 0,
    /** The highest [LinkAcks.timeoutsInARow] of any link since the start. */
    val maxTimeoutsInARow: Long = 0,
    /** Links that ended (LinkDropped) with at least one timeout and no hop ack. */
    val linksEndedWithoutHopAck: Long = 0,
) {
    private val open
        get() = recent.values.filter { !it.ended }

    /** The highest [LinkAcks.timeoutsWithoutHopAck] among the recent links that have not ended. */
    val openMaxTimeoutsWithoutHopAck: Long
        get() = open.maxOfOrNull { it.timeoutsWithoutHopAck } ?: 0

    /** The highest [LinkAcks.timeoutsInARow] among the recent links that have not ended. */
    val openMaxTimeoutsInARow: Long
        get() = open.maxOfOrNull { it.timeoutsInARow } ?: 0

    /** Any hop ack on [link], whatever its packets or epoch. */
    fun hopAcked(link: LinkId) = update(link) { it.copy(hopAcks = it.hopAcks + 1, timeoutsInARow = 0) }

    /** A hop-ack timeout of a packet written to [link]. */
    fun timedOut(link: LinkId): LinkAckStats {
        val current = recent[link] ?: LinkAcks()
        if (current.ended) return this
        val never = current.hopAcks == 0L
        val next =
            update(link) {
                it.copy(
                    timeoutsWithoutHopAck = it.timeoutsWithoutHopAck + if (never) 1 else 0,
                    timeoutsInARow = it.timeoutsInARow + 1,
                )
            }
        val now = next.recent[link] ?: return this // older than every link kept
        return next.copy(
            maxTimeoutsWithoutHopAck = maxOf(next.maxTimeoutsWithoutHopAck, now.timeoutsWithoutHopAck),
            maxTimeoutsInARow = maxOf(next.maxTimeoutsInARow, now.timeoutsInARow),
        )
    }

    fun ended(link: LinkId): LinkAckStats {
        val current = recent[link] ?: return this
        if (current.ended) return this
        val silent = current.hopAcks == 0L && current.timeoutsWithoutHopAck > 0
        return copy(
            recent = recent + (link to current.copy(ended = true)),
            linksEndedWithoutHopAck = linksEndedWithoutHopAck + if (silent) 1 else 0,
        )
    }

    /**
     * [recent] is kept in order of the last update. When full, the least recently updated of these goes, in this order:
     * an ended link; a live link with no timeout run open (nothing to lose); any link. So a long-lived link in a run of
     * timeouts (the case check C is for) stays while newer healthy links come and go.
     */
    private fun update(link: LinkId, change: (LinkAcks) -> LinkAcks): LinkAckStats {
        val known = recent[link]
        val updated = (recent - link) + (link to change(known ?: LinkAcks()))
        if (updated.size <= RECENT) return copy(recent = updated)
        val candidates = updated.entries.filter { it.key != link }
        val victim =
            candidates.firstOrNull { it.value.ended }?.key
                ?: candidates.firstOrNull { it.value.timeoutsInARow == 0L }?.key
                ?: candidates.first().key
        return copy(recent = updated - victim)
    }

    companion object {
        const val RECENT = 32
    }
}
