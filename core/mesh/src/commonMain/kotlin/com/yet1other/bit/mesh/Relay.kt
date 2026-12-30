package com.yet1other.bit.mesh

import com.yet1other.bit.common.bytes.Decoded
import com.yet1other.bit.common.state.MonotonicClock
import com.yet1other.bit.mesh.wire.FragmentPayload
import com.yet1other.bit.mesh.wire.Fragments
import com.yet1other.bit.mesh.wire.MeshPacket
import com.yet1other.bit.mesh.wire.PacketCodec
import com.yet1other.bit.mesh.wire.PacketId
import com.yet1other.bit.mesh.wire.PacketType
import com.yet1other.bit.mesh.wire.SeenSet
import com.yet1other.bit.transport.Channel
import com.yet1other.bit.transport.HopAck
import com.yet1other.bit.transport.LinkId
import com.yet1other.bit.transport.LinkInfo
import com.yet1other.bit.transport.LinkManager
import com.yet1other.bit.transport.PeerId
import com.yet1other.bit.transport.SendResult
import com.yet1other.bit.transport.TrafficClass
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * What this phone spends on other phones' packets (tune). None of these times depends on how often phones scan: they
 * run on links that are Ready. A route that comes back only after a scan gap is left to the end-to-end retry.
 */
data class RelayLimits(
    /** New packets one neighbor may hand us to relay, whoever sent them: about what one GATT link carries. */
    val perNeighbor: Rate = Rate(perSecond = 20, burst = 120),
    /**
     * The same per sender and neighbor. Per neighbor, because the sender of a directed packet is not authenticated: a
     * neighbor that writes another phone's `PeerId` must not use up that phone's share on its own link.
     */
    val perSender: Rate = Rate(perSecond = 8, burst = 64),
    /**
     * Our own packets for peers that are not neighbors, which go on every link: handshakes (answers to a forged message
     * 1 included) and the rest apart, so the one cannot use up the other. Together below [perSender], so the next relay
     * takes them. A fragmented packet is taken whole.
     */
    val ownHandshakes: Rate = Rate(perSecond = 2, burst = 16),
    val ownOther: Rate = Rate(perSecond = 6, burst = 48),
    /** Sender shares remembered; past it the least recently used one starts full again. */
    val maxSenders: Int = 512,
    /** Forwards that wait for a hop ack; past it a packet is forwarded once, with no resend. */
    val maxPending: Int = 256,
    /** The same for the packets of one neighbor, so that eight of them always find a place. */
    val maxPendingPerNeighbor: Int = 32,
    /**
     * Fragments of large packets that wait on one link: the link's own bound
     * ([com.yet1other.bit.transport.link.LinkLimits.relayedPartsQueue]). Divided among the neighbors they come from.
     */
    val partsQueue: Int = 128,
    /** A forward without a hop ack goes out again this long after its write, as our own packets do (ADR-028). */
    val ackTimeoutMs: Long = 5_000,
    val resends: Int = 2,
    /**
     * Broadcasts of other phones (announces, live texts) that one neighbor may hand us first, and that one sender may
     * have us relay. Apart from the shares of directed packets, so a crowd's announces do not use those up. The sender
     * is proven by the signature here, so its share holds for all neighbors together.
     */
    val broadcastsPerNeighbor: Rate = Rate(perSecond = 10, burst = 60),
    val broadcastsPerSender: Rate = Rate(perSecond = 2, burst = 16),
) {
    data class Rate(val perSecond: Int, val burst: Int)

    companion object {
        /** Of our own share for far peers, what a large packet leaves for texts, acks and read marks. */
        const val KEPT_FOR_SMALL = 4
    }
}

/**
 * Where a directed packet goes (ADR-020 B, ADR-064): only to the recipient if [bound] has its Ready link, otherwise to
 * every Ready link, the one that names the recipient first; never to [except], the link it came from.
 */
internal fun route(
    ready: Map<LinkId, LinkInfo>,
    to: PeerId,
    bound: Map<PeerId, LinkId>,
    except: (LinkInfo) -> Boolean = { false },
): List<LinkInfo> {
    val own = bound[to]?.let(ready::get)?.takeIf { it.neighborHint == to }
    if (own != null) return listOf(own).filterNot(except)
    return ready.values.filterNot(except).sortedByDescending { it.neighborHint == to }
}

/**
 * Forwards directed packets of other phones (ADR-020 B). Only the `ttl` byte changes. Runs on the router's serial
 * coroutine context, like the rest of its state.
 *
 * **Custody.** We hop-ack a packet (epoch 0) once at least one link queue took it, and every later copy of it. A packet
 * that we refuse is neither acked nor remembered, so a resend or a copy on a shorter path gets another chance. A
 * forward that no neighbor acks is sent again at most [RelayLimits.resends] times, on the route of that moment, but
 * never on a link where a copy still waits to be written or had less than [RelayLimits.ackTimeoutMs] for its ack. The
 * first ack from any neighbor ends it. The packet keeps its id, so a copy that did arrive is only a duplicate.
 */
internal class Relay(
    private val self: PeerId,
    private val links: LinkManager,
    private val scope: CoroutineScope,
    private val clock: MonotonicClock,
    private val limits: RelayLimits,
    /** The links of [MeshRouter.setBound], as they are now. */
    private val bound: () -> Map<PeerId, LinkId>,
    private val count: (MeshCounters.() -> MeshCounters) -> Unit,
    private val ackCustody: (LinkId, PacketId) -> Unit,
) {
    /** Apart from the seen-set of packets for us: strangers' traffic cannot push our entries out. */
    private val seen = SeenSet()

    /** By the neighbor's LINK_HELLO name, not by link: a reconnect goes on with the share it left. */
    private val neighborShares = HashMap<PeerId?, TokenBucket>()
    private val senderShares = LinkedHashMap<Pair<PeerId?, PeerId>, TokenBucket>() // least recently used first

    /** By packet id; a list, because two senders can use one id (a forgery). In the order they came. */
    private val pending = HashMap<Long, MutableList<Forward>>()

    /** For tests: how many neighbor shares, sender shares and waiting forwards are kept. */
    internal val sizes: Triple<Int, Int, Int>
        get() = Triple(neighborShares.size, senderShares.size, pending.values.sumOf { it.size })

    /**
     * A large packet of [count] fragments on its way through us. What it says of itself is not proven, so it holds room
     * only for as many fragments to come as already came ([held]).
     */
    private class Large(val count: Int, rounds: Int) {
        /** The fragments taken so far. */
        var taken = 0

        /** Who gave the last fragment, over which link and when. */
        var from: PeerId? = null
        var ingress: LinkId? = null
        var at = 0L

        /**
         * Per link, whether the packet goes there. Decided at its first fragment for that link; false = that link gets
         * no more of it.
         */
        val goes = HashMap<LinkId, Boolean>()

        /** The packet ids refused to [from] while no link takes it, at most [count]. One of them again is a resend. */
        val refused = HashSet<Long>()

        val left
            get() = maxOf(0, count - taken)

        val held
            get() = minOf(left, taken)

        /**
         * When the last write of one of its fragments ended, for the first send and for each resend. Apart, or the
         * first fragment sent again would make the others wait a whole ack time more.
         */
        val writtenAt = List(rounds) { MutableStateFlow(0L) }
    }

    private data class LargeKey(val sender: PeerId, val fragmentId: Long, val count: Int)

    /** For tests: the most refused ids kept for one large packet. */
    internal val refusedKept: Int
        get() = large.values.maxOfOrNull { it.refused.size } ?: 0

    /** Oldest first, for [LARGE_KEPT_MS] after the last fragment, at most [MAX_LARGE_PER_NEIGHBOR] of each neighbor. */
    private val large = LinkedHashMap<LargeKey, Large>()

    /**
     * Fragments of large packets in each link's queue, by the neighbor that gave them. The writes end on another
     * thread.
     */
    private val queuedParts = MutableStateFlow<Map<Pair<LinkId, PeerId?>, Int>>(emptyMap())

    private class Forward(val packet: MeshPacket, val frame: ByteArray, val ingress: LinkId, val from: PeerId?) {
        /** A fragment of a large packet waits behind the small ones on the link. */
        val cls =
            if (packet.type == PacketType.Fragment && Fragments.isPartOfLarge(packet.payload)) TrafficClass.RelayedParts
            else TrafficClass.Relay
        var sentOn: Set<LinkId> = emptySet()

        /** The copies on the way: when each link's write ended, or null while the copy waits in the link queue. */
        val copies = MutableStateFlow<Map<LinkId, Long?>>(emptyMap())
        var watch: Job? = null
        var large: Large? = null
    }

    fun onPacket(packet: MeshPacket, bytes: ByteArray, ingress: LinkId) {
        val now = clock.nowMs()
        if (packet.type == PacketType.FileChunk) return count { copy(relayFileDrops = relayFileDrops + 1) }
        if (packet.sender == self || seen.contains(packet.sender, packet.packetId, now)) {
            ackCustody(ingress, packet.packetId)
            return count { copy(relayDuplicateDrops = relayDuplicateDrops + 1) }
        }
        if (packet.hops >= packet.initialTtl) return count { copy(relayTtlDrops = relayTtlDrops + 1) }
        val forward =
            Forward(
                packet,
                PacketCodec.relayed(bytes, packet.initialTtl, packet.hops),
                ingress,
                links.links.value[ingress]?.neighborHint,
            )
        val targets = targets(forward)
        if (targets.isEmpty() && packet.isOnItsLastHop()) {
            // Our neighbors could only drop it.
            return count { copy(relayTtlDrops = relayTtlDrops + 1) }
        }
        if (targets.isEmpty()) return count { copy(relayNoRouteDrops = relayNoRouteDrops + 1) }
        // The sender first: a sender over its share does not use up the neighbor's, which others come through too.
        if (!senderShare(forward.from, packet.sender, now).take(now)) {
            return count { copy(relaySenderLimitDrops = relaySenderLimitDrops + 1) }
        }
        if (!neighborShares.getOrPut(forward.from) { TokenBucket(limits.perNeighbor, now) }.take(now)) {
            return count { copy(relayNeighborLimitDrops = relayNeighborLimitDrops + 1) }
        }
        if (forward.cls == TrafficClass.RelayedParts && !admits(forward, targets, now))
            return count { copy(relayQueueDrops = relayQueueDrops + 1) }
        if (!send(forward, targets.filter { goes(forward, it) }))
            return count { copy(relayQueueDrops = relayQueueDrops + 1) }
        forward.large?.let { known ->
            known.taken++
            // A link that had no room for this one could not complete the packet.
            for (target in targets) if (target.id !in forward.sentOn) known.goes[target.id] = false
        }
        seen.firstSeen(packet.sender, packet.packetId, now)
        ackCustody(ingress, packet.packetId)
        count { copy(relayedPackets = relayedPackets + 1) }
        if (awaitsAck(packet, targets) && hasPendingRoom(forward.from)) {
            pending.getOrPut(packet.packetId.value) { mutableListOf() } += forward
            forward.watch = scope.launch { watch(forward) }
        }
    }

    /**
     * A large packet is worth nothing without its last fragment. So the first fragment for a link decides for all: the
     * packet goes there only if the neighbor that gives it has room for the rest in that link's queue. If no link takes
     * it, its fragments get no ack until one of them comes again, or comes from another neighbor: then it is decided
     * anew.
     */
    private fun admits(forward: Forward, targets: List<LinkInfo>, now: Long): Boolean {
        val packet = forward.packet
        val fragment = (FragmentPayload.decode(packet.payload) as? Decoded.Ok)?.value ?: return true
        large.entries.removeAll { now - it.value.at >= LARGE_KEPT_MS }
        val known =
            large.getOrPut(LargeKey(packet.sender, fragment.fragmentId, fragment.count)) {
                val same = large.entries.filter { it.value.from == forward.from }
                if (same.size >= MAX_LARGE_PER_NEIGHBOR) large.remove(same.first().key)
                Large(fragment.count, rounds = 1 + limits.resends)
            }
        // More ids than the packet has fragments are no single run of it: anew too, and the ids do not pile up.
        if (
            known.refused.isNotEmpty() &&
                (known.from != forward.from ||
                    packet.packetId.value in known.refused ||
                    known.refused.size >= known.count)
        ) {
            known.refused.clear()
            known.goes.clear()
        }
        known.from = forward.from
        known.ingress = forward.ingress
        known.at = now
        forward.large = known
        for (target in targets) known.goes.getOrPut(target.id) { known.left <= room(target, known, now) }
        val goes = targets.any { goes(forward, it) }
        // Once a fragment was taken, a refusal is only of this one.
        if (!goes && known.taken == 0) known.refused += packet.packetId.value
        return goes
    }

    private fun goes(forward: Forward, link: LinkInfo) = forward.large?.goes?.get(link.id) != false

    /**
     * What the neighbor that gives [packet] may still put in the queue of [link], beside what its other packets hold
     * there.
     */
    private fun room(link: LinkInfo, packet: Large, now: Long): Int {
        val held =
            large.values.sumOf {
                if (
                    it !== packet &&
                        it.from == packet.from &&
                        it.ingress != null &&
                        it.goes[link.id] == true &&
                        now - it.at < HELD_MS
                )
                    it.held
                else 0
            }
        return share(link) - (queuedParts.value[link.id to packet.from] ?: 0) - held
    }

    /**
     * An equal part of the link's queue for each neighbor that can give us something for it, whether it does or not.
     */
    private fun share(link: LinkInfo): Int {
        val givers = links.links.value.values.mapTo(HashSet()) { it.neighborHint }.also { it -= link.neighborHint }.size
        return maxOf(limits.partsQueue / maxOf(1, givers), MIN_SHARE)
    }

    private fun hasPendingRoom(from: PeerId?): Boolean {
        val all = pending.values.flatten()
        return all.size < limits.maxPending && all.count { it.from == from } < limits.maxPendingPerNeighbor
    }

    private fun over(forward: Forward) {
        val id = forward.packet.packetId.value
        val sameId = pending[id] ?: return
        sameId.remove(forward)
        if (sameId.isEmpty()) pending.remove(id)
    }

    /** An ack names no sender: with two packets of one id on that link, each ack ends one, the older first. */
    fun onHopAck(ack: HopAck) {
        for (id in ack.packetIds) {
            val forward = pending[id]?.firstOrNull { ack.link in it.sentOn } ?: continue
            over(forward)
            forward.watch?.cancel()
        }
    }

    /** Forgets the shares of neighbors that are gone, once they are full again: a new one would be the same. */
    fun onLinks(ready: Collection<LinkInfo>) {
        val now = clock.nowMs()
        val here = ready.map { it.neighborHint }.toSet()
        neighborShares.entries.retainAll { it.key in here || !it.value.isFull(now) }
        senderShares.entries.retainAll { it.key.first in here || !it.value.isFull(now) }
        val ids = ready.mapTo(HashSet()) { it.id }
        queuedParts.update { all -> all.filterKeys { it.first in ids } }
        for (known in large.values) {
            if (known.ingress !in ids) known.ingress = null
            known.goes.keys.retainAll(ids)
        }
    }

    /**
     * The neighbor it came from is excluded by name too: it may have another link, or a new one by a resend. On its
     * last hop a packet is of use only to the recipient.
     */
    private fun targets(forward: Forward): List<LinkInfo> {
        val to = forward.packet.recipient!!
        val all = route(links.links.value, to, bound()) { it.id == forward.ingress || it.neighborHint == forward.from }
        return if (forward.packet.isOnItsLastHop()) all.filter { it.neighborHint == to } else all
    }

    private fun MeshPacket.isOnItsLastHop() = hops + 1 == initialTtl

    /** True if at least one link queue took it. */
    private fun send(forward: Forward, targets: List<LinkInfo>, round: Int = 0): Boolean {
        val part = forward.cls == TrafficClass.RelayedParts
        val taken = targets.filter { link ->
            val slot = link.id to forward.from
            if (part && (queuedParts.value[slot] ?: 0) >= share(link)) return@filter false
            // Listed before the send: the write can end at once.
            forward.copies.update { it + (link.id to null) }
            if (part) queuedParts.update { it + (slot to (it[slot] ?: 0) + 1) }
            val result =
                links.send(link.id, Channel.Mesh, forward.frame, forward.cls) {
                    forward.copies.update { it + (link.id to clock.nowMs()) }
                    forward.large?.writtenAt?.get(round)?.value = clock.nowMs()
                    if (part) unqueue(slot)
                }
            if (result != SendResult.Queued) {
                forward.copies.update { it - link.id }
                if (part) unqueue(slot)
            }
            result == SendResult.Queued
        }
        if (taken.isEmpty()) return false
        forward.sentOn += taken.map { it.id }
        count { copy(relayedFrames = relayedFrames + taken.size) }
        return true
    }

    private fun unqueue(slot: Pair<LinkId, PeerId?>) = queuedParts.update { all ->
        val left = (all[slot] ?: return@update all) - 1
        if (left > 0) all + (slot to left) else all - slot
    }

    /** The recipient acks only what its session opens, so never a handshake; a relay acks every packet it takes. */
    private fun awaitsAck(packet: MeshPacket, targets: List<LinkInfo>): Boolean =
        packet.type == PacketType.NoiseTransport ||
            packet.type == PacketType.Fragment ||
            targets.any { it.neighborHint != packet.recipient }

    private suspend fun watch(forward: Forward) {
        repeat(limits.resends) { round ->
            awaitAckTime(forward, round)
            val now = clock.nowMs()
            // What is left are copies whose ack may still come; the others are over.
            forward.copies.update {
                it.filterValues { writtenAt -> writtenAt == null || now - writtenAt < limits.ackTimeoutMs }
            }
            val targets = targets(forward).filter { it.id !in forward.copies.value && goes(forward, it) }
            if (targets.isNotEmpty() && send(forward, targets, round + 1)) {
                count { copy(relayResends = relayResends + 1) }
                if (!awaitsAck(forward.packet, targets)) {
                    over(forward)
                    return
                }
            }
        }
        awaitAckTime(forward, limits.resends)
        over(forward)
        count { copy(relayUnacked = relayUnacked + 1) }
    }

    /**
     * Until the oldest written copy had its time for an ack. While every copy still waits in a link queue there is
     * nothing to count; once all their links are gone, the count starts then. The recipient acks a large packet only
     * once it has all of it, so there the count starts again with every fragment written in this [round]: on a slow
     * link the whole takes longer than one ack's time.
     */
    private suspend fun awaitAckTime(forward: Forward, round: Int) {
        val from =
            combine(forward.copies, links.links) { copies, ready ->
                    copies.values.filterNotNull().minOrNull()
                        ?: clock.nowMs().takeIf { copies.keys.none { it in ready } }
                }
                .filterNotNull()
                .first()
        while (true) {
            val left =
                maxOf(from, forward.large?.writtenAt?.get(round)?.value ?: 0) + limits.ackTimeoutMs - clock.nowMs()
            if (left <= 0) return
            delay(left)
        }
    }

    private fun senderShare(neighbor: PeerId?, sender: PeerId, now: Long): TokenBucket {
        val key = neighbor to sender
        val share = senderShares.remove(key) ?: TokenBucket(limits.perSender, now)
        if (senderShares.size >= limits.maxSenders) senderShares.remove(senderShares.keys.first())
        senderShares[key] = share
        return share
    }

    companion object {
        /** LINK_ACK epoch of a relay (ADR-028): it has the packet, nobody opened it. */
        const val CUSTODY_EPOCH = 0

        /** As long as the recipient waits for the rest of a packet (§5.6). */
        const val LARGE_KEPT_MS = 30_000L
        const val MAX_LARGE_PER_NEIGHBOR = 64

        /**
         * A packet whose fragments stopped holds its room this much longer. Its fragments may still come after that.
         */
        const val HELD_MS = 5_000L

        /** Fragments of a full part of a voice note: with more than eight neighbors each still gets one through. */
        const val MIN_SHARE = 9
    }
}

internal class TokenBucket(private val rate: RelayLimits.Rate, private var at: Long) {
    private var tokens = rate.burst.toDouble()

    private fun refill(now: Long) {
        tokens = minOf(rate.burst.toDouble(), tokens + (now - at) * rate.perSecond / 1_000.0)
        at = now
    }

    fun isFull(now: Long): Boolean {
        refill(now)
        return tokens >= rate.burst
    }

    fun has(now: Long): Boolean {
        refill(now)
        return tokens >= 1
    }

    fun take(now: Long): Boolean {
        if (!has(now)) return false
        tokens -= 1
        return true
    }
}

/**
 * Our own share for packets to peers that are not neighbors (see [RelayLimits.ownOther]). [take] may run on any thread:
 * the router's send runs on the caller's coroutine.
 */
internal class OwnShare(private val rate: RelayLimits.Rate, now: Long) {
    private class State(val tokens: Double, val at: Long)

    private val state = MutableStateFlow(State(rate.burst.toDouble(), now))

    /** [n] tokens taken for a packet that no link queued. */
    fun giveBack(n: Int) = state.update { State(minOf(rate.burst.toDouble(), it.tokens + n), it.at) }

    /**
     * [n] tokens at once, only if [keep] stay; a packet larger than that goes when the share is full, and the share
     * goes below 0.
     */
    fun take(n: Int, now: Long, keep: Int = 0): Boolean {
        while (true) {
            val old = state.value
            val tokens =
                minOf(rate.burst.toDouble(), old.tokens + (now - old.at).coerceAtLeast(0) * rate.perSecond / 1_000.0)
            if (tokens < minOf(n + keep, rate.burst)) return false
            if (state.compareAndSet(old, State(tokens - n, maxOf(now, old.at)))) return true
        }
    }
}
