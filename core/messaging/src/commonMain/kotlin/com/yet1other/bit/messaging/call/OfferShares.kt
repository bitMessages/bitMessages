package com.yet1other.bit.messaging.call

import com.yet1other.bit.transport.PeerId

/**
 * How often each neighbor may ask for a call: [MAX_OFFERS] times within [SHARE_MS]. [times]: when they did. [limited]:
 * offers over that share, which nobody was asked about and nobody answered.
 */
internal data class OfferShares(val times: Map<PeerId, List<Long>> = emptyMap(), val limited: Long = 0) {

    fun hasRoom(from: PeerId, now: Long): Boolean = recent(from, now).size < MAX_OFFERS

    fun taken(from: PeerId, now: Long): OfferShares =
        copy(times = times.filterValues { it.last() > now - SHARE_MS } + (from to recent(from, now) + now))

    fun refused(): OfferShares = copy(limited = limited + 1)

    private fun recent(from: PeerId, now: Long) = times[from].orEmpty().filter { now - it < SHARE_MS }

    companion object {
        const val MAX_OFFERS = 5
        const val SHARE_MS = 60_000L
    }
}
