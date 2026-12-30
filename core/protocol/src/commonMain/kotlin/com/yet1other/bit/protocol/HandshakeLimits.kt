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
 * Who a handshake packet comes from, as far as we can tell: the sender field is not authenticated (ADR-030). Each has
 * limits of its own, so a flood in one cannot use up the others.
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
 * The handshake work of one claimed sender. [answers]: an extra to [AnswerCap], which is the bound. [reads]: messages 2
 * and 3 that cost cryptography; links and routes have only reads limits ([readsOfLink], [readsInTotal]).
 */
internal class HandshakeLimits private constructor(val answers: RateLimit, val reads: RateLimit) {
    companion object {
        fun ofSender() = HandshakeLimits(RateLimit(burst = 4, everyMs = 5_000), RateLimit(burst = 8, everyMs = 500))

        /** Relayed reads that came in over one link: a neighbor can make up any number of senders. */
        fun readsOfLink() = RateLimit(burst = 16, everyMs = 250)

        /** The reads of everyone on one route. */
        fun readsInTotal() = RateLimit(burst = 32, everyMs = 125)
    }
}

/**
 * Everything a stranger can make us send (ADR-030, amendment 2026-12-13): a message 2, the same one again, a session
 * confirmation. The claimed sender can change with every request, so the bound is one cap for the whole phone, checked
 * before any Noise work: [CAP] at once, then [PER_SECOND]. Each ingress link has two shares of it: one for the requests
 * it relays ([LINK_SHARE], then [LINK_PER_SECOND]) and one for its neighbor's own ([OWN_SHARE], then [OWN_PER_SECOND]),
 * so a stranger far away cannot use up an honest relay's own handshake. Relayed requests leave [RESERVE] of the cap to
 * direct neighbors.
 */
internal class AnswerCap {
    private val all = RateLimit(burst = CAP, everyMs = 1_000L / PER_SECOND)
    private val links = HashMap<Pair<LinkId, Boolean>, RateLimit>()

    /** Takes one answer for a request that came in on [ingress]; [direct] = from the neighbor of that link itself. */
    fun take(ingress: LinkId, direct: Boolean, nowMs: Long): Boolean {
        val share =
            links.getOrPut(ingress to direct) {
                if (direct) RateLimit(burst = OWN_SHARE, everyMs = 1_000L / OWN_PER_SECOND)
                else RateLimit(burst = LINK_SHARE, everyMs = 1_000L / LINK_PER_SECOND)
            }
        if (!share.allows(nowMs) || !all.allows(nowMs, keep = if (direct) 0 else RESERVE)) return false
        share.take(nowMs)
        all.take(nowMs)
        return true
    }

    /** The shares of links that are gone. */
    fun retain(ready: Collection<LinkId>) {
        val links = ready.toSet()
        this.links.keys.retainAll { (link, _) -> link in links }
    }

    companion object {
        const val CAP = 16
        const val PER_SECOND = 8
        const val RESERVE = 8
        const val LINK_SHARE = 4
        const val LINK_PER_SECOND = 2
        const val OWN_SHARE = 4
        const val OWN_PER_SECOND = 2
    }
}

/**
 * Sends a directed packet on one given link only: an answer to a handshake request goes back the way the request came,
 * never on every link. [SessionManager]'s default is `MeshRouter.sendDirected(..., via)`, which answers NoRoute when
 * [via] is no longer Ready; tests put a fake mesh here.
 */
fun interface LinkSender {
    fun send(to: PeerId, type: PacketType, payload: ByteArray, padded: Boolean, via: LinkId): MeshSendResult
}
