package com.yet1other.bit.domain.chat.model

enum class VoiceState {
    /** Parts are still missing. */
    Receiving,

    /** Every part is here and the note matches its hash. */
    Complete,

    /** The parts did not match the note: nothing to play. */
    Broken,

    /** Its content was removed from this phone (ADR-063); it is not asked for again. */
    Removed,
}
