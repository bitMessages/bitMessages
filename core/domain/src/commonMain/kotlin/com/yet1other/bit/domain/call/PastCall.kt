package com.yet1other.bit.domain.call

import kotlin.time.Duration
import kotlin.time.Instant

/** A call that is over, as this phone remembers it. [talked] is zero when nobody answered. */
data class PastCall(val at: Instant, val outgoing: Boolean, val outcome: CallOutcome, val talked: Duration) {
    /** It rang here and was not answered, also while this phone was in another call. */
    val missed: Boolean
        get() = !outgoing && (outcome == CallOutcome.NoAnswer || outcome == CallOutcome.Busy)
}
