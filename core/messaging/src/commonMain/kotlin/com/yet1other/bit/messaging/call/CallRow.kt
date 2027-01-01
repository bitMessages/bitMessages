package com.yet1other.bit.messaging.call

import com.yet1other.bit.database.event.model.NewPrivateEvent
import com.yet1other.bit.database.event.model.PrivateEventKind
import com.yet1other.bit.database.event.model.PrivateEventOutcome
import com.yet1other.bit.domain.call.CallOutcome
import com.yet1other.bit.messaging.call.model.CallRecord

/** The line of this call in its chat. [id]: 16 random bytes. */
internal fun CallRecord.toRow(id: ByteArray) =
    NewPrivateEvent(
        id = id,
        kind = if (outgoing) PrivateEventKind.CALL_OUT else PrivateEventKind.CALL_IN,
        atMs = atMs,
        seconds = seconds.toLong(),
        outcome =
            when (outcome) {
                CallOutcome.Ended -> PrivateEventOutcome.ENDED
                CallOutcome.NoAnswer -> PrivateEventOutcome.NO_ANSWER
                CallOutcome.Declined -> PrivateEventOutcome.DECLINED
                CallOutcome.Busy -> PrivateEventOutcome.BUSY
                CallOutcome.Cannot -> PrivateEventOutcome.CANNOT
                CallOutcome.Lost -> PrivateEventOutcome.LOST
            },
    )
