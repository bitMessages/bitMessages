package com.yet1other.bit.domain.call

import com.yet1other.bit.domain.peer.model.PeerId

/** The one call of this phone. Another call has another [id]. */
data class Call(
    val id: Long,
    val peer: PeerId,
    val outgoing: Boolean,
    val stage: CallStage,
    val muted: Boolean,
    val speaker: Boolean,
)
