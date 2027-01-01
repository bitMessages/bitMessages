package com.yet1other.bit.domain.call.group

/** Where a call of a group is, for this phone. Times are of the monotonic clock. */
sealed interface GroupCallStage {
    /** Looks for the phone that hosts the call, and asks it. */
    data object Joining : GroupCallStage

    /** The host said yes, and nothing is heard yet. */
    data object Connecting : GroupCallStage

    /**
     * [weak]: nothing is heard from the host for a moment. [asksToGoOn]: the host is asked whether somebody still
     * talks.
     */
    data class Talking(val sinceMs: Long, val weak: Boolean = false, val asksToGoOn: Boolean = false) : GroupCallStage

    data class Over(val outcome: GroupCallOutcome) : GroupCallStage
}
