package com.yet1other.bit.messaging

import com.yet1other.bit.domain.outbox.SendAgainResult
import com.yet1other.bit.messaging.model.MessageId

/** The Outbox: what the user does with a message that waits or failed. */
interface OutboxControl {
    /**
     * A failed own message waits again, as the same message with a new time limit; one that waits goes now, without its
     * backoff. Committed when this returns. The rules are those of `OutboxRepository.sendAgain`.
     */
    suspend fun sendAgain(chatId: Long, id: MessageId): SendAgainResult
}
