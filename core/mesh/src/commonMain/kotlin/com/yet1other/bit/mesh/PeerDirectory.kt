package com.yet1other.bit.mesh

import com.yet1other.bit.transport.PeerId
import kotlinx.coroutines.flow.StateFlow

/**
 * Who can be reached now and how far away they are (architecture §2.2), from links and relayed announces. The one
 * source of "reachable" for sessions, delivery and the app once packets are relayed (M3 phase 3).
 *
 * A peer leaves only after a time that also holds for the slowest battery profile
 * ([com.yet1other.bit.transport.PowerProfile.SLOWEST_ANNOUNCE_INTERVAL_MS]): silence for one of our own intervals does
 * not mean it is gone.
 */
interface PeerDirectory {
    /** Every peer heard of since the start. A peer that is not in the map was never heard of. */
    val reachability: StateFlow<Map<PeerId, Reachability>>
}

sealed interface Reachability {
    /** A Ready link to the peer, now or a few seconds ago. */
    data object Nearby : Reachability

    /**
     * Through [relays] other phones, at least 1. It is the shortest path heard lately. 1 also while nothing has come
     * over relays since the peer's own link went. Information for the user only, never for trust: the hop count is not
     * signed.
     */
    data class ViaHops(val relays: Int) : Reachability {
        init {
            require(relays >= 1) { "relays" }
        }
    }

    /** Not heard for too long, or we have no link at all. [lastSeenMs]: epoch milliseconds. */
    data class OutOfRange(val lastSeenMs: Long) : Reachability
}

val Reachability.isReachable: Boolean
    get() = this !is Reachability.OutOfRange
