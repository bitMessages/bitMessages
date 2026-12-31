package com.yet1other.bit.messaging.model

import com.yet1other.bit.transport.PeerId

sealed interface ScanProgress {
    class Waiting(val peer: PeerId, val checkCode: List<String>) : ScanProgress

    sealed interface Over : ScanProgress

    /** Stored here, after the other phone stored it. */
    data class Verified(val peer: PeerId) : Over

    data class SawDifferentCode(val peer: PeerId) : Over

    /** The code is of [peer], not of the expected one, or its keys are not those of the session with it. */
    data class OtherPerson(val peer: PeerId) : Over

    enum class Failed : Over {
        NotACode,
        Yours,
        NotNear,
        TooOld,
        NoAnswer,
        NotStored,
        Blocked,
    }
}
