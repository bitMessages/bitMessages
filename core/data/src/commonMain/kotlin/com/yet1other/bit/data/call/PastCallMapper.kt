package com.yet1other.bit.data.call

import com.yet1other.bit.database.event.model.PrivateEventKind
import com.yet1other.bit.database.event.model.PrivateEventOutcome
import com.yet1other.bit.domain.call.CallOutcome
import com.yet1other.bit.domain.call.PastCall
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/** Null: a later version of the app wrote it, and this one does not know what it is. */
internal fun pastCall(kind: String, atMs: Long, seconds: Long, outcome: String): PastCall? {
    val outgoing =
        when (kind) {
            PrivateEventKind.CALL_OUT -> true
            PrivateEventKind.CALL_IN -> false
            else -> return null
        }
    return PastCall(
        at = Instant.fromEpochMilliseconds(atMs),
        outgoing = outgoing,
        outcome = outcomeOf(outcome) ?: return null,
        talked = seconds.seconds,
    )
}

private fun outcomeOf(stored: String): CallOutcome? =
    when (stored) {
        PrivateEventOutcome.ENDED -> CallOutcome.Ended
        PrivateEventOutcome.NO_ANSWER -> CallOutcome.NoAnswer
        PrivateEventOutcome.DECLINED -> CallOutcome.Declined
        PrivateEventOutcome.BUSY -> CallOutcome.Busy
        PrivateEventOutcome.CANNOT -> CallOutcome.Cannot
        PrivateEventOutcome.LOST -> CallOutcome.Lost
        else -> null
    }
