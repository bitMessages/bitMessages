package com.yet1other.bit.transport

/** The answer of [LinkManager.sendBulk]. */
enum class BulkSendResult {
    Queued,

    /** Four frames wait already, for credit or for other traffic. There is room when one of them was written. */
    QueueFull,
    LinkGone,

    /** Over 2 048 B, what one link frame holds. It never fits, on any link. */
    TooLarge,
}
