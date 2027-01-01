package com.yet1other.bit.messaging.call.model

import com.yet1other.bit.transport.PeerId

/** A call that goes on in a group, and that this phone can join. [startedMs] is of the monotonic clock. */
data class GroupCallAround(val callId: Long, val host: PeerId, val people: List<PeerId>, val startedMs: Long)
