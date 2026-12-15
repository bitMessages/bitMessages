package com.yet1other.bit.protocol

import com.yet1other.bit.mesh.MeshSendResult
import com.yet1other.bit.mesh.wire.PacketType
import com.yet1other.bit.transport.LinkId
import com.yet1other.bit.transport.PeerId

/** Allows [burst] at once, then one per [everyMs]. */
internal class RateLimit(burst: Int, private val everyMs: Long) {
    private val depthMs = burst * everyMs

    /** When everything taken so far is allowed again. */
    private var fullAtMs = 0L

    /** One is free, and [keep] more after it. */
    fun allows(nowMs: Long, keep: Int = 0): Boolean = maxOf(fullAtMs, nowMs) + everyMs * (1 + keep) <= nowMs + depthMs

    fun take(nowMs: Long) {
        fullAtMs = maxOf(fullAtMs, nowMs) + everyMs
    }
}

/**
 * Who a handshake packet comes from, as far as we can tell: the sender field is not authenticated (ADR-030). Each
 * has limits of its own, so a flood in one cannot use up the others.
 */
internal enum class HandshakeRoute {
    /** Straight over the sender's own Ready link: nobody further away can send here. */
    Direct,

    /** Relayed, in the name of a peer with a session or that the user wrote to. */
    Known,

    /** Relayed, in any other name. */
    Stranger,
}

/**
 * The handshake work of one claimed sender, one link, or everyone on a route. [answers]: per sender only, an extra to
 * [AnswerCap], which is the bound. [reads]: messages 2 and 3 that cost cryptography.
 */
internal class HandshakeLimits private constructor(val answers: RateLimit, val reads: RateLimit) {
    companion object {
        fun ofSender() = HandshakeLimits(RateLimit(burst = 4, everyMs = 5_000), RateLimit(burst = 8, everyMs = 500))

        /** Relayed reads that came in over one link: a neighbor can make up any number of senders. */
        fun ofLink() = HandshakeLimits(RateLimit(burst = 4, everyMs = 2_000), RateLimit(burst = 16, everyMs = 250))

        fun total() = HandshakeLimits(RateLimit(burst = 16, everyMs = 1_000), RateLimit(burst = 32, everyMs = 125))
    }
}

/**
 * Everything a stranger can make us send (ADR-030, amendment 2026-12-13): a message 2, the same one again, a session
 * confirmation. The claimed sender can change with every request, so the bound is one cap for the whole phone,
 * checked before any Noise work: [CAP] at once, then [PER_SECOND]. Each ingress link has a share of it, and relayed
 * requests leave [RESERVE] of it to direct neighbors.
 */
internal class AnswerCap {
    private val all = RateLimit(burst = CAP, everyMs = 1_000L / PER_SECOND)
    private val links = HashMap<LinkId, RateLimit>()

    /** Takes one answer for a request that came in on [ingress]; [direct] = from the neighbor of that link itself. */
    fun take(ingress: LinkId, direct: Boolean, nowMs: Long): Boolean {
        val share = links.getOrPut(ingress) { RateLimit(burst = LINK_SHARE, everyMs = 1_000L / LINK_PER_SECOND) }
        if (!share.allows(nowMs) || !all.allows(nowMs, keep = if (direct) 0 else RESERVE)) return false
        share.take(nowMs)
        all.take(nowMs)
        return true
    }

    /** The shares of links that are gone. */
    fun retain(ready: Collection<LinkId>) {
        links.keys.retainAll(ready.toSet())
    }

    companion object {
        const val CAP = 16
        const val PER_SECOND = 8
        const val RESERVE = 8
        const val LINK_SHARE = 4
        const val LINK_PER_SECOND = 2
    }
}

/**
 * Sends a directed packet on one given link only: an answer to a handshake request goes back the way the request
 * came, never on every link. The mesh does not offer that yet; [SessionManager]'s default sends only when [via] is the
 * link to the recipient itself and drops the answer otherwise. With `MeshRouter.sendDirected(..., via)` (radio, M3
 * phase 3) it becomes that call.
 */
fun interface LinkSender {
    fun send(to: PeerId, type: PacketType, payload: ByteArray, padded: Boolean, via: LinkId): MeshSendResult
}
