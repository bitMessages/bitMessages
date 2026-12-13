package com.yet1other.bit.mesh

import com.yet1other.bit.common.state.MonotonicClock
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
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * What this phone spends on other phones' packets (tune). None of these times depends on how often phones scan:
 * they run on links that are Ready. A route that comes back only after a scan gap is left to the end-to-end retry.
 */
data class RelayLimits(
    /** New packets one neighbor may hand us to relay, whoever sent them: about what one GATT link carries. */
    val perNeighbor: Rate = Rate(perSecond = 20, burst = 120),
    /**
     * The same per sender and link. Per link, because the sender of a directed packet is not authenticated: a
     * neighbor that writes another phone's `PeerId` must not use up that phone's share on its own link.
     */
    val perSender: Rate = Rate(perSecond = 8, burst = 64),
    /** Sender shares remembered; past it the least recently used one starts full again. */
    val maxSenders: Int = 512,
    /** Forwards that wait for a hop ack; past it a packet is forwarded once, with no resend. */
    val maxPending: Int = 256,
    /** A forward without a hop ack goes out again this long after its write, as our own packets do (ADR-028). */
    val ackTimeoutMs: Long = 5_000,
    val resends: Int = 2,
    /** How long a forward may wait in the link queue before the ack timeout starts anyway. */
    val writeWaitMs: Long = 5_000,
) {
    data class Rate(val perSecond: Int, val burst: Int)
}

/**
 * Where a directed packet goes (ADR-020 B): only to the recipient if it is a Ready neighbor, otherwise to every Ready
 * link; never to [except], the link it came from.
 */
internal fun route(ready: Collection<LinkInfo>, to: PeerId, except: (LinkInfo) -> Boolean = { false }): List<LinkInfo> {
    val direct = ready.filter { it.neighborHint == to }
    return if (direct.isEmpty()) ready.filterNot(except) else direct.filterNot(except).take(1)
}

/**
 * Forwards directed packets of other phones (ADR-020 B). Only the `ttl` byte changes. Runs on the router's serial
 * coroutine context, like the rest of its state.
 *
 * **Custody.** We hop-ack a packet (epoch 0) once at least one link queue took it, and every later copy of it. A
 * packet that we refuse is neither acked nor remembered, so a resend or a copy on a shorter path gets another chance.
 * A forward that no neighbor acks is sent again at most [RelayLimits.resends] times, on the route of that moment. The
 * first ack from any neighbor ends it. The packet keeps its id, so a copy that did arrive is only a duplicate.
 */
internal class Relay(
    private val self: PeerId,
    private val links: LinkManager,
    private val scope: CoroutineScope,
    private val clock: MonotonicClock,
    private val limits: RelayLimits,
    private val count: (MeshCounters.() -> MeshCounters) -> Unit,
    private val ackCustody: (LinkId, PacketId) -> Unit,
) {
    /** Apart from the seen-set of packets for us: strangers' traffic cannot push our entries out. */
    private val seen = SeenSet()
    private val neighborShares = HashMap<LinkId, TokenBucket>()
    private val senderShares = LinkedHashMap<Pair<LinkId, PeerId>, TokenBucket>() // least recently used first
    private val pending = HashMap<Long, Forward>()

    private class Forward(val packet: MeshPacket, val frame: ByteArray, val ingress: LinkId, val from: PeerId?) {
        var sentOn: Set<LinkId> = emptySet()
        var written = CompletableDeferred<Unit>()
        var watch: Job? = null
    }

    fun onPacket(packet: MeshPacket, bytes: ByteArray, ingress: LinkId) {
        val now = clock.nowMs()
        if (packet.type == PacketType.FileChunk) return count { copy(relayFileDrops = relayFileDrops + 1) }
        if (packet.sender == self || seen.contains(packet.sender, packet.packetId, now)) {
            ackCustody(ingress, packet.packetId)
            return count { copy(relayDuplicateDrops = relayDuplicateDrops + 1) }
        }
        if (packet.hops >= packet.initialTtl) return count { copy(relayTtlDrops = relayTtlDrops + 1) }
        val frame = bytes.copyOf()
        frame[PacketCodec.TTL_OFFSET] = ((packet.initialTtl shl 4) or (packet.hops + 1)).toByte()
        val forward = Forward(packet, frame, ingress, links.links.value[ingress]?.neighborHint)
        val targets = targets(forward)
        if (packet.hops + 1 == packet.initialTtl && targets.none { it.neighborHint == packet.recipient }) {
            // Our neighbors could only drop it.
            return count { copy(relayTtlDrops = relayTtlDrops + 1) }
        }
        if (targets.isEmpty()) return count { copy(relayNoRouteDrops = relayNoRouteDrops + 1) }
        // The sender first: a sender over its share does not use up the neighbor's, which others come through too.
        if (!senderShare(ingress, packet.sender, now).take(now)) {
            return count { copy(relaySenderLimitDrops = relaySenderLimitDrops + 1) }
        }
        if (!neighborShares.getOrPut(ingress) { TokenBucket(limits.perNeighbor, now) }.take(now)) {
            return count { copy(relayNeighborLimitDrops = relayNeighborLimitDrops + 1) }
        }
        if (!send(forward, targets)) return count { copy(relayQueueDrops = relayQueueDrops + 1) }
        seen.firstSeen(packet.sender, packet.packetId, now)
        ackCustody(ingress, packet.packetId)
        count { copy(relayedPackets = relayedPackets + 1) }
        val id = packet.packetId.value
        if (awaitsAck(packet, targets) && pending.size < limits.maxPending && id !in pending) {
            pending[id] = forward
            forward.watch = scope.launch { watch(forward) }
        }
    }

    fun onHopAck(ack: HopAck) {
        for (id in ack.packetIds) {
            val forward = pending[id] ?: continue
            if (ack.link !in forward.sentOn) continue
            pending.remove(id)
            forward.watch?.cancel()
        }
    }

    fun onLinks(ready: Set<LinkId>) {
        neighborShares.keys.retainAll(ready)
        senderShares.keys.retainAll { it.first in ready }
    }

    /** The neighbor it came from is excluded by name too: it may have another link, or a new one by a resend. */
    private fun targets(forward: Forward): List<LinkInfo> =
        route(links.links.value.values, forward.packet.recipient!!) { it.id == forward.ingress || it.neighborHint == forward.from }

    /** True if at least one link queue took it. */
    private fun send(forward: Forward, targets: List<LinkInfo>): Boolean {
        val written = CompletableDeferred<Unit>()
        val taken = targets.filter {
            links.send(it.id, Channel.Mesh, forward.frame, TrafficClass.Relay) { written.complete(Unit) } == SendResult.Queued
        }
        if (taken.isEmpty()) return false
        forward.written = written
        forward.sentOn += taken.map { it.id }
        count { copy(relayedFrames = relayedFrames + taken.size) }
        return true
    }

    /** The recipient acks only what its session opens, so never a handshake; a relay acks every packet it takes. */
    private fun awaitsAck(packet: MeshPacket, targets: List<LinkInfo>): Boolean =
        packet.type == PacketType.NoiseTransport || packet.type == PacketType.Fragment ||
            targets.none { it.neighborHint == packet.recipient }

    private suspend fun watch(forward: Forward) {
        repeat(limits.resends) {
            awaitAckTime(forward)
            val targets = targets(forward)
            if (targets.isNotEmpty() && send(forward, targets)) {
                count { copy(relayResends = relayResends + 1) }
                if (!awaitsAck(forward.packet, targets)) {
                    pending.remove(forward.packet.packetId.value)
                    return
                }
            }
        }
        awaitAckTime(forward)
        pending.remove(forward.packet.packetId.value)
        count { copy(relayUnacked = relayUnacked + 1) }
    }

    private suspend fun awaitAckTime(forward: Forward) {
        withTimeoutOrNull(limits.writeWaitMs) { forward.written.await() }
        delay(limits.ackTimeoutMs)
    }

    private fun senderShare(link: LinkId, sender: PeerId, now: Long): TokenBucket {
        val key = link to sender
        val share = senderShares.remove(key) ?: TokenBucket(limits.perSender, now)
        if (senderShares.size >= limits.maxSenders) senderShares.remove(senderShares.keys.first())
        senderShares[key] = share
        return share
    }

    private class TokenBucket(private val rate: RelayLimits.Rate, private var at: Long) {
        private var tokens = rate.burst.toDouble()

        fun take(now: Long): Boolean {
            tokens = minOf(rate.burst.toDouble(), tokens + (now - at) * rate.perSecond / 1_000.0)
            at = now
            if (tokens < 1) return false
            tokens -= 1
            return true
        }
    }

    companion object {
        /** LINK_ACK epoch of a relay (ADR-028): it has the packet, nobody opened it. */
        const val CUSTODY_EPOCH = 0
    }
}
