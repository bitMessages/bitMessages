package com.yet1other.bit.mesh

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
