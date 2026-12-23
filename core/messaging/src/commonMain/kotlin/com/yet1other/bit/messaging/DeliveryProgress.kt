package com.yet1other.bit.messaging

import kotlinx.coroutines.flow.StateFlow

/** Whether it is worth staying awake for this phone's own messages. */
interface DeliveryProgress {
    /**
     * Something of ours (a message, a part of a voice note, a reaction, a delete, a read mark) is not acked yet by a peer
     * with a path. What waits for a peer out of reach, or for a feature the peer does not have, does not count.
     */
    val delivering: StateFlow<Boolean>
}
