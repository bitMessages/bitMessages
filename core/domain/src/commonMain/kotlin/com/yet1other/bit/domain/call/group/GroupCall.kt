package com.yet1other.bit.domain.call.group

import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.peer.model.PeerId

/** The call of the group [chat] that this phone is in. Another call has another [id]. */
data class GroupCall(
    val id: Long,
    val chat: ChatId,
    /** Whose phone connects everybody; null: this one. */
    val host: PeerId?,
    val stage: GroupCallStage,
    /** By their places in the call, this phone too. Nobody until the host said who. */
    val people: Map<Int, PeerId>,
    val muted: Boolean,
    val speaker: Boolean,
)
