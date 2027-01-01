package com.yet1other.bit.domain.call.group

import com.yet1other.bit.domain.peer.model.PeerId

/**
 * A call that goes on in a group without this phone. [startedMs] is of the monotonic clock. [isFull]: nobody else can
 * join now.
 */
data class GroupCallAround(val host: PeerId, val people: List<PeerId>, val startedMs: Long, val isFull: Boolean)
