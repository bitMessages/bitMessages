package com.yet1other.bit.transport

enum class SpeechSendResult {
    Queued,
    /** Queued, and the oldest packet of this talk on the link is lost for it. */
    DroppedOldest,
    LinkGone,
}
