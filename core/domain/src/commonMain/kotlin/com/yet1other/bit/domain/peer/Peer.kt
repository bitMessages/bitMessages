package com.yet1other.bit.domain.peer

import kotlin.jvm.JvmInline
import kotlin.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable

/**
 * A person: the first 8 bytes of the fingerprint of their keys, big-endian (ADR-018). The same value as the transport's
 * `PeerId`; features only see this one (ADR-055 §1). Never logged.
 */
@Serializable
@JvmInline
value class PeerId(val value: Long) {
    /** The first 2 bytes in hex, "3F2A". */
    val code: String
        get() = (value ushr 48).toString(16).padStart(4, '0').uppercase()

    /** The color of the name: the first byte mod 8. It comes from the key, so nobody can choose it. */
    val colorIndex: Int
        get() = (value ushr 56).toInt() % 8

    override fun toString(): String = "PeerId(***)"
}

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

interface PeerRepository {
    /** The peer now and after every change. Somebody this phone knows nothing about has a name of the code alone. */
    fun peer(id: PeerId): Flow<Peer>

    /** One entry for each of [ids]. */
    fun peers(ids: Set<PeerId>): Flow<Map<PeerId, Peer>>
}

/** A nickname that ends like a code ("Alex #3F2A") would look like somebody else's name (ADR-055 §2). */
object NicknameTail {
    private val TAIL = Regex("(\\s*[#\uFF03][0-9A-Fa-f]{4})+\\s*$")

    /** [nickname] without such tails; null when nothing is left. */
    fun cut(nickname: String): String? = nickname.replace(TAIL, "").trim().ifEmpty { null }
}
