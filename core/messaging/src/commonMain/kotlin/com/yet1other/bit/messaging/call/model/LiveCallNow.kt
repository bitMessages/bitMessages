package com.yet1other.bit.messaging.call.model

import com.yet1other.bit.domain.call.live.LiveCallEnd
import com.yet1other.bit.domain.call.live.LiveCallSound
import com.yet1other.bit.transport.PeerId

/** The Live call as the user sees it. [spokeBefore]: the latest first. [muted]: whom the user does not want to hear. */
data class LiveCallNow(
    val id: Long,
    val sinceMs: Long,
    val voice: Voice,
    val spokeBefore: List<PeerId>,
    val muted: Set<PeerId>,
    val speaker: Boolean,
    val end: LiveCallEnd?,
) {
    sealed interface Voice {
        data class Nobody(val pauseUntilMs: Long, val noMicrophone: Boolean) : Voice

        data object Starting : Voice

        data class Mine(val untilMs: Long) : Voice

        data class Theirs(val peer: PeerId, val sound: LiveCallSound, val wasFirst: Boolean) : Voice
    }
}
