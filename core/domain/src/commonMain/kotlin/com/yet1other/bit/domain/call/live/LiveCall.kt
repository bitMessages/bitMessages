package com.yet1other.bit.domain.call.live

import com.yet1other.bit.domain.peer.model.PeerId

/** The Live call, which the user listens to. Everybody nearby can hear it, and it has no host. */
data class LiveCall(
    val id: Long,
    /** When the user came in, of the monotonic clock. */
    val sinceMs: Long,
    val voice: LiveCallVoice,
    /** Who spoke before, the latest first. Without the one who speaks. */
    val spokeBefore: List<PeerId>,
    /** Whom the user does not want to hear. */
    val muted: Set<PeerId>,
    /** The loudspeaker is on, not the earpiece. */
    val speaker: Boolean,
    /** Not null: it is over, and stays on the screen until the user closes it. */
    val end: LiveCallEnd? = null,
)
