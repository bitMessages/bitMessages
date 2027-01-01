package com.yet1other.bit.mesh.live

import com.yet1other.bit.transport.PeerId

/**
 * Somebody speaks in Live. [untilMs]: the turn ends then at the latest (monotonic, as [sinceMs]). [inReach]: its sound
 * can come here; if not, the speaker is too many hops away, or uses a codec that this version does not know.
 */
data class LiveTalk(
    val id: Long,
    val speaker: PeerId,
    val isMine: Boolean,
    val sinceMs: Long,
    val untilMs: Long,
    val inReach: Boolean,
)
