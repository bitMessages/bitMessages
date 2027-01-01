package com.yet1other.bit.messaging.call.model

import com.yet1other.bit.domain.call.group.GroupCallStage
import com.yet1other.bit.transport.PeerId

/**
 * The call of a group that this phone is in. [host] null: this phone. [people]: by their places, this phone too; nobody
 * until the host said who.
 */
data class GroupCallNow(
    val id: Long,
    val chatId: Long,
    val host: PeerId?,
    val stage: GroupCallStage,
    val people: Map<Int, PeerId>,
    val muted: Boolean,
    val speaker: Boolean,
)
