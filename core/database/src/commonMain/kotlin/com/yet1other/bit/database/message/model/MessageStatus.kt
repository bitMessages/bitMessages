package com.yet1other.bit.database.message.model

import com.yet1other.bit.database.message.MessageDao

/** Status values in the `private_message` table (architecture §4.3, M1 states). */
object MessageStatus {
    const val QUEUED = "QUEUED"
    const val SENDING = "SENDING"
    const val SENT = "SENT"
    const val DELIVERED = "DELIVERED"

    /** The peer's read mark reached it. Never goes back. */
    const val READ = "READ"

    /**
     * Not delivered within the Outbox period (ADR-025, 72 h): its open entries were closed. Only [MessageDao.sendAgain]
     * leaves it.
     */
    const val FAILED = "FAILED"
    const val RECEIVED = "RECEIVED"
}
