package com.yet1other.bit.messaging.peer

import com.yet1other.bit.mesh.wire.Announce

/**
 * The newest [announce] of a peer and when it, or a message signed with it, came: [atMs] wall clock, [tick] monotonic.
 */
internal data class Heard(val announce: Announce, val atMs: Long, val tick: Long)
