package com.yet1other.bit.messaging.call.model

import com.yet1other.bit.domain.call.CallOutcome
import com.yet1other.bit.transport.PeerId

/** What stays of a call in the chat of this phone: who called, when (wall clock), how it ended and how long it was. */
data class CallRecord(
    val peer: PeerId,
    val outgoing: Boolean,
    val atMs: Long,
    val outcome: CallOutcome,
    val seconds: Int,
)
