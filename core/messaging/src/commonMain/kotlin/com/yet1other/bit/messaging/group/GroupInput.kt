package com.yet1other.bit.messaging.group

import com.yet1other.bit.messaging.inner.GroupPayload
import com.yet1other.bit.messaging.model.MessageId
import com.yet1other.bit.transport.PeerId

/** Where the inbox puts what belongs to the groups. Neither waits. */
interface GroupInput {
    fun received(from: PeerId, payload: GroupPayload)

    fun acked(from: PeerId, ids: List<MessageId>)

    object None : GroupInput {
        override fun received(from: PeerId, payload: GroupPayload) = Unit

        override fun acked(from: PeerId, ids: List<MessageId>) = Unit
    }
}
