package com.yet1other.bit.messaging.inner

/** What a phone says to an offered call. [code] is on the wire. */
enum class CallAnswer(val code: Byte) {
    Accepted(1),
    Declined(2),
    Busy(3),

    /** This phone cannot: no microphone, no codec, or an answer that a later build knows. */
    Cannot(4),

    /** As many people are in the call of the group as fit. */
    Full(5),

    /** The phone that hosts the call of the group has no room for more sound now. */
    Crowded(6),

    /** There is no such call here, or it is not for who asks. */
    NoCall(7);

    companion object {
        fun of(code: Byte): CallAnswer = entries.find { it.code == code } ?: Cannot
    }
}
