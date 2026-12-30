package com.yet1other.bit.mesh

import com.yet1other.bit.common.state.MonotonicClock
import com.yet1other.bit.common.state.RandomBytes
import com.yet1other.bit.mesh.wire.MeshPacket
import com.yet1other.bit.mesh.wire.PacketCodec
import com.yet1other.bit.mesh.wire.PacketId
import com.yet1other.bit.transport.Channel
import com.yet1other.bit.transport.LinkId
import com.yet1other.bit.transport.LinkInfo
import com.yet1other.bit.transport.LinkManager
import com.yet1other.bit.transport.PeerId
import com.yet1other.bit.transport.SendResult
import com.yet1other.bit.transport.TrafficClass
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Forwards broadcasts of other phones (ADR-020 B, ADR-042). The router gives it only packets that verified and that are
 * in the seen-set, so a forged packet goes no further and no packet goes round twice. Only the `ttl` byte changes. Runs
 * on the router's serial coroutine context.
 *
 * Each packet waits a random [WAIT_MIN_MS]..[WAIT_MAX_MS]. Then it goes to every neighbor that did not send it to us
 * meanwhile, is not its sender and does not have it another way ([hasItAnotherWay]).
 *
 * The `ttl` byte is not signed and the first neighbor to hand us a packet may lie or be over its share. So a packet
 * that did not go on stays known for [KEPT_MS], and a genuine copy from another neighbor can still start it.
 *
 * It goes as far as its sender allowed, at most [MeshPacket.MAX_TTL] hops, however many neighbors we have. Until
 * 2026-12-29 a phone with 6 neighbors cut that to 5. In a crowd that stands in groups the far ones then got neither the
 * announces nor the texts, and a repeat ended at the same place. It saved the busiest relay 0 to 9 % with 50 phones, 20
 * to 36 % in a long strip of 100 to 200 (ADR-062). All types have one limit: a text is worth nothing beyond the
 * announce that its signature is checked with.
 *
 * No hop ack and no resend: the next announce repairs a lost one, and a live text has no retry (ADR-011).
 */
internal class BroadcastRelay(
    private val self: PeerId,
    private val links: LinkManager,
    private val scope: CoroutineScope,
    private val clock: MonotonicClock,
    private val random: RandomBytes,
    private val limits: RelayLimits,
    private val count: (MeshCounters.() -> MeshCounters) -> Unit,
) {
    private class Entry(packet: MeshPacket, val frame: ByteArray, val giver: PeerId, val since: Long) {
        val sender = packet.sender
        var initialTtl = packet.initialTtl
            private set

        var hops = packet.hops
            private set

        val heardFrom = hashSetOf(giver)

        /** It waits or went on. */
        var started = false

        /**
         * The copy that reaches furthest counts, so a neighbor cannot shorten the way of a packet it did not bring
         * alone.
         */
        fun heard(copy: MeshPacket, from: PeerId) {
            heardFrom += from
            val reach = copy.initialTtl - copy.hops
            if (reach > initialTtl - hops || reach == initialTtl - hops && copy.hops < hops) {
                hops = copy.hops
                initialTtl = copy.initialTtl
            }
        }

        /** The same packet: every byte but the `ttl`. An altered copy proves nothing. */
        fun isCopy(bytes: ByteArray): Boolean =
            bytes.size == frame.size && bytes.indices.all { it == PacketCodec.TTL_OFFSET || bytes[it] == frame[it] }
    }

    /**
     * The broadcasts of the last [KEPT_MS], oldest first: at most [MAX_KEPT], [MAX_KEPT_PER_NEIGHBOR] of one neighbor.
     */
    private val recent = LinkedHashMap<Pair<PeerId, PacketId>, Entry>()
    private val neighborShares = HashMap<PeerId, TokenBucket>()
    private val senderShares = LinkedHashMap<PeerId, TokenBucket>() // least recently used first

    /** Per neighbor: the phones it has a link to, and when we last saw that (oldest first). See [learn]. */
    private val linksOf = HashMap<PeerId, LinkedHashMap<PeerId, Long>>()

    /** Our frames in each link's queue. The writes end on another thread. */
    private val queued = MutableStateFlow<Map<LinkId, Int>>(emptyMap())

    internal class Sizes(val recent: Int, val neighborShares: Int, val senderShares: Int, val knownLinks: Int)

    /** For tests. */
    internal val sizes: Sizes
        get() = Sizes(recent.size, neighborShares.size, senderShares.size, linksOf.values.sumOf { it.size })

    /** A verified broadcast, for the first time. */
    fun onNew(packet: MeshPacket, bytes: ByteArray, ingress: LinkId) {
        // The link it came on can be gone meanwhile (a held message); its sender then stands for the neighbor.
        val from = links.links.value[ingress]?.neighborHint ?: packet.sender
        val now = clock.nowMs()
        learn(packet, from, now)
        val entry = Entry(packet, bytes, from, now)
        keep(packet.sender to packet.packetId, entry, now)
        start(entry, from, now)?.let(count)
    }

    /**
     * A broadcast we have already. Only a genuine copy of a recent one counts: nobody checks the signature of this one.
     */
    fun onCopy(packet: MeshPacket, bytes: ByteArray, ingress: LinkId) {
        val from = links.links.value[ingress]?.neighborHint ?: return
        val now = clock.nowMs()
        val entry =
            recent[packet.sender to packet.packetId]?.takeIf { now - it.since < KEPT_MS && it.isCopy(bytes) } ?: return
        learn(packet, from, now)
        entry.heard(packet, from)
        if (!entry.started) start(entry, from, now)
    }

    /** Forgets the neighbors that are gone. Their share stays until it is full again, as in [Relay]. */
    fun onLinks(ready: Collection<LinkInfo>) {
        val now = clock.nowMs()
        val here = ready.mapTo(HashSet()) { it.neighborHint }
        neighborShares.entries.retainAll { it.key in here || !it.value.isFull(now) }
        linksOf.keys.retainAll(here)
        val ids = ready.mapTo(HashSet()) { it.id }
        queued.update { all -> all.filterKeys { it in ids } }
    }

    private fun keep(key: Pair<PeerId, PacketId>, entry: Entry, now: Long) {
        while (recent.size >= MAX_KEPT || recent.isNotEmpty() && now - recent.values.first().since >= KEPT_MS) recent
            .remove(recent.keys.first())
        val ofGiver = recent.filterValues { it.giver == entry.giver }.keys
        if (ofGiver.size >= MAX_KEPT_PER_NEIGHBOR) recent.remove(ofGiver.first())
        recent[key] = entry
    }

    /**
     * Lets [entry], brought by [from], wait and go on. Returns what to count when it may not: another copy may still
     * start it.
     */
    private fun start(entry: Entry, from: PeerId, now: Long): (MeshCounters.() -> MeshCounters)? {
        if (entry.hops >= entry.initialTtl) return { copy(broadcastTtlDrops = broadcastTtlDrops + 1) }
        if (targets(entry).isEmpty()) return null
        val senderShare = senderShare(entry.sender, now)
        val neighborShare = neighborShares.getOrPut(from) { TokenBucket(limits.broadcastsPerNeighbor, now) }
        // Both or none, so the one that is over does not use up the other.
        if (!senderShare.has(now)) return { copy(broadcastSenderLimitDrops = broadcastSenderLimitDrops + 1) }
        if (!neighborShare.take(now)) return { copy(broadcastNeighborLimitDrops = broadcastNeighborLimitDrops + 1) }
        senderShare.take(now)
        entry.started = true
        scope.launch {
            delay(WAIT_MIN_MS + (random.next(1)[0].toInt() and 0xFF) * (WAIT_MAX_MS - WAIT_MIN_MS) / 255)
            send(entry)
        }
        return null
    }

    private fun send(entry: Entry) {
        val open = targets(entry)
        val now = clock.nowMs()
        val targets = open.filterNot { hasItAnotherWay(it.neighborHint, entry, now) }
        if (targets.size < open.size)
            count { copy(broadcastSuppressedFrames = broadcastSuppressedFrames + open.size - targets.size) }
        if (targets.isEmpty()) return
        val frame = PacketCodec.relayed(entry.frame, entry.initialTtl, entry.hops)
        val sent = targets.count { queue(it.id, frame) }
        count {
            copy(
                relayedBroadcasts = relayedBroadcasts + if (sent > 0) 1 else 0,
                relayedBroadcastFrames = relayedBroadcastFrames + sent,
                broadcastQueueDrops = broadcastQueueDrops + targets.size - sent,
            )
        }
    }

    /**
     * At most [MAX_QUEUED] of ours at once in a link's relay queue, which the directed packets of other phones share.
     */
    private fun queue(link: LinkId, frame: ByteArray): Boolean {
        if ((queued.value[link] ?: 0) >= MAX_QUEUED) return false
        // Counted before the send: the write can end at once.
        queued.update { it + (link to (it[link] ?: 0) + 1) }
        val taken = links.send(link, Channel.Mesh, frame, TrafficClass.Relay) { unqueue(link) } == SendResult.Queued
        if (!taken) unqueue(link)
        return taken
    }

    private fun unqueue(link: LinkId) = queued.update { all ->
        val left = (all[link] ?: return@update all) - 1
        if (left > 0) all + (link to left) else all - link
    }

    /** One link to each neighbor that did not give us [entry] and is not its sender. */
    private fun targets(entry: Entry): List<LinkInfo> =
        links.links.value.values
            .filter { it.neighborHint != entry.sender && it.neighborHint !in entry.heardFrom }
            .distinctBy { it.neighborHint }

    /**
     * The suppression rule, the one place to change it (ADR-042): [target] is linked to the packet's sender, or to
     * [WITNESSES] neighbors that had the packet before us. A neighbor can claim a link it does not have, and hold back
     * what it should pass on, so one alone does not count. Its sender counts alone: it can only hold back its own.
     *
     * Each phone relies only on phones that decided before it, back to the sender, so two cannot leave [target] to each
     * other.
     */
    private fun hasItAnotherWay(target: PeerId, entry: Entry, now: Long): Boolean =
        linked(target, entry.sender, now) || entry.heardFrom.count { linked(target, it, now) } >= WITNESSES

    /**
     * One hop means that [from] got the packet from its sender itself, so the two have a link. [from] can lie about its
     * own links only: an honest phone never passes on a 0 of a neighbor that is not the sender (see the router).
     */
    private fun learn(packet: MeshPacket, from: PeerId, now: Long) {
        if (packet.hops != 1 || packet.sender == self || packet.sender == from) return
        val known = linksOf.getOrPut(from) { LinkedHashMap() }
        known.remove(packet.sender)
        if (known.size >= MAX_LINKS_PER_NEIGHBOR) known.remove(known.keys.first())
        known[packet.sender] = now
    }

    private fun linked(a: PeerId, b: PeerId, now: Long): Boolean = seenLink(a, b, now) || seenLink(b, a, now)

    private fun seenLink(neighbor: PeerId, other: PeerId, now: Long): Boolean =
        linksOf[neighbor]?.get(other)?.let { now - it < LINK_KNOWN_MS } == true

    private fun senderShare(sender: PeerId, now: Long): TokenBucket {
        val share = senderShares.remove(sender) ?: TokenBucket(limits.broadcastsPerSender, now)
        if (senderShares.size >= limits.maxSenders) senderShares.remove(senderShares.keys.first())
        senderShares[sender] = share
        return share
    }

    companion object {
        /** How long a packet waits for copies (tune). ADR-042; ADR-020 had 20-80 ms, too short for slow links. */
        const val WAIT_MIN_MS = 150L
        const val WAIT_MAX_MS = 600L
        const val WITNESSES = 2

        /** A link between two other phones counts this long after we saw it: three normal announce intervals. */
        const val LINK_KNOWN_MS = 3 * AnnounceTiming.ANNOUNCE_INTERVAL_MS
        const val MAX_LINKS_PER_NEIGHBOR = 256

        /** Copies of one packet come within seconds. */
        const val KEPT_MS = 10_000L
        const val MAX_KEPT_PER_NEIGHBOR = 64
        const val MAX_KEPT = 512

        /** Half of the link's relay queue. */
        const val MAX_QUEUED = 32
    }
}
