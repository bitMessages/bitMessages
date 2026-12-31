package com.yet1other.bit.domain.peer.model

import com.yet1other.bit.domain.peer.NicknameTail
import kotlin.time.Instant

/** A person as this phone knows them (ADR-055). */
data class Peer(
    val id: PeerId,
    /** From their announce, safe to show and without a "#CODE" tail ([NicknameTail]). Null before the first one. */
    val nickname: String?,
    /** Always one that can be drawn: their choice, else the default of their key. */
    val avatar: Avatar,
    /** Their key was checked in person (M5, ADR-013). */
    val verified: Boolean,
    val favorite: Boolean,
    val blocked: Boolean,
    /** Null for somebody this phone only heard in the Live area. */
    val lastSeen: Instant?,
    /** You have a relationship: you wrote to them. A stored peer is not a known one, every session stores one. */
    val known: Boolean,
) {
    val name: PeerName
        get() = PeerName(nickname, id.code)

    /** No id and no name: logs may print it. */
    override fun toString(): String = "Peer(***)"
}
