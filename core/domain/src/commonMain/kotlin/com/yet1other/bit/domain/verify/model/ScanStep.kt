package com.yet1other.bit.domain.verify.model

import com.yet1other.bit.domain.peer.model.Peer

sealed interface ScanStep {
    /** Show [checkCode] and wait for the other person. */
    data class Waiting(val peer: Peer, val checkCode: CheckCode) : ScanStep

    /** The last step. */
    sealed interface Over : ScanStep

    /** Both are verified on both phones. */
    data class Verified(val peer: Peer) : Over

    /** The other person saw a different code. Nobody is verified. */
    data class SawDifferentCode(val peer: Peer) : Over

    /** The code is of somebody else than expected: maybe not their phone. */
    data class OtherPerson(val peer: Peer) : Over

    enum class Failed : Over {
        /** Not a code of this app, or of a version this build cannot read. */
        NotACode,

        /** Your own code. */
        Yours,

        /** No direct connection to that phone: both have to be near, with Bluetooth on. */
        NotNear,

        /** The code was too old for the other phone: scan the one it shows now. */
        TooOld,

        /** The other person did not answer within a minute, or closed the page. */
        NoAnswer,
        NotStored,

        /** You blocked them. */
        Blocked,
    }
}
