package com.yet1other.bit.domain.call.group

enum class GroupCallOutcome {
    /** This phone left, or ended the call it hosted. */
    Left,

    /** The host ended the call for everyone. */
    HostLeft,

    /** The phone of the host is out of range. */
    HostGone,

    /** No way to the phone of the host was found. */
    TooFar,

    /** As many people are in the call as fit. */
    Full,

    /** The phone of the host has no room for more sound now. */
    Crowded,

    /** The phone took the microphone away, as for a phone call. */
    Taken,

    /** There is no microphone, speaker or codec for it. */
    Cannot,
}
