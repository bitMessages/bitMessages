package com.yet1other.bit.messaging.inner

/** Why a phone ends a call. [code] is on the wire; 2 was the time limit of ADR-047, which calls do not have. */
enum class CallEnd(val code: Byte) {
    /** Somebody ended it, or a reason that a later build knows. */
    Ended(1),

    /** No sound came any more. */
    Lost(3),

    /** The app can no longer use the microphone. */
    AppLeft(4);

    companion object {
        fun of(code: Byte): CallEnd = entries.find { it.code == code } ?: Ended
    }
}
