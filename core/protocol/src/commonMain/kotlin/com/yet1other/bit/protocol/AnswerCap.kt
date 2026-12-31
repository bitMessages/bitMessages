package com.yet1other.bit.protocol

import com.yet1other.bit.transport.LinkId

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
