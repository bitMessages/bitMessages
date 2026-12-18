package com.yet1other.bit.feature.chat

/**
 * How the UI names a peer: the [nickname] from its newest verified announce, made safe to show, else the [code]
 * ("Peer 3F2A") while none was heard.
 */
data class PeerName(
    val nickname: String?,
    /** The first 2 fingerprint bytes in hex ("3F2A"). */
    val code: String,
)
