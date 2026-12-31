package com.yet1other.bit.domain.peer.model

import com.yet1other.bit.domain.peer.avatarInitial

/**
 * How a person is named everywhere: "nick #CODE" (ADR-055 §2). The UI draws [code] as an element of its own, never as a
 * part of the nickname's text.
 */
data class PeerName(
    /** Null while no nickname is known: then the code alone is the name. */
    val nickname: String?,
    /** The first 2 bytes of the [PeerId] in hex ("3F2A"). It tells peers apart; it proves nothing. */
    val code: String,
) {
    /** What an avatar of the kind Letter shows for them. */
    val initial: String
        get() = avatarInitial(nickname ?: code)
}
