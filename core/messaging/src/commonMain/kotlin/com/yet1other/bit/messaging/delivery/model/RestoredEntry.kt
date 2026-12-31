package com.yet1other.bit.messaging.delivery.model

import com.yet1other.bit.messaging.model.MessageId
import com.yet1other.bit.transport.PeerId

/** An open Outbox entry at start: [sent] = the message had its hop ack (status SENT) before the restart. */
class RestoredEntry(val id: MessageId, val to: PeerId, val sent: Boolean, val part: Boolean = false)
