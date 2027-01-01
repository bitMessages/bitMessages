package com.yet1other.bit.domain.call

/** Where a call is (ADR-047 §3). */
sealed interface CallStage {
    /** It rings on the other phone. */
    data object Calling : CallStage

    /** It rings here. */
    data object Incoming : CallStage

    /** Somebody answered, and nothing is heard yet. */
    data object Connecting : CallStage

    /**
     * Since [sinceMs] on the monotonic clock. [weak]: nothing was heard for a while. [asksToGoOn]: it is long, and ends
     * soon if nobody says that they are still talking.
     */
    data class Talking(val sinceMs: Long, val weak: Boolean = false, val asksToGoOn: Boolean = false) : CallStage

    /** [seconds] of talk before; 0 when there was none. */
    data class Over(val outcome: CallOutcome, val seconds: Int) : CallStage
}
