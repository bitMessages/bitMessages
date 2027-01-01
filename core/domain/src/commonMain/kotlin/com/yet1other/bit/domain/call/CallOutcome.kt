package com.yet1other.bit.domain.call

/** How a call came to its end. */
enum class CallOutcome {
    /** They talked, and one of them ended it. */
    Ended,

    /** Nobody answered, or the caller gave up. For the phone that rang: a missed call. */
    NoAnswer,
    Declined,

    /** The other phone is in another call. */
    Busy,

    /** One of the phones could not take its microphone or speaker. */
    Cannot,

    /** The phones lost each other. */
    Lost,
}
