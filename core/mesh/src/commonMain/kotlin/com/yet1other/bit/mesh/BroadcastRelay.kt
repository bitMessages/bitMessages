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
import kotlinx.coroutines.launch

/**
 * Forwards broadcasts of other phones (ADR-020 B). The router gives it only packets that verified and that are in the
 * seen-set, so a forged packet goes no further and no packet goes round twice. Only the `ttl` byte changes. Runs on the
 * router's serial coroutine context.
 *
 * Each packet waits a random [JITTER_MIN_MS]..[JITTER_MAX_MS]. Then it goes to every neighbor that did not send it to us
 * meanwhile and is not its sender. Heard from [ENOUGH_COPIES] neighbors or more, it goes only to those that may not get
 * it otherwise: not to a neighbor that has a link to one of the phones that had the packet before us ([linked]). Without
 * that exception a phone whose only link is to us would miss packets. Each phone relies only on phones that had the
 * packet earlier, back to the sender, so two phones cannot both leave a neighbor to each other.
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
    private class Waiting(val frame: ByteArray, var initialTtl: Int, var hops: Int, from: PeerId) {
        val heardFrom = hashSetOf(from)

        fun heard(copy: MeshPacket, from: PeerId) {
            heardFrom += from
            if (copy.hops < hops) { // the shorter path reaches further
                hops = copy.hops
                initialTtl = copy.initialTtl
            }
        }

        /** The same packet: every byte but the `ttl`. An altered copy must not count as heard. */
        fun isCopy(bytes: ByteArray): Boolean =
            bytes.size == frame.size && bytes.indices.all { it == PacketCodec.TTL_OFFSET || bytes[it] == frame[it] }
    }

    private val waiting = HashMap<Pair<PeerId, PacketId>, Waiting>()
    private val neighborShares = HashMap<PeerId, TokenBucket>()
    private val senderShares = LinkedHashMap<PeerId, TokenBucket>() // least recently used first

    /** Per neighbor: the phones it has a link to, and when we last saw that (oldest first). See [learn]. */
    private val linksOf = HashMap<PeerId, LinkedHashMap<PeerId, Long>>()

    /** For tests: what is kept (waiting packets, neighbor shares, sender shares, known links). */
    internal val sizes: List<Int>
        get() = listOf(waiting.size, neighborShares.size, senderShares.size, linksOf.values.sumOf { it.size })

    /** A verified broadcast, for the first time. */
    fun onNew(packet: MeshPacket, bytes: ByteArray, ingress: LinkId) {
        // The link it came on can be gone meanwhile (a held message); its sender then stands for the neighbor.
        val from = links.links.value[ingress]?.neighborHint ?: packet.sender
        val now = clock.nowMs()
        learn(packet, from, now)
        if (packet.hops >= packet.initialTtl) return count { copy(broadcastTtlDrops = broadcastTtlDrops + 1) }
        if (targets(packet.sender, setOf(from)).isEmpty()) return
        if (!senderShare(packet.sender, now).take(now)) {
            return count { copy(broadcastSenderLimitDrops = broadcastSenderLimitDrops + 1) }
        }
        if (!neighborShares.getOrPut(from) { TokenBucket(limits.broadcastsPerNeighbor, now) }.take(now)) {
            return count { copy(broadcastNeighborLimitDrops = broadcastNeighborLimitDrops + 1) }
        }
        // Bounded by the shares: one waits at most JITTER_MAX_MS.
        val key = packet.sender to packet.packetId
        val entry = Waiting(bytes, packet.initialTtl, packet.hops, from)
        waiting[key] = entry
        scope.launch {
            delay(JITTER_MIN_MS + (random.next(1)[0].toInt() and 0xFF) * (JITTER_MAX_MS - JITTER_MIN_MS) / 255)
            waiting.remove(key)
            send(packet.sender, entry)
        }
    }

    /** A broadcast we have already: maybe one that waits here. */
    fun onCopy(packet: MeshPacket, bytes: ByteArray, ingress: LinkId) {
        val from = links.links.value[ingress]?.neighborHint ?: return
        learn(packet, from, clock.nowMs())
        waiting[packet.sender to packet.packetId]?.let { if (it.isCopy(bytes)) it.heard(packet, from) }
    }

    /** Forgets the neighbors that are gone. Their share stays until it is full again, as in [Relay]. */
    fun onLinks(ready: Collection<LinkInfo>) {
        val now = clock.nowMs()
        val here = ready.mapTo(HashSet()) { it.neighborHint }
        neighborShares.entries.retainAll { it.key in here || !it.value.isFull(now) }
        linksOf.keys.retainAll(here)
    }

    private fun send(sender: PeerId, entry: Waiting) {
        val neighbors = links.links.value.values.distinctBy { it.neighborHint }.size
        val ttl = if (neighbors >= DENSE_NEIGHBORS) minOf(entry.initialTtl, DENSE_TTL) else entry.initialTtl
        if (entry.hops >= ttl) return count { copy(broadcastTtlDrops = broadcastTtlDrops + 1) }
        val open = targets(sender, entry.heardFrom)
        val now = clock.nowMs()
        val targets = if (entry.heardFrom.size < ENOUGH_COPIES) open else {
            open.filterNot { link -> linked(link.neighborHint, sender, now) || entry.heardFrom.any { linked(link.neighborHint, it, now) } }
        }
        if (targets.size < open.size) count { copy(broadcastSuppressedFrames = broadcastSuppressedFrames + open.size - targets.size) }
        if (targets.isEmpty()) return
        val frame = PacketCodec.relayed(entry.frame, ttl, entry.hops)
        val sent = targets.count { links.send(it.id, Channel.Mesh, frame, TrafficClass.Relay) == SendResult.Queued }
        count {
            copy(
                relayedBroadcasts = relayedBroadcasts + if (sent > 0) 1 else 0,
                relayedBroadcastFrames = relayedBroadcastFrames + sent,
                broadcastQueueDrops = broadcastQueueDrops + targets.size - sent,
            )
        }
    }

    /** One link to each neighbor that is not in [had] and is not [sender]. */
    private fun targets(sender: PeerId, had: Set<PeerId>): List<LinkInfo> =
        links.links.value.values.filter { it.neighborHint != sender && it.neighborHint !in had }.distinctBy { it.neighborHint }

    /**
     * One hop means that [from] got the packet from its sender itself, so the two have a link. The hop count is not
     * signed: a neighbor can lie about its own links and so keep from others what it sent us itself. It cannot do more.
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
        /** ADR-020 B. */
        const val JITTER_MIN_MS = 20L
        const val JITTER_MAX_MS = 80L
        const val ENOUGH_COPIES = 2
        const val DENSE_NEIGHBORS = 6
        const val DENSE_TTL = 5

        /** A link between two other phones counts this long after we saw it: three normal announce intervals. */
        const val LINK_KNOWN_MS = 3 * AnnounceTiming.ANNOUNCE_INTERVAL_MS
        const val MAX_LINKS_PER_NEIGHBOR = 256
    }
}
