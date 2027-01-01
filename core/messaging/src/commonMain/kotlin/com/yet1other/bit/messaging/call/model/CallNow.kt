package com.yet1other.bit.messaging.call.model

import com.yet1other.bit.domain.call.CallStage
import com.yet1other.bit.transport.PeerId

/** The one call of this phone. [id] is only for this phone: another call has another one. */
data class CallNow(
    val id: Long,
    val peer: PeerId,
    val outgoing: Boolean,
    val stage: CallStage,
    val muted: Boolean,
    val speaker: Boolean,
)
