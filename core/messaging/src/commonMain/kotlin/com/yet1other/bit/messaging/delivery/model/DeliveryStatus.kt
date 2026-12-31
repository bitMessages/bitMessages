package com.yet1other.bit.messaging.delivery.model

import com.yet1other.bit.messaging.delivery.Delivery
import com.yet1other.bit.messaging.delivery.DeliveryEvent

/**
 * Delivery status of one outgoing message (architecture §4.3 with the hop ack of ADR-028). Read and Failed (the time
 * limit) are the database's: such an entry leaves the state ([DeliveryEvent.Cancelled]).
 *
 * - Queued: no path (no Established session with the peer), waits for reachability or the retry timer.
 * - Sending: a path exists; being written, waiting for a slot in the window, or written and waiting for the hop ack
 *   ([Delivery.link] set). The drop of its last link or 5 s without a hop ack sends it back to Queued at once.
 * - Sent: the next phone has it (hop ack); waits for DELIVERY_ACK, 30 s, then back to Queued, and goes again after a
 *   backoff ([Delivery.ackTimeouts]). A link drop does not move it.
 * - Delivered: acked end to end; terminal here, the entry leaves the state (the database keeps the row).
 */
enum class DeliveryStatus {
    Queued,
    Sending,
    Sent,
    Delivered,
}
